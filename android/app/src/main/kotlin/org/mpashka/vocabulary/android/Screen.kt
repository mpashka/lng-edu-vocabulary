package org.mpashka.vocabulary.android

import org.mpashka.vocabulary.dictionary.FoundWord
import org.mpashka.vocabulary.dictionary.WordCard
import org.mpashka.vocabulary.dictionary.update.UpdatePlan

/** @tag:android */
sealed interface Screen {
    data object Loading : Screen

    /** Базы на телефоне нет. [downloadSize] — `null`, пока описание выгрузок не получено. */
    data class NoDictionary(val downloadSize: Long?, val error: String?) : Screen

    /** Базы нет и скачать её нечем: кнопки «скачать» тут не бывает, только названная причина. */
    data class CannotDownload(val plan: UpdatePlan.Impossible) : Screen

    /** Идёт первое скачивание: кроме того, что с ним сейчас происходит, на экране ничего нет. */
    data class Downloading(val update: UpdateState.InFlight) : Screen

    data class Search(
        val query: String,
        val found: List<FoundWord>,
        val card: OpenCard?,
        val update: UpdateState = UpdateState.Idle,
    ) : Screen
}

/** Открытая статья: слово, по которому щёлкнули ([id]), и его омонимы — самостоятельные слова. */
data class OpenCard(val id: Long, val words: List<WordCard>)

/**
 * Набранное и открытая статья — то, что переживает поворот экрана, уход в другое приложение и
 * пересоздание окна. Найденное и сама карточка не запоминаются: они читаются из базы заново.
 *
 * @tag:android
 */
data class SearchMemory(val query: String, val cardId: Long?)

fun Screen.remember(): SearchMemory? = (this as? Screen.Search)?.let { SearchMemory(it.query, it.card?.id) }

/** Экран по запомненному: найденное и карточку читает заново тот, кто этот экран показал. */
fun SearchMemory?.screen(): Screen.Search = Screen.Search(this?.query.orEmpty(), emptyList(), null)

/**
 * Что интерфейс знает про обновление словаря и про саму базу. `WorkInfo` переводится в это на
 * краю, чтобы выбор экрана не зависел от WorkManager.
 *
 * @tag:android
 */
sealed interface UpdateState {
    /** Обновление в работе — это всё, что бывает на экране первого скачивания. */
    sealed interface InFlight : UpdateState

    data object Idle : UpdateState

    /** Работа поставлена в очередь: пойдёт, когда выполнится её условие — появится сеть. */
    data object Queued : InFlight

    data class Running(val downloaded: Long, val total: Long) : InFlight

    data object Done : UpdateState

    /** Обновление кончилось отказом; [message] — чем именно. */
    data class Failed(val message: String) : UpdateState

    /** Обновление идёт и держит базу, поэтому поиск сейчас не проходит. */
    data object HoldsDictionary : UpdateState

    /** Поиск по базе отказал не из-за обновления: [message] называет, что случилось. */
    data class SearchFailed(val message: String) : UpdateState
}

/** Что предложить человеку, пока базы нет: других дел на этом экране у него нет. */
sealed interface DownloadOffer {
    /** Размер ещё спрашиваем у сайта. */
    data object WaitingSize : DownloadOffer

    data class Download(val size: Long) : DownloadOffer

    /** Спросить сайт не удалось, причина уже на экране — остаётся повторить. */
    data object TryAgain : DownloadOffer
}

/**
 * Следующий шаг на экране без словаря. Без размера и без причины человеку нечего нажать —
 * «сказать нечего — не показываем» (docs/specification/ui.md, «Оболочка телефона») действует и
 * наоборот: раз сказали про отказ, рядом должен быть выход.
 *
 * @tag:android
 */
fun Screen.NoDictionary.offer(): DownloadOffer = when {
    downloadSize != null -> DownloadOffer.Download(downloadSize)
    error != null -> DownloadOffer.TryAgain
    else -> DownloadOffer.WaitingSize
}

/**
 * Экран после сообщения о ходе обновления. На поиске обновление скромно: ход и отказ видны
 * строкой состояния, а удачное обновление ничего не показывает — «обновление не спрашивает и
 * не хвалится» (docs/specification/ui.md, «Оболочка телефона»). Пока базы нет, то же сообщение
 * занимает весь экран: кроме обновления, говорить там не о чем.
 *
 * @param installed база на телефоне уже стоит; спрашивается только при [UpdateState.Done]
 * @param memory набранное до пересоздания окна: словарь открылся — поиск возвращается с ним
 * @tag:android
 */
fun Screen.withUpdate(update: UpdateState, installed: Boolean, memory: SearchMemory? = null): Screen = when (this) {
    is Screen.Search -> copy(update = if (update == UpdateState.Done) UpdateState.Idle else update)
    // Причина, по которой обновиться нельзя, уже на экране: отказ очередной попытки её не
    // меняет, а промежуточный экран с тем же текстом был бы миганием.
    is Screen.CannotDownload -> when {
        update is UpdateState.InFlight -> Screen.Downloading(update)
        update == UpdateState.Done && installed -> memory.screen()
        else -> this
    }
    Screen.Loading, is Screen.NoDictionary, is Screen.Downloading -> when (update) {
        UpdateState.Idle, UpdateState.HoldsDictionary, is UpdateState.SearchFailed -> this
        is UpdateState.InFlight -> Screen.Downloading(update)
        UpdateState.Done -> if (installed) memory.screen() else this
        is UpdateState.Failed -> Screen.NoDictionary(null, update.message)
    }
}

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

    data class Downloading(val downloaded: Long, val total: Long) : Screen

    data class Search(
        val query: String,
        val found: List<FoundWord>,
        val card: List<WordCard>?,
        val update: UpdateState = UpdateState.Idle,
    ) : Screen
}

/**
 * Ход обновления, каким его видит интерфейс. `WorkInfo` переводится в него на краю, чтобы
 * выбор экрана не зависел от WorkManager.
 *
 * @tag:android
 */
sealed interface UpdateState {
    data object Idle : UpdateState

    data class Running(val downloaded: Long, val total: Long) : UpdateState

    data object Done : UpdateState

    data class Failed(val message: String) : UpdateState

    /** Обновление идёт и держит базу, поэтому поиск сейчас не проходит. */
    data object HoldsDictionary : UpdateState
}

/**
 * Экран после сообщения о ходе обновления. На поиске обновление скромно: ход и отказ видны
 * строкой состояния, а удачное обновление ничего не показывает — «обновление не спрашивает и
 * не хвалится» (docs/specification/ui.md, «Оболочка телефона»). Пока базы нет, то же сообщение
 * занимает весь экран: кроме обновления, говорить там не о чем.
 *
 * @param installed база на телефоне уже стоит; спрашивается только при [UpdateState.Done]
 * @tag:android
 */
fun Screen.withUpdate(update: UpdateState, installed: Boolean): Screen = when (this) {
    is Screen.Search -> copy(update = if (update == UpdateState.Done) UpdateState.Idle else update)
    Screen.Loading, is Screen.NoDictionary, is Screen.CannotDownload, is Screen.Downloading -> when (update) {
        UpdateState.Idle, UpdateState.HoldsDictionary -> this
        is UpdateState.Running -> Screen.Downloading(update.downloaded, update.total)
        UpdateState.Done -> if (installed) Screen.Search("", emptyList(), null) else this
        is UpdateState.Failed -> Screen.NoDictionary(null, update.message)
    }
}

package org.mpashka.vocabulary.android

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mpashka.vocabulary.dictionary.DictionaryBusyException
import org.mpashka.vocabulary.dictionary.FormLabels
import org.mpashka.vocabulary.dictionary.update.UpdatePlan
import java.io.IOException

/** @tag:android */
class DictionaryViewModel(application: Application, private val savedState: SavedStateHandle) :
    AndroidViewModel(application) {

    private val repository = (application as VocabularyApplication).dictionary
    private val settings = (application as VocabularyApplication).settings
    private val state = MutableStateFlow<Screen>(Screen.Loading)
    val screen: StateFlow<Screen> = state
    val formLabels: StateFlow<FormLabels> = settings.formLabels
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            if (repository.installed() == null) {
                offerDownload()
            } else {
                openRemembered()
            }
        }
        viewModelScope.launch {
            DictionaryUpdates.observeUpdates(application).collect(::onUpdate)
        }
        // Запоминает сам показанный экран: иначе очередное место, меняющее запрос или карточку,
        // забыло бы сохранить набранное.
        viewModelScope.launch {
            state.collect { screen -> screen.remember()?.let(::remember) }
        }
    }

    fun chooseFormLabels(choice: FormLabels) = settings.chooseFormLabels(choice)

    fun download() {
        // Работа встаёт в очередь и ждёт сети — говорить «скачиваю» до её запуска нельзя.
        state.value = Screen.Downloading(UpdateState.Queued)
        viewModelScope.launch {
            repository.removeUpdateFailure()
            DictionaryUpdates.downloadNow(getApplication())
        }
    }

    /** Спросить сайт заново, когда в прошлый раз не получилось. */
    fun retry() {
        viewModelScope.launch {
            repository.removeUpdateFailure()
            offerDownload()
        }
    }

    fun search(query: String) = searchAgain(query, cardId = null)

    fun open(id: Long) {
        viewModelScope.launch {
            readingDictionary {
                val words = repository.lookupById(id)
                changeSearch { it.copy(card = OpenCard(id, words)) }
            }
        }
    }

    /**
     * Поиск по базе; [cardId] — статья, которая после него должна остаться открытой. Один поиск
     * в работе: набранное дальше отменяет прежний.
     */
    private fun searchAgain(query: String, cardId: Long?) {
        changeSearch { it.copy(query = query) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            readingDictionary {
                val found = repository.search(query)
                val card = cardId?.let { OpenCard(it, repository.lookupById(it)) }
                changeSearch { it.copy(query = query, found = found, card = card) }
            }
        }
    }

    /** Приложение вернулось после пересоздания окна или остановки процесса: запрос и статья те же. */
    private fun openRemembered() {
        val memory = remembered()
        state.value = memory.screen()
        memory?.let { searchAgain(it.query, it.cardId) }
    }

    private fun remembered(): SearchMemory? =
        savedState.get<String>(KEY_QUERY)?.let { SearchMemory(it, savedState[KEY_CARD]) }

    private fun remember(memory: SearchMemory) {
        savedState[KEY_QUERY] = memory.query
        savedState[KEY_CARD] = memory.cardId
    }

    /**
     * Поиск и карточка читают базу: занятую обновлением базу видно строкой состояния, а
     * испорченный файл или отказ диска — причиной прямо на экране, но не закрытым приложением.
     */
    private suspend fun readingDictionary(body: suspend () -> Unit) {
        try {
            body()
        } catch (_: DictionaryBusyException) {
            changeSearch { it.copy(update = UpdateState.HoldsDictionary) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            changeSearch {
                it.copy(update = UpdateState.SearchFailed(
                    "Поиск не работает: ${e.message ?: e::class.simpleName}"))
            }
        }
    }

    fun closeCard() = changeSearch { it.copy(card = null) }

    private fun changeSearch(change: (Screen.Search) -> Screen.Search) {
        val current = state.value as? Screen.Search ?: return
        state.value = change(current)
    }

    private suspend fun offerDownload(error: String? = null) {
        state.value = Screen.NoDictionary(null, error)
        val plan = try {
            withContext(Dispatchers.IO) { repository.updater.check() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Сайт отвечает и не тем, чего ждали: про любой отказ человек читает на экране,
            // а не узнаёт по закрывшемуся приложению.
            state.value = Screen.NoDictionary(null, sizeRefusal(e))
            return
        }
        state.value = when (plan) {
            is UpdatePlan.Impossible -> Screen.CannotDownload(plan)
            else -> Screen.NoDictionary(plan.downloadSize, error)
        }
    }

    private suspend fun onUpdate(work: WorkInfo?) {
        val update = toUpdateState(work)
        val before = state.value
        val installed = update == UpdateState.Done && repository.installed() != null
        val screen = before.withUpdate(update, installed, remembered())
        state.value = screen
        when {
            screen is Screen.NoDictionary && update is UpdateState.Failed -> offerDownload(update.message)
            // Поиск, не прошедший из-за обновления, повторяется сам: человек не должен
            // набирать запрос заново, а открытая статья остаётся открытой.
            screen is Screen.Search && heldDictionary(before) && !heldDictionary(screen) ->
                searchAgain(screen.query, screen.card?.id)
            else -> Unit
        }
    }

    private suspend fun toUpdateState(work: WorkInfo?): UpdateState {
        if (work?.state == WorkInfo.State.RUNNING) {
            return UpdateState.Running(
                work.progress.getLong(DictionaryUpdates.KEY_DOWNLOADED, 0),
                work.progress.getLong(DictionaryUpdates.KEY_TOTAL, 0),
            )
        }
        val failure = repository.updateFailure()
        return when {
            failure != null -> UpdateState.Failed(failure)
            work?.state == WorkInfo.State.SUCCEEDED -> UpdateState.Done
            else -> UpdateState.Idle
        }
    }

    private fun heldDictionary(screen: Screen): Boolean =
        screen is Screen.Search && (screen.update == UpdateState.HoldsDictionary || screen.update is UpdateState.InFlight)

    /** «Сайт недоступен» говорится только про сеть: у занятой базы и у прочего — своя причина. */
    private fun sizeRefusal(cause: Exception): String {
        val message = cause.message
        return when {
            cause is IOException -> "Сайт словаря недоступен: $message"
            message != null -> message
            else -> "Размер словаря узнать не удалось: ${cause::class.simpleName}"
        }
    }

    private companion object {
        const val KEY_QUERY = "query"
        const val KEY_CARD = "card"
    }
}

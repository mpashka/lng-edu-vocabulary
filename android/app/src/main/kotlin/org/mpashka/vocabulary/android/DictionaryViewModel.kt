package org.mpashka.vocabulary.android

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mpashka.vocabulary.dictionary.FoundWord
import org.mpashka.vocabulary.dictionary.WordCard
import java.io.IOException

/** @tag:android */
sealed interface Screen {
    data object Loading : Screen

    /** Базы на телефоне нет. [downloadSize] — `null`, пока описание выгрузок не получено. */
    data class NoDictionary(val downloadSize: Long?, val error: String?) : Screen

    data class Downloading(val downloaded: Long, val total: Long) : Screen

    data class Search(val query: String, val found: List<FoundWord>, val card: List<WordCard>?) : Screen
}

/** @tag:android */
class DictionaryViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as VocabularyApplication).dictionary
    private val state = MutableStateFlow<Screen>(Screen.Loading)
    val screen: StateFlow<Screen> = state
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            if (repository.installed() == null) {
                offerDownload()
            } else {
                state.value = Screen.Search("", emptyList(), null)
            }
        }
        viewModelScope.launch {
            DictionaryUpdates.observeDownload(application).collect(::onDownload)
        }
    }

    fun download() {
        state.value = Screen.Downloading(0, (state.value as? Screen.NoDictionary)?.downloadSize ?: 0)
        DictionaryUpdates.downloadNow(getApplication())
    }

    fun search(query: String) {
        val current = state.value as? Screen.Search ?: return
        state.value = current.copy(query = query)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val found = repository.search(query)
            state.value = Screen.Search(query, found, null)
        }
    }

    fun open(id: Long) {
        val current = state.value as? Screen.Search ?: return
        viewModelScope.launch { state.value = current.copy(card = repository.lookupById(id)) }
    }

    fun closeCard() {
        val current = state.value as? Screen.Search ?: return
        state.value = current.copy(card = null)
    }

    private suspend fun offerDownload(error: String? = null) {
        state.value = Screen.NoDictionary(null, error)
        val size = try {
            withContext(Dispatchers.IO) { repository.updater().check().plan.downloadSize }
        } catch (e: IOException) {
            state.value = Screen.NoDictionary(null, "Сайт словаря недоступен: ${e.message}")
            return
        }
        state.value = Screen.NoDictionary(size, error)
    }

    private suspend fun onDownload(work: WorkInfo?) {
        when (work?.state) {
            WorkInfo.State.RUNNING, WorkInfo.State.ENQUEUED -> if (state.value !is Screen.Search) {
                state.value = Screen.Downloading(
                    work.progress.getLong(DictionaryUpdates.KEY_DOWNLOADED, 0),
                    work.progress.getLong(DictionaryUpdates.KEY_TOTAL, 0),
                )
            }
            WorkInfo.State.SUCCEEDED -> if (state.value !is Screen.Search && repository.installed() != null) {
                state.value = Screen.Search("", emptyList(), null)
            }
            WorkInfo.State.FAILED -> if (state.value !is Screen.Search) {
                offerDownload(work.outputData.getString(DictionaryUpdates.KEY_ERROR) ?: "Скачать не удалось")
            }
            else -> Unit
        }
    }
}

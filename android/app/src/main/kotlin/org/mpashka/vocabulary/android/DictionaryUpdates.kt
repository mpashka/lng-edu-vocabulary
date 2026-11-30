package org.mpashka.vocabulary.android

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.mpashka.vocabulary.android.DictionaryUpdates.KEY_DOWNLOADED
import org.mpashka.vocabulary.android.DictionaryUpdates.KEY_ERROR
import org.mpashka.vocabulary.android.DictionaryUpdates.KEY_TOTAL
import org.mpashka.vocabulary.dictionary.update.UpdatePlan
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Обновление словаря через WorkManager: раз в сутки по сети без оплаты трафика и по
 * кнопке первого запуска — по любой сети, человек сам согласился на размер.
 *
 * Работы две, и запуститься они могут одновременно; в очередь их ставит сам каталог словаря
 * (`DictionaryStore.whileUpdating`), а не уникальное имя работы: уникальное имя у работы по
 * кнопке своё, иначе её отбросила бы уже стоящая в расписании работа.
 *
 * @tag:android
 */
object DictionaryUpdates {
    const val KEY_DOWNLOADED = "downloaded"
    const val KEY_TOTAL = "total"
    const val KEY_ERROR = "error"

    private const val PERIODIC = "dictionary-update"
    private const val NOW = "dictionary-download"
    private const val TAG = "dictionary"

    fun schedulePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<DictionaryUpdateWorker>(1, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
            .addTag(TAG)
            .build()
        // UPDATE, а не KEEP: работа, поставленная прежней версией приложения, иначе осталась бы
        // без метки и без новых условий — обновление шло бы, а интерфейс его не видел.
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    fun downloadNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<DictionaryUpdateWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .addTag(TAG)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.KEEP, request)
    }

    /**
     * Обе работы обновления: интерфейсу интересна идущая, а если такой нет — кончившаяся.
     * Работа по расписанию между запусками стоит в очереди (`ENQUEUED`) и об этом говорить
     * нечего, а кончиться она не может — это и отделяет её от работы по кнопке.
     */
    fun observeUpdates(context: Context): Flow<WorkInfo?> =
        WorkManager.getInstance(context).getWorkInfosByTagFlow(TAG).map { works ->
            works.firstOrNull { it.state == WorkInfo.State.RUNNING } ?: works.firstOrNull { it.state.isFinished }
        }
}

/** @tag:android */
class DictionaryUpdateWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val repository = (applicationContext as VocabularyApplication).dictionary
        return try {
            var reported = -1L
            val plan = withContext(Dispatchers.IO) {
                repository.updater.update { downloaded, total ->
                    val percent = downloaded * 100 / total.coerceAtLeast(1)
                    if (percent != reported) {
                        reported = percent
                        setProgressAsync(workDataOf(KEY_DOWNLOADED to downloaded, KEY_TOTAL to total))
                    }
                }
            }
            if (plan is UpdatePlan.Impossible) {
                return Result.failure(workDataOf(KEY_ERROR to plan.reason))
            }
            repository.reopen()
            Result.success()
        } catch (e: IOException) {
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure(failure(e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Работа, упавшая исключением, не оставляет человеку ни слова о причине —
            // поэтому любой отказ показывается на экране текстом.
            Result.failure(failure(e))
        }
    }

    private fun failure(cause: Exception) =
        workDataOf(KEY_ERROR to (cause.message ?: "Обновить словарь не удалось: ${cause::class.simpleName}"))

    private companion object {
        const val MAX_ATTEMPTS = 5
    }
}

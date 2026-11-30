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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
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
 * @tag:android
 */
object DictionaryUpdates {
    const val KEY_DOWNLOADED = "downloaded"
    const val KEY_TOTAL = "total"
    const val KEY_ERROR = "error"

    private const val PERIODIC = "dictionary-update"
    private const val NOW = "dictionary-download"

    fun schedulePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<DictionaryUpdateWorker>(1, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun downloadNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<DictionaryUpdateWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.KEEP, request)
    }

    fun observeDownload(context: Context): Flow<WorkInfo?> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(NOW).map { it.firstOrNull() }
}

/** @tag:android */
class DictionaryUpdateWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val repository = (applicationContext as VocabularyApplication).dictionary
        val updater = repository.updater()
        return try {
            val pending = updater.check()
            val plan = pending.plan
            if (plan is UpdatePlan.AppOutdated) {
                return Result.failure(workDataOf(KEY_ERROR to
                    "Словарь на сайте в формате ${plan.schemaVersion}, это приложение его не прочтёт — обновите приложение"))
            }
            var reported = -1L
            updater.apply(pending) { downloaded, total ->
                val percent = downloaded * 100 / total.coerceAtLeast(1)
                if (percent != reported) {
                    reported = percent
                    setProgressAsync(workDataOf(KEY_DOWNLOADED to downloaded, KEY_TOTAL to total))
                }
            }
            repository.reopen()
            Result.success()
        } catch (e: IOException) {
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure(workDataOf(KEY_ERROR to e.message))
        }
    }

    private companion object {
        const val MAX_ATTEMPTS = 5
    }
}

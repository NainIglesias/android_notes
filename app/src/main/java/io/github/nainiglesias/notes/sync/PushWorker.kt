package io.github.nainiglesias.notes.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.nainiglesias.notes.NotesApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Pushes the phone's changes in the background, so it finishes after the app is closed, and waits
 * for a connection if there is none. Scheduled after each change ([IDLE_SECONDS] later, replacing
 * the previous one, so only a quiet moment pushes) and when leaving the app (at once).
 */
class PushWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = NotesApp.from(applicationContext)
        val token = app.token ?: return Result.failure()
        return try {
            syncLock.withLock { withContext(Dispatchers.IO) { app.syncer(token).push() } }
            app.pushError = null
            Result.success()
        } catch (e: OfflineException) {
            Result.retry()
        } catch (e: GitHubException) {
            app.pushError = e.message
            Result.failure()
        }
    }

    companion object {
        const val IDLE_SECONDS = 20L
        private const val NAME = "push"

        fun schedule(context: Context, delaySeconds: Long) {
            val request = OneTimeWorkRequestBuilder<PushWorker>()
                .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}

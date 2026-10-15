package pl.motak.zamowienia.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.workDataOf
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import pl.motak.zamowienia.auth.NotSignedInException
import pl.motak.zamowienia.data.Prefs
import retrofit2.HttpException
import java.io.IOException
import java.util.concurrent.TimeUnit

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!Prefs(applicationContext).signedIn || Prefs(applicationContext).paused) return Result.success()
        return try {
            SyncRepository(applicationContext).sync(full = inputData.getBoolean(KEY_FULL, false))
            Result.success()
        } catch (e: NotSignedInException) {
            Result.failure()
        } catch (e: IOException) {
            // brak sieci / zerwane połączenie – ponawiaj z rosnącym odstępem (lokalne zmiany czekają)
            if (runAttemptCount < 10) Result.retry() else Result.failure()
        } catch (e: HttpException) {
            if ((e.code() >= 500 || e.code() == 429) && runAttemptCount < 10) Result.retry() else Result.failure()
        } catch (e: Exception) {
            Result.failure()
        }
    }

    companion object {
        private const val PERIODIC = "sync_periodic"
        const val ONE_TIME = "sync_now"
        private const val KEY_FULL = "full"
        private val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedulePeriodic(context: Context, replace: Boolean = false) {
            val minutes = Prefs(context).syncIntervalMinutes.coerceAtLeast(15).toLong()
            val req = PeriodicWorkRequestBuilder<SyncWorker>(minutes, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC,
                if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }

        fun syncNow(context: Context, full: Boolean = false) {
            val req = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .setInputData(workDataOf(KEY_FULL to full))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(ONE_TIME, ExistingWorkPolicy.REPLACE, req)
        }
    }
}

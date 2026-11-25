package it.meteoudine.app

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

class WeatherRefreshWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result = try {
        WeatherRepository.fetchAndCache(applicationContext)
        Result.success()
    } catch (e: Exception) {
        Log.w(TAG, "refresh failed, attempt ${runAttemptCount + 1}", e)
        // Keep the last successful response in cache when the network is unavailable,
        // and redraw so the widget drops its "Aggiorno…" label.
        WeatherWidgetProvider.updateAll(applicationContext)
        // Give up after a few tries: the hourly job then simply runs again next hour, instead of
        // waiting longer and longer (up to 5 hours).
        if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
    }

    companion object {
        const val TAG = "MeteoRefresh"
        private const val PERIODIC_NAME = "meteo_udine_hourly_refresh"
        private const val MAX_RETRIES = 3
        private const val RETRY_MINUTES = 5L
        private fun constraints() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedule(context: Context) {
            val hours = WeatherPrefs.refreshHours(context).toLong()
            val request = PeriodicWorkRequestBuilder<WeatherRefreshWorker>(hours, TimeUnit.HOURS)
                .setConstraints(constraints())
                .setBackoffCriteria(BackoffPolicy.LINEAR, RETRY_MINUTES, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        fun refreshNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<WeatherRefreshWorker>().setConstraints(constraints())
                .setBackoffCriteria(BackoffPolicy.LINEAR, RETRY_MINUTES, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueue(request)
        }
    }
}

package it.meteoudine.app

import android.content.Context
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
    } catch (_: Exception) {
        // Keep the last successful response in cache when the network is unavailable,
        // and redraw so the widget drops its "Aggiorno…" label.
        WeatherWidgetProvider.updateAll(applicationContext)
        Result.retry()
    }

    companion object {
        private const val PERIODIC_NAME = "meteo_udine_hourly_refresh"
        private fun constraints() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedule(context: Context) {
            val hours = WeatherPrefs.refreshHours(context).toLong()
            val request = PeriodicWorkRequestBuilder<WeatherRefreshWorker>(hours, TimeUnit.HOURS)
                .setConstraints(constraints()).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        fun refreshNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<WeatherRefreshWorker>().setConstraints(constraints()).build()
            WorkManager.getInstance(context).enqueue(request)
        }
    }
}

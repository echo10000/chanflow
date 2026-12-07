package dev.chanflow.app

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Checks watched threads at the platform's minimum periodic interval, one request at a time through [ChanApi]. */
class WatchWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as FlowApplication
        val prefs = app.getSharedPreferences("settings", 0)
        val current = WatchedThreads.parse(prefs.getString("watchedThreads", null))
        if (current.isEmpty()) return Result.success()
        val updated = current.map { item ->
            if (item.dead) item else try {
                WatchedThreads.applyPulse(item, app.api.pulse(item.board, item.thread), false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                if (e.message?.contains("expired") == true) WatchedThreads.applyPulse(item, null, true) else item
            }
        }
        prefs.edit().putString("watchedThreads", WatchedThreads.format(updated)).apply()
        return Result.success()
    }

    companion object {
        fun ensure(context: Context) {
            val request = PeriodicWorkRequestBuilder<WatchWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("watch-threads", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

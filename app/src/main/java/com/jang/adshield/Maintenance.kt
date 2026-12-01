package com.jang.adshield

import android.app.Application
import android.content.Context
import androidx.work.*
import java.util.concurrent.TimeUnit

class ShieldApp : Application() {
    override fun onCreate() { super.onCreate(); ShieldState.configureLogging(this); Maintenance.schedule(this) }
}

object Maintenance {
    fun schedule(context: Context) {
        val prefs = context.getSharedPreferences("maintenance", Context.MODE_PRIVATE)
        val work = WorkManager.getInstance(context)
        val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        if (prefs.getBoolean("auto_filter", true)) {
            work.enqueueUniquePeriodicWork("filter-daily", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<FilterWorker>(24, TimeUnit.HOURS).setConstraints(online).build())
            if (prefs.getLong("filter_success_youslist", 0) == 0L ||
                System.currentTimeMillis() - prefs.getLong("filter_success", 0) > TimeUnit.HOURS.toMillis(24))
                refreshFilter(context)
        } else {
            work.cancelUniqueWork("filter-daily"); work.cancelUniqueWork("filter-manual")
        }
        if (prefs.getBoolean("auto_updates", true)) {
            work.enqueueUniquePeriodicWork("update-periodic", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<CheckUpdateWorker>(12, TimeUnit.HOURS).setConstraints(online).build())
            if (System.currentTimeMillis() - context.getSharedPreferences("updates", Context.MODE_PRIVATE).getLong("last_check", 0) > TimeUnit.HOURS.toMillis(6))
                checkUpdates(context)
        } else {
            work.cancelUniqueWork("update-periodic"); work.cancelUniqueWork("update-manual")
        }
        if (!prefs.getBoolean("auto_download", true)) work.cancelUniqueWork("download-update")
    }

    fun refreshFilter(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork("filter-manual", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<FilterWorker>().setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
    }
    fun checkUpdates(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork("update-manual", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<CheckUpdateWorker>().setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
    }
    fun download(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork("download-update", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<DownloadUpdateWorker>().setInputData(workDataOf("manual" to true))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
    }
}

class FilterWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result = try { FilterRepository.refresh(applicationContext); Result.success() }
        catch (_: Exception) { if (runAttemptCount < 2) Result.retry() else Result.failure() }
}
class CheckUpdateWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result = try { AppUpdates.check(applicationContext); Result.success() }
        catch (_: Exception) { if (runAttemptCount < 2) Result.retry() else Result.failure() }
}
class DownloadUpdateWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    @Volatile private var activeCall: okhttp3.Call? = null
    override fun onStopped() { activeCall?.cancel() }
    override fun doWork(): Result {
        val manual = inputData.getBoolean("manual", false)
        if (!manual &&
            !applicationContext.getSharedPreferences("maintenance", Context.MODE_PRIVATE).getBoolean("auto_download", true)) return Result.success()
        return try {
            AppUpdates.download(applicationContext, stopped = {
                isStopped || (!manual && (applicationContext.getSystemService(android.net.ConnectivityManager::class.java).isActiveNetworkMetered ||
                    !applicationContext.getSharedPreferences("maintenance", Context.MODE_PRIVATE).getBoolean("auto_download", true)))
            }, onCall = { activeCall = it; if (isStopped) it?.cancel() })
            Result.success()
        }
            catch (_: Exception) { if (runAttemptCount < 2) Result.retry() else Result.failure() }
    }
}

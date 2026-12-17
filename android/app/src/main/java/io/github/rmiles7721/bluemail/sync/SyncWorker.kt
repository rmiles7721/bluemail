package io.github.rmiles7721.bluemail.sync

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.rmiles7721.bluemail.data.BbsProfile
import java.util.concurrent.TimeUnit

/** Runs a sync for one BBS in the background and notifies about new mail. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString(KEY_PROFILE) ?: return Result.failure()
        val mode = runCatching { SyncMode.valueOf(inputData.getString(KEY_MODE) ?: "") }.getOrDefault(SyncMode.BOTH)
        val result = SyncEngine.sync(applicationContext, id, mode)
        Notifications.afterSync(applicationContext, result, background = true)
        // Failures are recorded in the BBS's "last sync" line; don't retry-storm a down BBS.
        return Result.success()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val n = Notifications.syncingNotification(applicationContext)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(Notifications.SYNCING_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else ForegroundInfo(Notifications.SYNCING_ID, n)
    }

    companion object {
        const val KEY_PROFILE = "profile"
        const val KEY_MODE = "mode"
        private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        private fun autoName(id: String) = "autosync-$id"

        /** (Re)schedule or cancel a BBS's auto-sync to match its settings. */
        fun schedule(context: Context, p: BbsProfile) {
            val wm = WorkManager.getInstance(context)
            if (!p.autoSync) { wm.cancelUniqueWork(autoName(p.id)); return }
            val minutes = p.autoSyncMinutes.toLong().coerceAtLeast(15)
            val req = PeriodicWorkRequestBuilder<SyncWorker>(minutes, TimeUnit.MINUTES)
                .setConstraints(network)
                .setInitialDelay(minutes, TimeUnit.MINUTES)
                .setInputData(workDataOf(KEY_PROFILE to p.id, KEY_MODE to SyncMode.BOTH.name))
                .addTag("autosync")
                .build()
            wm.enqueueUniquePeriodicWork(autoName(p.id), ExistingPeriodicWorkPolicy.UPDATE, req)
        }

        fun cancel(context: Context, id: String) = WorkManager.getInstance(context).cancelUniqueWork(autoName(id))

        /** Run a sync now in the background (e.g. "send replies" while leaving the app). */
        fun runNow(context: Context, id: String, mode: SyncMode) {
            val req = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(network)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setInputData(workDataOf(KEY_PROFILE to id, KEY_MODE to mode.name))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("now-$id", ExistingWorkPolicy.APPEND_OR_REPLACE, req)
        }
    }
}

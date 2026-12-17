package io.github.rmiles7721.bluemail.sync

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.rmiles7721.bluemail.MainActivity
import io.github.rmiles7721.bluemail.R
import io.github.rmiles7721.bluemail.data.ProfileStore

object Notifications {
    private const val CH_MAIL = "new_mail"
    private const val CH_SYNC = "syncing"
    private const val CH_ERRORS = "sync_errors"
    const val SYNCING_ID = 1
    const val EXTRA_PROFILE = "profile_id"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_MAIL, "New mail", NotificationManager.IMPORTANCE_DEFAULT)
            .apply { description = "New messages downloaded from a BBS" })
        nm.createNotificationChannel(NotificationChannel(CH_SYNC, "Syncing", NotificationManager.IMPORTANCE_LOW)
            .apply { description = "Shown while a background sync runs" })
        nm.createNotificationChannel(NotificationChannel(CH_ERRORS, "Sync problems", NotificationManager.IMPORTANCE_LOW)
            .apply { description = "A background sync or reply upload failed" })
    }

    private fun canPost(context: Context) =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun openBbs(context: Context, profileId: String) = PendingIntent.getActivity(
        context, profileId.hashCode(),
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_PROFILE, profileId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun syncingNotification(context: Context) =
        NotificationCompat.Builder(context, CH_SYNC)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Syncing BBS mail…")
            .setOngoing(true)
            .setSilent(true)
            .build()

    /** New mail → notification; a failed background sync that had replies waiting → quiet error notification. */
    @Suppress("MissingPermission")
    fun afterSync(context: Context, r: SyncResult, background: Boolean) {
        if (!canPost(context)) return
        val profile = ProfileStore(context).load().firstOrNull { it.id == r.profileId } ?: return
        val name = profile.name.ifBlank { profile.host }
        val nm = NotificationManagerCompat.from(context)
        when {
            r.ok && r.newMessages > 0 && profile.notifyNewMail -> nm.notify(
                "mail:${r.profileId}".hashCode(),
                NotificationCompat.Builder(context, CH_MAIL)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle("$name: ${r.newMessages} new ${if (r.newMessages == 1) "message" else "messages"}")
                    .setContentText(if (r.personal > 0) "${r.personal} addressed to you" else r.summary)
                    .setNumber(r.newMessages)
                    .setContentIntent(openBbs(context, r.profileId))
                    .setAutoCancel(true)
                    .setCategory(NotificationCompat.CATEGORY_EMAIL)
                    .build(),
            )
            !r.ok && background -> nm.notify(
                "err:${r.profileId}".hashCode(),
                NotificationCompat.Builder(context, CH_ERRORS)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle("$name: sync failed")
                    .setContentText(r.summary)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(r.summary))
                    .setContentIntent(openBbs(context, r.profileId))
                    .setAutoCancel(true)
                    .build(),
            )
        }
    }
}

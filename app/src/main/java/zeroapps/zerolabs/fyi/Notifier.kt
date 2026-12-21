package zeroapps.zerolabs.fyi

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/** All notifications of the app. A tap on one opens the event log. */
object Notifier {
    private const val CHANGES = "changes"
    private const val SCAN = "scan"
    private const val ERRORS = "errors"

    const val ID_SCAN = 1
    const val ID_LIBRARY = 5
    const val ID_UPDATES = 7
    /** The main screen opens with the updates list. */
    const val EXTRA_UPDATES = "updates"
    private const val UPDATES = "updates"
    /** The main screen opens with the apps that Play removed. */
    const val EXTRA_REMOVED = "removed"
    private const val REMOVED = "removed_from_play"
    private const val ID_REMOVED = 8
    private const val ID_SUMMARY = 2
    private const val ID_NO_CHANGE = 3
    private const val ID_ERROR = 4

    /** Above this number, one summary replaces the notifications per app (for example after a system update). */
    private const val SEPARATE = 3

    private fun manager(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)

    // Below targetSdk 33 the app cannot ask for the notification permission itself. Android shows its prompt when the
    // app creates its first channel while a screen is open, so the main screen calls this function.
    fun createChannels(ctx: Context) {
        val changes = NotificationChannel(CHANGES, ctx.getString(R.string.nt_changes), NotificationManager.IMPORTANCE_HIGH)
        val scan = NotificationChannel(SCAN, ctx.getString(R.string.nt_scan), NotificationManager.IMPORTANCE_LOW)
        val errors = NotificationChannel(ERRORS, ctx.getString(R.string.nt_errors), NotificationManager.IMPORTANCE_HIGH)
        val updates = NotificationChannel(UPDATES, ctx.getString(R.string.nt_priority), NotificationManager.IMPORTANCE_HIGH)
        val removed = NotificationChannel(REMOVED, ctx.getString(R.string.nt_play_removed), NotificationManager.IMPORTANCE_HIGH)
        manager(ctx).createNotificationChannels(listOf(changes, updates, removed, scan, errors))
    }

    private fun builder(ctx: Context, channel: String, text: String): Notification.Builder {
        createChannels(ctx)
        val open = Intent(ctx, LogActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return Notification.Builder(ctx, channel)
            /* [ZeroLabs] 2026-12-21 3:21 AM - edited: new app icon image for notifications */
            .setSmallIcon(R.drawable.ic_stat_apps)
            .setContentTitle(ctx.getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(PendingIntent.getActivity(ctx, 0, open, flags))
            .setAutoCancel(true)
    }

    fun show(ctx: Context, events: List<LogEvent>) {
        if (events.size > SEPARATE) {
            val text = ctx.getString(R.string.nt_summary, events.size)
            manager(ctx).notify(ID_SUMMARY, builder(ctx, CHANGES, text).build())
            return
        }
        for (event in events) {
            val text = when (event.type) {
                EventType.INSTALLED -> R.string.nt_installed
                EventType.UPDATED -> R.string.nt_updated
                EventType.REMOVED -> R.string.nt_removed
            }
            // One id per package: a newer event replaces the older notification of the same app.
            manager(ctx).notify(event.pkg.hashCode(), builder(ctx, CHANGES, ctx.getString(text, event.label)).build())
        }
    }

    fun showNoChange(ctx: Context) =
        manager(ctx).notify(ID_NO_CHANGE, builder(ctx, SCAN, ctx.getString(R.string.nt_no_change)).build())

    fun showError(ctx: Context, e: Exception) {
        val text = ctx.getString(R.string.nt_error, e.message ?: e.toString())
        manager(ctx).notify(ID_ERROR, builder(ctx, ERRORS, text).build())
    }

    /** The ongoing notification of [ScanService]. Without a [total], the progress bar has no end. */
    fun scan(ctx: Context, done: Int = 0, total: Int = 0): Notification {
        val text = if (total > 0) ctx.getString(R.string.scan_progress, done, total) else ctx.getString(R.string.scan_running)
        return builder(ctx, SCAN, text)
            .setAutoCancel(false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(total, done, total == 0)
            .build()
    }

    /* [ZeroLabs] 2026-12-20 1:30 PM - added: update notifications */
    /** Update of a starred app. A tap opens the updates list. */
    internal fun showUpdate(ctx: Context, update: AppUpdate) {
        val open = Intent(ctx, MainActivity::class.java).putExtra(EXTRA_UPDATES, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val text = ctx.getString(R.string.nt_update, update.label, update.oldVersion, update.newVersion)
        val notification = builder(ctx, UPDATES, text).setContentIntent(PendingIntent.getActivity(ctx, 2, open, flags)).build()
        // Another id than the one of the event log, which reports the finished update of the same app.
        manager(ctx).notify(("update " + update.pkg).hashCode(), notification)
    }

    /* [ZeroLabs] 2026-12-20 3:15 PM - added: notification for apps that Play removed */
    fun showRemovedFromPlay(ctx: Context, apps: List<AppInfo>) {
        val open = Intent(ctx, MainActivity::class.java).putExtra(EXTRA_REMOVED, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val action = PendingIntent.getActivity(ctx, 3, open, flags)
        fun send(id: Int, text: String) = manager(ctx).notify(id, builder(ctx, REMOVED, text).setContentIntent(action).build())
        if (apps.size > SEPARATE) {
            send(ID_REMOVED, ctx.getString(R.string.nt_play_removed_many, apps.size))
            return
        }
        for (app in apps) send(("removed " + app.pkg).hashCode(), ctx.getString(R.string.nt_play_removed_one, app.label))
    }

    fun checkingUpdates(ctx: Context): Notification = builder(ctx, SCAN, ctx.getString(R.string.up_checking))
        .setAutoCancel(false)
        .setOngoing(true)
        .setProgress(0, 0, true)
        .build()

    /* [ZeroLabs] 2026-12-19 10:11 PM - added: library sync notification */
    fun library(ctx: Context, step: String): Notification {
        val open = Intent(ctx, LibraryActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return builder(ctx, SCAN, step)
            .setContentIntent(PendingIntent.getActivity(ctx, 1, open, flags))
            .setAutoCancel(false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(0, 0, true)
            .build()
    }

    fun updateLibrary(ctx: Context, step: String) = manager(ctx).notify(ID_LIBRARY, library(ctx, step))

    fun updateScan(ctx: Context, done: Int, total: Int) = manager(ctx).notify(ID_SCAN, scan(ctx, done, total))
}

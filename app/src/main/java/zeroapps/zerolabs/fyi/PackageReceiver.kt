package zeroapps.zerolabs.fyi

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Android reports each install, update and removal here at once. This works only with targetSdk 25 or lower.
 * The event and its notification come first; [ScanService] reads the APK file afterward, because a large one takes time.
 */
class PackageReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val pkg = intent.data?.schemeSpecificPart ?: return
        val removed = intent.action == Intent.ACTION_PACKAGE_REMOVED
        // For one update Android sends REMOVED and ADDED, both marked as "replacing", and then REPLACED. Use the last one.
        val partOfUpdate = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
        if (partOfUpdate && intent.action != Intent.ACTION_PACKAGE_REPLACED) return
        inBackground(ctx) {
            EventLog.check(ctx, pkg, removalReported = removed)?.let { Notifier.show(ctx, listOf(it)) }
            if (!removed) ScanService.hashPackage(ctx, pkg)
        }
    }
}

/**
 * After a restart or an update of this app: find the changes that no broadcast reported, such as a system update, and
 * set the rescan alarm again, because a restart clears it.
 */
class StartReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val expected = intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        if (!expected) return
        Rescan.ensure(ctx)
        // After a restart, give the phone a few minutes before the first update check.
        UpdateService.schedule(ctx, delay = 5 * 60 * 1000L)
        inBackground(ctx) { Notifier.show(ctx, EventLog.sync(ctx)) }
    }
}

/** Run [work] outside the main thread and keep the receiver alive until it ends. */
private fun BroadcastReceiver.inBackground(ctx: Context, work: () -> Unit) {
    val pending = goAsync()
    Thread {
        try {
            work()
        } catch (e: Exception) {
            Notifier.showError(ctx, e)
        } finally {
            pending.finish()
        }
    }.start()
}

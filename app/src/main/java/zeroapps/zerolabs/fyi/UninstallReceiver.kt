package zeroapps.zerolabs.fyi

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import zeroapps.zerolabs.fyi.uikit.Haptics

/** Android's answer to an uninstall request from [Uninstaller]: ask for confirmation or report the result. */
class UninstallReceiver : BroadcastReceiver() {
    companion object {
        /** The name of the app that is being removed. */
        const val EXTRA_LABEL = "zeroapps.zerolabs.fyi.LABEL"
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        Kit.init(ctx)
        val label = intent.getStringExtra(EXTRA_LABEL).orEmpty()
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                confirmIntent(intent)?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                Haptics.play(Haptics.Kind.SUCCESS)
                Toast.makeText(ctx, ctx.getString(R.string.uninstall_done, label), Toast.LENGTH_SHORT).show()
                Uninstaller.next(ctx)
            }
            // canceled: keep the other apps of the queue
            PackageInstaller.STATUS_FAILURE_ABORTED -> Uninstaller.next(ctx, stop = true)
            else -> {
                Haptics.play(Haptics.Kind.ERROR)
                val reason = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
                Toast.makeText(ctx, ctx.getString(R.string.uninstall_failed, reason), Toast.LENGTH_LONG).show()
                Uninstaller.next(ctx)
            }
        }
    }

    private fun confirmIntent(intent: Intent): Intent? {
        if (Build.VERSION.SDK_INT >= 33) return intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        @Suppress("DEPRECATION")
        return intent.getParcelableExtra(Intent.EXTRA_INTENT)
    }
}

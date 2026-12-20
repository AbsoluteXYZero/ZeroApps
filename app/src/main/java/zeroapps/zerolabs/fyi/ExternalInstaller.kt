package zeroapps.zerolabs.fyi

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.widget.Toast
import java.io.File

/**
 * "Install with": gives the APK file to another installer app, for example InstallerX Revived.
 * That app returns no result, so the package broadcast for the expected app marks the end of the install.
 */
object ExternalInstaller {
    class Choice(val component: ComponentName, val label: String)

    private var watcher: BroadcastReceiver? = null

    /** Installed apps that can open an APK file. The Android installer is not here: it is the built-in choice. */
    fun choices(ctx: Context): List<Choice> {
        val sample = viewIntent(File(apkFolder(ctx), "sample.apk"))
        val found = ctx.packageManager.queryIntentActivities(sample, PackageManager.MATCH_DEFAULT_ONLY)
        return found
            .map { it.activityInfo }
            .filter { it.exported && it.packageName != ctx.packageName && it.packageName !in Source.PACKAGE_INSTALLERS }
            .map { Choice(ComponentName(it.packageName, it.name), it.loadLabel(ctx.packageManager).toString()) }
            .sortedBy { it.label.lowercase() }
    }

    /** The chosen installer app, or null for the built-in path through the Android installer. */
    fun chosen(ctx: Context): ComponentName? = ComponentName.unflattenFromString(Prefs(ctx).installWith)

    /**
     * Open [file] in the chosen installer. [onInstalled] runs when [pkg] is installed or updated.
     * The file stays in the cache, because the installer reads it after this call returns.
     */
    fun send(ctx: Context, component: ComponentName, file: File, pkg: String, onInstalled: () -> Unit): Boolean {
        watch(ctx.applicationContext, pkg, onInstalled)
        try {
            ctx.startActivity(viewIntent(file).setComponent(component))
            return true
        } catch (e: Exception) {
            stopWatching(ctx)
            Toast.makeText(ctx, R.string.iw_missing, Toast.LENGTH_LONG).show()
            return false
        }
    }

    private fun viewIntent(file: File) = Intent(Intent.ACTION_VIEW)
        .setDataAndType(ApkProvider.uriFor(file), ApkProvider.mimeOf(file.name))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun watch(app: Context, pkg: String, onInstalled: () -> Unit) {
        stopWatching(app)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                if (intent.data?.schemeSpecificPart != pkg) return
                stopWatching(app)
                onInstalled()
            }
        }
        // Android sends PACKAGE_ADDED for a new install and for an update.
        val filter = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply { addDataScheme("package") }
        app.registerReceiver(receiver, filter)
        watcher = receiver
    }

    fun stopWatching(ctx: Context) {
        val receiver = watcher ?: return
        watcher = null
        ctx.applicationContext.unregisterReceiver(receiver)
    }
}

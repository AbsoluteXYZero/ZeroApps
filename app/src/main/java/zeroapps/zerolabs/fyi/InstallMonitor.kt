package zeroapps.zerolabs.fyi

import android.content.Context
import android.content.pm.PackageInstaller
import android.os.Handler
import android.os.Looper

/** What happens to one update now. */
internal sealed interface InstallState {
    /** The Update button was pressed, and Play has not started the download yet. */
    data object Waiting : InstallState
    /** Android reports an install in progress. [percent] is the real progress. */
    data class Running(val percent: Int) : InstallState
    /** It did not work. [reason] is a string resource. */
    data class Failed(val reason: Int) : InstallState
}

/**
 * Live state of the updates, from Android's own install sessions. Play creates such a session for each download.
 * Use it on the main thread only.
 */
internal object InstallMonitor {
    private const val PLAY = "com.android.vending"
    /** Play can keep a download in its queue. After this time without a session, something is wrong. */
    private const val START_LIMIT = 10 * 60 * 1000L

    private val states = HashMap<String, InstallState>()
    private val packages = HashMap<Int, String>()
    private val main = Handler(Looper.getMainLooper())
    private var installer: PackageInstaller? = null
    var listener: (() -> Unit)? = null

    fun state(pkg: String): InstallState? = states[pkg]

    /** Start watching. Later calls do nothing: the app watches as long as it runs. */
    fun start(ctx: Context) {
        if (installer != null) return
        val service = ctx.applicationContext.packageManager.packageInstaller
        installer = service
        for (session in service.allSessions) {
            if (session.isActive) update(session.sessionId)
        }
        service.registerSessionCallback(callback, main)
    }

    private val callback = object : PackageInstaller.SessionCallback() {
        override fun onCreated(id: Int) = update(id)
        override fun onBadgingChanged(id: Int) {}
        override fun onActiveChanged(id: Int, active: Boolean) { if (active) update(id) }
        override fun onProgressChanged(id: Int, progress: Float) = update(id)

        override fun onFinished(id: Int, success: Boolean) {
            val pkg = packages.remove(id) ?: return
            // After a success, the event log sees the new version, and the app leaves the list.
            if (success) states.remove(pkg) else states[pkg] = InstallState.Failed(R.string.run_failed)
            listener?.invoke()
        }
    }

    private fun update(id: Int) {
        val session = installer?.getSessionInfo(id) ?: return
        val pkg = session.appPackageName ?: return
        if (session.installerPackageName != PLAY) return
        packages[id] = pkg
        states[pkg] = InstallState.Running((session.progress * 100).toInt().coerceIn(0, 100))
        listener?.invoke()
    }

    /** The button run pressed Update for [pkg]. */
    fun pressed(pkg: String) {
        if (states[pkg] !is InstallState.Running) states[pkg] = InstallState.Waiting
        listener?.invoke()
        main.postDelayed({
            if (states[pkg] == InstallState.Waiting) failed(pkg, R.string.run_not_started)
        }, START_LIMIT)
    }

    fun failed(pkg: String, reason: Int) {
        states[pkg] = InstallState.Failed(reason)
        listener?.invoke()
    }

    fun forget(pkg: String) {
        states.remove(pkg)
        listener?.invoke()
    }
}

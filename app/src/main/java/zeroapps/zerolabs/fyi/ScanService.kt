package zeroapps.zerolabs.fyi

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Progress of a full scan, for the log screen. Read and changed on the main thread only. */
object ScanState {
    var running = false; private set
    var done = 0; private set
    var total = 0; private set

    /** Result text of a scan that the user started; the log screen shows it and clears it. */
    var result: String? = null

    var listener: (() -> Unit)? = null
    private val main = Handler(Looper.getMainLooper())

    fun progress(done: Int, total: Int) = change {
        running = true
        this.done = done
        this.total = total
    }

    fun finish(result: String?) = change {
        running = false
        if (result != null) this.result = result
    }

    private fun change(block: () -> Unit) {
        main.post {
            block()
            listener?.invoke()
        }
    }
}

/**
 * Reads APK files in the background: one package after an install or update, or all packages in a full scan.
 * A foreground service, because Android stops long work in the background. One worker thread handles the requests in
 * order, and stopSelf(startId) ends the service only after the newest request.
 */
class ScanService : Service() {
    companion object {
        private const val EXTRA_PACKAGE = "package"
        private const val EXTRA_MANUAL = "manual"
        /** Android limits how often an app can update a notification. */
        private const val PROGRESS_EVERY_MS = 500L

        fun hashPackage(ctx: Context, pkg: String) {
            ctx.startForegroundService(Intent(ctx, ScanService::class.java).putExtra(EXTRA_PACKAGE, pkg))
        }

        fun fullScan(ctx: Context, manual: Boolean) {
            ctx.startForegroundService(fullScanIntent(ctx).putExtra(EXTRA_MANUAL, manual))
        }

        fun fullScanIntent(ctx: Context) = Intent(ctx, ScanService::class.java)
    }

    private lateinit var worker: ExecutorService
    private lateinit var wakeLock: PowerManager.WakeLock

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        worker = Executors.newSingleThreadExecutor()
        wakeLock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ZeroApps:scan")
        wakeLock.acquire()
    }

    override fun onDestroy() {
        worker.shutdown()
        if (wakeLock.isHeld) wakeLock.release()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Every start needs its own startForeground call, or Android stops the app with an exception.
        startForeground(Notifier.ID_SCAN, Notifier.scan(this))
        worker.execute {
            if (intent != null) handle(intent)
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun handle(intent: Intent) {
        val pkg = intent.getStringExtra(EXTRA_PACKAGE)
        try {
            if (pkg != null) {
                hash(pkg)?.let { Notifier.show(this, listOf(it)) }
            } else {
                scanAll(intent.getBooleanExtra(EXTRA_MANUAL, false))
            }
        } catch (e: Exception) {
            Notifier.showError(this, e)
            if (pkg == null) ScanState.finish(getString(R.string.nt_error, e.message ?: e.toString()))
        } finally {
            EventLog.changed()
            if (pkg == null) Rescan.scheduleNext(this)
        }
    }

    /** An APK that disappears or cannot be read is skipped. It must not end the scan of the others. */
    private fun hash(pkg: String): LogEvent? = try {
        EventLog.hash(this, pkg)
    } catch (e: IOException) {
        null
    }

    private fun scanAll(manual: Boolean) {
        val packages = packageManager.getInstalledPackages(0).map { it.packageName }
        ScanState.progress(0, packages.size)
        val events = EventLog.sync(this).toMutableList()
        var lastUpdate = 0L
        for ((index, pkg) in packages.withIndex()) {
            hash(pkg)?.let { events += it }
            val done = index + 1
            val now = SystemClock.elapsedRealtime()
            if (now - lastUpdate < PROGRESS_EVERY_MS && done < packages.size) continue
            lastUpdate = now
            ScanState.progress(done, packages.size)
            Notifier.updateScan(this, done, packages.size)
        }
        if (events.isNotEmpty()) Notifier.show(this, events)
        else if (!manual && Prefs(this).rescanNoChange) Notifier.showNoChange(this)
        val result = resources.getQuantityString(R.plurals.scan_result, events.size, events.size)
        ScanState.finish(if (manual) result else null)
    }
}

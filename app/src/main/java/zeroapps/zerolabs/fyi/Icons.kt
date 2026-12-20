package zeroapps.zerolabs.fyi

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import java.util.concurrent.Executors

/** App icons. A background thread draws them into small pictures, and memory holds them (about 8 MB at most). */
object Icons {
    private val cache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val missing = HashSet<String>()
    private val pending = HashSet<String>()
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    /** The icon from the cache. If it is not there, start to load it and call [ready] later on the main thread. */
    fun get(ctx: Context, pkg: String, sizePx: Int, ready: () -> Unit): Bitmap? {
        cache.get(pkg)?.let { return it }
        if (pkg in missing || !pending.add(pkg)) return null
        val app = ctx.applicationContext
        worker.execute {
            val b = try {
                val d = app.packageManager.getApplicationIcon(pkg)
                Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).also {
                    d.setBounds(0, 0, sizePx, sizePx)
                    d.draw(Canvas(it))
                }
            } catch (e: PackageManager.NameNotFoundException) {
                null    // not installed (removed)
            }
            main.post {
                pending.remove(pkg)
                if (b != null) cache.put(pkg, b) else missing += pkg
                ready()
            }
        }
        return null
    }

    /** The list of apps changed: check the apps again that were missing before. */
    fun forgetMissing() = missing.clear()
}

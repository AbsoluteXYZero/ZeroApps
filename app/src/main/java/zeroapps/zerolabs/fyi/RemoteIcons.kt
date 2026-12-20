package zeroapps.zerolabs.fyi

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

/** Icons and posters from Google's image server, kept in memory and in the cache folder. Use it on the main thread. */
object RemoteIcons {
    private const val SIZE = 160
    private val memory = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val waiting = HashMap<String, ArrayList<(Bitmap) -> Unit>>()

    /** Addresses that gave no picture. They are tried again after the next start of the app. */
    private val failed = HashSet<String>()
    private val workers = Executors.newFixedThreadPool(4)
    private val main = Handler(Looper.getMainLooper())

    fun cached(url: String): Bitmap? = if (url.isEmpty()) null else memory.get(url)

    /** Load [url] and call [ready] on the main thread. Nothing happens when there is no picture. */
    fun load(ctx: Context, url: String, ready: (Bitmap) -> Unit) {
        if (url.isEmpty() || url in failed) return
        val callbacks = waiting[url]
        if (callbacks != null) {
            callbacks += ready
            return
        }
        waiting[url] = arrayListOf(ready)
        val folder = File(ctx.cacheDir, "icons")
        workers.execute {
            val bitmap = try { read(folder, url) } catch (e: IOException) { null }
            main.post {
                val ready = waiting.remove(url).orEmpty()
                if (bitmap == null) {
                    failed += url
                } else {
                    memory.put(url, bitmap)
                    for (callback in ready) callback(bitmap)
                }
            }
        }
    }

    private fun read(folder: File, url: String): Bitmap? {
        val file = File(folder, fileName(url))
        if (!file.exists()) {
            folder.mkdirs()
            val temporary = File.createTempFile("icon", null, folder)
            try {
                /* [ZeroLabs] 2026-12-20 3:45 PM - edited: always HTTPS */
                // The app blocks plain HTTP. An old picture address with http:// would otherwise fail.
                download(sized(url.replaceFirst("http://", "https://")), temporary)
                temporary.renameTo(file)
            } finally {
                temporary.delete()
            }
        }
        return BitmapFactory.decodeFile(file.path)
    }

    /** Ask Google's image server for a small version. Other servers get the address as it is. */
    fun sized(url: String): String {
        val google = "googleusercontent.com/" in url || "ggpht.com/" in url
        val hasSize = '=' in url.substringAfterLast('/')
        return if (google && !hasSize) "$url=s$SIZE" else url
    }

    private fun download(url: String, file: File) {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
            connection.inputStream.use { input -> file.outputStream().use { input.copyTo(it) } }
        } finally {
            connection.disconnect()
        }
    }

    private fun fileName(url: String): String =
        MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
}

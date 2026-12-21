package zeroapps.zerolabs.fyi.play

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import zeroapps.zerolabs.fyi.Notifier
import zeroapps.zerolabs.fyi.R

/** Progress of the library sync, for the library screen. Read and changed on the main thread only. */
object LibrarySyncState {
    var running = false; private set
    var step = ""; private set
    var error = ""; private set

    /** Set when Google asks the user to approve the access. The screen opens it and starts the sync again. */
    var approval: Intent? = null

    var listener: (() -> Unit)? = null
    private val main = Handler(Looper.getMainLooper())

    fun progress(text: String) = change {
        running = true
        step = text
        error = ""
    }

    fun finish(error: String = "", approval: Intent? = null) = change {
        running = false
        step = ""
        this.error = error
        this.approval = approval
    }

    private fun change(block: () -> Unit) {
        main.post {
            block()
            listener?.invoke()
        }
    }
}

/** Runs the library sync. A foreground service, because a first sync can take more than a minute. */
class LibrarySyncService : Service() {
    companion object {
        private const val DETAILS_PER_REQUEST = 100
        private const val PARALLEL_LOOKUPS = 6

        fun start(ctx: Context) {
            ctx.startForegroundService(Intent(ctx, LibrarySyncService::class.java))
        }
    }

    private var worker: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(Notifier.ID_LIBRARY, Notifier.library(this, getString(R.string.lib_step_connect)))
        if (worker != null) return START_NOT_STICKY
        worker = Thread {
            try {
                sync()
                LibrarySyncState.finish()
            } catch (e: ApprovalNeeded) {
                LibrarySyncState.finish(approval = e.intent)
            } catch (e: Exception) {
                /* [ZeroLabs] 2026-12-20 7:41 PM - edited: readable error text */
                LibrarySyncState.finish(error = errorText(this, e))
            }
            stopSelf()
        }.also { it.start() }
        return START_NOT_STICKY
    }

    private fun report(text: String) {
        LibrarySyncState.progress(text)
        Notifier.updateLibrary(this, text)
    }

    private fun sync() {
        report(getString(R.string.lib_step_connect))
        val account = PlayAccount(this)
        val name = account.name
        val api = PlayApi(this, account)
        api.connect()

        report(getString(R.string.lib_step_list))
        val owned = OwnedLibrary.fetch(api)
        report(getString(R.string.lib_step_purchases))
        // Prices are an extra: without them, the library is still complete.
        val purchases = try { PurchaseHistory.fetch(api) } catch (e: PlayException) { null }
        // The user signed out or changed the account during the download.
        if (account.name != name) return
        val known = LibraryStore.all(this).associateBy { it.id }
        LibraryStore.replace(this, LibraryMerge.merge(owned, purchases, known))

        nameApps(api)
        nameOneByOne(api)
        nameMedia()
        if (account.name == name) account.lastSync = System.currentTimeMillis()
    }

    private fun unnamed(filter: (LibraryItem) -> Boolean) =
        LibraryStore.all(this).filter { it.title.isEmpty() && !it.gone && filter(it) }

    private fun LibraryItem.with(details: AppDetails) =
        copy(title = details.title, creator = details.creator, iconUrl = details.iconUrl, game = details.game)

    /** Apps in groups. Purchase history names an app without saying that it is a game, so apps without an icon go too. */
    private fun nameApps(api: PlayApi) {
        val apps = unnamed { it.kind == ItemKind.APP }
        var done = 0
        for (chunk in apps.chunked(DETAILS_PER_REQUEST)) {
            report(getString(R.string.lib_step_names, done, apps.size))
            val details = api.bulkDetails(chunk.map { it.id })
            LibraryStore.update(this, chunk.mapNotNull { item -> details[item.id]?.let { item.with(it) } })
            done += chunk.size
        }
    }

    /** Books, and apps that the group request does not know. Google answers "not found" for removed ones. */
    private fun nameOneByOne(api: PlayApi) {
        val items = unnamed { it.kind == ItemKind.APP || it.kind == ItemKind.BOOK }
        val pool = Executors.newFixedThreadPool(PARALLEL_LOOKUPS)
        try {
            var done = 0
            for (chunk in items.chunked(PARALLEL_LOOKUPS * 5)) {
                report(getString(R.string.lib_step_single, done, items.size))
                val lookups = chunk.map { item -> pool.submit<LibraryItem?> { lookUp(api, item) } }
                LibraryStore.update(this, lookups.mapNotNull { it.get() })
                done += chunk.size
            }
        } catch (e: ExecutionException) {
            throw e.cause as? Exception ?: e
        } finally {
            pool.shutdown()
        }
    }

    /** Null means: try again at the next sync. */
    private fun lookUp(api: PlayApi, item: LibraryItem): LibraryItem? = try {
        val details = api.details(item.id)
        if (details == null) item.copy(gone = true) else item.with(details)
    } catch (e: PlayException) {
        if (e.code == 404) item.copy(gone = true) else null
    }

    private fun nameMedia() {
        val media = unnamed { it.kind.isMedia }
        var done = 0
        for (chunk in media.chunked(MediaInfoClient.BATCH)) {
            report(getString(R.string.lib_step_media, done, media.size))
            // Missing movie names must not fail the whole sync. The next sync tries again.
            val found = try { MediaInfoClient.fetch(chunk) } catch (e: IOException) { return }
            LibraryStore.update(this, chunk.mapNotNull { item ->
                found[item.id]?.let { item.copy(title = it.title, iconUrl = it.iconUrl, pageUrl = it.pageUrl) }
            })
            done += chunk.size
        }
    }
}

package zeroapps.zerolabs.fyi

import android.app.Activity
import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import java.util.Locale
import zeroapps.zerolabs.fyi.play.ApprovalNeeded
import zeroapps.zerolabs.fyi.play.LibraryStore
import zeroapps.zerolabs.fyi.play.PlayAccount
import zeroapps.zerolabs.fyi.play.PlayApi
import zeroapps.zerolabs.fyi.play.PlayException
import zeroapps.zerolabs.fyi.play.UpdateInfo
import zeroapps.zerolabs.fyi.play.errorText

/** State of the update check, for the main screen. Read and changed on the main thread only. */
internal object UpdateState {
    var running = false; private set
    var error = ""; private set
    var listener: (() -> Unit)? = null
    private val main = Handler(Looper.getMainLooper())

    fun started() = change { running = true }

    fun finished(error: String) = change {
        running = false
        this.error = error
    }

    /** The stored updates or lists changed. */
    fun changed() = change {}

    private fun change(block: () -> Unit) {
        main.post {
            block()
            listener?.invoke()
        }
    }
}

/**
 * Asks Google Play for updates of the apps that Play installed. A foreground service, because an alarm gives an app
 * network access in deep sleep only while such a service runs.
 */
class UpdateService : Service() {
    companion object {
        /* [ZeroLabs] 2026-12-20 7:46 PM - edited: the interval is a setting */
        private val MINUTES = listOf(0, 30, 60, 180, 360, 720, 1440)
        /** Opening the app starts a check when the last one is older than this. */
        private const val FRESH = 15 * 60 * 1000L
        private const val DAY = 24 * 60 * 60 * 1000L

        private fun intent(ctx: Context) = Intent(ctx, UpdateService::class.java)

        fun check(ctx: Context) {
            ctx.startForegroundService(intent(ctx))
        }

        /** Check when the app opens. Reads the disk at first use. */
        internal fun checkWhenOld(ctx: Context) {
            val age = System.currentTimeMillis() - UpdateStore.lastCheck(ctx)
            val account = PlayAccount(ctx)
            // Without a device id, the library sync still has to register the phone.
            if (account.name.isNotEmpty() && account.deviceId.isNotEmpty() && age > FRESH) check(ctx)
        }

        /* [ZeroLabs] 2026-12-20 7:46 PM - edited: the interval is a setting, and 0 turns the background check off */
        /**
         * Set the alarm for the next background check, or cancel it when no account is chosen or the check is off.
         * [delay] replaces the interval once, for example after a restart.
         */
        fun schedule(ctx: Context, delay: Long? = null) {
            val alarms = ctx.getSystemService(AlarmManager::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val alarm = PendingIntent.getForegroundService(ctx, 0, intent(ctx), flags)
            val minutes = Prefs(ctx).updateMinutes
            if (PlayAccount(ctx).name.isEmpty() || minutes == 0) {
                alarms.cancel(alarm)
                return
            }
            val wait = delay ?: (minutes * 60 * 1000L)
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + wait, alarm)
        }

        fun showDialog(a: Activity) {
            val prefs = Prefs(a)
            Rescan.intervalDialog(a, R.string.uc_title, R.string.uc_text, MINUTES, prefs.updateMinutes, null) { minutes ->
                prefs.updateMinutes = minutes
                schedule(a)
            }
        }
    }

    private var worker: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(Notifier.ID_UPDATES, Notifier.checkingUpdates(this))
        if (worker != null) return START_NOT_STICKY
        worker = Thread {
            UpdateState.started()
            val error = try {
                run()
                ""
            } catch (e: ApprovalNeeded) {
                getString(R.string.up_approval)
            } catch (e: Exception) {
                /* [ZeroLabs] 2026-12-20 7:41 PM - edited: readable error text */
                errorText(this, e)
            }
            UpdateState.finished(error)
            schedule(this)
            stopSelf()
        }.also { it.start() }
        return START_NOT_STICKY
    }

    private fun run() {
        val account = PlayAccount(this)
        if (account.name.isEmpty()) return
        val api = PlayApi(this, account)
        api.connect()
        val installed = packageManager.getInstalledPackages(0).mapNotNull { Apps.info(packageManager, it) }
        val apps = installed.filter { it.source == Source.PLAY }
        val answers = api.updateInfo(apps.map { it.pkg }, updateCheck = true)
        val found = apps.mapNotNull { app -> answers[app.pkg]?.let { updateOf(app, it) } }
        // The update check answers with the version only. The release notes and permissions need a second request.
        val details = if (found.isEmpty()) emptyMap() else api.updateInfo(found.map { it.pkg }, updateCheck = false)
        val updates = found.map { withDetails(it, details[it.pkg]) }
        val now = System.currentTimeMillis()
        UpdateStore.saveCheck(this, updates, now)
        announce(updates, now)
        if (now - UpdateStore.pages(this).time > DAY) checkPages(api, installed, answers.keys, now)
    }

    /* [ZeroLabs] 2026-12-20 3:15 PM - edited: also find abandoned apps, and announce the apps that Play removed */
    /**
     * Look once a day at the Play pages of the installed apps: those that Play installed, and those from other sources
     * that the account owns on Play. [answered] are the packages that the update check already found.
     */
    private fun checkPages(api: PlayApi, installed: List<AppInfo>, answered: Set<String>, now: Long) {
        val owned = LibraryStore.ownedApps(this)
        val packages = installed.filter { it.source == Source.PLAY || it.pkg in owned }.map { it.pkg }
        /* [ZeroLabs] 2026-12-20 11:07 PM - edited: ask in English */
        // The release date comes as text, and its form in other languages is not always the one that Android reads.
        val pages = api.updateInfo(packages, updateCheck = false, language = Locale.US)
        val missing = packages - answered - pages.keys
        val removed = missing.filterTo(HashSet()) { hasNoPage(api, it) }
        val released = HashMap<String, Long>()
        for ((pkg, info) in pages) {
            val date = UpdateRules.releaseDate(info.released, Locale.US) ?: UpdateRules.releaseDate(info.released)
            if (date != null) released[pkg] = date
        }
        val old = UpdateStore.pages(this)
        val news = UpdateRules.newlyRemoved(removed, old)
        UpdateStore.savePages(this, PageCheck(now, removed, old.announced + removed, released))
        // A hidden system app would not be in the list that the notification opens.
        val showSystem = Prefs(this).showSystem
        Notifier.showRemovedFromPlay(this, installed.filter { it.pkg in news && (showSystem || !it.system) })
    }

    /** Play can leave an app out of a long answer, so only a "not found" for the app itself counts. */
    private fun hasNoPage(api: PlayApi, pkg: String): Boolean = try {
        api.details(pkg)
        false
    } catch (e: PlayException) {
        if (e.code != 404) throw e
        true
    }

    private fun updateOf(app: AppInfo, info: UpdateInfo): AppUpdate? {
        val code = app.versionCode and 0xFFFFFFFFL
        if (!UpdateRules.isUpdate(app.versionName, code, info.versionName, info.versionCode)) return null
        return AppUpdate(
            pkg = app.pkg, label = app.label, oldVersion = app.versionName, oldCode = code,
            newVersion = info.versionName, newCode = info.versionCode, beta = info.beta, title = info.title,
        )
    }

    private fun withDetails(update: AppUpdate, info: UpdateInfo?): AppUpdate {
        if (info == null || info.versionCode != update.newCode) return update
        return update.copy(
            notes = info.notes, released = info.released, size = info.size, permissions = info.permissions,
            beta = update.beta || info.beta, title = info.title.ifEmpty { update.title },
        )
    }

    /** One notification for each starred app and version. */
    private fun announce(updates: List<AppUpdate>, now: Long) {
        val new = UpdateRules.toAnnounce(updates, UpdateStore.lists(this), now)
        if (new.isEmpty()) return
        for (update in new) Notifier.showUpdate(this, update)
        UpdateStore.change(this) { lists -> lists.copy(announced = lists.announced + new.associate { it.pkg to it.newCode }) }
    }
}

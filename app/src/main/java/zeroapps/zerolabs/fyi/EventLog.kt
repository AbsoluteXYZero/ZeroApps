package zeroapps.zerolabs.fyi

import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Handler
import android.os.Looper
import java.io.File

/**
 * The event log: every install, update and removal.
 *
 * Package broadcasts, the app list and the scans can all report the same change. They all go through [check], which
 * reads the current state of the package under one lock, so a change enters the log only once. The caller that gets
 * the new event back also shows its notification.
 *
 * Every function here reads the disk. Do not call them on the main thread.
 */
object EventLog {
    private var helper: Helper? = null
    private val main = Handler(Looper.getMainLooper())
    private val listeners = LinkedHashSet<() -> Unit>()

    private class Helper(ctx: Context) : SQLiteOpenHelper(ctx.applicationContext, "events.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """CREATE TABLE events (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    type TEXT NOT NULL,
                    pkg TEXT NOT NULL,
                    label TEXT NOT NULL,
                    versionName TEXT NOT NULL,
                    versionCode INTEGER NOT NULL,
                    oldVersion TEXT NOT NULL,
                    installer TEXT NOT NULL,
                    initiator TEXT NOT NULL,
                    system INTEGER NOT NULL,
                    seed INTEGER NOT NULL,
                    time INTEGER NOT NULL,
                    md5 TEXT NOT NULL,
                    sha1 TEXT NOT NULL,
                    sha256 TEXT NOT NULL,
                    sha512 TEXT NOT NULL
                )"""
            )
            db.execSQL("CREATE INDEX events_pkg ON events (pkg, id)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
    }

    @Synchronized
    private fun db(ctx: Context): SQLiteDatabase {
        val open = helper ?: Helper(ctx).also { helper = it }
        return open.writableDatabase
    }

    // ---------- listeners (main thread only) ----------

    fun addListener(listener: () -> Unit) { listeners += listener }
    fun removeListener(listener: () -> Unit) { listeners -= listener }

    /** Tell the open screens that the log changed. */
    fun changed() {
        main.post { for (listener in listeners.toList()) listener() }
    }

    // ---------- reading ----------

    /**
     * Log entries, newest first. System apps that were there from the start are left out, because they are not events.
     * The history of [pkg] is always complete.
     */
    @Synchronized
    fun all(ctx: Context, pkg: String = ""): List<LogEvent> {
        seedIfEmpty(ctx)
        val sql = "SELECT * FROM events WHERE NOT (seed = 1 AND system = 1) OR pkg = ? ORDER BY time DESC, id DESC"
        return read(db(ctx).rawQuery(sql, arrayOf(pkg)))
    }

    /** The newest entry of a package, which has its last known version. */
    @Synchronized
    fun lastKnown(ctx: Context, pkg: String): LogEvent? = newest(ctx, pkg)

    private fun newest(ctx: Context, pkg: String): LogEvent? =
        read(db(ctx).rawQuery("SELECT * FROM events WHERE pkg = ? ORDER BY id DESC LIMIT 1", arrayOf(pkg))).firstOrNull()

    private fun newestOfAll(ctx: Context): Map<String, LogEvent> {
        val sql = "SELECT * FROM events WHERE id IN (SELECT MAX(id) FROM events GROUP BY pkg)"
        return read(db(ctx).rawQuery(sql, null)).associateBy { it.pkg }
    }

    private fun read(cursor: Cursor): List<LogEvent> = cursor.use { c ->
        fun text(column: String) = c.getString(c.getColumnIndexOrThrow(column))
        fun number(column: String) = c.getLong(c.getColumnIndexOrThrow(column))
        val events = ArrayList<LogEvent>(c.count)
        while (c.moveToNext()) {
            events += LogEvent(
                id = number("id"),
                type = EventType.valueOf(text("type")),
                pkg = text("pkg"),
                label = text("label"),
                versionName = text("versionName"),
                versionCode = number("versionCode"),
                oldVersion = text("oldVersion"),
                installer = text("installer"),
                initiator = text("initiator"),
                system = number("system") == 1L,
                seed = number("seed") == 1L,
                time = number("time"),
                hashes = Hashes(text("md5"), text("sha1"), text("sha256"), text("sha512")),
            )
        }
        events
    }

    // ---------- writing ----------

    private fun insert(db: SQLiteDatabase, event: LogEvent): LogEvent {
        val values = hashValues(event.hashes).apply {
            put("type", event.type.name)
            put("pkg", event.pkg)
            put("label", event.label)
            put("versionName", event.versionName)
            put("versionCode", event.versionCode)
            put("oldVersion", event.oldVersion)
            put("installer", event.installer)
            put("initiator", event.initiator)
            put("system", if (event.system) 1 else 0)
            put("seed", if (event.seed) 1 else 0)
            put("time", event.time)
        }
        return event.copy(id = db.insertOrThrow("events", null, values))
    }

    private fun hashValues(hashes: Hashes) = ContentValues().apply {
        put("md5", hashes.md5)
        put("sha1", hashes.sha1)
        put("sha256", hashes.sha256)
        put("sha512", hashes.sha512)
    }

    /** Start the log with the apps that are already installed, dated with Android's own install times. */
    private fun seedIfEmpty(ctx: Context) {
        val db = db(ctx)
        val empty = db.rawQuery("SELECT 1 FROM events LIMIT 1", null).use { !it.moveToFirst() }
        if (!empty) return
        val apps = Apps.load(ctx, Apps.cached(ctx))
        db.beginTransaction()
        try {
            for (app in apps) insert(db, eventOf(app, EventType.INSTALLED, app.firstInstall).copy(seed = true))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun eventOf(app: AppInfo, type: EventType, time: Long) = LogEvent(
        type = type, pkg = app.pkg, label = app.label, versionName = app.versionName, versionCode = app.versionCode,
        installer = app.installer, initiator = app.initiator, system = app.system, time = time,
    )

    private fun installed(ctx: Context, pkg: String): PackageInfo? = try {
        ctx.packageManager.getPackageInfo(pkg, 0)
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }

    /**
     * Compare one package with the log and write the event, if there is one.
     * [removalReported]: Android said that the package was removed, so log it even when the log does not know the package.
     */
    @Synchronized
    fun check(ctx: Context, pkg: String, removalReported: Boolean = false): LogEvent? {
        seedIfEmpty(ctx)
        val known = newest(ctx, pkg)
        val info = installed(ctx, pkg)
        val event = if (info == null) removal(pkg, known, removalReported) else installOrUpdate(ctx, info, known)
        if (event == null) return null
        val written = insert(db(ctx), event)
        changed()
        return written
    }

    private fun removal(pkg: String, known: LogEvent?, reported: Boolean): LogEvent? {
        val now = System.currentTimeMillis()
        if (known == null) {
            // The name left with the app, so the package name stands in for it.
            return if (reported) LogEvent(type = EventType.REMOVED, pkg = pkg, label = pkg, time = now) else null
        }
        if (known.type == EventType.REMOVED) return null
        return known.copy(id = 0, type = EventType.REMOVED, oldVersion = "", seed = false, time = now)
    }

    private fun installOrUpdate(ctx: Context, info: PackageInfo, known: LogEvent?): LogEvent? {
        val type = EventRules.forInstalled(known, info.versionName.orEmpty(), info.longVersionCode) ?: return null
        val app = Apps.info(ctx.packageManager, info) ?: return null
        val time = if (type == EventType.INSTALLED) info.firstInstallTime else info.lastUpdateTime
        val oldVersion = if (type == EventType.UPDATED) known?.versionName.orEmpty() else ""
        return eventOf(app, type, time).copy(oldVersion = oldVersion)
    }

    /** Compare all packages with the log by version. It takes well under a second, because it reads no APK files. */
    fun sync(ctx: Context): List<LogEvent> {
        val known = synchronized(this) {
            seedIfEmpty(ctx)
            newestOfAll(ctx)
        }
        val packages = ctx.packageManager.getInstalledPackages(0)
        val changed = packages
            .filter { EventRules.forInstalled(known[it.packageName], it.versionName.orEmpty(), it.longVersionCode) != null }
            .map { it.packageName }
        val present = packages.mapTo(HashSet()) { it.packageName }
        val gone = known.values.filter { it.type != EventType.REMOVED && it.pkg !in present }.map { it.pkg }
        // check() reads each package again: the list above can be out of date by now.
        return (changed + gone).mapNotNull { check(ctx, it) }
    }

    /**
     * Read the APK file of [pkg] and store its hashes. Returns an update event when the file changed but its version
     * did not. Stored hashes alone do not call the listeners: a full scan would do that for every app, so [ScanService] calls
     * [changed] once at its end.
     */
    fun hash(ctx: Context, pkg: String): LogEvent? {
        val before = installed(ctx, pkg) ?: return null
        val path = before.applicationInfo?.publicSourceDir ?: return null
        val hashes = Hashes.of(File(path))
        synchronized(this) {
            val after = installed(ctx, pkg) ?: return null
            // The app was updated while the file was read: the next broadcast handles the new file.
            if (after.lastUpdateTime != before.lastUpdateTime) return null
            val known = newest(ctx, pkg) ?: return null
            if (known.type == EventType.REMOVED || known.hashes == hashes) return null
            if (EventRules.forInstalled(known, after.versionName.orEmpty(), after.longVersionCode) != null) return null
            if (!EventRules.fileChanged(known, hashes)) {
                db(ctx).update("events", hashValues(hashes), "id = ?", arrayOf(known.id.toString()))
                return null
            }
            val app = Apps.info(ctx.packageManager, after) ?: return null
            val event = eventOf(app, EventType.UPDATED, after.lastUpdateTime)
            val written = insert(db(ctx), event.copy(oldVersion = known.versionName, hashes = hashes))
            changed()
            return written
        }
    }

    /** Delete all entries. The log starts again with the installed apps. */
    @Synchronized
    fun clear(ctx: Context) {
        db(ctx).delete("events", null, null)
        seedIfEmpty(ctx)
        changed()
    }
}

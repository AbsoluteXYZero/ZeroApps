package zeroapps.zerolabs.fyi

import android.content.Context
import android.content.pm.PackageManager
import java.io.File
import java.text.DateFormat
import java.text.ParseException
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** A newer version of an installed app on Google Play. Version codes are the lower half, as Play reports them. */
internal data class AppUpdate(
    val pkg: String,
    val label: String,
    val oldVersion: String,
    val oldCode: Long,
    val newVersion: String,
    val newCode: Long,
    /** Release notes as HTML. */
    val notes: String = "",
    val released: String = "",
    val size: Long = 0,
    val permissions: List<String> = emptyList(),
    val beta: Boolean = false,
    /** Name of the app on its Play page. */
    val title: String = "",
    /** The app is disabled on this phone. Read from Android each time, not stored. */
    val disabled: Boolean = false,
)

/** Play had no Update button for this version. The app stays hidden until [until]. */
internal data class Deferral(val code: Long, val until: Long)

/** The user's choices about updates. */
internal data class UpdateLists(
    /** Apps that send a notification and come first. */
    val priority: Set<String> = emptySet(),
    val ignored: Set<String> = emptySet(),
    /** Package and the version code that the user does not want. */
    val skipped: Map<String, Long> = emptyMap(),
    val deferred: Map<String, Deferral> = emptyMap(),
    /** Package and the version code that a notification already announced. */
    val announced: Map<String, Long> = emptyMap(),
)

/* [ZeroLabs] 2026-12-20 3:15 PM - added: result of the daily page check */
/** What the daily look at the Play pages of the installed apps found. */
internal data class PageCheck(
    /** Time of the look; 0 means never. */
    val time: Long = 0,
    /** Installed apps that had no page on Play. */
    val removed: Set<String> = emptySet(),
    /** Removed apps that need no notification any more. */
    val announced: Set<String> = emptySet(),
    /** Package and the date of its last release on Play. */
    val released: Map<String, Long> = emptyMap(),
)

internal enum class UpdateStatus { SHOWN, IGNORED, SKIPPED, DEFERRED }

/** The rules of the updates list. No Android dependencies, so the unit tests cover them. */
internal object UpdateRules {
    /** Play has several builds of one version, for example for other screens. Only another version name is an update. */
    fun isUpdate(oldVersion: String, oldCode: Long, newVersion: String, newCode: Long): Boolean {
        if (newCode <= oldCode) return false
        return newVersion.isBlank() || newVersion.trim() != oldVersion.trim()
    }

    fun status(update: AppUpdate, lists: UpdateLists, now: Long): UpdateStatus {
        if (update.pkg in lists.ignored) return UpdateStatus.IGNORED
        if (lists.skipped[update.pkg] == update.newCode) return UpdateStatus.SKIPPED
        val deferral = lists.deferred[update.pkg]
        val waits = deferral != null && deferral.code == update.newCode && now < deferral.until
        return if (waits) UpdateStatus.DEFERRED else UpdateStatus.SHOWN
    }

    /** The visible updates: starred apps first, then by name. */
    fun shown(updates: List<AppUpdate>, lists: UpdateLists, now: Long): List<AppUpdate> = updates
        .filter { status(it, lists, now) == UpdateStatus.SHOWN }
        .sortedWith(compareBy<AppUpdate> { it.pkg !in lists.priority }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.label })

    /** Starred updates that no notification announced yet. An older version than the announced one is not news. */
    fun toAnnounce(updates: List<AppUpdate>, lists: UpdateLists, now: Long): List<AppUpdate> =
        shown(updates, lists, now).filter { it.pkg in lists.priority && (lists.announced[it.pkg] ?: 0L) < it.newCode }

    /** Drop entries that belong to versions which are no longer offered. */
    fun clean(lists: UpdateLists, updates: List<AppUpdate>, now: Long): UpdateLists {
        val offered = updates.associate { it.pkg to it.newCode }
        return lists.copy(
            skipped = lists.skipped.filter { (pkg, code) -> offered[pkg] == code },
            deferred = lists.deferred.filter { (pkg, deferral) -> offered[pkg] == deferral.code && now < deferral.until },
            /* [ZeroLabs] 2026-12-20 2:38 PM - edited: remember announced versions of starred apps */
            // Play can leave an app out of one answer. Without this rule, the next check would announce it again.
            announced = lists.announced.filter { (pkg, code) -> pkg in lists.priority || offered[pkg] == code },
        )
    }

    /* [ZeroLabs] 2026-12-20 3:15 PM - added: abandoned apps and apps that Play removed */
    private const val ABANDONED_AFTER = 2 * 365 * 24 * 60 * 60 * 1000L

    /** Apps whose last release on Play is at least two years old. */
    fun abandoned(check: PageCheck, now: Long): Set<String> =
        check.released.filterValues { now - it >= ABANDONED_AFTER }.keys

    /** Play sends the date as text, for example "Dec 3, 2021". null when the text is something else. */
    fun releaseDate(text: String, locale: Locale = Locale.getDefault()): Long? = try {
        DateFormat.getDateInstance(DateFormat.MEDIUM, locale).parse(text)?.time
    } catch (e: ParseException) {
        null
    }

    /** Apps that Play removed since [old]. The first check is only the starting point, so it reports nothing. */
    fun newlyRemoved(removed: Set<String>, old: PageCheck): Set<String> =
        if (old.time == 0L) emptySet() else removed - old.announced

    /** Permissions of the new version that the installed one does not ask for. */
    fun newPermissions(update: AppUpdate, installed: Collection<String>): List<String> =
        update.permissions.filter { it !in installed }
}

/** The found updates and the user's lists, stored in updates.json. Functions with a Context read the disk at first use. */
internal object UpdateStore {
    /* [ZeroLabs] 2026-12-20 3:02 PM - edited: store the apps that Play removed */
    private data class Content(
        val updates: List<AppUpdate> = emptyList(),
        val lists: UpdateLists = UpdateLists(),
        val lastCheck: Long = 0,
        val pages: PageCheck = PageCheck(),
    )

    private var content: Content? = null

    private fun file(ctx: Context) = File(ctx.filesDir, "updates.json")

    @Synchronized
    private fun read(ctx: Context): Content {
        content?.let { return it }
        val loaded = runCatching { parse(file(ctx).readText()) }.getOrNull() ?: Content()
        content = loaded
        return loaded
    }

    private fun write(ctx: Context, new: Content) {
        val file = file(ctx)
        val temporary = File(file.path + ".tmp")
        temporary.writeText(json(new).toString())
        temporary.renameTo(file)
        content = new
    }

    fun lists(ctx: Context): UpdateLists = read(ctx).lists
    fun lastCheck(ctx: Context): Long = read(ctx).lastCheck
    fun pages(ctx: Context): PageCheck = read(ctx).pages

    /** Updates that still apply: without apps that were updated or removed since the last check. */
    fun updates(ctx: Context): List<AppUpdate> = read(ctx).updates.mapNotNull { update ->
        val info = try {
            ctx.packageManager.getPackageInfo(update.pkg, 0)
        } catch (e: PackageManager.NameNotFoundException) {
            return@mapNotNull null
        }
        val code = info.longVersionCode and 0xFFFFFFFFL
        val version = info.versionName.orEmpty()
        if (!UpdateRules.isUpdate(version, code, update.newVersion, update.newCode)) return@mapNotNull null
        update.copy(oldVersion = version, oldCode = code, disabled = info.applicationInfo?.enabled == false)
    }

    @Synchronized
    fun saveCheck(ctx: Context, updates: List<AppUpdate>, time: Long) {
        val old = read(ctx)
        write(ctx, old.copy(updates = updates, lists = UpdateRules.clean(old.lists, updates, time), lastCheck = time))
    }

    /* [ZeroLabs] 2026-12-20 3:02 PM - added: store the apps that Play removed */
    @Synchronized
    fun savePages(ctx: Context, pages: PageCheck) = write(ctx, read(ctx).copy(pages = pages))

    /** Change the user's lists and refresh the open screens. */
    fun change(ctx: Context, edit: (UpdateLists) -> UpdateLists) {
        synchronized(this) {
            val old = read(ctx)
            write(ctx, old.copy(lists = edit(old.lists)))
        }
        UpdateState.changed()
    }

    @Synchronized
    fun clear(ctx: Context) = write(ctx, Content(lists = lists(ctx)))

    // ---------- file format ----------

    private fun json(content: Content): JSONObject {
        val updates = JSONArray()
        for (update in content.updates) {
            updates.put(JSONObject()
                .put("pkg", update.pkg).put("label", update.label)
                .put("oldVersion", update.oldVersion).put("oldCode", update.oldCode)
                .put("newVersion", update.newVersion).put("newCode", update.newCode)
                .put("notes", update.notes).put("released", update.released).put("size", update.size)
                .put("permissions", JSONArray(update.permissions)).put("beta", update.beta).put("title", update.title))
        }
        return JSONObject().put("updates", updates).put("lists", listsJson(content.lists)).put("lastCheck", content.lastCheck)
            .put("pages", pagesJson(content.pages))
    }

    fun pagesJson(pages: PageCheck): JSONObject = JSONObject()
        .put("time", pages.time)
        .put("removed", JSONArray(pages.removed.toList()))
        .put("announced", JSONArray(pages.announced.toList()))
        .put("released", JSONObject(pages.released))

    fun parsePages(json: JSONObject) = PageCheck(
        time = json.getLong("time"),
        removed = texts(json.getJSONArray("removed")).toSet(),
        announced = texts(json.getJSONArray("announced")).toSet(),
        released = codes(json.getJSONObject("released")),
    )

    private fun parse(text: String): Content {
        val json = JSONObject(text)
        val array = json.getJSONArray("updates")
        val updates = (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            AppUpdate(
                pkg = item.getString("pkg"), label = item.getString("label"),
                oldVersion = item.getString("oldVersion"), oldCode = item.getLong("oldCode"),
                newVersion = item.getString("newVersion"), newCode = item.getLong("newCode"),
                notes = item.getString("notes"), released = item.getString("released"), size = item.getLong("size"),
                permissions = texts(item.getJSONArray("permissions")), beta = item.getBoolean("beta"),
                title = item.optString("title"),
            )
        }
        return Content(
            updates = updates,
            lists = parseLists(json.getJSONObject("lists")),
            lastCheck = json.getLong("lastCheck"),
            pages = json.optJSONObject("pages")?.let { parsePages(it) } ?: PageCheck(),
        )
    }

    fun listsJson(lists: UpdateLists): JSONObject {
        val deferred = JSONObject()
        for ((pkg, deferral) in lists.deferred) {
            deferred.put(pkg, JSONObject().put("code", deferral.code).put("until", deferral.until))
        }
        return JSONObject()
            .put("priority", JSONArray(lists.priority.toList())).put("ignored", JSONArray(lists.ignored.toList()))
            .put("skipped", JSONObject(lists.skipped)).put("announced", JSONObject(lists.announced))
            .put("deferred", deferred)
    }

    fun parseLists(json: JSONObject): UpdateLists {
        val deferred = json.getJSONObject("deferred")
        return UpdateLists(
            priority = texts(json.getJSONArray("priority")).toSet(),
            ignored = texts(json.getJSONArray("ignored")).toSet(),
            skipped = codes(json.getJSONObject("skipped")),
            announced = codes(json.getJSONObject("announced")),
            deferred = deferred.keys().asSequence().associateWith { pkg ->
                val item = deferred.getJSONObject(pkg)
                Deferral(item.getLong("code"), item.getLong("until"))
            },
        )
    }

    private fun texts(array: JSONArray) = (0 until array.length()).map { array.getString(it) }
    private fun codes(json: JSONObject) = json.keys().asSequence().associateWith { json.getLong(it) }
}

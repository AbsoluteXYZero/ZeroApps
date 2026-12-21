package zeroapps.zerolabs.fyi

import zeroapps.zerolabs.fyi.uikit.Haptics
import android.content.Context
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty
import zeroapps.zerolabs.fyi.play.LibrarySort
import zeroapps.zerolabs.fyi.play.LibraryType
import zeroapps.zerolabs.fyi.play.LibraryView

/** Saved settings. */
class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("prefs", Context.MODE_PRIVATE)
    /**
     * The look (theme, transparency) has its own file, which the Android backup leaves out. Otherwise, after a new
     * installation, Android restored the old theme in place of the default one ("as in the system").
     */
    private val ui = ctx.applicationContext.getSharedPreferences("ui", Context.MODE_PRIVATE)

    var theme: String
        get() = ui.getString("theme", null) ?: Theme.DEFAULT.name
        set(v) = ui.edit().putString("theme", v).apply()
    fun theme(): Theme = runCatching { Theme.valueOf(theme) }.getOrDefault(Theme.DEFAULT)

    /** Show system apps, including preinstalled apps without a store update. */
    var showSystem by bool("show_system", false)

    /** Transparency of the interface: tonal surfaces are slightly transparent. */
    var translucent: Boolean
        get() = ui.getBoolean("translucent", true)
        set(v) = ui.edit().putBoolean("translucent", v).apply()

    /** Strength of the vibration feedback ([Haptics.Level]). */
    var haptics by str("haptics", Haptics.Level.MEDIUM.name)
    fun haptics(): Haptics.Level = runCatching { Haptics.Level.valueOf(haptics) }.getOrDefault(Haptics.Level.MEDIUM)
    var hapticsEngine by str("haptics_engine", Haptics.Engine.AUTO.name)

    /* [ZeroLabs] 2026-12-19 9:55 PM - added: settings of the background rescan */
    /** Minutes between two full scans in the background ([Rescan]); 0 means off. */
    var rescanMinutes: Int
        get() = sp.getInt("rescan_minutes", 0)
        set(v) = sp.edit().putInt("rescan_minutes", v).apply()
    /** Planned time of the next scan. */
    var rescanNext: Long
        get() = sp.getLong("rescan_next", 0)
        set(v) = sp.edit().putLong("rescan_next", v).apply()
    /* [ZeroLabs] 2026-12-20 7:46 PM - added: interval of the update check */
    /** Minutes between two update checks in the background; 0 means off. */
    var updateMinutes: Int
        get() = sp.getInt("update_minutes", 30)
        set(v) = sp.edit().putInt("update_minutes", v).apply()
    /** The main screen asked for the Google account once. */
    var accountAsked by bool("account_asked", false)
    var rescanNoChange by bool("rescan_no_change", false)

    /* [ZeroLabs] 2026-12-19 10:23 PM - added: filters of the Play library */
    /** Order and filters of the library screen. The search text is not kept. */
    var libraryView: LibraryView
        get() {
            val types = sp.getStringSet("library_types", null).orEmpty()
            return LibraryView(
                sort = LibrarySort.entries.firstOrNull { it.name == sp.getString("library_sort", "") } ?: LibrarySort.NEWEST,
                types = LibraryType.entries.filter { it.name in types }.toSet(),
                paid = choice("library_paid"),
                installed = choice("library_installed"),
            )
        }
        set(v) = sp.edit()
            .putString("library_sort", v.sort.name)
            .putStringSet("library_types", v.types.map { it.name }.toSet())
            .putString("library_paid", v.paid?.toString())
            .putString("library_installed", v.installed?.toString())
            .apply()

    /* [ZeroLabs] 2026-12-20 3:15 PM - added: order of the app list */
    var appOrder: AppOrder
        get() = AppOrder.entries.firstOrNull { it.name == sp.getString("app_order", "") } ?: AppOrder.NAME
        set(v) = sp.edit().putString("app_order", v.name).apply()

    private fun choice(key: String): Boolean? = sp.getString(key, null)?.toBooleanStrictOrNull()

    private fun bool(key: String, def: Boolean) = object : ReadWriteProperty<Any?, Boolean> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = sp.getBoolean(key, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Boolean) =
            sp.edit().putBoolean(key, value).apply()
    }

    private fun str(key: String, def: String) = object : ReadWriteProperty<Any?, String> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = sp.getString(key, def) ?: def
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: String) =
            sp.edit().putString(key, value).apply()
    }
}

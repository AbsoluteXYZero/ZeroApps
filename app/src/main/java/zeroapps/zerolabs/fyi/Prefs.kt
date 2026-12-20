package zeroapps.zerolabs.fyi

import zeroapps.zerolabs.fyi.uikit.Haptics
import android.content.Context
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Сохранённые настройки. */
class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("prefs", Context.MODE_PRIVATE)
    /**
     * Вид (тема, прозрачность) — отдельно и без резервной копии Android: иначе после переустановки система
     * возвращала прежнюю тему вместо темы по умолчанию («Как в системе»).
     */
    private val ui = ctx.applicationContext.getSharedPreferences("ui", Context.MODE_PRIVATE)

    var theme: String
        get() = ui.getString("theme", null) ?: Theme.DEFAULT.name
        set(v) = ui.edit().putString("theme", v).apply()
    fun theme(): Theme = runCatching { Theme.valueOf(theme) }.getOrDefault(Theme.DEFAULT)

    /** Показывать системные приложения (предустановленные, без обновлений из магазина — тоже). */
    var showSystem by bool("show_system", false)

    /** Прозрачность интерфейса (тональные поверхности слегка прозрачны). */
    var translucent: Boolean
        get() = ui.getBoolean("translucent", true)
        set(v) = ui.edit().putBoolean("translucent", v).apply()

    /** Сила отклика вибрацией ([Haptics.Level]). */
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
    var rescanNoChange by bool("rescan_no_change", false)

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

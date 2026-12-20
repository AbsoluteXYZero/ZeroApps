package zeroapps.zerolabs.fyi

import java.text.Collator
import java.util.Locale

/** Order of the app list. */
enum class AppOrder(val title: Int) {
    NAME(R.string.sort_title),
    INSTALLED(R.string.sort_installed),
    UPDATED(R.string.sort_updated),
    SIZE(R.string.sort_size),
}

/** Order and section letters of the app list. No Android dependencies, so the unit tests cover it. */
object AppSort {
    /** Dictionary order by name: upper and lower case are equal, Ё sorts next to Е. */
    fun sorted(apps: List<AppInfo>, locale: Locale = Locale.getDefault()): List<AppInfo> {
        val collator = Collator.getInstance(locale).apply { strength = Collator.SECONDARY }
        return apps.sortedWith { a, b ->
            val byLabel = collator.compare(a.label, b.label)
            if (byLabel != 0) byLabel else a.pkg.compareTo(b.pkg)
        }
    }

    /* [ZeroLabs] 2026-12-20 3:15 PM - added: other orders than the name */
    fun sorted(apps: List<AppInfo>, order: AppOrder, locale: Locale = Locale.getDefault()): List<AppInfo> {
        // The sort is stable, so apps with the same date or size stay in the order of their names.
        val byName = sorted(apps, locale)
        return when (order) {
            AppOrder.NAME -> byName
            AppOrder.INSTALLED -> byName.sortedByDescending { it.firstInstall }
            AppOrder.UPDATED -> byName.sortedByDescending { it.lastUpdate }
            AppOrder.SIZE -> byName.sortedByDescending { it.size }
        }
    }

    /** Section header for a name: its first letter, or "#" for digits and symbols. */
    fun section(label: String): String {
        val first = label.trimStart().firstOrNull() ?: return "#"
        return if (first.isLetter()) first.uppercaseChar().toString().replace("Ё", "Е") else "#"
    }
}

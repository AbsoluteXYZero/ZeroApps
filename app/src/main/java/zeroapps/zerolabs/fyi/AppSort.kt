package zeroapps.zerolabs.fyi

import java.text.Collator
import java.util.Locale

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

    /** Section header for a name: its first letter, or "#" for digits and symbols. */
    fun section(label: String): String {
        val first = label.trimStart().firstOrNull() ?: return "#"
        return if (first.isLetter()) first.uppercaseChar().toString().replace("Ё", "Е") else "#"
    }
}

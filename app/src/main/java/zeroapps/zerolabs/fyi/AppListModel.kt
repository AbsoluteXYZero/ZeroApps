package zeroapps.zerolabs.fyi

/**
 * Caches for drawing the list again. render() runs for each typed character and each tap on a filter,
 * so it must not sort the apps or build the search texts again.
 */
internal class ListModel {
    private var base: List<AppInfo>? = null
    private var sorted: List<AppInfo> = emptyList()
    private val haystack = HashMap<String, String>()

    /**
     * [apps] in alphabetical order. The result is kept for the same list object. A list that is filtered
     * later stays sorted, so the filters do not need to sort again.
     */
    fun sorted(apps: List<AppInfo>): List<AppInfo> {
        if (apps !== base) {
            sorted = AppSort.sorted(apps)
            base = apps
            haystack.clear()
        }
        return sorted
    }

    /** True if [a] matches the query [q] (in lower case): name, package, or note. [note] is read only when needed. */
    fun matches(a: AppInfo, q: String, note: () -> String): Boolean {
        val h = haystack.getOrPut(a.pkg) { a.label.lowercase() + "\u0000" + a.pkg.lowercase() }
        return q in h || q in note().lowercase()
    }
}

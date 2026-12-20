package zeroapps.zerolabs.fyi

/**
 * Caches for drawing the list again. render() runs for each typed character and each tap on a filter,
 * so it must not sort the apps or build the search texts again.
 */
internal class ListModel {
    private var base: List<AppInfo>? = null
    private var order = AppOrder.NAME
    private var sorted: List<AppInfo> = emptyList()
    private val haystack = HashMap<String, String>()

    /**
     * [apps] in the given order. The result is kept for the same list object and order. A list that is filtered
     * later stays sorted, so the filters do not need to sort again.
     */
    fun sorted(apps: List<AppInfo>, order: AppOrder = AppOrder.NAME): List<AppInfo> {
        if (apps !== base || order != this.order) {
            sorted = AppSort.sorted(apps, order)
            base = apps
            this.order = order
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

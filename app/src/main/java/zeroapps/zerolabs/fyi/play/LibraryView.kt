package zeroapps.zerolabs.fyi.play

import zeroapps.zerolabs.fyi.R

enum class LibrarySort(val title: Int) {
    NEWEST(R.string.sort_newest),
    OLDEST(R.string.sort_oldest),
    LAST_PURCHASED(R.string.sort_last_purchased),
    TITLE(R.string.sort_title),
    TITLE_REVERSED(R.string.sort_title_reversed),
    CREATOR(R.string.sort_creator),
    PRICE(R.string.sort_price),
    MOST_PURCHASES(R.string.sort_most_purchases),
}

/** Types in the type filter: every [ItemKind], plus games, which are apps. */
enum class LibraryType(val title: Int, private val kind: ItemKind) {
    APP(R.string.kind_app, ItemKind.APP),
    GAME(R.string.kind_game, ItemKind.APP),
    MOVIE(R.string.kind_movie, ItemKind.MOVIE),
    SEASON(R.string.kind_season, ItemKind.SEASON),
    EPISODE(R.string.kind_episode, ItemKind.EPISODE),
    BOOK(R.string.kind_book, ItemKind.BOOK),
    IN_APP(R.string.kind_in_app, ItemKind.IN_APP),
    SUBSCRIPTION(R.string.kind_subscription, ItemKind.SUBSCRIPTION),
    TOP_UP(R.string.kind_top_up, ItemKind.TOP_UP),
    CREDIT(R.string.kind_credit, ItemKind.CREDIT),
    POINTS(R.string.kind_points, ItemKind.POINTS),
    VOUCHER(R.string.kind_voucher, ItemKind.VOUCHER),
    OTHER(R.string.kind_other, ItemKind.OTHER);

    /** "App" also shows games. */
    fun matches(item: LibraryItem) = item.kind == kind && (this != GAME || item.game)

    companion object {
        /** The type to show for one item. */
        fun of(item: LibraryItem): LibraryType {
            if (item.game) return GAME
            return entries.first { it != GAME && it.kind == item.kind }
        }
    }
}

/** What the library screen shows: search, filters and order. An empty or null filter lets everything through. */
data class LibraryView(
    val sort: LibrarySort = LibrarySort.NEWEST,
    val types: Set<LibraryType> = emptySet(),
    val paid: Boolean? = null,
    val installed: Boolean? = null,
    val query: String = "",
) {
    val filtered get() = types.isNotEmpty() || paid != null || installed != null

    fun apply(items: List<LibraryItem>, installedPackages: Set<String>): List<LibraryItem> =
        items.filter { matches(it, installedPackages) }.sortedWith(order())

    private fun matches(item: LibraryItem, installedPackages: Set<String>): Boolean {
        if (types.isNotEmpty() && types.none { it.matches(item) }) return false
        if (paid != null && item.paid != paid) return false
        if (installed != null) {
            // Only apps can be installed, so this filter hides movies and books.
            if (item.kind != ItemKind.APP) return false
            if ((item.id in installedPackages) != installed) return false
        }
        if (query.isEmpty()) return true
        return listOf(item.title, item.creator, item.id).any { it.contains(query, ignoreCase = true) }
    }

    private fun order(): Comparator<LibraryItem> {
        // Items without a name show their id, so they sort by it.
        val byTitle = compareBy(String.CASE_INSENSITIVE_ORDER) { item: LibraryItem -> item.title.ifEmpty { item.id } }
        return when (sort) {
            LibrarySort.NEWEST -> compareByDescending<LibraryItem> { it.acquired }.then(byTitle)
            // Unknown dates go last in both directions.
            LibrarySort.OLDEST -> compareBy<LibraryItem> { if (it.acquired > 0) it.acquired else Long.MAX_VALUE }.then(byTitle)
            LibrarySort.LAST_PURCHASED -> compareByDescending<LibraryItem> { maxOf(it.lastPurchase, it.acquired) }.then(byTitle)
            LibrarySort.TITLE -> byTitle
            LibrarySort.TITLE_REVERSED -> byTitle.reversed()
            LibrarySort.CREATOR -> compareBy<LibraryItem> { it.creator.isEmpty() }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.creator }.then(byTitle)
            LibrarySort.PRICE -> compareByDescending<LibraryItem> { it.priceMicros }.then(byTitle)
            LibrarySort.MOST_PURCHASES -> compareByDescending<LibraryItem> { it.purchases }.then(byTitle)
        }
    }
}

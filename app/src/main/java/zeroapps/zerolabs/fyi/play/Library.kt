package zeroapps.zerolabs.fyi.play

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import zeroapps.zerolabs.fyi.R

/** Kinds of Play items. [docType] is Google's number, [prefix] keeps the ids of different kinds apart. */
enum class ItemKind(val docType: Int, val prefix: String, val title: Int) {
    APP(1, "", R.string.kind_app),
    MOVIE(6, "movie-", R.string.kind_movie),
    SEASON(19, "tvseason-", R.string.kind_season),
    EPISODE(20, "tvepisode-", R.string.kind_episode),
    BOOK(5, "book-", R.string.kind_book),

    // The kinds below come only from the purchase history, which already has their names.
    IN_APP(11, "", R.string.kind_in_app),
    SUBSCRIPTION(15, "", R.string.kind_subscription),
    TOP_UP(23, "", R.string.kind_top_up),
    CREDIT(84, "", R.string.kind_credit),
    POINTS(93, "", R.string.kind_points),
    VOUCHER(140, "", R.string.kind_voucher),
    OTHER(-1, "", R.string.kind_other);

    val isTv get() = this == SEASON || this == EPISODE
    val isMedia get() = this == MOVIE || isTv

    companion object {
        /** Kinds that the owned library reports. */
        val OWNED = setOf(APP, MOVIE, SEASON, EPISODE, BOOK)

        fun of(docType: Int): ItemKind = entries.firstOrNull { it.docType == docType } ?: OTHER
    }
}

/** One item that the account owns. */
data class LibraryItem(
    val id: String,
    val kind: ItemKind,
    /** When the account got the item; 0 means unknown. */
    val acquired: Long,
    /** Empty until the name is known. */
    val title: String = "",
    val creator: String = "",
    val iconUrl: String = "",
    val game: Boolean = false,
    /** Google no longer has a store page for it. */
    val gone: Boolean = false,
    /** Store page, for the kinds whose page cannot be derived from the id. */
    val pageUrl: String = "",
    val priceMicros: Long = 0,
    val priceText: String = "",
    val currency: String = "",
    val lastPurchase: Long = 0,
    val purchases: Int = 0,
) {
    val paid get() = priceMicros > 0
}

/** All purchases of one item, from the purchase history. */
internal data class Purchase(
    val id: String,
    val kind: ItemKind,
    val title: String,
    val creator: String,
    val iconUrl: String,
    val first: Long,
    val last: Long,
    val priceMicros: Long,
    val priceText: String,
    val currency: String,
    val count: Int = 1,
) {
    /** Add another purchase of the same item. The price is the one that was paid last. */
    fun plus(other: Purchase): Purchase {
        val newer = if (other.last >= last) other else this
        return newer.copy(
            first = LibraryMerge.earliest(first, other.first),
            last = maxOf(last, other.last),
            count = count + other.count,
        )
    }
}

/** Downloads the complete owned library, page by page. */
internal object OwnedLibrary {
    private class Source(val id: String, val corpus: Int)

    /** Apps and games, movies and TV, books. */
    private val SOURCES = listOf(Source("3", 3), Source("4", 4), Source("1", 1))
    private const val MAX_PAGES = 50

    fun fetch(api: PlayApi): List<LibraryItem> = SOURCES.flatMap { source ->
        collect { token, hashSum, size -> api.library(source.id, source.corpus, token, hashSum, size) }
    }

    /** Ask [nextPage] until the server has no more items. */
    fun collect(nextPage: (token: ByteArray?, hashSum: Long, size: Int) -> LibraryPage): List<LibraryItem> {
        val owned = LinkedHashMap<String, LibraryRecord>()
        var token: ByteArray? = null
        for (number in 1..MAX_PAGES) {
            val page = nextPage(token, owned.values.sumOf { it.hash }, owned.size)
            val before = owned.size
            for (record in page.records) {
                // The same movie can be owned in more than one form, such as SD and HD.
                val key = "${record.docType}|${record.docId}|${record.offerType}"
                if (record.deleted) owned.remove(key) else owned[key] = record
            }
            token = page.serverToken
            if (!page.hasMore || owned.size == before) break
        }
        return items(owned.values)
    }

    private fun items(records: Collection<LibraryRecord>): List<LibraryItem> {
        val items = LinkedHashMap<String, LibraryItem>()
        for (record in records) {
            // In-app purchases and subscriptions have no name here. The purchase history has them with names.
            val kind = ItemKind.of(record.docType)
            if (kind !in ItemKind.OWNED) continue
            val id = kind.prefix + record.docId
            val date = LibraryMerge.earliest(items[id]?.acquired ?: 0L, record.acquired)
            items[id] = LibraryItem(id, kind, date)
        }
        return items.values.toList()
    }
}

/** Downloads the purchase history: prices, in-app items, subscriptions and credits. */
internal object PurchaseHistory {
    private const val MAX_PAGES = 200

    fun fetch(api: PlayApi): List<Purchase> = collect { offset -> api.purchaseHistory(offset) }

    fun collect(nextPage: (offset: Int) -> PurchasePage): List<Purchase> {
        val found = LinkedHashMap<String, Purchase>()
        val seen = HashSet<String>()
        var offset = 0
        for (number in 1..MAX_PAGES) {
            val page = nextPage(offset)
            // The server repeats its last page when the offset is too large: stop when nothing is new.
            val fresh = page.purchases.filter { seen.add(it.id + "|" + it.first) }
            if (fresh.isEmpty()) break
            for (purchase in fresh) found[purchase.id] = found[purchase.id]?.plus(purchase) ?: purchase
            // The server's own offset is exact. The sum is a fallback for a page without a link to the next one.
            val next = page.nextOffset
            offset = if (next != null && next != offset) next else offset + page.purchases.size
        }
        return found.values.toList()
    }
}

/** Combines the owned list, the purchase history and the names that the phone already knows. */
internal object LibraryMerge {
    /** The earlier of two dates, where 0 means unknown. */
    fun earliest(first: Long, second: Long): Long {
        if (first <= 0L) return second
        if (second <= 0L) return first
        return minOf(first, second)
    }

    /** [purchases] is null when the history could not be read: then the known prices stay. */
    fun merge(owned: List<LibraryItem>, purchases: List<Purchase>?, known: Map<String, LibraryItem>): List<LibraryItem> {
        val items = LinkedHashMap<String, LibraryItem>()
        for (item in owned) {
            val old = known[item.id]
            items[item.id] = old?.copy(acquired = item.acquired) ?: item
        }
        if (purchases == null) {
            for (old in known.values) if (old.id !in items && old.kind !in ItemKind.OWNED) items[old.id] = old
            return items.values.toList()
        }
        for (purchase in purchases) {
            val item = items[purchase.id] ?: known[purchase.id] ?: LibraryItem(purchase.id, purchase.kind, 0)
            // The history calls a TV season only "Season 5". The name lookup adds the show.
            val historyTitle = if (purchase.kind.isTv) "" else purchase.title
            items[purchase.id] = item.copy(
                acquired = earliest(item.acquired, purchase.first),
                title = item.title.ifEmpty { historyTitle },
                creator = item.creator.ifEmpty { purchase.creator },
                iconUrl = item.iconUrl.ifEmpty { purchase.iconUrl },
                priceMicros = purchase.priceMicros,
                priceText = purchase.priceText,
                currency = purchase.currency,
                lastPurchase = purchase.last,
                purchases = purchase.count,
            )
        }
        return items.values.toList()
    }
}

/** The library on the phone. Every function reads the disk, so do not call them on the main thread. */
object LibraryStore {
    private var helper: Helper? = null

    private class Helper(ctx: Context) : SQLiteOpenHelper(ctx.applicationContext, "library.db", null, 2) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """CREATE TABLE items (
                    id TEXT PRIMARY KEY,
                    kind TEXT NOT NULL,
                    acquired INTEGER NOT NULL,
                    title TEXT NOT NULL,
                    creator TEXT NOT NULL,
                    iconUrl TEXT NOT NULL,
                    game INTEGER NOT NULL,
                    gone INTEGER NOT NULL,
                    pageUrl TEXT NOT NULL,
                    priceMicros INTEGER NOT NULL,
                    priceText TEXT NOT NULL,
                    currency TEXT NOT NULL,
                    lastPurchase INTEGER NOT NULL,
                    purchases INTEGER NOT NULL
                )"""
            )
        }

        /** Everything here comes from the account, so a new sync brings it back. */
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            db.execSQL("DROP TABLE IF EXISTS items")
            onCreate(db)
        }
    }

    private fun db(ctx: Context): SQLiteDatabase {
        val open = helper ?: Helper(ctx).also { helper = it }
        return open.writableDatabase
    }

    @Synchronized
    fun all(ctx: Context): List<LibraryItem> = db(ctx).rawQuery("SELECT * FROM items", null).use { read(it) }

    @Synchronized
    fun find(ctx: Context, id: String): LibraryItem? =
        db(ctx).rawQuery("SELECT * FROM items WHERE id = ?", arrayOf(id)).use { read(it) }.firstOrNull()

    /** Package names of all apps in the library. Empty when the user never synced it. */
    @Synchronized
    fun ownedApps(ctx: Context): Set<String> =
        db(ctx).rawQuery("SELECT id FROM items WHERE kind = ?", arrayOf(ItemKind.APP.name)).use { cursor ->
            val ids = HashSet<String>(cursor.count * 2)
            while (cursor.moveToNext()) ids += cursor.getString(0)
            ids
        }

    private fun read(c: Cursor): List<LibraryItem> {
        // Look the columns up once: the library has thousands of rows.
        val index = c.columnNames.withIndex().associate { it.value to it.index }
        fun text(column: String) = c.getString(index.getValue(column))
        fun number(column: String) = c.getLong(index.getValue(column))
        val items = ArrayList<LibraryItem>(c.count)
        while (c.moveToNext()) {
            items += LibraryItem(
                id = text("id"),
                kind = ItemKind.valueOf(text("kind")),
                acquired = number("acquired"),
                title = text("title"),
                creator = text("creator"),
                iconUrl = text("iconUrl"),
                game = number("game") == 1L,
                gone = number("gone") == 1L,
                pageUrl = text("pageUrl"),
                priceMicros = number("priceMicros"),
                priceText = text("priceText"),
                currency = text("currency"),
                lastPurchase = number("lastPurchase"),
                purchases = number("purchases").toInt(),
            )
        }
        return items
    }

    /** Make the store hold exactly [items]. */
    @Synchronized
    fun replace(ctx: Context, items: List<LibraryItem>) = write(ctx, items, deleteFirst = true)

    @Synchronized
    fun update(ctx: Context, items: List<LibraryItem>) = write(ctx, items, deleteFirst = false)

    @Synchronized
    fun clear(ctx: Context) = write(ctx, emptyList(), deleteFirst = true)

    private fun write(ctx: Context, items: List<LibraryItem>, deleteFirst: Boolean) {
        val db = db(ctx)
        db.beginTransaction()
        try {
            if (deleteFirst) db.delete("items", null, null)
            for (item in items) db.insertWithOnConflict("items", null, values(item), SQLiteDatabase.CONFLICT_REPLACE)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun values(item: LibraryItem) = ContentValues().apply {
        put("id", item.id)
        put("kind", item.kind.name)
        put("acquired", item.acquired)
        put("title", item.title)
        put("creator", item.creator)
        put("iconUrl", item.iconUrl)
        put("game", if (item.game) 1 else 0)
        put("gone", if (item.gone) 1 else 0)
        put("pageUrl", item.pageUrl)
        put("priceMicros", item.priceMicros)
        put("priceText", item.priceText)
        put("currency", item.currency)
        put("lastPurchase", item.lastPurchase)
        put("purchases", item.purchases)
    }
}

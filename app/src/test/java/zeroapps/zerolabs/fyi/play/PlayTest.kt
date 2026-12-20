package zeroapps.zerolabs.fyi.play

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private fun record(id: String, type: Int, hash: Long, acquired: Long, offer: Int = 1, deleted: Boolean = false) =
        LibraryRecord(id, type, offer, hash, deleted, acquired)

    /** The example values of the protocol buffer documentation. */
    @Test fun writesTheStandardEncoding() {
        assertArrayEquals(bytes(0x08, 0x96, 0x01), ProtoWriter().number(1, 150).bytes())
        val text = bytes(0x12, 0x07, 0x74, 0x65, 0x73, 0x74, 0x69, 0x6e, 0x67)
        assertArrayEquals(text, ProtoWriter().text(2, "testing").bytes())
    }

    @Test fun readsWhatItWrites() {
        val inner = ProtoWriter().text(1, "a").number(2, -5L)
        val message = ProtoMessage(ProtoWriter().number(3, Long.MIN_VALUE).message(4, inner).message(4, inner).flag(5, true).bytes())
        assertEquals(Long.MIN_VALUE, message.number(3))
        assertEquals(2, message.messages(4).size)
        assertEquals(-5L, message.message(4)!!.number(2))
        assertTrue(message.flag(5))
        assertEquals("", message.text(9))
    }

    @Test fun skipsGroupsAndReadsFixedNumbers() {
        // group 2 { field 3 = 1 }, then field 7 as fixed64 = 1
        val data = bytes(0x13, 0x18, 0x01, 0x14, 0x39, 1, 0, 0, 0, 0, 0, 0, 0)
        assertEquals(1L, ProtoMessage(data).number(7))
    }

    @Test fun rejectsACutOffReply() {
        assertThrows(ProtoException::class.java) { ProtoMessage(bytes(0x12, 0x07, 0x74)) }
    }

    @Test fun readsALibraryReply() {
        val item = ProtoWriter()
            .message(1, ProtoWriter().text(1, "com.app").number(2, 1))
            .number(2, 1).number(3, -77L).number(12, 1_600_000_000_000L)
        val update = ProtoWriter().data(3, bytes(9, 9)).message(4, item).flag(5, true)
        val payload = ProtoWriter().message(17, ProtoWriter().message(1, update))
        val page = PlayApi.parseLibrary(PlayApi.payload(ProtoWriter().message(1, payload).bytes()))
        assertEquals(listOf(record("com.app", 1, -77L, 1_600_000_000_000L)), page.records)
        assertArrayEquals(bytes(9, 9), page.serverToken)
        assertTrue(page.hasMore)
    }

    @Test fun readsAppDetails() {
        val icon = ProtoWriter().number(1, 4).text(5, "https://icon")
        val screenshot = ProtoWriter().number(1, 1).text(5, "https://shot")
        val app = ProtoWriter().text(1, "Maker").text(18, "GAME")
        val document = ProtoWriter().text(1, "com.app").text(5, "App").message(10, screenshot).message(10, icon)
            .message(13, ProtoWriter().message(1, app))
        val payload = ProtoWriter().message(19, ProtoWriter().message(1, ProtoWriter().message(1, document)))
        val details = PlayApi.parseBulkDetails(ProtoMessage(payload.bytes()))
        assertEquals(mapOf("com.app" to AppDetails("App", "Maker", "https://icon", true)), details)
    }

    @Test fun readsUpdateInfo() {
        val app = ProtoWriter().number(3, 210).text(4, "2.1.0").number(9, 84_000_000).text(10, "p.A").text(10, "p.B")
            .text(15, "Fixes").text(16, "Dec 18, 2026").message(35, ProtoWriter().flag(2, true))
        val document = ProtoWriter().text(1, "com.app").text(5, "App").message(9, ProtoWriter().number(5, 1)).message(13, ProtoWriter().message(1, app))
        val payload = ProtoWriter().message(19, ProtoWriter().message(1, ProtoWriter().message(1, document)))
        val expected = UpdateInfo("App", 210, "2.1.0", "Fixes", "Dec 18, 2026", 84_000_000, listOf("p.A", "p.B"), beta = true, restriction = 1)
        assertEquals(mapOf("com.app" to expected), PlayApi.parseUpdateInfo(ProtoMessage(payload.bytes())))
    }

    @Test fun serverMessageBecomesAnError() {
        val reply = ProtoWriter().message(2, ProtoWriter().text(2, "DF-DFERH-01")).bytes()
        val error = assertThrows(PlayException::class.java) { PlayApi.payload(reply) }
        assertEquals("DF-DFERH-01", error.message)
    }

    private fun purchase(id: String, time: Long, micros: Long = 0, kind: ItemKind = ItemKind.APP, title: String = "T") =
        Purchase(id, kind, title, "", "", time, time, micros, "", "USD")

    @Test fun readsThePurchaseHistory() {
        fun item(id: String, time: Long) = ProtoWriter().text(1, id).number(3, 1).text(5, "Name")
            .message(15, ProtoWriter().message(28, ProtoWriter().number(2, time)
                .message(5, ProtoWriter().number(1, 990_000).text(2, "USD").text(3, "${'$'}0.99"))))
        val canceled = ProtoWriter().number(3, 7).message(11, item("no", 1))
            .message(15, ProtoWriter().message(28, ProtoWriter().text(6, "Canceled")))
        val group = ProtoWriter().number(3, 7).message(11, item("com.app", 5))
            .message(12, ProtoWriter().text(2, "purchaseHistory?o=18&x=1"))
        val list = ProtoWriter().message(2, ProtoWriter().number(3, 45).message(11, canceled).message(11, group))
        val reply = ProtoWriter().message(1, ProtoWriter().message(1, list)).bytes()
        val page = PlayApi.parsePurchases(reply)
        assertEquals(listOf("com.app"), page.purchases.map { it.id })
        assertEquals(990_000L, page.purchases[0].priceMicros)
        assertEquals(18, page.nextOffset)
    }

    @Test fun addsUpRepeatedPurchasesAndStopsAtARepeatedPage() {
        val pages = listOf(
            PurchasePage(listOf(purchase("a", 50, 100), purchase("b", 40)), 2),
            PurchasePage(listOf(purchase("a", 10, 900)), null),
            PurchasePage(listOf(purchase("a", 10, 900)), null),
        )
        val offsets = ArrayList<Int>()
        val found = PurchaseHistory.collect { offset -> offsets += offset; pages[offsets.size - 1] }
        assertEquals(listOf(0, 2, 3), offsets)
        val a = found.first { it.id == "a" }
        assertEquals(listOf(10L, 50L, 100L, 2L), listOf(a.first, a.last, a.priceMicros, a.count.toLong()))
    }

    @Test fun mergeKeepsNamesAndAddsPrices() {
        val owned = listOf(LibraryItem("a", ItemKind.APP, 100), LibraryItem("tvseason-s", ItemKind.SEASON, 0))
        val known = mapOf("a" to LibraryItem("a", ItemKind.APP, 1, title = "Known", iconUrl = "i"), "old" to LibraryItem("old", ItemKind.APP, 1))
        val purchases = listOf(purchase("a", 90, 500, title = "History"), purchase("tvseason-s", 7, kind = ItemKind.SEASON, title = "Season 5"),
            purchase("inapp:x", 3, 200, ItemKind.IN_APP, "Coins"))
        val merged = LibraryMerge.merge(owned, purchases, known).associateBy { it.id }
        assertEquals(setOf("a", "tvseason-s", "inapp:x"), merged.keys)
        assertEquals("Known", merged.getValue("a").title)
        assertEquals(90L, merged.getValue("a").acquired)
        assertEquals(500L, merged.getValue("a").priceMicros)
        assertEquals("", merged.getValue("tvseason-s").title)
        assertEquals("Coins", merged.getValue("inapp:x").title)
    }

    @Test fun filtersAndSorts() {
        val items = listOf(
            LibraryItem("com.b", ItemKind.APP, 10, title = "beta", priceMicros = 5),
            LibraryItem("com.g", ItemKind.APP, 30, title = "Gamma", game = true),
            LibraryItem("movie-m", ItemKind.MOVIE, 0, title = "Alpha", creator = "Studio"),
        )
        fun ids(view: LibraryView) = view.apply(items, setOf("com.b")).map { it.id }
        assertEquals(listOf("com.g", "com.b", "movie-m"), ids(LibraryView()))
        assertEquals(listOf("com.b", "com.g", "movie-m"), ids(LibraryView(sort = LibrarySort.OLDEST)))
        assertEquals(listOf("movie-m", "com.b", "com.g"), ids(LibraryView(sort = LibrarySort.TITLE)))
        assertEquals(listOf("com.g", "com.b"), ids(LibraryView(types = setOf(LibraryType.APP))))
        assertEquals(listOf("com.g"), ids(LibraryView(types = setOf(LibraryType.GAME))))
        assertEquals(listOf("com.b"), ids(LibraryView(paid = true)))
        assertEquals(listOf("com.g"), ids(LibraryView(installed = false)))
        assertEquals(listOf("movie-m"), ids(LibraryView(query = "studio")))
    }

    @Test fun readsTheStoreDataRows() {
        val body = ")]}'\n\n123\n[[\"wrb.fr\",\"Ws7gDc\",\"[null,[1]]\",null,null,null,\"4\"],[\"di\",5]]\n25\n[[\"e\",4]]\n"
        assertEquals(setOf(4), MediaInfoClient.parseReplies(body).keys)
    }

    @Test fun collectsPagesAndReportsTheHashSum() {
        val pages = listOf(
            LibraryPage(listOf(record("a", 1, Long.MAX_VALUE, 30), record("m", 6, 5, 20, offer = 1)), bytes(1), true),
            LibraryPage(listOf(record("m", 6, 6, 10, offer = 7), record("x", 11, 1, 1)), bytes(2), false),
        )
        val asked = ArrayList<Pair<Long, Int>>()
        val items = OwnedLibrary.collect { _, hashSum, size ->
            asked += hashSum to size
            pages[asked.size - 1]
        }
        // The sum wraps around, and one movie in two forms is one item with its earliest date.
        assertEquals(listOf(0L to 0, Long.MAX_VALUE + 5 to 2), asked)
        assertEquals(listOf(LibraryItem("a", ItemKind.APP, 30), LibraryItem("movie-m", ItemKind.MOVIE, 10)), items)
    }

    @Test fun stopsWhenTheServerRepeatsAPage() {
        var calls = 0
        OwnedLibrary.collect { _, _, _ ->
            calls++
            LibraryPage(listOf(record("a", 1, 1, 1)), null, true)
        }
        assertEquals(2, calls)
    }
}

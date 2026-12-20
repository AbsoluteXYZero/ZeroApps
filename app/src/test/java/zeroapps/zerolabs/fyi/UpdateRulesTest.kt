package zeroapps.zerolabs.fyi

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateRulesTest {
    private fun update(pkg: String, label: String = pkg, code: Long = 2) = AppUpdate(pkg, label, "1", 1, "2", code)

    @Test fun onlyAnotherVersionNameIsAnUpdate() {
        assertTrue(UpdateRules.isUpdate("7.3.1", 731, "7.3.2", 732))
        assertFalse(UpdateRules.isUpdate("7.3.2", 732, "7.3.2", 732))
        assertFalse(UpdateRules.isUpdate("7.3.2", 732, "7.3.1", 731))
        // Facebook in the test: another build of the same version, which the Play Store does not offer.
        assertFalse(UpdateRules.isUpdate("591.1.0.61.56", 708120041, "591.1.0.61.56", 708120120))
    }

    @Test fun listsHideUpdates() {
        val lists = UpdateLists(ignored = setOf("i"), skipped = mapOf("s" to 2L), deferred = mapOf("d" to Deferral(2, 100)))
        assertEquals(UpdateStatus.IGNORED, UpdateRules.status(update("i"), lists, 50))
        assertEquals(UpdateStatus.SKIPPED, UpdateRules.status(update("s"), lists, 50))
        assertEquals(UpdateStatus.DEFERRED, UpdateRules.status(update("d"), lists, 50))
        assertEquals(UpdateStatus.SHOWN, UpdateRules.status(update("x"), lists, 50))
        // A newer version brings a skipped or deferred app back, and a deferral ends by itself.
        assertEquals(UpdateStatus.SHOWN, UpdateRules.status(update("s", code = 3), lists, 50))
        assertEquals(UpdateStatus.SHOWN, UpdateRules.status(update("d", code = 3), lists, 50))
        assertEquals(UpdateStatus.SHOWN, UpdateRules.status(update("d"), lists, 100))
    }

    @Test fun starredAppsComeFirstAndAnnounceOnce() {
        val updates = listOf(update("b", "beta"), update("z", "Zeta"), update("a", "Alpha"))
        val lists = UpdateLists(priority = setOf("z"))
        assertEquals(listOf("z", "a", "b"), UpdateRules.shown(updates, lists, 0).map { it.pkg })
        assertEquals(listOf("z"), UpdateRules.toAnnounce(updates, lists, 0).map { it.pkg })
        assertTrue(UpdateRules.toAnnounce(updates, lists.copy(announced = mapOf("z" to 2L)), 0).isEmpty())
        assertEquals(1, UpdateRules.toAnnounce(updates, lists.copy(announced = mapOf("z" to 1L)), 0).size)
        assertTrue(UpdateRules.toAnnounce(updates, lists.copy(ignored = setOf("z")), 0).isEmpty())
    }

    @Test fun cleanKeepsTheUsersListsAndDropsOldVersions() {
        val lists = UpdateLists(setOf("p"), setOf("i"), mapOf("a" to 2L, "b" to 1L), mapOf("a" to Deferral(2, 10)), mapOf("gone" to 5L))
        val clean = UpdateRules.clean(lists, listOf(update("a"), update("b")), 50)
        assertEquals(UpdateLists(setOf("p"), setOf("i"), mapOf("a" to 2L)), clean)
    }

    @Test fun aGapInTheAnswersDoesNotAnnounceTwice() {
        var lists = UpdateLists(priority = setOf("a"), announced = mapOf("a" to 2L))
        lists = UpdateRules.clean(lists, emptyList(), 0)
        assertTrue(UpdateRules.toAnnounce(listOf(update("a")), lists, 0).isEmpty())
        assertTrue(UpdateRules.toAnnounce(listOf(update("a", code = 1)), lists, 0).isEmpty())
        assertEquals(1, UpdateRules.toAnnounce(listOf(update("a", code = 3)), lists, 0).size)
    }

    @Test fun findsAbandonedApps() {
        val year = 365 * 24 * 60 * 60 * 1000L
        val check = PageCheck(released = mapOf("old" to year, "new" to 2 * year))
        assertEquals(setOf("old"), UpdateRules.abandoned(check, 3 * year))
    }

    @Test fun readsTheReleaseDate() {
        val date = java.util.Date(UpdateRules.releaseDate("Dec 3, 2021", java.util.Locale.US)!!)
        assertEquals("2021-12-03", java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(date))
        assertEquals(null, UpdateRules.releaseDate("", java.util.Locale.US))
    }

    @Test fun announcesARemovedAppOnce() {
        // The first check is the starting point.
        assertTrue(UpdateRules.newlyRemoved(setOf("a"), PageCheck()).isEmpty())
        val check = PageCheck(time = 1, announced = setOf("a"))
        assertEquals(setOf("b"), UpdateRules.newlyRemoved(setOf("a", "b"), check))
    }

    @Test fun pagesRoundTrip() {
        val pages = PageCheck(5, setOf("r"), setOf("r", "s"), mapOf("p" to 4_000_000_000L))
        assertEquals(pages, UpdateStore.parsePages(JSONObject(UpdateStore.pagesJson(pages).toString())))
    }

    @Test fun findsNewPermissions() {
        val new = update("a").copy(permissions = listOf("p.CAMERA", "p.INTERNET"))
        assertEquals(listOf("p.CAMERA"), UpdateRules.newPermissions(new, listOf("p.INTERNET")))
    }

    @Test fun listsRoundTrip() {
        val lists = UpdateLists(setOf("p"), setOf("i"), mapOf("s" to 4_000_000_000L), mapOf("d" to Deferral(2, 10)), mapOf("n" to 5L))
        assertEquals(lists, UpdateStore.parseLists(JSONObject(UpdateStore.listsJson(lists).toString())))
    }
}

package zeroapps.zerolabs.fyi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteStoreTest {
    private val first = Note("1.0", 10, "123", 100)
    private val second = Note("2.0", 20, "789", 200)

    @Test fun eachVersionKeepsItsOwnNoteNewestFirst() {
        val notes = NoteStore.with(NoteStore.with(emptyList(), first), second)
        assertEquals(listOf(second, first), notes)
        // A later edit of the old note does not move it to the top.
        val edited = NoteStore.with(notes, first.copy(text = " 456 ", time = 300))
        assertEquals(listOf("789", "456"), edited.map { it.text })
    }

    @Test fun emptyTextDeletesOnlyThatVersion() {
        assertEquals(listOf(second), NoteStore.with(listOf(second, first), first.copy(text = "  ")))
        assertTrue(NoteStore.with(listOf(first), first.copy(text = "")).isEmpty())
    }

    @Test fun roundTrip() {
        val notes = mapOf("a.b" to listOf(second, first), "movie-x" to listOf(Note("", 0, "line 1\n\"line 2\"", 5)))
        assertEquals(notes, NoteStore.parse(NoteStore.write(notes)))
    }

    @Test fun readsTheFormatWithoutVersions() {
        assertEquals(mapOf("a.b" to listOf(Note("", 0, "work", 0))), NoteStore.parse("""{"a.b":"work"}"""))
        val old = """{"format":"AppShelf-links","apps":{"a.b":{"updated":1,"links":[],"note":"n"},"c.d":{"updated":2,"links":[]}}}"""
        assertEquals(mapOf("a.b" to listOf(Note("", 0, "n", 0))), NoteStore.parseOld(old))
    }
}

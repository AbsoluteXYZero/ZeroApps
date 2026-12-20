package zeroapps.zerolabs.fyi

import org.junit.Assert.assertEquals
import org.junit.Test

class NoteStoreTest {
    @Test fun roundTrip() {
        val notes = mapOf("a.b" to "work account", "c.d" to "line 1\n\"line 2\"")
        assertEquals(notes, NoteStore.parse(NoteStore.write(notes)))
    }

    @Test fun readsNotesFromTheOldLinksFile() {
        val old = """{"format":"AppShelf-links","apps":{"a.b":{"updated":1,"links":[],"note":"n"},"c.d":{"updated":2,"links":[]}}}"""
        assertEquals(mapOf("a.b" to "n"), NoteStore.parseOld(old))
    }
}

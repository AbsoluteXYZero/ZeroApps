package zeroapps.zerolabs.fyi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EventRulesTest {
    private val hashes = Hashes("m", "s1", "s256", "s512")
    private val known = LogEvent(type = EventType.INSTALLED, pkg = "a.b", label = "App", versionName = "1.0", versionCode = 10)

    @Test fun newAndReturningPackagesAreInstalls() {
        assertEquals(EventType.INSTALLED, EventRules.forInstalled(null, "1.0", 10))
        assertEquals(EventType.INSTALLED, EventRules.forInstalled(known.copy(type = EventType.REMOVED), "1.0", 10))
    }

    @Test fun anotherVersionIsAnUpdate() {
        assertEquals(EventType.UPDATED, EventRules.forInstalled(known, "1.1", 11))
        assertEquals(EventType.UPDATED, EventRules.forInstalled(known, "1.0", 11))
        assertEquals(EventType.UPDATED, EventRules.forInstalled(known, "0.9", 9))
    }

    /** Android sends two broadcasts for one update: the second one must find nothing new. */
    @Test fun sameVersionIsNoEvent() {
        assertNull(EventRules.forInstalled(known, "1.0", 10))
        assertNull(EventRules.forInstalled(known.copy(type = EventType.UPDATED), "1.0", 10))
    }

    @Test fun fileChangeNeedsAnEarlierHash() {
        assertFalse(EventRules.fileChanged(known, hashes))
        assertFalse(EventRules.fileChanged(known.copy(hashes = hashes), hashes))
        assertTrue(EventRules.fileChanged(known.copy(hashes = hashes), hashes.copy(sha256 = "other")))
    }

    @Test fun searchCoversNamePackageVersionAndHash() {
        val event = known.copy(hashes = hashes)
        for (query in listOf("", "APP", "a.b", "1.0", "s256")) assertTrue(query, EventRules.matches(event, query))
        assertFalse(EventRules.matches(event, "missing"))
    }

    @Test fun hashesMatchKnownValues() {
        val file = File.createTempFile("hash", ".apk")
        file.writeText("abc")
        val result = Hashes.of(file)
        file.delete()
        assertEquals("900150983cd24fb0d6963f7d28e17f72", result.md5)
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", result.sha1)
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", result.sha256)
        assertTrue(result.sha512.startsWith("ddaf35a193617aba"))
    }
}

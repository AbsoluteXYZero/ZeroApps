package zeroapps.zerolabs.fyi

import java.io.File
import java.security.MessageDigest

enum class EventType(val title: Int) {
    INSTALLED(R.string.ev_installed),
    UPDATED(R.string.ev_updated),
    REMOVED(R.string.ev_removed),
}

/** Hashes of the base APK file. Empty strings mean that the file has not been read yet. */
data class Hashes(val md5: String = "", val sha1: String = "", val sha256: String = "", val sha512: String = "") {
    val known get() = sha256.isNotEmpty()

    /** Hash name and value, in the order the screens show them. */
    fun named() = listOf("MD5" to md5, "SHA-1" to sha1, "SHA-256" to sha256, "SHA-512" to sha512)

    companion object {
        /** Read [file] once and compute all four hashes. Large APK files take seconds, so never call it on the main thread. */
        fun of(file: File): Hashes {
            val digests = listOf("MD5", "SHA-1", "SHA-256", "SHA-512").map { MessageDigest.getInstance(it) }
            val buffer = ByteArray(256 * 1024)
            file.inputStream().use { input ->
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    for (digest in digests) digest.update(buffer, 0, count)
                }
            }
            val hex = digests.map { digest -> digest.digest().joinToString("") { "%02x".format(it) } }
            return Hashes(hex[0], hex[1], hex[2], hex[3])
        }
    }
}

/** One entry of the event log. The newest entry of a package is also its last known state. */
data class LogEvent(
    val id: Long = 0,
    val type: EventType,
    val pkg: String,
    val label: String,
    val versionName: String = "",
    val versionCode: Long = 0,
    /** Version before an update; empty for the other types. */
    val oldVersion: String = "",
    val installer: String = "",
    val initiator: String = "",
    val system: Boolean = false,
    /** Written when the log was created, for an app that was already installed. */
    val seed: Boolean = false,
    val time: Long = 0,
    val hashes: Hashes = Hashes(),
)

/** Decides what a package state means compared with the log. No Android dependencies, so the unit tests cover it. */
object EventRules {
    /** Event for an installed package, or null when its version is already in the log. */
    fun forInstalled(known: LogEvent?, versionName: String, versionCode: Long): EventType? {
        if (known == null || known.type == EventType.REMOVED) return EventType.INSTALLED
        val sameVersion = known.versionCode == versionCode && known.versionName == versionName
        return if (sameVersion) null else EventType.UPDATED
    }

    /** True when the APK file changed although its version did not. */
    fun fileChanged(known: LogEvent, current: Hashes) = known.hashes.known && known.hashes != current

    fun matches(event: LogEvent, query: String): Boolean {
        if (query.isEmpty()) return true
        val texts = listOf(event.label, event.pkg, event.versionName, event.versionCode.toString(), event.oldVersion)
        val hashes = event.hashes.named().map { it.second }
        return (texts + hashes).any { it.contains(query, ignoreCase = true) }
    }
}

package zeroapps.zerolabs.fyi

import android.content.Context
import org.json.JSONObject
import java.io.File

/** The user's note for each app, stored in notes.json on the phone. */
object NoteStore {
    private var notes: Map<String, String>? = null

    private fun notesFile(ctx: Context) = File(ctx.filesDir, "notes.json")

    /** Earlier builds kept the notes together with download links in this file. */
    private fun oldFile(ctx: Context) = File(ctx.filesDir, "links.json")

    @Synchronized
    private fun all(ctx: Context): Map<String, String> {
        notes?.let { return it }
        val loaded = runCatching { read(ctx) }.getOrDefault(emptyMap())
        notes = loaded
        return loaded
    }

    private fun read(ctx: Context): Map<String, String> {
        val file = notesFile(ctx)
        if (file.exists()) return parse(file.readText())
        val old = oldFile(ctx)
        if (old.exists()) return parseOld(old.readText())
        return emptyMap()
    }

    /** The note of an app, or an empty string. */
    fun get(ctx: Context, pkg: String): String = all(ctx)[pkg].orEmpty()

    /** Save the note of an app. An empty note deletes it. */
    @Synchronized
    fun set(ctx: Context, pkg: String, note: String) {
        val text = note.trim()
        val changed = if (text.isEmpty()) all(ctx) - pkg else all(ctx) + (pkg to text)
        val file = notesFile(ctx)
        val temporary = File(file.path + ".tmp")
        temporary.writeText(write(changed))
        temporary.renameTo(file)
        notes = changed
    }

    // File formats. No Android dependencies, so the unit tests cover them.

    fun write(notes: Map<String, String>): String = JSONObject(notes).toString(2)

    fun parse(text: String): Map<String, String> {
        val json = JSONObject(text)
        return json.keys().asSequence().associateWith { json.getString(it) }
    }

    fun parseOld(text: String): Map<String, String> {
        val apps = JSONObject(text).optJSONObject("apps") ?: return emptyMap()
        return apps.keys().asSequence()
            .associateWith { apps.getJSONObject(it).optString("note") }
            .filterValues { it.isNotBlank() }
    }
}

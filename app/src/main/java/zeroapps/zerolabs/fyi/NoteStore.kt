package zeroapps.zerolabs.fyi

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** The note for one version of an app. [versionName] is empty for items without a version, such as movies. */
data class Note(val versionName: String, val versionCode: Long, val text: String, val time: Long) {
    fun sameVersion(name: String, code: Long) = versionName == name && versionCode == code
}

/**
 * The user's notes, stored in notes.json on the phone. Each version of an app has its own note, so the notes of one
 * app form a list. All screens use the same store.
 */
object NoteStore {
    private var notes: Map<String, List<Note>>? = null

    private fun notesFile(ctx: Context) = File(ctx.filesDir, "notes.json")

    /** Earlier builds kept the notes together with download links in this file. */
    private fun oldFile(ctx: Context) = File(ctx.filesDir, "links.json")

    @Synchronized
    private fun all(ctx: Context): Map<String, List<Note>> {
        notes?.let { return it }
        val loaded = runCatching { read(ctx) }.getOrDefault(emptyMap())
        notes = loaded
        return loaded
    }

    private fun read(ctx: Context): Map<String, List<Note>> {
        val file = notesFile(ctx)
        if (file.exists()) return parse(file.readText())
        val old = oldFile(ctx)
        if (old.exists()) return parseOld(old.readText())
        return emptyMap()
    }

    /** All notes of an app, the newest version first. */
    fun get(ctx: Context, id: String): List<Note> = all(ctx)[id].orEmpty()

    /** The note of the newest version, for list rows; empty when there is none. */
    fun newest(ctx: Context, id: String): String = get(ctx, id).firstOrNull()?.text.orEmpty()

    /** The text of all notes, for the search. */
    fun searchText(ctx: Context, id: String): String = get(ctx, id).joinToString("\n") { it.text }

    /** Save the note for its version. An empty text deletes it. */
    @Synchronized
    fun set(ctx: Context, id: String, note: Note) {
        val list = with(get(ctx, id), note)
        val changed = if (list.isEmpty()) all(ctx) - id else all(ctx) + (id to list)
        val file = notesFile(ctx)
        val temporary = File(file.path + ".tmp")
        temporary.writeText(write(changed))
        temporary.renameTo(file)
        notes = changed
    }

    // File format and order. No Android dependencies, so the unit tests cover them.

    /** [list] with [note] added, replaced, or (when its text is empty) removed. */
    fun with(list: List<Note>, note: Note): List<Note> {
        val others = list.filterNot { it.sameVersion(note.versionName, note.versionCode) }
        val text = note.text.trim()
        return if (text.isEmpty()) others else sorted(others + note.copy(text = text))
    }

    private fun sorted(list: List<Note>) =
        list.sortedWith(compareByDescending<Note> { it.versionCode }.thenByDescending { it.time })

    fun write(notes: Map<String, List<Note>>): String {
        val json = JSONObject()
        for ((id, list) in notes) {
            val array = JSONArray()
            for (note in list) {
                array.put(JSONObject()
                    .put("version", note.versionName)
                    .put("code", note.versionCode)
                    .put("text", note.text)
                    .put("time", note.time))
            }
            json.put(id, array)
        }
        return json.toString(2)
    }

    fun parse(text: String): Map<String, List<Note>> {
        val json = JSONObject(text)
        return json.keys().asSequence().associateWith { id ->
            val array = json.optJSONArray(id)
            // The first format had one text for each app, without a version.
            if (array == null) listOf(Note("", 0, json.getString(id), 0)) else parseList(array)
        }
    }

    private fun parseList(array: JSONArray): List<Note> = sorted((0 until array.length()).map { index ->
        val note = array.getJSONObject(index)
        Note(note.getString("version"), note.getLong("code"), note.getString("text"), note.getLong("time"))
    })

    fun parseOld(text: String): Map<String, List<Note>> {
        val apps = JSONObject(text).optJSONObject("apps") ?: return emptyMap()
        return apps.keys().asSequence()
            .associateWith { apps.getJSONObject(it).optString("note") }
            .filterValues { it.isNotBlank() }
            .mapValues { listOf(Note("", 0, it.value, 0)) }
    }
}

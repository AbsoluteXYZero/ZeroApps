package zeroapps.zerolabs.fyi.play

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal data class MediaInfo(val title: String, val iconUrl: String, val pageUrl: String, val showId: String)

/**
 * Names and posters of movies and TV items, from the public store data.
 * The account requests reject every movie and TV id with DF-DFERH-01. This call needs no account, and it also knows
 * titles that Google no longer sells.
 */
internal object MediaInfoClient {
    /** Largest number of ids for one [fetch]. */
    const val BATCH = 100

    private const val RPC = "Ws7gDc"
    private const val STORE = "https://play.google.com"
    private const val ADDRESS = "$STORE/_/PlayStoreUi/data/batchexecute?rpcids=$RPC&hl=en&gl=US&rt=c"
    private const val TYPE_SHOW = 2
    private const val SHOW_KEY = "10"
    private const val EMPTY_OPTIONS = 23

    /** Title, TV poster, season link, episode link, movie poster. */
    private val FIELDS = listOf(1, 5, 8, 13, 14)
    private val SHOW_ID = Regex("[?&]id=([^&]+)")

    /** Where the store data keeps each value of one kind. */
    private class Layout(val kind: ItemKind, val storeType: Int, val key: String, val icon: Int, val link: Int?)

    private val LAYOUTS = listOf(
        Layout(ItemKind.MOVIE, 1, "5", 13, null),
        Layout(ItemKind.SEASON, 3, "7", 4, 7),
        Layout(ItemKind.EPISODE, 4, "6", 4, 12),
    )

    /** Names for [items], by item id. Items without a name are left out. */
    fun fetch(items: List<LibraryItem>): Map<String, MediaInfo> {
        val known = items.mapNotNull { item -> LAYOUTS.firstOrNull { it.kind == item.kind }?.let { item to it } }
        val replies = call(known.map { (item, layout) -> item.id.removePrefix(item.kind.prefix) to layout.storeType })
        val found = LinkedHashMap<String, MediaInfo>()
        known.forEachIndexed { index, (item, layout) ->
            val info = replies[index]?.let { parse(it, layout) }
            if (info != null) found[item.id] = info
        }
        val shows = showTitles(found.values.map { it.showId }.filter { it.isNotEmpty() }.distinct())
        return found.mapValues { (_, info) ->
            val show = shows[info.showId]
            if (show == null) info else info.copy(title = show + ": " + info.title)
        }
    }

    private fun showTitles(ids: List<String>): Map<String, String> {
        val replies = call(ids.map { it to TYPE_SHOW })
        val titles = HashMap<String, String>()
        ids.forEachIndexed { index, id ->
            val title = replies[index]?.at(1, 0)?.field(SHOW_KEY)?.at(0, 0) as? String
            if (title != null) titles[id] = title
        }
        return titles
    }

    private fun parse(reply: Any, layout: Layout): MediaInfo? {
        val data = reply.at(1, 0)?.field(layout.key) ?: return null
        val title = data.at(0, 0) as? String ?: return null
        val link = layout.link?.let { data.at(it, 0, 2) as? String }.orEmpty()
        return MediaInfo(
            title = title,
            iconUrl = (data.at(layout.icon, 0, 3, 2) as? String).orEmpty(),
            pageUrl = if (link.startsWith("/")) STORE + link else link,
            showId = SHOW_ID.find(link)?.groupValues?.get(1).orEmpty(),
        )
    }

    /** Send all lookups in one request. The result is keyed by the position in [ids]. */
    private fun call(ids: List<Pair<String, Int>>): Map<Int, Any> {
        if (ids.isEmpty()) return emptyMap()
        val calls = JSONArray()
        ids.forEachIndexed { index, (id, type) ->
            calls.put(JSONArray().put(RPC).put(payload(id, type).toString()).put(JSONObject.NULL).put(index.toString()))
        }
        val form = "f.req=" + URLEncoder.encode(JSONArray().put(calls).toString(), "UTF-8")
        val connection = URL(ADDRESS).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 60_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8")
            connection.outputStream.use { it.write(form.toByteArray()) }
            val code = connection.responseCode
            if (code !in 200..299) throw PlayException("The store data request failed (HTTP $code)", code)
            return parseReplies(connection.inputStream.use { it.readBytes().toString(Charsets.UTF_8) })
        } finally {
            connection.disconnect()
        }
    }

    private fun payload(id: String, type: Int): JSONArray {
        val options = JSONArray()
        repeat(EMPTY_OPTIONS) { options.put(JSONObject.NULL) }
        options.put(JSONArray())
        return JSONArray()
            .put(JSONObject.NULL)
            .put(JSONObject.NULL)
            .put(JSONArray().put(JSONArray(FIELDS)))
            .put(JSONArray().put(options))
            .put(JSONObject.NULL)
            .put(JSONArray().put(JSONArray().put(id).put(type)))
    }

    /** Reads the "wrb.fr" rows of the reply, which carry the answers as JSON text. */
    fun parseReplies(body: String): Map<Int, Any> {
        val replies = HashMap<Int, Any>()
        for (line in body.lineSequence()) {
            if (!line.startsWith("[")) continue
            val rows = try { JSONArray(line) } catch (e: JSONException) { continue }
            for (i in 0 until rows.length()) {
                val row = rows.opt(i) ?: continue
                if (row.at(0) != "wrb.fr") continue
                val index = (row.at(6) as? String)?.toIntOrNull() ?: continue
                val text = row.at(2) as? String ?: continue
                replies[index] = JSONArray(text)
            }
        }
        return replies
    }

    /** The value at a path of array positions, or null when the path does not exist. */
    private fun Any.at(vararg path: Int): Any? {
        var current: Any? = this
        for (index in path) current = (current as? JSONArray)?.opt(index)
        return if (current == JSONObject.NULL) null else current
    }

    private fun Any.field(name: String): Any? = (this as? JSONObject)?.opt(name)
}

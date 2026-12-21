package zeroapps.zerolabs.fyi.play

import android.content.Context
import android.net.Uri
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import zeroapps.zerolabs.fyi.R

/* [ZeroLabs] 2026-12-20 11:07 PM - edited: error texts in the language of the app */
/** [text] is a string resource that replaces [message] on the screen; 0 means that the message comes from Google. */
class PlayException(message: String, val code: Int = 0, val text: Int = 0) : IOException(message)

/* [ZeroLabs] 2026-12-20 7:41 PM - added: readable error text */
/** Error text for the screen. The build renames the classes of the app, so their names mean nothing to a user. */
internal fun errorText(ctx: Context, e: Exception): String {
    val reason = when (e) {
        is PlayException -> if (e.text == 0) e.message.orEmpty() else ctx.getString(e.text)
        is ProtoException -> ctx.getString(R.string.err_unreadable)
        is TokenMissing -> ctx.getString(R.string.err_no_token)
        else -> return e.javaClass.simpleName + ": " + e.message.orEmpty()
    }
    val code = if (e is PlayException && e.code != 0) " (HTTP ${e.code})" else ""
    return ctx.getString(R.string.err_play, reason + code)
}

/** One owned item as the server sends it. [docId] has no type prefix. */
internal data class LibraryRecord(
    val docId: String,
    val docType: Int,
    val offerType: Int,
    val hash: Long,
    val deleted: Boolean,
    val acquired: Long,
)

internal class LibraryPage(val records: List<LibraryRecord>, val serverToken: ByteArray?, val hasMore: Boolean)

/** One page of the purchase history. [nextOffset] is null when the server gives no link to the next page. */
internal class PurchasePage(val purchases: List<Purchase>, val nextOffset: Int?)

internal data class AppDetails(val title: String, val creator: String, val iconUrl: String, val game: Boolean)

/** What Play says about the newest version of an app for one device. */
internal data class UpdateInfo(
    /** Name of the app on its Play page. It can differ from the name on the phone. */
    val title: String,
    val versionCode: Long,
    val versionName: String,
    val notes: String,
    val released: String,
    val size: Long,
    val permissions: List<String>,
    /** The account takes part in the beta program of the app. */
    val beta: Boolean,
    /** 1 means available; 0 means that Play did not say. */
    val restriction: Int,
)

/** The requests to the Play servers that the library needs. All of them block, so call them from a worker thread. */
internal class PlayApi(ctx: Context, private val account: PlayAccount) {
    companion object {
        private const val BASE = "https://android.clients.google.com"
        private const val FDFE = "$BASE/fdfe"
        private const val PROTOBUF = "application/x-protobuf"

        // Field numbers of the reply: ResponseWrapper, then Payload.
        private const val PAYLOAD = 1
        private const val COMMANDS = 2
        private const val DISPLAY_ERROR = 2
        private const val PREFETCH = 3
        private const val PAYLOAD_LIST = 1
        private const val PAYLOAD_DETAILS = 2
        private const val PAYLOAD_LIBRARY = 17
        private const val PAYLOAD_BULK_DETAILS = 19
        private const val PAYLOAD_DEVICE_CONFIG = 28
        private const val ICON_IMAGE = 4L
        private const val UPDATES_PER_REQUEST = 50

        /** Reads a ResponseWrapper and returns its payload. An error message from the server becomes an exception. */
        fun payload(reply: ByteArray): ProtoMessage {
            val wrapper = ProtoMessage(reply)
            val error = wrapper.message(COMMANDS)?.text(DISPLAY_ERROR).orEmpty()
            if (error.isNotEmpty()) throw PlayException(error)
            return wrapper.message(PAYLOAD) ?: throw PlayException("The Play reply is empty", text = R.string.err_empty)
        }

        fun parseLibrary(payload: ProtoMessage): LibraryPage {
            val replication = payload.message(PAYLOAD_LIBRARY)
                ?: throw PlayException("The Play reply has no library", text = R.string.err_no_library)
            val updates = replication.messages(1)
            val records = updates.flatMap { it.messages(4) }.map { item ->
                val document = item.message(1)
                LibraryRecord(
                    docId = document?.text(1).orEmpty(),
                    docType = document?.number(2)?.toInt() ?: 0,
                    offerType = item.number(2).toInt(),
                    hash = item.number(3),
                    deleted = item.flag(4),
                    acquired = item.number(12),
                )
            }
            return LibraryPage(records, updates.lastOrNull()?.data(3), updates.any { it.flag(5) })
        }

        fun parseBulkDetails(payload: ProtoMessage): Map<String, AppDetails> {
            val found = HashMap<String, AppDetails>()
            for (entry in payload.message(PAYLOAD_BULK_DETAILS)?.messages(1).orEmpty()) {
                val document = entry.message(1) ?: continue
                val details = detailsOf(document) ?: continue
                found[document.text(1)] = details
            }
            return found
        }

        fun parseUpdateInfo(payload: ProtoMessage): Map<String, UpdateInfo> {
            val found = HashMap<String, UpdateInfo>()
            for (entry in payload.message(PAYLOAD_BULK_DETAILS)?.messages(1).orEmpty()) {
                val document = entry.message(1) ?: continue
                val app = document.message(13)?.message(1) ?: continue
                found[document.text(1)] = UpdateInfo(
                    title = document.text(5),
                    versionCode = app.number(3) and 0xFFFFFFFFL,
                    versionName = app.text(4),
                    notes = app.text(15),
                    released = app.text(16),
                    size = app.number(9),
                    permissions = app.texts(10),
                    beta = app.message(35)?.flag(2) ?: false,
                    restriction = document.message(9)?.number(5)?.toInt() ?: 0,
                )
            }
            return found
        }

        /** Name, maker and icon of a document, or null when it has no name. */
        private fun detailsOf(document: ProtoMessage): AppDetails? {
            val title = document.text(5)
            if (title.isEmpty()) return null
            val app = document.message(13)?.message(1)
            val icon = document.messages(10).firstOrNull { it.number(1) == ICON_IMAGE }
            return AppDetails(
                title = title,
                creator = document.text(6).ifEmpty { app?.text(1).orEmpty() },
                iconUrl = icon?.text(5).orEmpty(),
                game = app?.text(18).equals("GAME", ignoreCase = true),
            )
        }

        private val OFFSET = Regex("[?&]o=(\\d+)")
        /** Document types that only group other documents. */
        private val GROUPS = setOf(7L, 45L, 46L)

        /** The purchases can be in the reply itself or in the replies that the server adds in advance. */
        fun parsePurchases(reply: ByteArray): PurchasePage {
            val purchases = ArrayList<Purchase>()
            val links = ArrayList<String>()
            fun visit(document: ProtoMessage) {
                val purchase = document.message(15)?.message(28)
                if (document.number(3) !in GROUPS && purchase != null) {
                    purchaseOf(document, purchase)?.let { purchases += it }
                    return
                }
                document.message(12)?.text(2)?.let { if (it.isNotEmpty()) links += it }
                // A group with a status, for example "Canceled", is not a purchase.
                if (purchase != null && purchase.text(6).isNotEmpty()) return
                for (child in document.messages(11)) visit(child)
            }
            fun read(wrapper: ProtoMessage) {
                for (document in wrapper.message(PAYLOAD)?.message(PAYLOAD_LIST)?.messages(2).orEmpty()) visit(document)
                for (extra in wrapper.messages(PREFETCH)) extra.message(2)?.let { read(it) }
            }
            payload(reply)
            read(ProtoMessage(reply))
            val next = links.lastOrNull()?.let { OFFSET.find(it) }?.groupValues?.get(1)?.toIntOrNull()
            return PurchasePage(purchases, next)
        }

        private fun purchaseOf(document: ProtoMessage, purchase: ProtoMessage): Purchase? {
            val id = document.text(1)
            if (id.isEmpty()) return null
            val details = detailsOf(document)
            val offer = purchase.message(5)
            return Purchase(
                id = id,
                kind = ItemKind.of(document.number(3).toInt()),
                title = details?.title.orEmpty(),
                creator = details?.creator.orEmpty(),
                iconUrl = details?.iconUrl.orEmpty(),
                first = purchase.number(2),
                last = purchase.number(2),
                priceMicros = offer?.number(1) ?: 0L,
                priceText = offer?.text(3).orEmpty(),
                currency = offer?.text(2).orEmpty(),
            )
        }
    }

    private val profile = DeviceProfile(ctx.applicationContext)
    @Volatile private var token = ""

    /** Get a token and, the first time only, register the phone with Google Play. */
    fun connect() {
        token = account.token()
        if (account.deviceId.isEmpty()) checkIn()
        if (account.configToken.isEmpty()) uploadDeviceConfig()
    }

    private fun checkIn() {
        val headers = mapOf("app" to "com.google.android.gms", "User-Agent" to profile.checkInUserAgent)
        val reply = ProtoMessage(send("$BASE/checkin", headers, profile.checkInRequest().bytes()))
        val id = reply.number(7)
        if (id == 0L) throw PlayException("Google did not register this phone", text = R.string.err_not_registered)
        account.saveDevice(java.lang.Long.toHexString(id), reply.text(12))
    }

    private fun uploadDeviceConfig() {
        val request = ProtoWriter().message(1, profile.configuration())
        val config = post("uploadDeviceConfig", request).message(PAYLOAD_DEVICE_CONFIG)?.text(1).orEmpty()
        if (config.isEmpty())
            throw PlayException("Google did not accept the phone description", text = R.string.err_no_profile)
        account.saveConfigToken(config)
    }

    /**
     * The next part of an owned library. [hashSum], [size] and [serverToken] describe what is already here.
     * [hashSum] must be the wrapping sum of the hashes of those items. With a wrong sum, the server starts again and
     * sends the first page for ever.
     */
    fun library(libraryId: String, corpus: Int, serverToken: ByteArray?, hashSum: Long, size: Int): LibraryPage {
        val state = ProtoWriter().number(1, corpus)
        if (serverToken != null) state.data(2, serverToken)
        state.number(3, hashSum).number(4, size).text(5, libraryId)
        return parseLibrary(post("replicateLibrary", ProtoWriter().message(1, state)))
    }

    /** Names and icons. Pass app package names only: one other id makes the server reject the whole request. */
    fun bulkDetails(packages: List<String>): Map<String, AppDetails> {
        val request = ProtoWriter().texts(1, packages.sorted()).flag(3, true)
        return parseBulkDetails(post("bulkDetails", request))
    }

    /**
     * The newest version of each app for a device. [updateCheck] asks the way an update check does: the
     * answer then has the version, but not the release notes. [language] is the language of the texts in the answer.
     */
    /* [ZeroLabs] 2026-12-20 11:07 PM - edited: the caller can choose the language of the answer */
    fun updateInfo(packages: List<String>, updateCheck: Boolean, language: Locale = Locale.getDefault()): Map<String, UpdateInfo> {
        val path = if (updateCheck) "bulkDetails?au=1" else "bulkDetails"
        val found = HashMap<String, UpdateInfo>()
        for (chunk in packages.sorted().chunked(UPDATES_PER_REQUEST)) {
            val request = ProtoWriter().texts(1, chunk).flag(3, true)
            found += parseUpdateInfo(payload(call(path, request.bytes(), language)))
        }
        return found
    }

    /** Details of one app or book, or null when the reply has no name. Throws code 404 for a removed item. */
    fun details(id: String): AppDetails? {
        val reply = payload(call("details?doc=" + Uri.encode(id), null))
        return reply.message(PAYLOAD_DETAILS)?.message(4)?.let { detailsOf(it) }
    }

    fun purchaseHistory(offset: Int): PurchasePage = parsePurchases(call("purchaseHistory?o=$offset", null))

    private fun post(path: String, request: ProtoWriter) = payload(call(path, request.bytes()))

    /** Send a request with the account's token. Without a [body], it is a GET request. */
    private fun call(path: String, body: ByteArray?, language: Locale = Locale.getDefault()): ByteArray {
        val used = token
        try {
            return send("$FDFE/$path", playHeaders(language), body)
        } catch (e: PlayException) {
            if (e.code != 401 && e.code != 403) throw e
            // The token has expired: get a new one and try one more time.
            renewToken(used)
            return send("$FDFE/$path", playHeaders(language), body)
        }
    }

    /** Several lookups run at the same time. Only the first one that fails gets a new token. */
    @Synchronized
    private fun renewToken(rejected: String) {
        if (token != rejected) return
        account.invalidate(rejected)
        token = account.token()
    }

    private fun playHeaders(language: Locale): Map<String, String> {
        val headers = profile.headers(language).toMutableMap()
        headers["Authorization"] = "GoogleLogin auth=$token"
        headers["X-DFE-Device-Id"] = account.deviceId
        if (account.consistencyToken.isNotEmpty())
            headers["X-DFE-Device-Checkin-Consistency-Token"] = account.consistencyToken
        if (account.configToken.isNotEmpty()) headers["X-DFE-Device-Config-Token"] = account.configToken
        return headers
    }

    /* [ZeroLabs] 2026-12-20 7:41 PM - added: one retry after a server error */
    /** Google's servers sometimes fail for a moment with HTTP 500, and the same request works right after. */
    private fun send(url: String, headers: Map<String, String>, body: ByteArray?): ByteArray {
        try {
            return sendOnce(url, headers, body)
        } catch (e: PlayException) {
            if (e.code !in 500..599) throw e
            Thread.sleep(2_000)
            return sendOnce(url, headers, body)
        }
    }

    private fun sendOnce(url: String, headers: Map<String, String>, body: ByteArray?): ByteArray {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 60_000
            for ((name, value) in headers) connection.setRequestProperty(name, value)
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", PROTOBUF)
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
            }
            val code = connection.responseCode
            if (code in 200..299) return connection.inputStream.use { it.readBytes() }
            val reply = connection.errorStream?.use { it.readBytes() } ?: ByteArray(0)
            val message = serverMessage(reply)
            if (message.isNotEmpty()) throw PlayException(message, code)
            throw PlayException("Google Play refused the request", code, R.string.err_refused)
        } finally {
            connection.disconnect()
        }
    }

    /** The server's own message from an error reply. Not every error reply has one. */
    private fun serverMessage(reply: ByteArray): String =
        runCatching { ProtoMessage(reply).message(COMMANDS)?.text(DISPLAY_ERROR) }.getOrNull().orEmpty()
}

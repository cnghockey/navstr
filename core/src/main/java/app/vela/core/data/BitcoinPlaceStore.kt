package app.vela.core.data

import app.vela.core.VelaConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeToSequence
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * BTC Map's list on the phone (SPEC 5.9): every place in the world, so asking for it says nothing
 * about where the user is. Nothing is fetched until somebody searches for bitcoin places. Then the
 * whole list comes once (about 2.5 MB), and at most every [CHECK_EVERY_MS] only the entries that
 * changed since (tens of KB), as BTC Map asks its clients to do.
 *
 * A failure never replaces a good list, and is tried again after [RETRY_AFTER_MS], or at once while
 * the phone has none and somebody is waiting for it. [http] must have no call timeout.
 */
class BitcoinPlaceStore(
    private val dir: () -> File,
    private val http: OkHttpClient,
    private val url: String = URL,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    companion object {
        const val URL = "https://api.btcmap.org/v4/places"
        const val FOLDER = "bitcoin"
        private const val DATA_FILE = "places.tsv.gz"
        private const val CHECKED_FILE = "checked"
        const val CHECK_EVERY_MS = 7L * 24 * 60 * 60 * 1000
        const val RETRY_AFTER_MS = 15L * 60 * 1000
        private const val FIELDS = "id,lat,lon,name,address,opening_hours,phone,website,verified_at,updated_at,deleted_at,required_app_url," +
            "osm:payment:lightning,osm:amenity,osm:shop,osm:tourism,osm:leisure,osm:craft,osm:office,osm:healthcare"
        private val JSON = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
    }

    private val mutex = Mutex()
    @Volatile private var data: BitcoinList? = null
    /** The newest change in [data], in BTC Map's own words: where the next request starts. */
    private var since: String? = null
    @Volatile private var failedAtMs = 0L

    /** The list in memory, or null until [load] or [refresh] has read it. */
    val current: BitcoinList? get() = data

    /** Drop the list from memory. The next [load] reads the file again. */
    fun release() { data = null }

    /** The list, read from the file when it is not in memory. Null when the phone has none. Never
     *  asks the network. */
    suspend fun load(): BitcoinList? = withContext(Dispatchers.IO) { mutex.withLock { loadLocked() } }

    /** Fetch the list, or what changed in it when a check is due. True when [current] changed.
     *  Never throws. */
    suspend fun refresh(): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock { runCatching { refreshLocked() }.getOrElse { failedAtMs = nowMs(); false } }
    }

    private fun file() = File(dir(), DATA_FILE)

    private fun loadLocked(): BitcoinList? {
        data?.let { return it }
        val file = file().takeIf { it.exists() } ?: return null
        return runCatching {
            GZIPInputStream(file.inputStream().buffered()).bufferedReader().useLines { all ->
                val lines = all.toList()
                since = lines.first().ifEmpty { null }
                BitcoinList(lines.drop(1))
            }
        }.getOrNull()?.takeIf { it.size > 0 }?.also { data = it }
    }

    private fun refreshLocked(): Boolean {
        val now = nowMs()
        val have = loadLocked()
        val checked = File(dir(), CHECKED_FILE)
        val last = runCatching { checked.readText().trim().toLong() }.getOrDefault(0L)
        if (have != null && now - last in 0 until CHECK_EVERY_MS) return false
        if (have != null && now - failedAtMs in 0 until RETRY_AFTER_MS) return false

        val from = since.takeIf { have != null }
        val lines = LinkedHashMap<String, String>()
        have?.lines?.forEach { lines[it.substringBefore('\t')] = it }
        var newest = from.orEmpty()
        var changes = 0
        fetch(from) { row ->
            changes++
            row.updated?.let { if (it > newest) newest = it }
            val line = if (row.deleted == null) BitcoinPlaces.line(row) else null
            if (line == null) lines.remove(row.id.toString()) else lines[row.id.toString()] = line
        }
        if (lines.isEmpty()) error("no places in the answer")
        if (changes > 0) {
            val next = BitcoinList(lines.values.toList())
            write(newest, next)
            data = next
            since = newest.ifEmpty { null }
        }
        checked.writeText(now.toString())
        return changes > 0
    }

    /** Every row of the answer, one at a time: the first answer is 12 MB of text. Throws on any
     *  answer that is not a whole list. */
    @OptIn(ExperimentalSerializationApi::class)
    private fun fetch(from: String?, onRow: (BtcMapRow) -> Unit) {
        val ask = url.toHttpUrl().newBuilder().addQueryParameter("fields", FIELDS).apply {
            if (from != null) addQueryParameter("updated_since", from).addQueryParameter("include_deleted", "true")
        }.build()
        http.newCall(Request.Builder().url(ask).header("User-Agent", VelaConfig.VELA_UA).build()).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code}")
            val body = r.body ?: error("no body")
            JSON.decodeToSequence<BtcMapRow>(body.byteStream(), DecodeSequenceMode.ARRAY_WRAPPED).forEach(onRow)
        }
    }

    /** Staged beside the file, then swapped, so a cut write never leaves half a list. */
    private fun write(newest: String, list: BitcoinList) {
        val d = dir().apply { mkdirs() }
        val tmp = File(d, "$DATA_FILE.tmp")
        GZIPOutputStream(tmp.outputStream().buffered()).bufferedWriter().use { w ->
            w.append(newest).append('\n')
            list.lines.forEach { w.append(it).append('\n') }
        }
        java.nio.file.Files.move(tmp.toPath(), file().toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }
}

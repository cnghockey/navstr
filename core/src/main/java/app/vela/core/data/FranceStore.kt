package app.vela.core.data

import app.vela.core.VelaConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/**
 * The [France] file on the phone: the one the app carries ([bundled]) or a newer one from [baseUrl]
 * in [dir], whichever was [made][France.made] last. [refresh] asks for the small manifest at most once
 * a week, and downloads the file only when it is another one. A file that is broken, or that lacks a
 * part, never replaces a good one.
 */
class FranceStore(
    private val dir: () -> File,
    private val http: OkHttpClient,
    private val bundled: () -> String?,
    private val baseUrl: String = FuelGbStore.OPEN_DATA_URL,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private class Held(val file: France, val sha: String)

    private val lock = Mutex()
    @Volatile private var held: Held? = null
    @Volatile private var failedAtMs = 0L

    /** Read already, or null: for a caller that cannot wait. */
    val now: France? get() = held?.file

    private val data get() = File(dir(), FILE)
    private val checked get() = File(dir(), "checked")

    suspend fun get(): France? = now ?: withContext(Dispatchers.IO) { lock.withLock { load()?.file } }

    private fun load(): Held? = held ?: run {
        val carried = runCatching { bundled()?.toByteArray()?.let(::read) }.getOrNull()
        val newer = runCatching { data.takeIf { it.exists() }?.readBytes()?.let(::read) }.getOrNull()
        listOfNotNull(newer, carried).maxByOrNull { it.file.made }.also { held = it }
    }

    /** True when [now] changed. Any failure keeps what is there. */
    suspend fun refresh(): Boolean = withContext(Dispatchers.IO) {
        lock.withLock { runCatching { refreshLocked() }.getOrDefault(false) }
    }

    private fun refreshLocked(): Boolean {
        val now = nowMs()
        val last = runCatching { checked.readText().trim().toLong() }.getOrDefault(0L)
        if (now - last in 0 until CHECK_EVERY_MS || now - failedAtMs in 0 until RETRY_AFTER_MS) return false
        failedAtMs = now // until the end is reached
        val have = load()
        val sha = Json.parseToJsonElement(download("$NAME-manifest.json").decodeToString()).jsonObject.getValue("fileSha256").jsonPrimitive.content
        var changed = false
        if (sha != have?.sha) {
            val bytes = download(FILE)
            val fresh = read(bytes)
            check(fresh != null && fresh.sha == sha && fresh.file.whole && fresh.file.made >= have?.file?.made.orEmpty())
            val tmp = File(dir().apply { mkdirs() }, "$FILE.tmp").apply { writeBytes(bytes) }
            if (!tmp.renameTo(data)) { tmp.copyTo(data, overwrite = true); tmp.delete() }
            held = fresh
            changed = true
        }
        checked.apply { parentFile?.mkdirs() }.writeText(now.toString())
        failedAtMs = 0
        return changed
    }

    private fun read(bytes: ByteArray): Held? = France.parse(bytes.decodeToString())?.let { Held(it, sha256(bytes)) }

    private fun download(name: String): ByteArray =
        http.newCall(Request.Builder().url("$baseUrl/$name").header("User-Agent", VelaConfig.VELA_UA).build()).execute().use { r ->
            check(r.isSuccessful)
            r.body!!.bytes()
        }

    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    companion object {
        /** The 1 is the shape of the file: another shape gets another name. */
        const val NAME = "france-1"
        const val FILE = "$NAME.json"
        const val CHECK_EVERY_MS = 7L * 24 * 60 * 60 * 1000
        const val RETRY_AFTER_MS = 60L * 60 * 1000
    }
}

package app.vela.core.data

import app.vela.core.model.LatLng
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.time.Instant
import java.util.Locale

/** What a driver can say was wrong. [key] is the name in the note that is sent. */
enum class WrongKind(val key: String) {
    TURN("turn"), SPEED_LIMIT("speed_limit"), ROAD("road"), TOLL("toll"), FUEL("fuel"), PLACE("place"), VOICE("voice"), OTHER("other");

    companion object {
        fun of(key: String?): WrongKind? = entries.firstOrNull { it.key == key }
    }
}

/**
 * Something the driver found wrong: when, where, and what the screen said there ([shown], by the name
 * each value has in the note). It is made with one tap and stays on the phone until the driver has said
 * what was wrong and sends it, or deletes it.
 */
data class WrongNote(val atMs: Long, val at: LatLng?, val shown: Map<String, String>, val kind: WrongKind? = null) {
    /**
     * What is sent, and what the driver sees before it is. With [withPlace] off nothing in it says where
     * the driver was: the position goes, and so does what the screen said, which has names of streets.
     */
    fun lines(kind: WrongKind, text: String, withPlace: Boolean, app: String, language: String): List<Pair<String, String>> = buildList {
        add("kind" to kind.key)
        text.trim().take(MAX_TEXT).takeIf { it.isNotEmpty() }?.let { add("text" to it) }
        add("time" to Instant.ofEpochMilli(atMs).toString().take(16) + "Z")
        if (withPlace) {
            at?.let { add("place" to String.format(Locale.US, "%.5f, %.5f", it.lat, it.lng)) }
            shown.forEach { (k, v) -> add(k to v) }
        }
        add("app" to app)
        add("language" to language)
    }

    companion object {
        const val MAX_TEXT = 1_000
        private const val KEEP = 20

        fun json(lines: List<Pair<String, String>>): String = buildJsonObject {
            put("type", "wrong")
            putJsonObject("said") { lines.forEach { (k, v) -> put(k, v) } }
        }.toString()

        /** The notes with [note], the oldest dropped past [KEEP]. A second tap in the same few seconds
         *  is the same thing. */
        fun add(notes: List<WrongNote>, note: WrongNote): List<WrongNote> =
            if (notes.any { note.atMs - it.atMs in 0..5_000 }) notes else (notes + note).takeLast(KEEP)

        fun write(notes: List<WrongNote>): String = notes.joinToString("\n") { n ->
            (listOf(n.atMs.toString(), n.at?.lat?.toString().orEmpty(), n.at?.lng?.toString().orEmpty(), n.kind?.key.orEmpty()) + n.shown.flatMap { listOf(it.key, it.value) })
                .joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ') }
        }

        fun read(text: String?): List<WrongNote> = text.orEmpty().lines().mapNotNull { l ->
            val f = l.split('\t')
            val ms = f[0].toLongOrNull() ?: return@mapNotNull null
            if (f.size < 4) return@mapNotNull null
            val at = f[1].toDoubleOrNull()?.let { lat -> f[2].toDoubleOrNull()?.let { LatLng(lat, it) } }
            WrongNote(ms, at, f.drop(4).chunked(2).filter { it.size == 2 }.associate { it[0] to it[1] }, WrongKind.of(f[3]))
        }
    }
}

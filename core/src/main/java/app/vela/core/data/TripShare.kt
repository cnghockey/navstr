package app.vela.core.data

import app.vela.core.data.google.PolylineCodec
import app.vela.core.data.transit.Transitous
import app.vela.core.model.LatLng
import app.vela.core.nostr.Hex
import app.vela.core.nostr.NostrEvent
import app.vela.core.nostr.Schnorr
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.roundToLong

/**
 * A trip that somebody the driver chose follows on a web page (web/trip), with no app and no
 * account. The phone puts two events on the Nostr relays: where the car is, over and over, and the
 * line it takes, when that changes. Both are addressable events, so a relay keeps the last of each
 * and no trail. They are sealed with a key that is made for the trip and is in the link only,
 * behind the `#`, a part of a link that no browser sends to a server. A relay sees that some new
 * key says something, and neither what nor where.
 *
 * The page answers with one event of its own, a note that it was opened. Sealed in it is a random
 * name that the browser made for this trip. So the phone counts browsers and learns nothing else of
 * who looks. Nobody without the link can add to the count: a note that is copied and signed with
 * another key still holds the same name.
 */
object TripShare {
    /** NIP-78: an app's own data, one event for each `d` tag. */
    const val KIND = 30078
    const val EVERY_S = 20L
    /** A relay may drop an event this long after it was made. The line is sent again well before. */
    const val KEEP_S = 3_600L
    const val LINE_AGAIN_S = 1_800L

    private const val LINE_POINTS = 800
    private const val KEY_BYTES = 16
    private const val IV_BYTES = 12

    enum class State(val word: String) { ON("on"), PAUSED("paused"), ARRIVED("arrived"), ENDED("ended") }

    /** One shared trip: [key] is what the link holds, [secret] signs for this trip and no other. */
    class Trip(val key: ByteArray, private val secret: ByteArray) {
        val id = Hex.encode(digest("navstr trip id", key)).take(32)
        val lineId = "$id-line"
        /** The `d` tag of a page's note that it was opened. */
        val seenId = "$id-seen"
        private var last = 0L

        fun link(page: String): String = page + "#" + Base64.getUrlEncoder().withoutPadding().encodeToString(key)

        fun position(body: String, now: Long): NostrEvent? = event(id, body, now)
        fun line(body: String, now: Long): NostrEvent? = event(lineId, body, now)

        /** The name in a page's note that it was opened, or null when [e] is no such note. */
        fun opener(e: NostrEvent): String? {
            if (e.kind != KIND || e.tag("d") != seenId) return null
            val text = open(key, e.content) ?: return null
            return runCatching { Json.parseToJsonElement(text).jsonObject["who"]?.jsonPrimitive?.contentOrNull }.getOrNull()?.takeIf { it.length == 64 }
        }

        /** Of two events a relay keeps the one made later, so no two are made in the same second. */
        @Synchronized
        private fun event(d: String, body: String, now: Long): NostrEvent? {
            last = maxOf(now, last + 1)
            val tags = listOf(listOf("d", d), listOf("expiration", (last + KEEP_S).toString()))
            return NostrEvent.signed(secret, last, KIND, tags, seal(key, body))
        }
    }

    private val random = SecureRandom()

    fun newTrip(): Trip {
        var secret: ByteArray
        do { secret = ByteArray(32).also(random::nextBytes) } while (!Schnorr.validSecret(secret))
        return Trip(ByteArray(KEY_BYTES).also(random::nextBytes), secret)
    }

    /**
     * What the page is told of the car. Near Home or Work ([HomeShield]) it is told that the place
     * is held back, and not the place. The arrival time goes on, but not the distance left: with
     * the last place shown, it would say how far down the road the house is. A trip that is over
     * leaves no place at all.
     */
    fun position(
        state: State, at: LatLng?, arriveAt: Long, leftM: Double, destination: LatLng?, label: String?, simulated: Boolean, now: Long,
    ): String {
        val over = state == State.ARRIVED || state == State.ENDED
        val to = name(destination, label)
        val held = at != null && HomeShield.silent(at)
        return buildJsonObject {
            put("s", state.word)
            put("t", now)
            if (!over) {
                put("eta", arriveAt / 60 * 60)
                if (destination != null && !HomeShield.isPlace(destination)) put("m", leftM.roundToLong())
                if (held) put("held", true) else if (at != null) put("at", pair(at))
                put("seen", true) // This phone listens for the page's note. One from before 0.5.50034 does not, and gets none.
            }
            if (to != null) put("to", to)
            if (simulated) put("sim", true)
        }.toString()
    }

    /** The line ahead for the page: without its ends near Home or Work, and with no more than
     *  [LINE_POINTS] points however long the trip is. `end` is where the trip ends, when that shows. */
    fun line(ahead: List<LatLng>): String {
        val shown = HomeShield.outside(ahead)
        var tolM = 4.0
        var line = shown
        while (line.size > LINE_POINTS) { line = Transitous.simplify(shown, tolM); tolM *= 2 }
        return buildJsonObject {
            if (line.size >= 2) put("line", PolylineCodec.encode(line))
            if (shown.isNotEmpty() && shown.last() == ahead.last()) put("end", pair(shown.last()))
        }.toString()
    }

    /** What the page is told of a trip that is over in place of its line. */
    const val NO_LINE = "{}"

    /** The destination as the page names it: nothing for Home or Work, whose name is often the address. */
    fun name(destination: LatLng?, label: String?): String? =
        label?.trim()?.takeIf { it.isNotEmpty() && destination != null && !HomeShield.isPlace(destination) }

    private fun pair(p: LatLng) = JsonArray(listOf(round5(p.lat), round5(p.lng)))
    private fun round5(v: Double) = JsonPrimitive((v * 1e5).roundToLong() / 1e5)

    private fun digest(use: String, key: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(use.toByteArray(Charsets.UTF_8) + key)

    private fun cipher(mode: Int, key: ByteArray, iv: ByteArray): Cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, SecretKeySpec(digest("navstr trip key", key), "AES"), GCMParameterSpec(128, iv))
    }

    internal fun seal(key: ByteArray, text: String, iv: ByteArray = ByteArray(IV_BYTES).also(random::nextBytes)): String =
        Base64.getEncoder().encodeToString(iv + cipher(Cipher.ENCRYPT_MODE, key, iv).doFinal(text.toByteArray(Charsets.UTF_8)))

    /** The text of a sealed event, or null when [key] is not the one that sealed it. The page does the same. */
    internal fun open(key: ByteArray, content: String): String? = runCatching {
        val b = Base64.getDecoder().decode(content)
        String(cipher(Cipher.DECRYPT_MODE, key, b.copyOf(IV_BYTES)).doFinal(b, IV_BYTES, b.size - IV_BYTES), Charsets.UTF_8)
    }.getOrNull()
}

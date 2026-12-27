package app.vela.core.nostr

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * Sends events that follow one another, a few in a minute, over one socket to each relay that
 * stays open between them ([NostrRelays.publish] opens and closes one for each event). Of the
 * events with the same `d` tag only the newest waits: the older one says nothing any more. A relay
 * that has been silent for [SILENT_MS] when the next event comes gets a new socket and what it
 * missed, which is how a phone that went from Wi-Fi to the mobile network is heard again.
 */
class NostrOutbox internal constructor(
    relays: List<String>, private val clockMs: () -> Long, private val open: (String, WebSocketListener) -> WebSocket,
) {
    constructor(http: OkHttpClient, relays: List<String>) :
        this(relays, { System.nanoTime() / 1_000_000 }, { url, listener -> NostrRelays.open(http, url, listener) })

    private class Relay(val url: String) {
        var ws: WebSocket? = null
        var open = false
        /** By `d` tag: the id of the event that waits for an OK, and its message. */
        val waiting = LinkedHashMap<String, Pair<String, String>>()
        /** When the first of [waiting] began to wait. */
        var sinceMs = 0L
    }

    private val relays = relays.map(::Relay)
    private var closed = false
    private var taken = 0

    /** How many times a relay said OK to an event. */
    @Synchronized fun taken(): Int = taken

    /** Whether some relay has yet to say OK to something. */
    @Synchronized fun waiting(): Boolean = relays.any { it.waiting.isNotEmpty() }

    @Synchronized
    fun send(event: NostrEvent) {
        if (closed) return
        val message = JsonArray(listOf(JsonPrimitive("EVENT"), event.toJson())).toString()
        for (r in relays) {
            if (r.waiting.isEmpty()) r.sinceMs = clockMs()
            else if (r.open && clockMs() - r.sinceMs > SILENT_MS) { drop(r); r.sinceMs = clockMs() }
            r.waiting[event.tag("d").orEmpty()] = event.id to message
            if (r.open) r.ws?.send(message) else if (r.ws == null) connect(r)
        }
    }

    /** Try the relays that could not be reached again, for the last event, which no next one follows. */
    @Synchronized
    fun retry() = relays.forEach { if (it.waiting.isNotEmpty() && it.ws == null) connect(it) }

    @Synchronized
    fun close() {
        closed = true
        relays.forEach { it.ws?.close(1000, null); it.ws = null; it.open = false }
    }

    private fun drop(r: Relay) { r.ws?.cancel(); r.ws = null; r.open = false }

    private fun connect(r: Relay) {
        r.ws = open(r.url, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                synchronized(this@NostrOutbox) {
                    if (r.ws !== webSocket) return
                    r.open = true
                    r.waiting.values.forEach { webSocket.send(it.second) }
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val m = NostrRelays.parse(text) as? NostrRelays.Message.Ok ?: return
                synchronized(this@NostrOutbox) {
                    // A relay that says no is not asked again: the next event may be one it takes.
                    if (r.waiting.values.removeIf { it.first == m.eventId } && m.accepted) taken++
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = lost(webSocket)
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = lost(webSocket)
            private fun lost(webSocket: WebSocket) = synchronized(this@NostrOutbox) { if (r.ws === webSocket) drop(r) }
        })
    }

    private companion object {
        const val SILENT_MS = 10_000L
    }
}

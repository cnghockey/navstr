package app.vela.core.nostr

import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NostrOutboxTest {
    private class Socket(val listener: WebSocketListener) : WebSocket {
        val got = ArrayList<String>()
        var gone = false
        private val request = Request.Builder().url("https://relay.example/").build()
        override fun request() = request
        override fun queueSize() = 0L
        override fun send(text: String): Boolean { got += text; return true }
        override fun send(bytes: ByteString) = true
        override fun close(code: Int, reason: String?): Boolean { gone = true; return true }
        override fun cancel() { gone = true }
        fun opens() = listener.onOpen(this, Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(101).message("").build())
        fun answers(e: NostrEvent, ok: Boolean = true) = listener.onMessage(this, "[\"OK\",\"${e.id}\",$ok,\"\"]")
        fun fails() = listener.onFailure(this, java.io.IOException("no network"), null)
    }

    private val sockets = ArrayList<Socket>()
    private var ms = 0L
    private val outbox = NostrOutbox(listOf("wss://a.example"), { ms }) { _, l -> Socket(l).also { sockets += it } }
    private fun event(d: String, at: Long) = NostrEvent.signed(ByteArray(32) { 7 }, at, 30078, listOf(listOf("d", d)), "")!!

    @Test
    fun oneSocketCarriesAllOfThem() {
        val a = event("place", 1); val b = event("line", 1); val c = event("place", 2)
        outbox.send(a); outbox.send(b)
        sockets.single().opens()
        assertEquals(2, sockets.single().got.size)
        sockets.single().answers(a); sockets.single().answers(b)
        assertFalse(outbox.waiting())
        ms += 20_000
        outbox.send(c)
        assertEquals(1, sockets.size)
        assertEquals(3, sockets.single().got.size)
        assertEquals(2, outbox.taken())
    }

    @Test
    fun whatIsOldBeforeTheRelayAnswersIsNotSent() {
        outbox.send(event("place", 1)); outbox.send(event("line", 1)); outbox.send(event("place", 2))
        sockets.single().opens()
        assertEquals(2, sockets.single().got.size)
        assertFalse(sockets.single().got.any { it.contains(event("place", 1).id) })
    }

    @Test
    fun aSilentRelayGetsANewSocketAndWhatItMissed() {
        val line = event("line", 1)
        outbox.send(line)
        sockets[0].opens()
        ms += 20_000 // the phone changed networks: the socket takes everything and answers nothing
        outbox.send(event("place", 2))
        assertTrue(sockets[0].gone)
        assertEquals(2, sockets.size)
        sockets[1].opens()
        assertEquals(2, sockets[1].got.size)
        assertTrue(sockets[1].got.any { it.contains(line.id) })
    }

    @Test
    fun twoAtOnceAreNotASilentRelay() {
        outbox.send(event("line", 1)); sockets[0].opens(); outbox.send(event("place", 1))
        assertEquals(1, sockets.size)
    }

    @Test
    fun theLastWordWaitsForTheNetwork() {
        outbox.send(event("place", 1))
        sockets[0].fails()
        assertTrue(outbox.waiting())
        outbox.retry(); outbox.retry()
        assertEquals(2, sockets.size)
        sockets[1].opens(); sockets[1].answers(event("place", 1))
        assertFalse(outbox.waiting())
        outbox.close()
        outbox.send(event("place", 2))
        assertEquals(1, sockets[1].got.size)
    }

    @Test
    fun whatItAsksForIsAskedOnEveryNewSocket() {
        val heard = ArrayList<String>()
        val note = event("seen", 1)
        val box = NostrOutbox(listOf("wss://a.example"), { ms }, NostrOutbox.asking(30078, "seen"), { heard += it.id }) { _, l -> Socket(l).also { sockets += it } }
        val ask = """["REQ","asked",{"kinds":[30078],"#d":["seen"]}]"""
        box.send(event("place", 1))
        sockets[0].opens()
        assertEquals(ask, sockets[0].got[0])
        assertEquals("the question and the event", 2, sockets[0].got.size)
        sockets[0].listener.onMessage(sockets[0], """["EVENT","asked",${note.toJson()}]""")
        sockets[0].listener.onMessage(sockets[0], """["EVENT","other",${note.toJson()}]""")
        sockets[0].listener.onMessage(sockets[0], """["EOSE","asked"]""")
        assertEquals(listOf(note.id), heard)
        assertTrue("an answer is no OK", box.waiting())
        ms += 20_000 // the phone changed networks
        box.send(event("place", 2))
        sockets[1].opens()
        assertEquals(ask, sockets[1].got[0])
    }

    @Test
    fun aRefusalIsNotCountedAndNotAskedAgain() {
        val e = event("place", 1)
        outbox.send(e); sockets[0].opens(); sockets[0].answers(e, ok = false)
        assertFalse(outbox.waiting())
        assertEquals(0, outbox.taken())
    }
}

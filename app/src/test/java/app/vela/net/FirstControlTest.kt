package app.vela.net

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which control connection TorLink takes, and when it looks for its own. */
class FirstControlTest {
    private var clock = 0L

    /** The library's connection comes at [theirs] ms and Tor's socket listens from [socket] ms on; "Reconnect" is tapped at [taps]. */
    private fun take(theirs: Long = NEVER, socket: Long = NEVER, vararg taps: Long): Pair<String?, Long> = runBlocking {
        val left = taps.toMutableList()
        clock = 0
        firstControl(
            15_000, { "library".takeIf { clock >= theirs } }, { "own".takeIf { clock >= socket } },
            { (left.firstOrNull()?.let { clock >= it } == true).also { if (it) left.removeAt(0) } }, { clock += it },
        ) to clock
    }

    @Test fun aNormalStartUsesTheLibrarys() = assertEquals("library" to 600L, take(theirs = 600, socket = 500))

    /** The library gave up after 10 s: Tor came at 12 s. */
    @Test fun aSlowTorIsFoundByOurOwn() = assertEquals("own" to 12_000L, take(socket = 12_000))

    /** The Tor of the start before listens already, and this one waits for it to end. */
    @Test fun theTorOfAnEarlierStartIsFound() = assertEquals("own" to 3_000L, take(socket = 0))

    @Test fun reconnectLooksAtOnce() = assertEquals("own" to 1_000L, take(socket = 0, taps = longArrayOf(1_000)))

    @Test fun reconnectGivesTheStartItsFullTimeAgain() {
        assertNull(take(socket = 20_000).first)
        assertEquals("own" to 20_000L, take(socket = 20_000, taps = longArrayOf(10_000)))
        assertEquals(null to 25_000L, take(taps = longArrayOf(10_000)))
    }

    private companion object { const val NEVER = Long.MAX_VALUE }
}

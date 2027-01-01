package app.vela.net

import app.vela.net.LeaveRule.Step
import org.junit.Assert.assertEquals
import org.junit.Test

/** When the small requests of a drive go over mobile data ahead of the phone (SPEC 2, Leaving Wi-Fi). */
class LeaveRuleTest {
    private val rule = LeaveRule(1_000)

    private fun look(s: Int, signal: Int? = -50, wifi: Boolean? = true, ready: Boolean = true, silent: Boolean = false, bytes: Long? = 1, own: Long? = bytes) =
        rule.look(1_000L + s * 1_000L, wifi, signal, ready, silent, bytes, own)

    @Test fun `a weak signal takes mobile data once it works, and the phone ends it`() {
        assertEquals(Step.WAIT, look(1))
        assertEquals(Step.WAIT, look(2, signal = -80, ready = false))
        assertEquals(Step.TAKE, look(3, signal = -80))
        assertEquals("it stays taken when the signal is good again", Step.TAKE, look(4, signal = -60))
        assertEquals("between two networks", Step.TAKE, look(5, signal = null, wifi = null))
        assertEquals(Step.END, look(6, wifi = false))
    }

    @Test fun `a signal that the phone does not tell is not a weak one`() = assertEquals(Step.WAIT, look(1, signal = null))

    @Test fun `no answer takes it with a good signal too`() = assertEquals(Step.TAKE, look(1, silent = true))

    @Test fun `it stops at 5 MB, counted from when it was taken`() {
        assertEquals(Step.TAKE, look(1, signal = -75, bytes = 900_000_000))
        assertEquals(Step.TAKE, look(2, bytes = 905_000_000))
        assertEquals(Step.END, look(3, bytes = 905_000_001))
    }

    @Test fun `what other apps load over mobile data, or this one over Wi-Fi, does not count`() {
        assertEquals(Step.TAKE, look(1, signal = -75, bytes = 100, own = 100))
        assertEquals(Step.TAKE, look(2, bytes = 12_000_100, own = 600_100))
        assertEquals(600_000L, rule.used)
        assertEquals(Step.TAKE, look(3, bytes = 12_000_100, own = 4_000_100))
        assertEquals(Step.END, look(4, bytes = 12_000_100, own = 5_000_101))
    }

    @Test fun `a phone that counts only one of the two still stops at 5 MB`() {
        assertEquals(Step.TAKE, look(1, signal = -75, bytes = null, own = 100))
        assertEquals(Step.END, look(2, bytes = null, own = 5_000_101))
    }

    @Test fun `it stops after 2 minutes on a phone that stays on Wi-Fi`() {
        assertEquals(Step.TAKE, look(100, signal = -75))
        assertEquals(Step.TAKE, look(220, signal = -75))
        assertEquals(Step.END, look(221, signal = -75))
    }

    @Test fun `nothing is kept ready after 3 minutes of good Wi-Fi`() {
        assertEquals(Step.WAIT, look(180))
        assertEquals(Step.END, look(181))
    }

    @Test fun `mobile data that goes away gives the requests back to Wi-Fi`() {
        assertEquals(Step.TAKE, look(1, signal = -75))
        assertEquals(Step.END, look(2, signal = -75, ready = false))
    }
}

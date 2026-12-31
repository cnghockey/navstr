package app.vela.ui

import app.vela.ui.settings.sections.typedSats
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SatsAmountTest {
    private val before = AppLocale.language.value

    @After fun back() { AppLocale.language.value = before }

    /** A typed zap leaves the phone with one tap in a drive: only an amount in the limits counts. */
    @Test fun onlyAnAmountInTheLimits() {
        assertEquals(1L, typedSats("1", 1_000))
        assertEquals(1_000L, typedSats("1000", 1_000))
        assertEquals(42L, typedSats("0042", 1_000))
        for (bad in listOf("", "0", "1001", "9999999", "-5", "2.5", "21 sats", "99999999999999999999")) assertNull(bad, typedSats(bad, 1_000))
    }

    @Test fun dollarsAsAnEstimate() {
        fun usd(cents: Long, us: Boolean) = formatUsd(cents, us).replace('\u00a0', ' ').replace('\u202f', ' ')
        AppLocale.language.value = "en"
        assertEquals("$0.10", usd(10, us = true))
        assertEquals("US$0.10", usd(10, us = false))
        assertEquals("US$1", usd(100, us = false))
        assertEquals("US$2.50", usd(250, us = false))
        AppLocale.language.value = "fr"
        assertEquals("0,10 $ US", usd(10, us = false))
        assertEquals("10 $ US", usd(1_000, us = false))
    }
}

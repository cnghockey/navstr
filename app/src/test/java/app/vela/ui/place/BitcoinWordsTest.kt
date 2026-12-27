package app.vela.ui.place

import app.vela.R
import app.vela.core.model.BitcoinInfo
import app.vela.ui.map.PoiIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class BitcoinWordsTest {
    private val today = LocalDate.of(2026, 12, 26)
    private fun checked(day: String?) = BitcoinWords.checked(BitcoinInfo(checked = day), today).text

    @Test fun `a check older than a year says to ask first`() {
        assertEquals(R.string.bitcoin_checked, checked("2026-03-14"))
        assertEquals(R.string.bitcoin_checked, checked("2025-12-26"))
        assertEquals(R.string.bitcoin_checked_old, checked("2025-12-25"))
        assertEquals(R.string.bitcoin_checked_never, checked(null))
        assertEquals(R.string.bitcoin_checked_never, checked("2026-02-31"))
    }

    @Test fun `what it says about paying`() {
        assertEquals(R.string.bitcoin_pays, BitcoinWords.pays(BitcoinInfo()))
        assertEquals(R.string.bitcoin_pays_lightning, BitcoinWords.pays(BitcoinInfo(lightning = true)))
        assertEquals(R.string.bitcoin_pays_onchain, BitcoinWords.pays(BitcoinInfo(lightning = false)))
        assertEquals(R.string.bitcoin_pays_app, BitcoinWords.pays(BitcoinInfo(lightning = true, needsApp = true)))
        assertNull(BitcoinWords.pays(BitcoinInfo(atm = true)))
    }

    @Test fun `the month is in the app's language`() {
        assertEquals("March 2026", BitcoinWords.month(LocalDate.of(2026, 3, 14), Locale.ENGLISH))
        assertEquals("mars 2026", BitcoinWords.month(LocalDate.of(2026, 3, 14), Locale.FRENCH))
    }

    @Test fun `a place that takes bitcoin gets its own marker and the rest keep theirs`() {
        val b = BitcoinInfo()
        assertEquals("vela-res-shop", PoiIcons.resultIconKey("Books", "Book store", null))
        assertEquals("vela-res-btc-shop", PoiIcons.resultIconKey("Books", "Book store", null, bitcoin = b))
        assertEquals("vela-resb-btc-food-45", PoiIcons.resultIconKey("Cafe", "Coffee shop", 4.5, bitcoin = b))
        assertEquals("vela-res-btc-atm", PoiIcons.resultIconKey("ATM", "Bitcoin ATM", null, bitcoin = b.copy(atm = true)))
    }
}

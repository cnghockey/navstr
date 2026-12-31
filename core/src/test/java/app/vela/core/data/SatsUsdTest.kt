package app.vela.core.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SatsUsdTest {
    private val day = LocalDate.parse(SatsUsd.SET_ON)

    /** The estimate stays within 10% of the exact worth, whatever price a release has. Below a few cents only the cent counts. */
    @Test fun aRoughWorth() {
        for (sats in listOf(210L, 500L, 1_000L, 2_100L, 5_000L, 21_000L, 123_456L, 1_000_000L)) {
            val exact = sats * SatsUsd.USD_PER_BTC / 1_000_000.0
            val cents = SatsUsd.cents(sats, day)!!
            assertEquals("$sats sats", exact, cents.toDouble(), maxOf(0.5, exact / 10))
            if (cents >= 1_000) assertEquals("$sats sats: whole dollars from ten on", 0L, cents % 100)
            else if (cents >= 100) assertEquals("$sats sats: ten cents from one on", 0L, cents % 10)
        }
        assertEquals("less than a cent", 0L, SatsUsd.cents(1, day))
    }

    @Test fun anOldPriceIsNotShown() {
        assertEquals(SatsUsd.cents(2_100, day), SatsUsd.cents(2_100, day.plusDays(SatsUsd.GOOD_DAYS)))
        assertNull(SatsUsd.cents(2_100, day.plusDays(SatsUsd.GOOD_DAYS + 1)))
        assertEquals("a phone with a clock that is behind", SatsUsd.cents(2_100, day), SatsUsd.cents(2_100, day.minusYears(1)))
    }

    /** The week's total leaves out what no driver can choose, and nothing that one can. */
    @Test fun theWeekCountsEveryAmountASettingOffers() {
        assertEquals(RoadZaps.MAX_SATS * 1_000L, RoadWeek.MAX_ZAP_MSAT)
        assertEquals(emptyList<Int>(), RoadZaps.AMOUNTS.filter { it !in 1..RoadZaps.MAX_SATS })
    }
}

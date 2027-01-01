package app.vela.core.data

import java.time.LocalDate

/**
 * What an amount of sats is worth in US dollars, roughly. The app asks nobody for the price of
 * bitcoin: it knows the one of [SET_ON], set for each release. After [GOOD_DAYS] days that price
 * may be far off, and the app shows sats alone.
 */
object SatsUsd {
    /** Dollars for one bitcoin on [SET_ON]. */
    const val USD_PER_BTC = 49_200L
    const val SET_ON = "2027-01-01"
    const val GOOD_DAYS = 92L

    /** The cents [sats] are worth, rounded as an estimate reads: to a cent under a dollar, to ten
     *  cents under ten dollars, then to a dollar. 0 is less than a cent. Null when the price is
     *  too old on [today]. */
    fun cents(sats: Long, today: LocalDate = LocalDate.now()): Long? {
        if (today > LocalDate.parse(SET_ON).plusDays(GOOD_DAYS)) return null
        val exact = sats * USD_PER_BTC / 1_000_000.0
        val step = if (exact < 100) 1L else if (exact < 1_000) 10L else 100L
        return Math.round(exact / step) * step
    }
}

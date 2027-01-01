package app.vela.core.data

import app.vela.core.model.LatLng
import app.vela.core.model.Place
import java.util.Locale

/**
 * A government that publishes the price at every fuel station, and the small file made of it, which
 * the phone downloads whole ([FuelGbStore]). All the files have the same columns ([FuelGb.parse]).
 * What a column holds depends on the feed ([label]):
 *
 * | | e10 | e5 | b7s | b7p |
 * |---|---|---|---|---|
 * | GB, pence | E10 | E5 | B7 | premium B7 |
 * | FR, cents | E10, or SP95 | SP98 | Gazole | E85 |
 * | QC, cents | regular | premium | diesel | |
 *
 * [maxAgeS]: a station whose newest report is older shows nothing. In the French file of 2026-12-31,
 * 91% of the stations had reported within 14 days, 97% within 21 and 99% within 30. Quebec's is one
 * file a day with every station in it. [feedMaxAgeS]: no price at all once the feed itself stopped.
 */
enum class FuelFeed(val id: String, private val country: String, val maxAgeS: Long, val feedMaxAgeS: Long) {
    GB("gb", FuelGb.FUEL_FINDER_COUNTRY, FuelGb.MAX_AGE_S, FuelGb.FEED_MAX_AGE_S),
    FR("fr", "FR", 21L * DAY_S, 2L * DAY_S),
    QC("qc", "CA", 3L * DAY_S, 3L * DAY_S);

    val dataFile: String get() = "fuel-$id.csv.gz"
    val manifestFile: String get() = "fuel-$id-manifest.json"

    /** Whether [place] is where this feed has stations: its country when it has one, and a box, since
     *  the box is all a place of open data has. A box too wide costs a download and no wrong price. */
    fun covers(place: Place): Boolean {
        if (this == GB) return FuelGb.inFuelFinderArea(place)
        if (place.countryCode?.equals(country, ignoreCase = true) == false) return false
        val p = place.location
        return if (this == FR) p.lat in 41.3..51.1 && p.lng in -5.2..9.6 else p.lat in 44.9..62.6 && p.lng in -79.8..-57.0
    }

    /** The price text for station [i] of [data], the driver's fuel first, as "172.9p/E10 · 199.9p/B7".
     *  The map's bubble shows what is before the first slash. The names are those on the pumps. */
    fun label(data: FuelGbStations, i: Int, nowSec: Long, reader: FuelReader = FuelReader()): String? {
        val at = data.updated[i]
        if (at <= 0 || nowSec - at > maxAgeS) return null
        val fr = reader.french
        val e10 = data.e10[i]; val e5 = data.e5[i]; val b7 = data.b7s[i]; val other = data.b7p[i]
        val all: List<Triple<EngineFuel, Int, String>> = when (this) {
            GB -> listOf(
                if (e10 > 0) Triple(EngineFuel.GASOLINE, e10, "E10") else Triple(EngineFuel.GASOLINE, e5, "E5"),
                Triple(EngineFuel.DIESEL, b7, "B7"),
            )
            FR -> listOf(
                Triple(EngineFuel.GASOLINE, e10, "E10"), Triple(EngineFuel.GASOLINE, e5, "SP98"),
                Triple(EngineFuel.DIESEL, b7, "Gazole"), Triple(EngineFuel.E85, other, "E85"),
            )
            QC -> listOf(
                Triple(EngineFuel.GASOLINE, e10, if (fr) "Ordinaire" else "Regular"), Triple(EngineFuel.GASOLINE, e5, if (fr) "Super" else "Premium"),
                Triple(EngineFuel.DIESEL, b7, "Diesel"),
            )
        }
        return all.filter { it.second > 0 }.sortedBy { it.first != reader.fuel }
            .joinToString(" · ") { "${money(it.second, fr)}/${it.third}" }.ifEmpty { null }
    }

    /** [hundredths] of a penny or a cent. Quebec's signs say 156.9, but Google's prices around it on the
     *  map are in dollars, and two units can't be compared at a glance. */
    private fun money(hundredths: Int, french: Boolean): String {
        val mark = if (french) Locale.FRANCE else Locale.US
        return when (this) {
            GB -> FuelGb.formatPence(hundredths) + "p"
            FR, QC -> {
                val sign = if (this == FR) "€" else "$"
                String.format(mark, "%.3f", hundredths / 10_000.0).let { if (french) "$it\u00A0$sign" else "$sign$it" }
            }
        }
    }

    companion object {
        /** The feeds that could have [place]. Two only by a border, where the files settle it. */
        fun of(place: Place): List<FuelFeed> = entries.filter { it.covers(place) }
    }
}

private const val DAY_S = 86_400L

/** Who reads a price: the [fuel] they buy, and whether the app speaks French to them. */
data class FuelReader(val fuel: EngineFuel = EngineFuel.GASOLINE, val french: Boolean = false)

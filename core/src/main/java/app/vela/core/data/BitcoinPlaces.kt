package app.vela.core.data

import app.vela.core.model.BitcoinInfo
import app.vela.core.model.LatLng
import app.vela.core.model.Place
import app.vela.core.model.distanceTo
import app.vela.core.util.OsmHours
import app.vela.core.util.PlaceNames
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos

/** One place as BTC Map's API sends it (`/v4/places`), with only the fields NavSTR asks for. */
@Serializable
internal data class BtcMapRow(
    val id: Long,
    val lat: Double? = null,
    val lon: Double? = null,
    val name: String? = null,
    val address: String? = null,
    @SerialName("opening_hours") val hours: String? = null,
    val phone: String? = null,
    val website: String? = null,
    @SerialName("verified_at") val checked: String? = null,
    @SerialName("updated_at") val updated: String? = null,
    @SerialName("deleted_at") val deleted: String? = null,
    @SerialName("required_app_url") val app: String? = null,
    @SerialName("osm:payment:lightning") val lightning: String? = null,
    @SerialName("osm:amenity") val amenity: String? = null,
    @SerialName("osm:shop") val shop: String? = null,
    @SerialName("osm:tourism") val tourism: String? = null,
    @SerialName("osm:leisure") val leisure: String? = null,
    @SerialName("osm:craft") val craft: String? = null,
    @SerialName("osm:office") val office: String? = null,
    @SerialName("osm:healthcare") val healthcare: String? = null,
)

/**
 * The places that take bitcoin, as they sit in memory: the points in flat arrays and each place's
 * other columns as one string, read only for the few places a search shows. 30,000 places as
 * objects would be several times the size.
 */
class BitcoinList internal constructor(internal val lines: List<String>) {
    val size: Int get() = lines.size
    internal val lat = DoubleArray(lines.size)
    internal val lng = DoubleArray(lines.size)
    internal val atm = BooleanArray(lines.size)

    init {
        lines.forEachIndexed { i, line ->
            val c = line.split('\t', limit = 6)
            lat[i] = c[1].toDouble(); lng[i] = c[2].toDouble(); atm[i] = 'a' in c[4]
        }
    }

    internal fun at(i: Int) = LatLng(lat[i], lng[i])

    internal fun place(i: Int): Place {
        val c = lines[i].split('\t')
        fun col(k: Int) = c.getOrNull(k)?.ifEmpty { null }
        return Place(
            id = BitcoinPlaces.ID_PREFIX + c[0],
            name = c[6],
            location = at(i),
            category = col(5),
            address = col(7),
            hours = OsmHours.lines(col(8)),
            phone = col(9),
            website = col(10),
            bitcoin = BitcoinInfo(
                checked = col(3),
                lightning = if ('l' in c[4]) true else if ('n' in c[4]) false else null,
                needsApp = 'x' in c[4],
                atm = atm[i],
            ),
        )
    }
}

/**
 * Places that take bitcoin (SPEC 5.9), from BTC Map, whose data is OpenStreetMap's. The whole list
 * is on the phone ([BitcoinPlaceStore]), so a search for them tells nobody where you are.
 */
object BitcoinPlaces {
    /** The id of a place from this list: the prefix and BTC Map's own number. */
    const val ID_PREFIX = "btcmap:"

    /** The "Bitcoin" button's query. */
    const val QUERY = "Bitcoin"

    enum class Ask { PLACES, ATMS }

    /** What [query] asks of this list, or null for any other search. Whole words only: "Bitcoin
     *  Coffee" is a name. */
    fun asks(query: String): Ask? = when (query.trim().lowercase(Locale.ROOT)) {
        "bitcoin", "btc", "₿" -> Ask.PLACES
        "bitcoin atm", "bitcoin atms", "btc atm", "btc atms" -> Ask.ATMS
        else -> null
    }

    /** How far a search goes: the first distance with [ENOUGH] places in it, else the last. */
    private val REACH_M = listOf(10_000.0, 30_000.0, 100_000.0)
    private const val WIDEST_VIEW_M = 1_000_000.0
    private const val ENOUGH = 8
    private const val MAX_PLACES = 60
    private const val MAX_ATMS = 20

    /** The places around [at], nearest first, at least as far as the map shows ([seenM]). The ATMs
     *  come after the places to spend at: in some cities they are the larger half of the list. */
    fun near(list: BitcoinList, at: LatLng, ask: Ask, seenM: Double = 0.0): List<Place> {
        val seen = seenM.coerceIn(REACH_M.first(), WIDEST_VIEW_M)
        val reaches = listOf(seen) + REACH_M.filter { it > seen }
        val found = within(list, at, reaches.last())
        val (atms, shops) = found.partition { list.atm[it.first] }
        val wanted = if (ask == Ask.ATMS) atms else shops
        val reach = reaches.firstOrNull { r -> wanted.count { it.second <= r } >= ENOUGH } ?: reaches.last()
        val lead = wanted.filter { it.second <= reach }.take(MAX_PLACES)
        val rest = if (ask == Ask.ATMS) emptyList() else atms.filter { it.second <= reach }.take(MAX_ATMS)
        return (lead + rest).map { (i, d) -> list.place(i).copy(distanceMeters = d) }
    }

    /** The places close enough to [route] for `RouteCorridor.alongRoute` to measure. ATMs only when
     *  asked for. A point every [SAMPLE_M] stands for the route: the whole line against the whole
     *  list would take seconds. */
    fun close(list: BitcoinList, route: List<LatLng>, ask: Ask, maxMeters: Double = 3000.0): List<Place> {
        val samples = ArrayList<LatLng>()
        for (p in route) if (samples.isEmpty() || samples.last().distanceTo(p) >= SAMPLE_M) samples.add(p)
        route.lastOrNull()?.let(samples::add)
        // A long straight stretch has no point of its own for many kilometers.
        val dense = samples.zipWithNext { a, b ->
            val n = (a.distanceTo(b) / SAMPLE_M).toInt()
            listOf(a) + (1..n).map { k -> val t = k / (n + 1.0); LatLng(a.lat + (b.lat - a.lat) * t, a.lng + (b.lng - a.lng) * t) }
        }.flatten() + samples.takeLast(1)
        val hits = LinkedHashSet<Int>()
        for (s in dense) forEachInBox(list, s, maxMeters + SAMPLE_M) { i -> if (list.atm[i] == (ask == Ask.ATMS)) hits.add(i) }
        return hits.map(list::place)
    }

    private const val SAMPLE_M = 2000.0

    /** How far a listing's point may be from BTC Map's for the same business. */
    private const val MATCH_M = 75.0

    /**
     * [place] with what the list knows about it, or the same instance. The name has to agree as well
     * as the spot ([PlaceNames.sameBusiness]); [kind] is the icon group that rule asks for. An ATM
     * says nothing about the shop it stands in, so it never marks one.
     */
    fun annotate(place: Place, list: BitcoinList, kind: (Place) -> String?): Place {
        if (place.bitcoin != null) return place
        var best: Place? = null
        for ((i, _) in within(list, place.location, MATCH_M)) {
            val p = list.place(i)
            if (p.id == place.id) { best = p; break } // one kept from an earlier search
            if (list.atm[i]) continue
            if (PlaceNames.sameBusiness(place.name, kind(place), p.name, kind(p))) { best = p; break }
        }
        return best?.let { place.copy(bitcoin = it.bitcoin) } ?: place
    }

    /** [places], each with [annotate]; the same list when nothing changed. */
    fun annotateAll(places: List<Place>, list: BitcoinList, kind: (Place) -> String?): List<Place> {
        val out = places.map { annotate(it, list, kind) }
        return if (out.indices.all { out[it] === places[it] }) places else out
    }

    /** Index and distance of every place within [meters] of [at], nearest first. */
    private fun within(list: BitcoinList, at: LatLng, meters: Double): List<Pair<Int, Double>> {
        val out = ArrayList<Pair<Int, Double>>()
        forEachInBox(list, at, meters) { i -> val d = list.at(i).distanceTo(at); if (d <= meters) out.add(i to d) }
        return out.sortedBy { it.second }
    }

    private inline fun forEachInBox(list: BitcoinList, at: LatLng, meters: Double, body: (Int) -> Unit) {
        val dLat = meters / 110_000.0
        val dLng = dLat / cos(Math.toRadians(at.lat)).coerceAtLeast(0.01)
        for (i in 0 until list.size) {
            if (abs(list.lat[i] - at.lat) > dLat) continue
            val x = abs(list.lng[i] - at.lng)
            if (x <= dLng || 360.0 - x <= dLng) body(i)
        }
    }

    // --- the file ------------------------------------------------------------------------------

    /** The columns of a line: id, lat, lng, checked, flags, kind, name, address, hours, phone,
     *  website. Null when the row is no use on a map. */
    internal fun line(r: BtcMapRow): String? {
        val lat = r.lat?.takeIf { it.isFinite() && abs(it) <= 90 } ?: return null
        val lon = r.lon?.takeIf { it.isFinite() && abs(it) <= 180 } ?: return null
        val name = clean(r.name).ifEmpty { return null }
        val flags = buildString {
            if (r.amenity == "atm") append('a')
            when (r.lightning?.lowercase(Locale.ROOT)) { "yes" -> append('l'); "no" -> append('n') }
            if (!r.app.isNullOrBlank()) append('x')
        }
        val checked = r.checked?.take(10)?.takeIf { DATE.matches(it) }.orEmpty()
        return listOf(r.id.toString(), lat.toString(), lon.toString(), checked, flags, kind(r).orEmpty(), name, clean(r.address), clean(r.hours), clean(r.phone), clean(r.website))
            .joinToString("\t")
    }

    private val DATE = Regex("\\d{4}-\\d{2}-\\d{2}")
    private val BLANKS = Regex("\\s+")
    private fun clean(s: String?): String = s?.replace(BLANKS, " ")?.trim().orEmpty()

    /** What kind of place it is, in the words the open places use ("Fast food"). */
    private fun kind(r: BtcMapRow): String? {
        val v = listOf(r.amenity, r.shop, r.tourism, r.leisure, r.craft, r.office, r.healthcare)
            .firstOrNull { !it.isNullOrBlank() && it != "yes" && it != "no" && it != "company" } ?: return null
        return when (v) {
            "atm" -> "Bitcoin ATM"
            "fuel" -> "Gas station"
            "it" -> "IT services"
            "alternative" -> "Alternative medicine"
            else -> clean(v).replace('_', ' ').replaceFirstChar { it.uppercase(Locale.ROOT) }
        }
    }
}

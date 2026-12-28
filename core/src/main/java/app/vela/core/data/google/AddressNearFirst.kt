package app.vela.core.data.google

import app.vela.core.data.PhotonGeocoder
import app.vela.core.model.LatLng
import app.vela.core.model.Place
import app.vela.core.model.distanceTo
import app.vela.core.util.AddressQuery

/**
 * A house address typed without its town ("718 linden") means the one near the map. Google's
 * autocomplete goes by the address the request comes from more than by the map, and through Tor that
 * is a stranger's in another country. Of 15 such addresses with the map over Davis, Sacramento or
 * Woodland, it listed 7 with no house within 10 km and 2 with a far one first (2026-12-28). Asked with
 * the full name of the street and the town, it answers with the house, whoever asks.
 *
 * So when no row is the address near the view ([missing]), the streets of that name there, from the
 * open map ([PhotonGeocoder.streets]), are put into the question ([questions]). The rows that carry
 * more of the typed words lead, a typed town among them, then the near ones ([order]).
 */
internal object AddressNearFirst {
    const val NEAR_KM = 10.0
    /** Past this the middle of the map is no place in particular, and Google's order stands. */
    private const val WIDE_M = 200_000.0
    /** To the corner of the box the streets come from. */
    private const val HERE_KM = 15.0
    private const val ASKED = 2
    private const val MIN_NAME = 3

    fun takes(query: String, spanM: Double): Boolean = spanM <= WIDE_M && AddressQuery.parse(query) != null

    /** What the open map is asked for: the name of the street, and a town typed after it. */
    fun words(query: String): List<String> =
        AddressQuery.streetName(query).orEmpty() + query.substringAfter(',', "").substringBefore(',').split(' ').filter { it.isNotBlank() }

    /** No row is the address near [at]. False while too little is typed to look a street up. */
    fun missing(query: String, rows: List<Place>, at: LatLng): Boolean =
        AddressQuery.streetName(query).orEmpty().sumOf { it.length } >= MIN_NAME && rows.none { it.location.distanceTo(at) <= NEAR_KM * 1000 && AddressQuery.begins(query, it.name, it.address) }

    /** The full addresses to ask for: the typed number on the nearest of [streets], one that has the
     *  very word typed ("Elm Lane") before one that only begins so ("Elmwood Drive"). */
    fun questions(query: String, streets: List<PhotonGeocoder.Street>): List<String> {
        val number = AddressQuery.parse(query)?.first ?: return emptyList()
        return streets.filter { AddressQuery.begins(query, "$number ${it.name}", null) }
            .sortedByDescending { AddressQuery.score(query, it.name, null) }.take(ASKED).map { "$number ${it.name}" + (it.town?.let { t -> ", $t" } ?: "") }
    }

    /** Whether [row] is the address [full] near [at]. */
    fun isHere(full: String, row: Place, at: LatLng): Boolean =
        row.location.distanceTo(at) <= HERE_KM * 1000 && AddressQuery.begins(full, row.name, row.address)

    /** Among the near ones the best match of the whole street leads ("1451 W Covell" and its East
     *  one), then Google's order stands. The far ones go by distance. */
    fun order(query: String, rows: List<Place>, at: LatLng): List<Place> = rows
        .distinctBy { it.featureId ?: it.id }
        .sortedWith(
            compareByDescending<Place> { AddressQuery.carried(query, it.name, it.address) }
                .thenBy { it.location.distanceTo(at).let { m -> if (m <= NEAR_KM * 1000) 0.0 else m } }
                .thenByDescending { AddressQuery.score(query, it.name, it.address) },
        )
}

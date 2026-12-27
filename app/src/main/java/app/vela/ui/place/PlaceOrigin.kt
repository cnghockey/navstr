package app.vela.ui.place

import app.vela.core.data.BitcoinPlaces

/**
 * Where a tapped map place came from, read off its placeholder id, for the source line under
 * the name while the place is not a Google listing. The places bake keeps each row's origin in
 * its id (tools/build-places-region.sh): `atp:<spider>:<ref>` for AllThePlaces, `osm:n123` for
 * an OpenStreetMap node, and Overture's own hex id otherwise; the tap prefixes it with
 * `overture:`. A basemap label tap is `poi:<hash>`, and the basemap is OpenStreetMap. A place
 * from the bitcoin list is `btcmap:<number>`, and links to its page, where anybody can correct it.
 * A Google listing's id matches none of these, so the line disappears once it resolves.
 */
data class PlaceOrigin(val kind: Kind, val detail: String? = null, val url: String? = null) {
    enum class Kind { OVERTURE, ATP, OSM, BTCMAP }

    companion object {
        fun of(id: String): PlaceOrigin? {
            if (id.startsWith("poi:")) return PlaceOrigin(Kind.OSM)
            if (id.startsWith(BitcoinPlaces.ID_PREFIX)) return PlaceOrigin(Kind.BTCMAP, url = "https://btcmap.org/merchant/" + id.removePrefix(BitcoinPlaces.ID_PREFIX))
            val row = id.removePrefix("overture:").takeIf { it != id } ?: return null
            return when {
                row.startsWith("atp:") -> PlaceOrigin(Kind.ATP, detail = row.split(':').getOrNull(1)?.takeIf { it.isNotBlank() })
                row.startsWith("osm:") -> {
                    val ref = row.removePrefix("osm:")
                    val type = when (ref.firstOrNull()) { 'n' -> "node"; 'w' -> "way"; 'r' -> "relation"; else -> null }
                    val num = ref.drop(1).takeIf { n -> n.isNotEmpty() && n.all { it.isDigit() } }
                    PlaceOrigin(Kind.OSM, detail = ref, url = if (type != null && num != null) "https://www.openstreetmap.org/$type/$num" else null)
                }
                else -> PlaceOrigin(Kind.OVERTURE)
            }
        }
    }
}

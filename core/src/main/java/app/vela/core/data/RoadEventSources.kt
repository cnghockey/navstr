package app.vela.core.data

import app.vela.core.model.LatLng
import app.vela.core.nav.RouteProjection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Where the road works and closures outside the Quebec ministry's network come from: agencies and
 * cities that publish them with no key, our copies of Ontario's, whose agency asks for one, and of
 * some others ([COPY]), and New York State's for a driver who has a login ([newYork]). A route picks the sources whose area it enters,
 * from its start to its end, so a drive to another country has that country's file before the
 * border. The files are whole, so the agency sees an address on the internet and no position;
 * Germany's come one motorway at a time, so its server also sees which motorways were asked for.
 */
object RoadEventSources {
    /** A box in degrees. Coarser than the border: a file too many costs a download, and an event
     *  counts only on the route's own line. */
    data class Area(val south: Double, val west: Double, val north: Double, val east: Double) {
        operator fun contains(p: LatLng): Boolean = p.lat in south..north && p.lng in west..east
    }

    /** One agency's files: [urls] are fetched together, and [parse] reads them in that order.
     *  [login] is the Authorization header of an agency that asks for one. [extra] is a file that adds
     *  to the others and is not needed: it is read last, as "" when it does not come. [conditions]: the
     *  file is about the state of the roads, which a driver wants to know before the start too. */
    class Source(
        val id: String, val areas: List<Area>, val ttlMs: Long, val urls: List<String>, val login: String? = null, val extra: String? = null,
        val conditions: Boolean = false,
        val parse: (List<String>) -> List<RoadEvent>,
    )

    /** New York State's file, with the name and the password its DOT gave the driver. */
    fun newYork(name: String, password: String): Source = Source(
        "new-york", listOf(Area(40.49, -79.77, 45.02, -71.85)), 10 * MIN, listOf("https://nysdot.carsprogram.org/carsapi_v1/api/wzdx"),
        login = Credentials.basic(name, password, Charsets.UTF_8),
    ) { RoadEventFeeds.parseWzdx(it[0]) }

    private const val MIN = 60_000L

    private fun wzdx(id: String, url: String, vararg areas: Area, inWords: Boolean = false) =
        Source(id, areas.toList(), 30 * MIN, listOf(url)) { RoadEventFeeds.parseWzdx(it[0], inWords) }

    /** The outlines behind the city's own map of closed streets. Only the shape and the permit's id are
     *  asked for: the whole record also names the people who handled the permit. */
    private const val MONTREAL_ZONES = "https://api.montreal.ca/api/it-platforms/geomatic/wfs-maps/montreal/ows?service=WFS&version=2.0.0" +
        "&request=GetFeature&typeName=montreal:entraves-polygonales&propertyName=geom,id&srsName=EPSG:4326&outputFormat=application/json"

    /** Our copies of the city's two files, renewed every hour. The city's own address leads to Google's
     *  storage: with "hide my IP from Google" on that goes through Tor, and it turns many exits away. */
    private const val MONTREAL_COPY = "https://cnghockey.github.io/road-data/montreal-"

    /** Our copies of files a phone should not ask for: Georgia's and Omaha's addresses have an access
     *  key in them, and Austin's file is 6 MB. */
    private const val COPY = "https://cnghockey.github.io/road-data/"

    /** Its border with Alberta follows the mountains, so both areas do, in steps. */
    private val BRITISH_COLUMBIA = listOf(
        Area(48.2, -139.1, 60.01, -120.0), Area(48.99, -120.0, 49.7, -114.05), Area(49.7, -120.0, 50.9, -114.6),
        Area(50.9, -120.0, 52.25, -115.6), Area(52.25, -120.0, 53.9, -117.2),
    )
    private const val DRIVEBC = "https://api.open511.gov.bc.ca/events?format=json&limit=500"

    val ALL: List<Source> = listOf(
        // Canada
        Source(
            "montreal", listOf(Area(45.40, -73.98, 45.71, -73.47)), 60 * MIN,
            listOf(
                MONTREAL_COPY + "works.csv",
                MONTREAL_COPY + "impacts.csv",
            ),
            extra = MONTREAL_ZONES,
        ) { RoadEventFeeds.parseMontreal(it[0], it[1], it[2]) },
        wzdx("quebec-city", "https://quebec.gewi.com/wzdx/pull", Area(46.73, -71.55, 46.98, -71.13)),
        // Ontario gives its file only with a developer key, and ten requests a minute for all who use
        // that key. So a job reads it with ours every 10 minutes and publishes this copy.
        Source(
            "ontario", listOf(Area(41.6, -95.2, 56.9, -74.3)), 10 * MIN,
            listOf("https://cnghockey.github.io/road-data/ontario.json"),
        ) { RoadEventFeeds.parseOntario(it[0]) },
        Source(
            "ottawa", listOf(Area(44.96, -76.36, 45.54, -75.24)), 10 * MIN,
            listOf("https://traffic.ottawa.ca/map/service/events?accept-language=en"),
        ) { RoadEventFeeds.parseOttawa(it[0]) },
        Source(
            "toronto", listOf(Area(43.58, -79.64, 43.86, -79.11)), 120 * MIN, // 2 MB, and the city does not compress it
            listOf("https://secure.toronto.ca/opendata/cart/road_restrictions/v3?format=json"),
        ) { RoadEventFeeds.parseToronto(it[0]) },
        Source(
            "british-columbia", BRITISH_COLUMBIA, 15 * MIN,
            listOf("$DRIVEBC&event_type=CONSTRUCTION,INCIDENT,SPECIAL_EVENT,WEATHER_CONDITION"),
        ) { RoadEventFeeds.parseOpen511(it[0]) },
        // On its own: DriveBC gives 500 records at most, which a storm could fill, and it answers
        // with an error when there is none of a kind, as in summer. That must not cost the closures.
        Source(
            "british-columbia-conditions", BRITISH_COLUMBIA, 30 * MIN, listOf("$DRIVEBC&event_type=ROAD_CONDITION"), conditions = true,
        ) { RoadEventFeeds.parseOpen511(it[0]) },
        wzdx(
            "alberta", "https://511.alberta.ca/api/wzdx", inWords = true, areas = arrayOf(
                Area(48.99, -114.75, 49.7, -109.99), Area(49.7, -115.65, 50.9, -109.99), Area(50.9, -117.35, 52.25, -109.99),
                Area(52.25, -118.75, 53.0, -109.99), Area(53.0, -120.01, 60.01, -109.99),
            ),
        ),
        wzdx(
            "new-brunswick", "https://511.gnb.ca/api/wzdx", inWords = true, areas = arrayOf(
                Area(44.55, -67.5, 45.1, -66.25), Area(45.1, -67.5, 45.6, -64.7), Area(45.6, -67.9, 47.1, -63.77), Area(47.0, -69.06, 48.08, -64.4),
            ),
        ),
        wzdx(
            "nova-scotia", "https://511.novascotia.ca/api/wzdx", inWords = true, areas = arrayOf(
                Area(43.35, -66.45, 44.85, -62.0), Area(44.85, -65.3, 45.5, -61.0), Area(45.5, -64.6, 46.0, -61.0), Area(45.2, -61.6, 47.1, -59.6),
            ),
        ),
        // United States
        Source(
            "ny-thruway", listOf(Area(40.8, -79.1, 43.3, -73.3)), 10 * MIN,
            listOf("https://www.thruway.ny.gov/xml/netdata/events.xml"),
        ) { RoadEventFeeds.parseThruway(it[0]) },
        wzdx(
            "vt-nh-me", "https://api.dx.ne-compass.com/wzdx-latest/",
            Area(42.72, -73.44, 45.02, -71.46), Area(42.69, -72.56, 45.02, -70.60), Area(45.0, -71.51, 45.31, -70.95), Area(42.97, -71.09, 47.46, -66.94),
        ),
        // Maricopa County's file also has the works of the state's highways, all over Arizona.
        wzdx("arizona", "https://wzdxapi.aztech.org/construction", Area(31.33, -114.82, 37.01, -109.04)),
        wzdx("austin", "${COPY}austin.json", Area(30.09, -97.97, 30.53, -97.55)),
        wzdx("delaware", "https://wzdx.e-dot.com/del_dot_feed_wzdx_v4.1.geojson", Area(38.45, -75.79, 39.84, -75.04)),
        wzdx("florida", "https://api.depot.fdot.gov/wzdx-latest", Area(24.39, -87.64, 31.01, -79.97)),
        wzdx("georgia", "${COPY}georgia.json", Area(30.35, -85.61, 35.01, -80.83)),
        // Work zones seen by cameras in cars, a new list each week.
        wzdx("hawaii", "https://ai.blyncsy.io/wzdx/hidot/feed", Area(18.90, -160.26, 22.24, -154.80)),
        wzdx("idaho", "https://511.idaho.gov/api/wzdx", Area(41.98, -117.25, 49.01, -111.04)),
        wzdx("indiana", "https://in.carsprogram.org/carsapi_v1/api/wzdx", Area(37.77, -88.10, 41.77, -84.78)),
        wzdx("iowa", "https://iowa-atms.cloud-q-free.com/api/rest/dataprism/wzdx/wzdxfeed", Area(40.37, -96.64, 43.51, -90.14)),
        wzdx("kansas", "https://ks.carsprogram.org/carsapi_v1/api/wzdx", Area(36.99, -102.06, 40.01, -94.58)),
        wzdx("kentucky", "https://storage.googleapis.com/kytc-its-2020-openrecords/public/feeds/WZDx/kytc_wzdx_v4.1.geojson", Area(36.49, -89.58, 39.15, -81.96)),
        wzdx("maryland", "https://filter.ritis.org/wzdx_v4.1/mdot.geojson", Area(37.88, -79.49, 39.73, -75.04)),
        wzdx("minnesota", "https://mn.carsprogram.org/carsapi_v1/api/wzdx", Area(43.49, -97.24, 49.39, -89.48)),
        wzdx("mississippi", "https://api.mdottraffic.com/prod/v3/data/wzdx", Area(30.17, -91.66, 35.01, -88.09)),
        wzdx("missouri", "https://traveler.modot.org/timconfig/feed/desktop/mo_wzdx.json", Area(35.99, -95.78, 40.62, -89.09)),
        wzdx("north-dakota", "https://travelfiles.dot.nd.gov/geojson_nc/wzdx_geojson.json", Area(45.93, -104.05, 49.01, -96.55)),
        wzdx("omaha", "${COPY}omaha.json", Area(41.17, -96.30, 41.40, -95.86)),
        wzdx("south-dakota", "https://sd.cdn.iteris-atis.com/wzdx/sd_wzdx_v1.geojson", Area(42.47, -104.06, 45.95, -96.43)),
        wzdx("washington", "https://wzdx.wsdot.wa.gov/api/v4/WorkZoneFeed", Area(45.54, -124.85, 49.01, -116.91)),
        wzdx("wisconsin", "https://511wi.gov/api/wzdx", Area(42.49, -92.89, 47.09, -86.80)),
        // Europe (Germany is [motorway])
        Source(
            "france", listOf(Area(42.3, -5.2, 51.1, 8.25)), 15 * MIN,
            listOf("https://tipi.bison-fute.gouv.fr/bison-fute-ouvert/publicationsDIR/Evenementiel-DIR/grt/RRN/content.xml"),
        ) { RoadEventFeeds.parseDatexFrance(it[0]) },
    )

    val GERMANY = Area(47.27, 5.86, 55.06, 15.05)
    private const val AUTOBAHN = "https://verkehr.autobahn.de/o/autobahn/"

    /** At most this many motorways are asked for, in the order the route takes them. */
    const val MAX_MOTORWAYS = 12
    private const val ROAD_SAMPLE_M = 500.0
    private val MOTORWAY = Regex("A\\d{1,3}")

    private fun motorway(ref: String) =
        Source("germany-$ref", listOf(GERMANY), 30 * MIN, listOf("$AUTOBAHN$ref/services/roadworks", "$AUTOBAHN$ref/services/closure")) { files ->
            files.flatMap { RoadEventFeeds.parseAutobahn(it) }
        }

    /** The sources a drive along [route] needs. [roadAt] tells the road's name and number at a
     *  distance along it, for the motorways to ask Germany about. [own] are the driver's own, by login. */
    fun forRoute(route: List<LatLng>, roadAt: (Double) -> Pair<String?, String?>, own: List<Source> = emptyList()): List<Source> {
        val out = (ALL + own).filter { s -> route.any { p -> s.areas.any { p in it } } }.toMutableList()
        if (route.size < 2 || route.none { it in GERMANY }) return out
        val cum = RouteProjection.cumulative(route)
        val refs = LinkedHashSet<String>()
        var next = 0.0
        for (i in route.indices) {
            if (cum[i] < next || route[i] !in GERMANY) continue
            next = cum[i] + ROAD_SAMPLE_M
            val (name, ref) = roadAt(cum[i])
            refs += (RoadNames.numbers(ref) + RoadNames.numbers(name)).filter { MOTORWAY.matches(it) }
        }
        return out + refs.take(MAX_MOTORWAYS).map { motorway(it) }
    }

    /** The sources that tell the state of the roads [route] takes. */
    fun conditionsFor(route: List<LatLng>): List<Source> = ALL.filter { s -> s.conditions && route.any { p -> s.areas.any { p in it } } }

    // --- loading -------------------------------------------------------------------------------

    private class Held(val atMs: Long, val events: List<RoadEvent>)
    private val held = ConcurrentHashMap<String, Held>()
    private val reading = Any()

    /** What [load] has: the events of every source that answered now or before, and the sources
     *  that did not answer this time. */
    class Loaded(val events: List<RoadEvent>, val missed: List<String>)

    /** No agency's file is near this; more is not one of them. */
    private const val MAX_BYTES = 12L * 1024 * 1024

    /** An [Source.extra] file does not hold up the others for longer than this. */
    private const val EXTRA_MAX_S = 10L

    @Volatile private var client: OkHttpClient? = null
    private fun client(base: OkHttpClient): OkHttpClient =
        client ?: base.newBuilder().callTimeout(45, TimeUnit.SECONDS).connectTimeout(8, TimeUnit.SECONDS).build().also { client = it }

    private fun request(s: Source, url: String): Request =
        Request.Builder().url(url).header("User-Agent", app.vela.core.VelaConfig.VELA_UA).apply { s.login?.let { header("Authorization", it) } }.build()

    /** Whether an agency takes a key. */
    enum class KeyCheck { ACCEPTED, REFUSED, NO_ANSWER }

    /** Blocking: ask [source] once for its file, to tell the driver about the key it was made with. */
    fun check(http: OkHttpClient, source: Source): KeyCheck = runCatching {
        client(http).newCall(request(source, source.urls.first())).execute().use { resp ->
            when {
                resp.code in setOf(400, 401, 403) -> KeyCheck.REFUSED
                resp.isSuccessful && resp.body.source().run { request(1); buffer.size > 0 && buffer[0].toInt().toChar() in "[{" } -> KeyCheck.ACCEPTED
                else -> KeyCheck.NO_ANSWER
            }
        }
    }.getOrDefault(KeyCheck.NO_ANSWER)

    private fun download(http: OkHttpClient, s: Source, url: String, maxS: Long = 45): String? = runCatching {
        client(http).newCall(request(s, url)).apply { timeout().timeout(maxS, TimeUnit.SECONDS) }.execute().use { resp ->
            val src = resp.body.source()
            if (!resp.isSuccessful || src.request(MAX_BYTES + 1)) return@use null
            // A web page in place of the file is an outage, not an empty list.
            src.buffer.readUtf8().takeUnless { it.trimStart().take(14).lowercase().let { h -> h.startsWith("<!doctype html") || h.startsWith("<html") } }
        }
    }.getOrNull()

    /** The events of [sources], fetched side by side, each file at most as often as its TTL. A
     *  source that does not answer keeps the file already held: an old closure list beats none. */
    suspend fun load(http: OkHttpClient, sources: List<Source>, nowMs: Long = System.currentTimeMillis()): Loaded = coroutineScope {
        val missed = sources.map { s ->
            async(Dispatchers.IO) {
                val old = held[s.id]
                if (old != null && nowMs - old.atMs in 0 until s.ttlMs) return@async null
                val extra = s.extra?.let { u -> async(Dispatchers.IO) { download(http, s, u, maxS = EXTRA_MAX_S).orEmpty() } }
                val needed = s.urls.map { u -> async(Dispatchers.IO) { download(http, s, u) } }.awaitAll()
                if (needed.any { it == null }) return@async s.id
                val files = needed + listOfNotNull(extra?.await())
                // One file at a time: a state's is a few MB of text, and several times that when read.
                val events = synchronized(reading) { runCatching { s.parse(files.filterNotNull()) }.getOrNull() } ?: return@async s.id
                held[s.id] = Held(nowMs, events.filter { it.untilMs == null || it.untilMs >= nowMs })
                null
            }
        }.awaitAll().filterNotNull()
        Loaded(sources.flatMap { held[it.id]?.events.orEmpty() }, missed)
    }
}

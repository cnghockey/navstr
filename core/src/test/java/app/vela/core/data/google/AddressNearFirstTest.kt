package app.vela.core.data.google

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import app.vela.core.config.CalibrationStore
import app.vela.core.config.JsTransforms
import app.vela.core.config.TuneOverride
import app.vela.core.data.PhotonGeocoder.Street
import app.vela.core.data.RouteEngine
import app.vela.core.diag.DiagLog
import app.vela.core.model.LatLng
import app.vela.core.model.Place
import app.vela.core.model.Route
import app.vela.core.model.TravelMode
import app.vela.core.util.AddressQuery
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/** A house address typed without its town, with the map over Davis (AddressNearFirst). */
class AddressNearFirstTest {
    private val davis = LatLng(38.5449, -121.7405)
    private val dixon = LatLng(38.4455, -121.8233)
    private val sacramento = LatLng(38.5816, -121.4944)
    private val seattle = LatLng(47.6062, -122.3321)

    private fun p(name: String, town: String, at: LatLng) = Place(id = "$name, $town", name = name, address = town, location = at)
    private fun order(query: String, vararg rows: Place) = AddressNearFirst.order(query, rows.toList(), davis).map { it.address }

    @Before @After fun reset() {
        SessionHeal.clear()
        SearchRefusal.clear()
        TuneOverride.reader = null
    }

    @Test fun `the near house leads, and the far ones go by distance`() {
        val rows = arrayOf(p("718 Linden Avenue", "Seattle, WA", seattle), p("718 Linden Street", "Sacramento, CA", sacramento), p("718 Linden Lane", "Davis, CA", davis))
        assertEquals(listOf("Davis, CA", "Sacramento, CA", "Seattle, WA"), order("718 linden", *rows))
        // Still being typed, and with another kind of street than the near one has.
        assertEquals("Davis, CA", order("718 lind", *rows).first())
        assertEquals("Davis, CA", order("718 linden ave", *rows).first())
    }

    @Test fun `a town typed after the street leads wherever it is`() {
        val rows = arrayOf(p("718 Linden Lane", "Davis, CA", davis), p("718 Linden Avenue", "Seattle, WA", seattle))
        for (q in listOf("718 linden seattle", "718 linden ave, seattle, wa", "718 linden seat")) assertEquals(q, "Seattle, WA", order(q, *rows).first())
    }

    @Test fun `near houses keep Google's order, the whole street as typed ahead`() {
        val rows = arrayOf(p("1451 East Covell Boulevard", "east", davis), p("1451 West Covell Boulevard", "west", davis), p("1451 Covell Place", "place", davis))
        assertEquals(listOf("east", "west", "place"), order("1451 covell", *rows))
        assertEquals("west", order("1451 w covell blvd", *rows).first())
    }

    @Test fun `a house is missing when no row is it near the view`() {
        val far = listOf(p("718 Linden Avenue", "Seattle, WA", seattle), p("718 Linden Street", "Sacramento, CA", sacramento))
        assertTrue(AddressNearFirst.missing("718 linden", far, davis))
        assertFalse(AddressNearFirst.missing("718 linden", far + p("718 Linden Lane", "Davis, CA", davis), davis))
        assertFalse("half typed", AddressNearFirst.missing("718 lind", listOf(p("718 Linden Lane", "Davis, CA", davis)), davis))
        assertFalse("too short to look up", AddressNearFirst.missing("718 li", far, davis))
        assertFalse("a number is no street", AddressNearFirst.missing("718 5th st", far, davis))
        // A neighbor's number is not the house.
        assertTrue(AddressNearFirst.missing("718 linden", listOf(p("7180 Linden Lane", "Davis, CA", davis)), davis))
    }

    @Test fun `the number is asked for on the two nearest streets of that name`() {
        val streets = listOf(Street("North Elm Street", "Davis"), Street("Linden Lane", "Davis"), Street("Old Linden Way", null), Street("Linden Court", "Dixon"))
        assertEquals(listOf("718 Linden Lane, Davis", "718 Old Linden Way"), AddressNearFirst.questions("718 linden", streets))
        assertEquals(emptyList<String>(), AddressNearFirst.questions("718 linden", emptyList()))
        // The very word typed goes before a nearer street that only begins so.
        val elms = listOf(Street("Elmwood Drive", "Davis"), Street("Elmira Court", "Davis"), Street("Elm Lane", "Davis"))
        assertEquals(listOf("530 Elm Lane, Davis", "530 Elmwood Drive, Davis"), AddressNearFirst.questions("530 elm", elms))
    }

    @Test fun `French addresses are looked for by the street's own name, with or without accents`() {
        assertEquals(listOf("montagne"), AddressQuery.streetName("12 rue de la Montagne"))
        assertEquals(listOf("gauchetiere"), AddressQuery.streetName("12 De La Gauchetière"))
        assertEquals(listOf("rome"), AddressQuery.streetName("12 boul. de Rome"))
        assertTrue(AddressQuery.begins("12 gauchet", "12 Rue De La Gauchetière", "Montréal, QC"))
        assertFalse(AddressQuery.begins("12 rue de la montagne", "12 Rue de la Commune", "Montréal, QC"))
    }

    /** Google answers with a house in Seattle, whatever is asked, unless the street is given in full. */
    private val asked = CopyOnWriteArrayList<String>()
    private val streets = """{"features":[
        {"geometry":{"coordinates":[-121.7500,38.5500]},"properties":{"name":"Linden Path","city":"Davis","osm_key":"highway","osm_value":"footway"}},
        {"geometry":{"coordinates":[-121.7600,38.5500]},"properties":{"name":"Linden Lane","city":"Davis","osm_key":"highway","osm_value":"residential"}},
        {"geometry":{"coordinates":[-121.7601,38.5501]},"properties":{"name":"Linden Lane","city":"Davis","osm_key":"highway","osm_value":"residential"}}]}"""

    private fun row(name: String, town: String, at: LatLng) =
        "[" + "null,".repeat(22) + """[[\"$name, $town\"],[\"$name\"],[\"$town\"],0,0,null,null,null,null,null,null,[null,null,${at.lat},${at.lng}]]]"""

    private fun source(photon: Int = 200): GoogleMapsDataSource {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val r = chain.request()
            val q = r.url.queryParameter("q").orEmpty()
            val body = when {
                r.url.host == "photon.komoot.io" -> { asked += "streets: $q"; streets }
                r.url.encodedPath == "/s" -> {
                    asked += q
                    val rows = if ("Lane" in q) row("718 Linden Lane", "Davis, CA", LatLng(38.5502, -121.7602)) else row("718 Linden Avenue", "Seattle, WA", seattle)
                    """{"c":0,"d":")]}'\n[[\"q\",[$rows]]]"}/*""*/"""
                }
                else -> ""
            }
            Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(if (r.url.host == "photon.komoot.io") photon else 200).message("").body(body.toResponseBody()).build()
        }.build()
        val ctx = context()
        val store = CalibrationStore(ctx, http)
        return GoogleMapsDataSource(http, GoogleSession(http, store), store, JsTransforms(store), DiagLog(ctx), noEngine)
    }

    @Test fun `the house near the view is found by asking for its whole street`() {
        val r = runBlocking { source().suggest("718 linden", davis, 40_000.0) }
        assertEquals(listOf("718 linden", "streets: linden", "718 Linden Lane, Davis"), asked)
        assertEquals(listOf("718 Linden Lane", "718 Linden Avenue"), r.places.map { it.name })
    }

    @Test fun `nothing more is asked when the open map fails, for a name, and over a whole country`() {
        assertEquals(listOf("718 Linden Avenue"), runBlocking { source(photon = 503).suggest("718 linden", davis, 40_000.0) }.places.map { it.name })
        assertEquals(listOf("718 linden", "streets: linden"), asked)
        asked.clear()
        runBlocking { source().suggest("linden cafe", davis, 40_000.0) }
        runBlocking { source().suggest("718 linden", davis, 400_000.0) }
        assertEquals(listOf("linden cafe", "718 linden"), asked)
    }

    private fun context(): Context {
        val dir = kotlin.io.path.createTempDirectory("vela-address").toFile().apply { deleteOnExit() }
        val prefs = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java, SharedPreferences.Editor::class.java)) { proxy, m, args ->
            when (m.name) {
                "edit", "putBoolean", "putString", "putInt", "putLong", "putFloat", "putStringSet", "remove", "clear" -> proxy
                "commit", "equals", "contains" -> false
                "getBoolean", "getString", "getInt", "getLong", "getFloat", "getStringSet" -> args?.getOrNull(1)
                "getAll" -> emptyMap<String, Any>()
                "hashCode" -> 0
                else -> null
            }
        } as SharedPreferences
        return object : ContextWrapper(null) {
            override fun getFilesDir() = dir
            override fun getCacheDir() = dir
            override fun getSharedPreferences(name: String?, mode: Int) = prefs
        }
    }

    private val noEngine = object : RouteEngine {
        override fun isReady(mode: TravelMode) = false
        override fun route(origin: LatLng, destination: LatLng, mode: TravelMode, avoidTolls: Boolean, avoidHighways: Boolean, avoidFerries: Boolean, departBearingDeg: Double?, maxMs: Long?) = emptyList<Route>()
    }
}

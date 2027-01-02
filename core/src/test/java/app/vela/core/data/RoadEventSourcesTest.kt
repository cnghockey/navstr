package app.vela.core.data

import app.vela.core.model.LatLng
import app.vela.core.model.Maneuver
import app.vela.core.model.ManeuverType
import app.vela.core.model.Route
import app.vela.core.model.RouteLeg
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import okio.buffer

class RoadEventSourcesTest {
    private companion object {
        /** [RoadEventSources] keeps the first client it is given, so the tests share one. */
        @Volatile var answer: (String) -> Pair<Int, String> = { 404 to "" }
        val http: OkHttpClient = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val (code, body) = answer(chain.request().url.run { encodedPath + (encodedQuery?.let { "?$it" } ?: "") })
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("")
                .body(body.toResponseBody("text/plain".toMediaType())).build()
        }).build()
    }

    @Before fun `the list the app ships with`() {
        RoadEventSources.places = RoadPlaces.parse(File("../app/src/main/assets/places.json").readText())!!.sources
    }

    private fun ids(vararg p: LatLng, roadAt: (Double) -> Pair<String?, String?> = { null to null }) =
        RoadEventSources.forRoute(p.toList(), roadAt).map { it.id }.toSet()

    @Test fun `a drive asks for every area on the way, from its start to its end`() {
        // Ottawa to New York: Vermont's box is not entered.
        val out = ids(LatLng(45.42, -75.69), LatLng(44.7, -75.5), LatLng(43.05, -76.15), LatLng(42.65, -73.75), LatLng(40.85, -73.9))
        assertEquals(setOf("ontario", "ottawa", "ny-thruway"), out)
    }

    @Test fun `the places added from the US list are asked for where they are`() {
        assertEquals(setOf("arizona"), ids(LatLng(33.45, -112.07), LatLng(32.22, -110.97))) // Phoenix to Tucson
        assertEquals(setOf("austin"), ids(LatLng(30.27, -97.74), LatLng(30.20, -97.67)))
        assertEquals(setOf("georgia"), ids(LatLng(33.75, -84.39), LatLng(32.08, -81.10)))
        assertEquals(setOf("hawaii"), ids(LatLng(21.31, -157.86), LatLng(21.40, -157.74)))
        assertEquals(setOf("omaha", "iowa"), ids(LatLng(41.26, -95.93), LatLng(41.26, -96.18)))
    }

    @Test fun `each province is asked on its own side of the border`() {
        assertEquals(setOf("alberta"), ids(LatLng(51.05, -114.07), LatLng(51.18, -115.57))) // Calgary to Banff
        assertEquals(setOf("british-columbia", "british-columbia-conditions"), ids(LatLng(49.28, -123.12), LatLng(49.89, -119.49), LatLng(49.50, -115.77))) // Vancouver, Kelowna, Cranbrook
        assertEquals(setOf("new-brunswick"), ids(LatLng(46.09, -64.78), LatLng(45.96, -66.64))) // Moncton to Fredericton
        assertEquals(setOf("nova-scotia"), ids(LatLng(44.65, -63.60), LatLng(44.38, -64.52)))
        assertEquals(setOf("nova-scotia"), ids(LatLng(45.58, -62.65), LatLng(46.14, -60.19))) // to Cape Breton
        assertEquals("Bangor", setOf("vt-nh-me"), ids(LatLng(43.66, -70.26), LatLng(44.80, -68.77)))
        assertEquals("Rimouski", emptySet<String>(), ids(LatLng(47.83, -69.54), LatLng(48.45, -68.52)))
    }

    @Test fun `a place no source covers asks nobody`() {
        assertTrue(ids(LatLng(38.54, -121.74), LatLng(38.58, -121.49)).isEmpty())
    }

    @Test fun `Germany is asked about the motorways on the route, once each`() {
        val route = (0..100).map { LatLng(48.2 + it * 0.02, 11.5) }
        val out = ids(*route.toTypedArray()) { m -> if (m < 100_000) null to "A 9; E 45" else if (m < 150_000) "A 73" to null else "Hauptstraße" to "B 2" }
        assertEquals(setOf("germany-A9", "germany-A73"), out)
    }

    @Test fun `the road along a route follows the turns and their name changes`() {
        fun turn(road: String?, ref: String?, m: Double) = Maneuver(ManeuverType.CONTINUE, "", LatLng(0.0, 0.0), m, 0.0, road = road, ref = ref)
        val route = Route(
            listOf(LatLng(0.0, 0.0), LatLng(0.0, 0.1)),
            listOf(RouteLeg(3000.0, 0.0, null, listOf(turn("Bank Street", null, 1000.0), turn(null, "I 87", 2000.0)))), 3000.0, 0.0, null,
        )
        val at = RoadNames.along(route, 3000.0)
        assertEquals("Bank Street" to null, at(500.0))
        assertEquals(null to "I 87", at(1500.0))
        assertEquals(null to "I 87", at(2990.0))
    }

    @Test fun `street names compare without their type, accents or side`() {
        assertEquals(true, RoadNames.same("Bank", "Bank Street", null))
        assertEquals(true, RoadNames.same("ST-LAURENT, BOUL", "Boulevard Saint-Laurent", null))
        assertEquals(true, RoadNames.same("Longpré", "Rue Longpre", null))
        assertEquals(false, RoadNames.same("Bank", "Bronson Avenue", null))
        assertEquals(true, RoadNames.same("Deerfoot Trl", "Deerfoot Trail SE", "2"))
        assertEquals(false, RoadNames.same("Glenmore Trl", "Deerfoot Trail SE", "2"))
        assertEquals(true, RoadNames.same("HWY 417", "Trans-Canada Highway", "ON 417"))
        assertEquals(true, RoadNames.same("William R Allen Rd N", "Allen Road", null))
        assertEquals(false, RoadNames.same("BENTON BLVD", "George Brett Super Highway", "I 70; US 40"))
        assertNull(RoadNames.same("Bank", null, null))
    }

    @Test fun `numbered roads compare by number`() {
        assertEquals(true, RoadNames.same("N0024", null, "N 24"))
        assertEquals(true, RoadNames.same("I-87", "New York State Thruway", "I 87"))
        assertEquals(false, RoadNames.same("N0024", null, "N 124"))
        assertEquals(false, RoadNames.same("I-87", null, "I 90"))
        assertNull(RoadNames.same("I-87", "Main Street", null))
        assertEquals(true, RoadNames.same("IS 70", null, "I 70"))
        assertEquals(true, RoadNames.same("005", null, "I 5"))
        assertEquals(true, RoadNames.same("94BE", null, "I 94"))
        assertEquals(true, RoadNames.same("WIS 57 SB", null, "WI 57"))
        assertEquals(false, RoadNames.same("US 57", null, "WI 57"))
    }

    @Test fun `the street beside a highway is not the highway`() {
        for (s in listOf("I - 70 DRIVE", "I-70 DR SE", "OLD US 40", "CRD OLD US 40", "OR 70", "RTF TO IS70E", "I-15-BL"))
            assertEquals(s, false, RoadNames.same(s, "Eisenhower Highway", "I 70; US 40; I 15"))
        assertEquals(true, RoadNames.same(listOf("US 40", "IS 70"), null, "I 70"))
        assertEquals(false, RoadNames.same(listOf("I-70 DR SE", "OR 70"), null, "I 70"))
        assertNull(RoadNames.same(listOf("I-70 DR SE", "IS 70"), null, null))
    }

    @Test fun `a source that fails keeps the file held and is named as missed`() = runBlocking {
        val calls = AtomicInteger(); var ok = true
        answer = { calls.incrementAndGet(); if (ok) 200 to "file" else 503 to "down" }
        val e = RoadEvent(RoadEventKind.WORK, listOf(LatLng(1.0, 1.0)))
        val s = RoadEventSources.Source("test-held", emptyList(), 1000L, listOf("https://a.invalid/1", "https://a.invalid/2")) {
            assertEquals(listOf("file", "file"), it); listOf(e)
        }
        val first = RoadEventSources.load(http, listOf(s), nowMs = 0)
        assertEquals(listOf(e) to emptyList<String>(), first.events to first.missed)
        RoadEventSources.load(http, listOf(s), nowMs = 999)
        assertEquals("inside its TTL the file is not asked for again", 2, calls.get())
        ok = false
        val later = RoadEventSources.load(http, listOf(s), nowMs = 1000)
        assertEquals(listOf(e) to listOf("test-held"), later.events to later.missed)
        assertFalse(RoadEventSources.ALL.groupBy { it.id }.any { it.value.size > 1 })
    }

    @Test fun `an extra file that does not come is read as empty and holds nothing back`() = runBlocking {
        var down = false
        answer = { path -> if ("extra" !in path) 200 to "file" else if (down) 503 to "" else 200 to "zones" }
        val read = ArrayList<List<String>>()
        fun source(id: String) = RoadEventSources.Source(id, emptyList(), 1000L, listOf("https://a.invalid/1"), extra = "https://a.invalid/extra") { read += it; emptyList() }
        assertTrue(RoadEventSources.load(http, listOf(source("test-extra-up")), nowMs = 0).missed.isEmpty())
        down = true
        assertTrue(RoadEventSources.load(http, listOf(source("test-extra-down")), nowMs = 0).missed.isEmpty())
        assertEquals(listOf(listOf("file", "zones"), listOf("file", "")), read)
    }

    @Test fun `Montreal's zones are asked for without the names of the people on the permit`() {
        val zones = RoadEventSources.ALL.single { it.id == "montreal" }.extra!!
        assertTrue("propertyName=geom,id&" in zones)
    }

    @Test fun `Montreal's files are our copies, for the city keeps its own on Google's storage`() {
        val urls = RoadEventSources.ALL.single { it.id == "montreal" }.urls
        assertEquals(listOf("works", "impacts").map { "https://cnghockey.github.io/road-data/montreal-$it.csv" }, urls)
    }

    @Test fun `Ontario is asked for everyone, New York State only with the driver's login`() {
        val kingston = listOf(LatLng(44.26, -76.55), LatLng(44.28, -76.45))
        val plattsburgh = listOf(LatLng(44.70, -73.52), LatLng(44.60, -73.50))
        val own = listOf(RoadEventSources.newYork("driver", "pass"))
        fun ids(r: List<LatLng>, k: List<RoadEventSources.Source> = emptyList()) = RoadEventSources.forRoute(r, { null to null }, k).map { it.id }
        assertEquals(listOf("ontario"), ids(kingston))
        assertTrue(ids(plattsburgh).isEmpty())
        assertEquals(listOf("new-york"), ids(plattsburgh, own))
        assertTrue(ids(listOf(LatLng(45.51, -73.55), LatLng(46.81, -71.21)), own).none { it == "ontario" || it == "new-york" })
    }

    @Test fun `only New York State gets a login, and it is not in the address`() {
        val ny = RoadEventSources.newYork("driver", "pass")
        assertEquals("Basic ZHJpdmVyOnBhc3M=", ny.login)
        assertFalse("pass" in ny.urls.single())
        assertTrue("no other agency gets a login", RoadEventSources.ALL.all { it.login == null })
        assertTrue("no key in an address", RoadEventSources.ALL.none { s -> s.urls.any { "key=" in it } })
    }

    @Test fun `a place added on this phone is asked for until everyone has it, and only warns`() = runBlocking {
        val reno = listOf(LatLng(39.53, -119.81), LatLng(39.60, -119.20))
        val area = listOf(RoadEventSources.Area(35.0, -120.0, 42.0, -114.0))
        fun mine(link: String) = RoadPlaces.source("mine-1", "Nevada", link, RoadPlaces.Format.WZDX, area, 30, onlyWarns = true)
        fun asked(s: RoadEventSources.Source) = RoadEventSources.forRoute(reno, { null to null }, listOf(s)).map { it.id }
        assertEquals(listOf("mine-1"), asked(mine("https://nevada.invalid/wzdx")))
        assertTrue("everyone has Idaho's", asked(mine("https://511.idaho.gov/api/wzdx")).isEmpty())
        answer = { 200 to """{"features":[{"properties":{"core_details":{"event_type":"work-zone","road_names":["US-50"]},"vehicle_impact":"all-lanes-closed"},"geometry":{"type":"LineString","coordinates":[[-119.81,39.53],[-119.20,39.60]]}}]}""" }
        val e = RoadEventSources.load(http, listOf(mine("https://nevada.invalid/wzdx")), nowMs = 0).events.single()
        assertEquals(RoadEventKind.CLOSURE to true, e.kind to e.onlyWarns)
        val on50: (Double) -> Pair<String?, String?> = { null to "US 50" }
        assertEquals("it warns", 1, RoadEventAlerts.onRoute(reno, listOf(e), 0, on50).size)
        assertTrue("no way around is offered", RoadEventAlerts.closures(reno, listOf(e), 0, on50).isEmpty())
        assertEquals("as it is for a place everyone has", 1, RoadEventAlerts.closures(reno, listOf(e.copy(onlyWarns = false)), 0, on50).size)
    }

    @Test fun `a file that is published compressed is opened`() {
        val packed = okio.Buffer().also { b -> okio.GzipSink(b).buffer().use { it.writeUtf8("<a/>") } }
        fun text(b: okio.Buffer) = RoadEventSources.text(
            Response.Builder().request(okhttp3.Request.Builder().url("https://a.invalid/").build()).protocol(Protocol.HTTP_1_1).code(200).message("")
                .body(b.readByteArray().toResponseBody(null)).build(),
        )
        assertEquals("<a/>", text(packed))
        assertEquals("plain", text(okio.Buffer().writeUtf8("plain")))
        assertEquals("", text(okio.Buffer()))
        assertNull("over 12 MB", text(okio.Buffer().write(ByteArray(12 * 1024 * 1024 + 1))))
    }

    @Test fun `in British Columbia the state of the roads is asked for apart, and its error costs no closure`() = runBlocking {
        val coquihalla = listOf(LatLng(49.38, -121.44), LatLng(50.1, -120.8))
        assertEquals(setOf("british-columbia", "british-columbia-conditions"), ids(*coquihalla.toTypedArray()))
        assertEquals(listOf("british-columbia-conditions"), RoadEventSources.conditionsFor(coquihalla).map { it.id })
        assertTrue(RoadEventSources.conditionsFor(listOf(LatLng(45.5, -73.6), LatLng(46.8, -71.2))).isEmpty())
        // As in summer: no such record, and the server says so with an error.
        answer = { q ->
            if ("ROAD_CONDITION" in q) 500 to "{}"
            else 200 to """{"events":[{"status":"ACTIVE","schedule":{"intervals":["2026-12-31T11:51/"]},"event_type":"INCIDENT","geography":{"type":"Point","coordinates":[-121.0,49.7]},"roads":[{"name":"Highway 5","direction":"BOTH","state":"CLOSED"}]}]}"""
        }
        val got = RoadEventSources.load(http, RoadEventSources.forRoute(coquihalla, { null to null }))
        assertEquals(listOf(RoadEventKind.CLOSURE), got.events.map { it.kind })
        assertEquals(listOf("british-columbia-conditions"), got.missed)
    }
}

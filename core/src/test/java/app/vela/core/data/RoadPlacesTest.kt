package app.vela.core.data

import app.vela.core.model.LatLng
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RoadPlacesTest {
    private fun place(more: String = "", id: String = "nevada", link: String = "https://a.invalid/wzdx", format: String = "wzdx", areas: String = "[[35,-120,42,-114]]") =
        """{"id":"$id","name":"Nevada, United States","link":"$link","format":"$format","areas":$areas$more}"""

    private fun list(vararg p: String) = RoadPlaces.parse("""{"version": 1798860496, "places": [${p.joinToString()}]}""")

    @Test fun `the list in the app has every place, each with an address that needs no key`() {
        val l = RoadPlaces.parse(File("../app/src/main/assets/places.json").readText())!!
        assertTrue(l.version > 1_798_000_000)
        assertTrue("${l.sources.size}", l.sources.size >= 28)
        for (s in l.sources) assertFalse(s.id, FeedLook.hasKey(s.urls.single()))
        assertEquals(listOf("british-columbia-conditions"), l.sources.filter { it.conditions }.map { it.id })
        assertEquals(15 * 60_000L, l.sources.single { it.id == "france" }.ttlMs)
    }

    @Test fun `a place says where it is and how often its file is new`() {
        val s = list(place(""","every":60"""))!!.sources.single()
        assertEquals("Nevada, United States", s.name)
        assertEquals(60 * 60_000L, s.ttlMs)
        assertTrue(LatLng(39.5, -119.8) in s.areas.single())
        assertEquals("never more than every ten minutes", 10 * 60_000L, list(place(""","every":1"""))!!.sources.single().ttlMs)
        assertEquals(30 * 60_000L, list(place())!!.sources.single().ttlMs)
    }

    @Test fun `what this version cannot use is left out, and the others stay`() {
        val bad = arrayOf(
            place(id = "a", format = "datex9"), place(id = "b", link = "http://a.invalid/x"), place(id = "c", areas = "[[42,-120,35,-114]]"), place(id = "d", areas = "[]"),
            """{"id":"e"}""", "7", place(id = "f", areas = "[[1,2,3]]"),
        )
        assertEquals(listOf("nevada"), list(*bad, place(), place())!!.sources.map { it.id })
        assertNull("nothing left is not a list", list(*bad))
        for (t in listOf("", "<html>", "[]", """{"places":[]}""", """{"version":1}""")) assertNull(t, RoadPlaces.parse(t))
    }

    // --- a link the driver pasted ---------------------------------------------------------------

    @Test fun `a link is read as people write it`() {
        assertEquals("https://www.nvroads.com/", FeedLook.link(" www.nvroads.com ").toString())
        assertEquals("https://a.org/x?b=1", FeedLook.link("http://a.org/x?b=1").toString())
        for (t in listOf("", "Nevada", "road works Nevada", "ftp://a.org/x", "https://me:pw@a.org/", "https://localhost/x")) assertNull(t, FeedLook.link(t))
    }

    @Test fun `a key in a link is seen`() {
        for (k in listOf("key", "api_key", "apiKey", "app_key", "token", "access_token", "sig")) assertTrue(k, FeedLook.hasKey("https://a.org/x?format=json&$k=12"))
        for (k in listOf("format", "event_type", "limit", "monkeys")) assertFalse(k, FeedLook.hasKey("https://a.org/x?$k=12"))
    }

    private fun wzdx(n: Int, impact: String = "some-lanes-closed", text: String = "Works") = (1..n).joinToString(prefix = """{"feed_info":{},"features":[""", postfix = "]}") {
        """{"properties":{"core_details":{"event_type":"work-zone","road_names":["US-50"],"description":"$text"},"vehicle_impact":"$impact"},"geometry":{"type":"LineString","coordinates":[[-119.8,39.5],[-119.7,39.6]]}}"""
    }

    @Test fun `a file says what it is, how much is in it, and where it is about`() {
        val f = FeedLook.read("x", wzdx(3)).found!!
        assertEquals(RoadPlaces.Format.WZDX, f.format)
        assertEquals(3 to 3, f.records to f.events.size)
        assertEquals(RoadEventSources.Area(34.5, -124.8, 44.5, -114.8), f.area)
        val words = FeedLook.read("x", wzdx(5, "all-lanes-open", "Lane closure, reduced speed")).found!!
        assertEquals(RoadPlaces.Format.WZDX_WORDS to 5, words.format to words.events.size)
        val quiet = FeedLook.read("x", wzdx(5, "all-lanes-open", "Mowing")).found!!
        assertEquals("five records, and nothing to tell a driver", Triple(RoadPlaces.Format.WZDX, 5, 0), Triple(quiet.format, quiet.records, quiet.events.size))
        val bc = """{"events":[{"status":"ACTIVE","event_type":"INCIDENT","geography":{"type":"Point","coordinates":[-123.1,49.2]}}]}"""
        assertEquals(RoadPlaces.Format.OPEN511, FeedLook.read("x", bc).found!!.format)
        val eu = """<x><sit:situationRecord xsi:type="sit:Accident"><loc:latitude>39.9</loc:latitude><loc:longitude>-3.6</loc:longitude></sit:situationRecord></x>"""
        assertEquals(RoadPlaces.Format.DATEX2, FeedLook.read("x", eu).found!!.format)
    }

    @Test fun `works of a later day are not told as works of now`() {
        val rows = listOf("2026-12-30" to "2027-01-05", "2027-01-04" to "2027-01-09", "2027-01-11" to "2027-01-11").joinToString { (from, to) ->
            """{"properties":{"core_details":{"event_type":"work-zone","road_names":["US-50"]},"vehicle_impact":"some-lanes-closed","start_date":"${from}T08:00:00Z","end_date":"${to}T20:00:00Z"},"geometry":{"type":"LineString","coordinates":[[-119.8,39.5],[-119.7,39.6]]}}"""
        }
        val f = FeedLook.read("x", """{"feed_info":{},"features":[$rows]}""").found!!
        val jan2 = java.time.Instant.parse("2027-01-02T12:00:00Z").toEpochMilli()
        assertEquals(Triple(3, 1, 2), Triple(f.events.size, f.now(jan2), f.later(jan2)))
    }

    @Test fun `what cannot be used says why`() {
        fun problem(body: String) = FeedLook.read("x", body).problem
        assertEquals(FeedLook.Problem.PAGE, problem("<!-- a -->\n<!DOCTYPE html><html></html>"))
        assertEquals(FeedLook.Problem.EMPTY, problem("""{"feed_info":{},"features":[]}"""))
        for (b in listOf("a;b\n1;2", """{"features":[{"properties":{"a":1}}]}""", "<rss/>", "[1]", "")) assertEquals(b, FeedLook.Problem.OTHER_FORMAT, problem(b))
        val grid = """<sit:situationRecord xsi:type="sit:MaintenanceWorks"><gmlLineString srsName="EPSG:31370"><posList>68490.7 163944.5</posList></gmlLineString></sit:situationRecord>"""
        assertEquals(FeedLook.Problem.OTHER_FORMAT, problem(grid))
    }

    @Test fun `behind a page its data file is looked for`() {
        val page = """<a href="/docs/WZDx.json">x</a><a href='http://a.org/datex'>y</a><a href="https://b.org/open511?x=1&amp;y=2">z</a><a href="/about">"""
        assertEquals(
            listOf("https://r.org/api/wzdx", "https://r.org/docs/WZDx.json", "https://b.org/open511?x=1&y=2"),
            FeedLook.others(page, "https://r.org/home?a=1".toHttpUrl()),
        )
    }

    @Test fun `one record in the wrong country does not stretch the area over the ocean`() {
        val points = List(99) { LatLng(39.0 + it / 99.0, -119.0) } + LatLng(0.5, 9.0)
        val a = FeedLook.around(points, 1.0)
        assertTrue("$a", a.south > 37.5 && a.east < -117.0)
    }
}

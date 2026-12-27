package app.vela.core.data

import app.vela.core.data.google.PolylineCodec
import app.vela.core.model.LatLng
import app.vela.core.model.destinationPoint
import app.vela.core.nostr.NostrEvent
import app.vela.core.nostr.NostrRelays
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TripShareTest {
    private val davis = LatLng(38.54491, -121.74052)
    private val cafe = LatLng(38.58157, -121.49440)
    private val home = LatLng(38.56, -121.60)

    @After fun nothingHidden() { HomeShield.store = null }

    private fun hideHome() {
        val standIn = home.destinationPoint(400.0, 90.0)
        HomeShield.store = object : HomeShield.Store {
            override fun places() = listOf(home)
            override fun standIns() = listOf(HomeShield.StandIn(home, standIn))
            override fun keep(all: List<HomeShield.StandIn>) = Unit
        }
    }

    private fun json(s: String): JsonObject = Json.parseToJsonElement(s).jsonObject
    private fun told(at: LatLng?, destination: LatLng? = cafe, state: TripShare.State = TripShare.State.ON) =
        json(TripShare.position(state, at, 1_800_000_059, 12_345.6, destination, "Café des Arts", simulated = false, now = 1_800_000_000))

    /** web/test/seal.test.mjs opens this very text. */
    @Test
    fun thePageReadsWhatThePhoneSeals() {
        val key = ByteArray(16) { (it * 15 + 3).toByte() }
        val trip = TripShare.Trip(key, ByteArray(32) { 7 })
        assertEquals("https://trip.example/#AxIhMD9OXWx7ipmot8bV5A", trip.link("https://trip.example/"))
        assertEquals("92f7f38a6312c0e6b0b3b06af4435421", trip.id)
        val text = """{"s":"on","to":"Café des Arts","at":[38.54491,-121.74052]}"""
        val sealed = "AQIDBAUGBwgJCgsMY0zK6F4K/iPkvk27RTYzap2cS48NmDNl4OhjykAtEZUdbmEqGFtrx2HgncB+TJwzYGqbGLdCp8R8giJPpuQgYSwuNUQVhyDN3LoC"
        assertEquals(sealed, TripShare.seal(key, text, ByteArray(12) { (it + 1).toByte() }))
        assertEquals(text, TripShare.open(key, sealed))
        assertNull(TripShare.open(ByteArray(16), sealed))
    }

    @Test
    fun aRelaySeesOnlyALockedTextThatExpires() {
        val trip = TripShare.newTrip()
        val e = trip.position(TripShare.position(TripShare.State.ON, davis, 1_800_000_600, 9_000.0, cafe, "Café des Arts", false, 1_800_000_000), 1_800_000_000)!!
        assertTrue(NostrEvent.verify(e))
        assertEquals(30078, e.kind)
        assertEquals(listOf(listOf("d", trip.id), listOf("expiration", "1800003600")), e.tags)
        assertFalse(e.toJson().toString().contains("38.5"))
        assertTrue(TripShare.open(trip.key, e.content)!!.contains("38.54491"))
        // Another trip has another key and another author: nothing ties the two together.
        val other = TripShare.newTrip()
        assertNotEquals(trip.id, other.id)
        assertNotEquals(e.pubkey, other.position("{}", 1_800_000_000)!!.pubkey)
    }

    @Test
    fun aLaterEventIsAlwaysTheNewerOne() {
        val trip = TripShare.newTrip()
        assertEquals(listOf(100L, 101L, 102L, 160L), listOf(100L, 100L, 99L, 160L).map { trip.position("{}", it)!!.createdAt })
    }

    @Test
    fun thePageIsToldWhereTheCarIs() {
        val o = told(davis)
        assertEquals(listOf("38.54491", "-121.74052"), o["at"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("1800000000", o["eta"]!!.jsonPrimitive.content)
        assertEquals("12346", o["m"]!!.jsonPrimitive.content)
        assertEquals("Café des Arts", o["to"]!!.jsonPrimitive.content)
    }

    @Test
    fun nearHomeThePlaceIsHeldBack() {
        hideHome()
        val o = told(home.destinationPoint(300.0, 200.0))
        assertNull(o["at"])
        assertEquals("true", o["held"]!!.jsonPrimitive.content)
        assertTrue("away from home it shows", told(davis)["at"] != null)
        // On the way home: no name, which is often the address, and no distance left.
        val toHome = told(davis, destination = home)
        assertNull(toHome["to"]); assertNull(toHome["m"])
        assertTrue(toHome["at"] != null && toHome["eta"] != null)
    }

    @Test
    fun aTripThatIsOverLeavesNoPlace() {
        for (s in listOf(TripShare.State.ARRIVED, TripShare.State.ENDED)) {
            val o = told(davis, state = s)
            assertEquals(setOf("s", "t", "to"), o.keys)
        }
        assertEquals(emptySet<String>(), json(TripShare.NO_LINE).keys)
    }

    @Test
    fun theLineStopsBeforeHome() {
        val road = (0..200).map { LatLng(davis.lat + (home.lat - davis.lat) * it / 200, davis.lng + (home.lng - davis.lng) * it / 200) }
        assertTrue(json(TripShare.line(road))["end"] != null)
        hideHome()
        val o = json(TripShare.line(road))
        assertNull(o["end"])
        val shown = PolylineCodec.decode(o["line"]!!.jsonPrimitive.content)
        assertTrue(shown.size > 100)
        assertFalse(shown.any(HomeShield::silent))
    }

    @Test
    fun aLongTripFitsInAnEvent() {
        val winding = (0..20_000).map { LatLng(38.0 + it * 2e-4, -121.0 + Math.sin(it / 9.0) * 0.004) }
        val line = PolylineCodec.decode(json(TripShare.line(winding))["line"]!!.jsonPrimitive.content)
        assertTrue("${line.size}", line.size in 2..800)
        assertTrue(TripShare.newTrip().line(TripShare.line(winding), 1_800_000_000)!!.toJson().toString().length < 16_000)
    }

    @Test
    fun thePageAsksTheRelaysThePhoneWritesTo() {
        val web = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "web/trip") }.first { it.isDirectory }
        val asked = Regex("""const RELAYS = \[(.*)]""").find(File(web, "trip.mjs").readText())!!.groupValues[1]
        assertEquals(NostrRelays.DEFAULT, asked.split(", ").map { it.trim('\'') })
        val allowed = File(web, "index.html").readText()
        NostrRelays.DEFAULT.forEach { assertTrue(it, allowed.contains(" $it")) }
        assertTrue(File(web, "trip.mjs").readText().contains("const KIND = ${TripShare.KIND}"))
    }
}

package app.vela.core.data

import app.vela.core.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.ZonedDateTime

/** The file the app carries, read by the code that reads it on the phone. */
class FranceTest {
    private val france = France.parse(File("../app/src/main/assets/france.json").readText())!!

    /** 2027-01-05 is a Tuesday. */
    private fun at(time: String, day: String = "2027-01-05") = ZonedDateTime.parse("${day}T$time:00+01:00[Europe/Paris]")
    private fun zones(line: List<LatLng>, kind: VehicleKind = VehicleKind.CAR, from: ZonedDateTime = at("10:00"), hours: Long = 1) =
        france.zonesOn(line, kind.critAir, from, from.plusHours(hours))

    private val intoParis = listOf(LatLng(48.60, 2.35), LatLng(48.856, 2.352))

    // ---- Tolls with no barrier ----

    @Test fun `a drive on the A13 passes a toll with no barrier once`() {
        // Two gantries of the A13 near Rouen, and the line between them.
        val line = listOf(LatLng(49.3690, 0.8110), LatLng(49.36642, 0.81814), LatLng(49.3640, 0.8250), LatLng(49.19668, 1.22975), LatLng(49.1950, 1.2315))
        assertEquals(listOf("A13"), france.openTolls(line).map { it.road })
        assertEquals("https://www.sanef.com/", france.openTolls(line).first().paySite)
    }

    @Test fun `the A79 and the A69 are paid elsewhere`() {
        assertEquals(listOf(OpenToll("A79", "https://paiement.aliae.com/fr/")), france.openTolls(listOf(LatLng(46.45640, 3.9000), LatLng(46.45610, 3.9090))))
        assertEquals(listOf(OpenToll("A69", "https://www.atosca.fr/")), france.openTolls(listOf(LatLng(43.55275, 2.0300), LatLng(43.55275, 2.0400))))
    }

    @Test fun `a road that crosses under the gantry pays nothing`() {
        assertTrue(france.openTolls(listOf(LatLng(43.5500, 2.03545), LatLng(43.5550, 2.03545))).isEmpty())
    }

    @Test fun `a road beside the motorway pays nothing`() {
        assertTrue(france.openTolls(listOf(LatLng(43.5545, 2.0300), LatLng(43.5545, 2.0400))).isEmpty())
    }

    // ---- Low-emission zones ----

    @Test fun `a drive into Paris on a working day meets the zone`() {
        val found = zones(intoParis).single()
        assertTrue(found.city.startsWith("Paris"))
        assertEquals(CritAir.THREE, found.rule.from)
        assertTrue(found.rule.turnsAway(CritAir.THREE) && found.rule.turnsAway(CritAir.FIVE) && found.rule.turnsAway(CritAir.NONE))
        assertFalse(found.rule.turnsAway(CritAir.TWO) || found.rule.turnsAway(CritAir.ELECTRIC))
    }

    @Test fun `the zone of Paris sleeps at night and on Sunday for a car`() {
        assertTrue(zones(intoParis, from = at("21:00")).isEmpty())
        assertTrue(zones(intoParis, from = at("11:00", "2027-01-10")).isEmpty())
        // Started before 8 and still on the road at 8.
        assertEquals(1, zones(intoParis, from = at("06:30"), hours = 2).size)
    }

    @Test fun `the time is that of France wherever the phone is set`() {
        val utc = at("08:30").withZoneSameInstant(java.time.ZoneId.of("America/Montreal"))
        assertEquals(1, france.zonesOn(intoParis, "car", utc, utc.plusMinutes(10)).size)
    }

    @Test fun `past Paris on the motorway far from it there is no zone`() {
        assertTrue(zones(listOf(LatLng(48.60, 2.35), LatLng(48.55, 2.60))).isEmpty())
    }

    @Test fun `the strictest rule of a city is the one that counts`() {
        val strasbourg = zones(listOf(LatLng(48.70, 7.70), LatLng(48.583, 7.745)), from = at("10:00", "2026-12-29"))
        assertEquals(CritAir.FOUR, strasbourg.single().rule.from)
        assertEquals("Strasbourg", strasbourg.single().city)
    }

    @Test fun `a rule for vans only leaves a car alone`() {
        val saintEtienne = listOf(LatLng(45.40, 4.39), LatLng(45.44, 4.39))
        assertTrue(zones(saintEtienne).isEmpty())
        assertEquals(1, zones(saintEtienne, VehicleKind.VAN).size)
    }

    @Test fun `a camper has the rule of a car and a large one that of a truck`() {
        assertEquals(zones(intoParis), zones(intoParis, VehicleKind.CAMPER))
        assertEquals(1, zones(intoParis, VehicleKind.LARGE).size)
    }

    @Test fun `a line along the edge does not enter`() {
        val square = LowEmissionZone("Test", null, null, emptyMap(), listOf(listOf(LatLng(45.0, 4.0), LatLng(45.1, 4.0), LatLng(45.1, 4.1), LatLng(45.0, 4.1))))
        assertFalse(square.enteredBy(listOf(LatLng(45.0003, 4.0), LatLng(45.0003, 4.1))))
        assertTrue(square.enteredBy(listOf(LatLng(44.99, 4.05), LatLng(45.01, 4.05))))
    }

    @Test fun `every zone has its city and a rule`() {
        assertTrue(france.zones.size > 30)
        assertTrue(france.zones.all { it.city.isNotBlank() && it.rules.isNotEmpty() })
    }

    // ---- Radars ----

    @Test fun `an official radar the map has is not said twice`() {
        val small = France.parse("""{"radars":[48.0,2.0,47.0,2.0],"tolls":{},"gantries":[],"zones":[]}""")
        assertNotNull(small)
        val line = listOf(LatLng(48.0, 1.9), LatLng(48.0, 2.1))
        assertEquals(listOf(LatLng(48.0, 2.0)), small!!.radarsAlong(line, emptyList(), 100.0))
        assertTrue(small.radarsAlong(line, listOf(LatLng(48.002, 2.0)), 100.0).isEmpty())
        assertEquals(1, small.radarsAlong(line, listOf(LatLng(48.004, 2.0)), 100.0).size)
        assertTrue(small.radarsAlong(listOf(LatLng(48.01, 1.9), LatLng(48.01, 2.1)), emptyList(), 100.0).isEmpty())
    }

    @Test fun `a file that is not one is no file`() {
        assertEquals(null, France.parse("{}"))
        assertEquals(null, France.parse("not json"))
    }
}

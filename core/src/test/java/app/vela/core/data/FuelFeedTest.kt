package app.vela.core.data

import app.vela.core.model.LatLng
import app.vela.core.model.Place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringReader

/** The rows are from the files of 2026-12-31. */
class FuelFeedTest {
    private val now = 1_798_756_000L
    private val isFuel: (Place) -> Boolean = { it.category == "Gas station" }
    private fun data(feed: FuelFeed, row: String) = FuelGb.parse(StringReader("brand,lat,lng,e10,e5,b7s,b7p,updated\n$row\n"), feed)
    private fun station(name: String, lat: Double, lng: Double, country: String? = null) =
        Place(id = name, name = name, location = LatLng(lat, lng), category = "Gas station", countryCode = country)

    private val france = data(FuelFeed.FR, "Système U,44.27446,5.27057,195.9,204.9,189.9,89.9,1798696739")
    private val quebec = data(FuelFeed.QC, "Ultramar,47.37060,-70.04203,145.9,172.9,232.9,,1798718400")

    @Test fun `a French price reads as on the pump, in the app's language`() {
        assertEquals("€1.959/E10 · €2.049/SP98 · €1.899/Gazole · €0.899/E85", FuelGb.label(france, 0, now))
        assertEquals("1,959\u00A0€/E10 · 2,049\u00A0€/SP98 · 1,899\u00A0€/Gazole · 0,899\u00A0€/E85", FuelGb.label(france, 0, now, FuelReader(french = true)))
    }

    @Test fun `the driver's own fuel comes first, so the map shows it`() {
        assertEquals("€1.899/Gazole · €1.959/E10 · €2.049/SP98 · €0.899/E85", FuelGb.label(france, 0, now, FuelReader(EngineFuel.DIESEL)))
        assertEquals("€0.899", FuelGb.label(france, 0, now, FuelReader(EngineFuel.E85))!!.substringBefore('/'))
        assertEquals("€1.959", FuelGb.label(france, 0, now, FuelReader(EngineFuel.ELECTRIC))!!.substringBefore('/'))
        assertEquals("\$2.329/Diesel · \$1.459/Regular · \$1.729/Premium", FuelGb.label(quebec, 0, now, FuelReader(EngineFuel.DIESEL)))
    }

    @Test fun `a Quebec price is in cents, as on the sign`() {
        assertEquals("\$1.459/Regular · \$1.729/Premium · \$2.329/Diesel", FuelGb.label(quebec, 0, now))
        assertEquals("1,459\u00A0$/Ordinaire · 1,729\u00A0$/Super · 2,329\u00A0$/Diesel", FuelGb.label(quebec, 0, now, FuelReader(french = true)))
    }

    @Test fun `each feed prices its own country's stations only`() {
        val drome = station("Super U", 44.27446, 5.27057, "FR")
        assertTrue(FuelGb.annotate(drome, france, now, isFuel).fuelPrice!!.startsWith("€1.959"))
        assertNull(FuelGb.annotate(drome, quebec, now, isFuel).fuelPrice)
        assertEquals(listOf(FuelFeed.FR), FuelFeed.of(drome))
        assertEquals(listOf(FuelFeed.QC), FuelFeed.of(station("Ultramar", 47.3706, -70.04203, "CA")))
        assertEquals(listOf(FuelFeed.GB), FuelFeed.of(station("Esso", 51.5074, -0.1278, "GB")))
        assertEquals(emptyList<FuelFeed>(), FuelFeed.of(station("Shell", 52.52, 13.40, "DE")))
        // Open data gives no country: the box answers.
        assertEquals(listOf(FuelFeed.FR), FuelFeed.of(station("Total", 45.76, 4.84)))
        assertFalse(FuelFeed.FR.covers(station("Repsol", 41.39, 2.17, "ES")))
    }

    @Test fun `an old price is no price`() {
        assertNull(FuelGb.label(france, 0, 1_798_696_739L + 22 * 86_400L))
        assertFalse(FuelGb.fresh(france, 1_798_696_739L + 3 * 86_400L))
        assertTrue(FuelGb.fresh(quebec, 1_798_718_400L + 2 * 86_400L))
        assertFalse(FuelGb.fresh(quebec, 1_798_718_400L + 4 * 86_400L))
    }
}

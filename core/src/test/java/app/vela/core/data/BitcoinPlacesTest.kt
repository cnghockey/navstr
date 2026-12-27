package app.vela.core.data

import app.vela.core.model.LatLng
import app.vela.core.model.Place
import app.vela.core.model.areaZoom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BitcoinPlacesTest {
    private val davis = LatLng(38.5449, -121.7405)

    private fun row(id: Long, name: String, north: Double = 0.0, east: Double = 0.0, amenity: String? = "cafe", lightning: String? = "yes", checked: String? = "2026-03-14", app: String? = null) =
        BtcMapRow(id = id, lat = davis.lat + north / 111_195.0, lon = davis.lng + east / 86_970.0, name = name, amenity = amenity, lightning = lightning, checked = checked, app = app)

    private fun list(vararg rows: BtcMapRow) = BitcoinList(rows.mapNotNull(BitcoinPlaces::line))
    private fun names(places: List<Place>) = places.map { it.name }

    @Test fun `only the bare words ask for bitcoin places`() {
        for (q in listOf("Bitcoin", " bitcoin ", "BTC", "₿", BitcoinPlaces.QUERY)) assertEquals(q, BitcoinPlaces.Ask.PLACES, BitcoinPlaces.asks(q))
        for (q in listOf("Bitcoin ATM", "bitcoin atms", "btc atm")) assertEquals(q, BitcoinPlaces.Ask.ATMS, BitcoinPlaces.asks(q))
        for (q in listOf("", "Bitcoin Coffee", "bitcoin embassy", "atm", "coffee")) assertNull(q, BitcoinPlaces.asks(q))
    }

    @Test fun `a place keeps what the list says about it`() {
        val p = list(
            row(7, "Crepe\tHouse", amenity = "fast_food", app = "https://example.org").copy(address = "1 Main St,\nDavis", hours = "Mo-Fr 09:00-17:00", phone = "+1 530 555 0100", website = "https://example.com"),
        ).place(0)
        assertEquals("btcmap:7", p.id)
        assertEquals("Crepe House", p.name)
        assertEquals("Fast food", p.category)
        assertEquals("1 Main St, Davis", p.address)
        assertEquals(7, p.hours.size)
        assertEquals("+1 530 555 0100", p.phone)
        assertEquals("https://example.com", p.website)
        assertEquals("2026-03-14", p.bitcoin?.checked)
        assertEquals(true, p.bitcoin?.lightning)
        assertEquals(true, p.bitcoin?.needsApp)
        assertEquals(false, p.bitcoin?.atm)
    }

    @Test fun `what the list does not say stays unknown`() {
        val p = list(row(1, "Shop", amenity = null, lightning = "maybe", checked = "soon")).place(0)
        assertNull(p.category); assertNull(p.address); assertNull(p.phone)
        assertTrue(p.hours.isEmpty())
        assertNull(p.bitcoin?.checked)
        assertNull(p.bitcoin?.lightning)
        // With no kind and no address it is still a shop, not a country to zoom out to.
        assertNull(p.areaZoom())
        assertEquals(false, list(row(1, "Shop", lightning = "no")).place(0).bitcoin?.lightning)
    }

    @Test fun `a row with no name or no point is left out`() {
        assertNull(BitcoinPlaces.line(row(1, " ")))
        assertNull(BitcoinPlaces.line(row(1, "Shop").copy(lat = null)))
        assertNull(BitcoinPlaces.line(row(1, "Shop").copy(lon = 200.0)))
    }

    @Test fun `the nearest places come first and the ATMs after them`() {
        val l = list(row(1, "Far", 900.0), row(2, "ATM", 10.0, amenity = "atm"), row(3, "Near", 200.0), row(4, "Other town", 60_000.0))
        assertEquals(listOf("Near", "Far", "Other town", "ATM"), names(BitcoinPlaces.near(l, davis, BitcoinPlaces.Ask.PLACES)))
        assertEquals(listOf("ATM"), names(BitcoinPlaces.near(l, davis, BitcoinPlaces.Ask.ATMS)))
        assertEquals(200.0, BitcoinPlaces.near(l, davis, BitcoinPlaces.Ask.PLACES).first().distanceMeters!!, 1.0)
    }

    @Test fun `enough places in town keep the next town out`() {
        val town = (1L..8L).map { row(it, "Town $it", it * 500.0) }
        val l = list(*town.toTypedArray(), row(20, "Next town", 25_000.0), row(21, "ATM there", 25_000.0, amenity = "atm"))
        assertEquals((1..8).map { "Town $it" }, names(BitcoinPlaces.near(l, davis, BitcoinPlaces.Ask.PLACES)))
    }

    @Test fun `a wider view reaches as far as it shows`() {
        val town = (1L..8L).map { row(it, "Town $it", it * 500.0) }
        val l = list(*town.toTypedArray(), row(20, "Next town", 25_000.0), row(21, "Far city", 150_000.0))
        assertEquals("Next town", BitcoinPlaces.near(l, davis, BitcoinPlaces.Ask.PLACES, seenM = 26_000.0).last().name)
        assertEquals("Far city", BitcoinPlaces.near(l, davis, BitcoinPlaces.Ask.PLACES, seenM = 200_000.0).last().name)
    }

    @Test fun `nothing within reach is an empty answer`() {
        assertTrue(BitcoinPlaces.near(list(row(1, "Far", 150_000.0)), davis, BitcoinPlaces.Ask.PLACES).isEmpty())
    }

    @Test fun `places across the date line are near`() {
        val l = BitcoinList(listOfNotNull(BitcoinPlaces.line(BtcMapRow(id = 1, lat = -16.8, lon = -179.99, name = "Fiji"))))
        assertEquals(listOf("Fiji"), names(BitcoinPlaces.near(l, LatLng(-16.8, 179.99), BitcoinPlaces.Ask.PLACES)))
    }

    @Test fun `along a route only the places beside it are kept`() {
        // Two points 40 km apart: the places sit between them, far from both ends.
        val route = listOf(davis, LatLng(davis.lat, davis.lng + 40_000 / 86_970.0))
        val l = list(
            row(1, "Second", 500.0, 30_000.0), row(2, "First", -800.0, 11_000.0), row(3, "Too far", 9_000.0, 20_000.0),
            row(4, "Beside ATM", 100.0, 15_000.0, amenity = "atm"),
        )
        fun along(ask: BitcoinPlaces.Ask) = names(RouteCorridor.alongRoute(BitcoinPlaces.close(l, route, ask), route))
        assertEquals(listOf("First", "Second"), along(BitcoinPlaces.Ask.PLACES))
        assertEquals(listOf("Beside ATM"), along(BitcoinPlaces.Ask.ATMS))
    }

    private fun google(name: String, north: Double = 0.0) = Place("g1", name, LatLng(davis.lat + north / 111_195.0, davis.lng))
    private val noKind: (Place) -> String? = { null }

    @Test fun `a listing with the same name on the same spot takes bitcoin`() {
        val l = list(row(1, "Mishka's Cafe", 20.0))
        assertEquals("2026-03-14", BitcoinPlaces.annotate(google("Mishka's Café"), l, noKind).bitcoin?.checked)
    }

    @Test fun `a kept ATM is found again by its number`() {
        val l = list(row(1, "ATM", amenity = "atm"))
        assertEquals(true, BitcoinPlaces.annotate(l.place(0).copy(bitcoin = null), l, noKind).bitcoin?.atm)
    }

    @Test fun `another name, another street or an ATM marks nothing`() {
        val shop = google("Mishka's Cafe")
        assertSame(shop, BitcoinPlaces.annotate(shop, list(row(1, "Temple Coffee", 5.0)), noKind))
        assertSame(shop, BitcoinPlaces.annotate(shop, list(row(1, "Mishka's Cafe", 400.0)), noKind))
        assertSame(shop, BitcoinPlaces.annotate(shop, list(row(1, "Mishka's Cafe", 5.0, amenity = "atm")), noKind))
    }

    @Test fun `a list nothing changed in is the same list`() {
        val shops = listOf(google("Mishka's Cafe"), google("Temple Coffee"))
        assertSame(shops, BitcoinPlaces.annotateAll(shops, list(row(1, "Other", 5.0)), noKind))
        val marked = BitcoinPlaces.annotateAll(shops, list(row(1, "Temple Coffee", 5.0)), noKind)
        assertNull(marked[0].bitcoin)
        assertEquals(true, marked[1].bitcoin?.lightning)
    }
}

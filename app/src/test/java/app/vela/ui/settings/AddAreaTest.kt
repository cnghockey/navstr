package app.vela.ui.settings

import app.vela.core.data.RoadPlaces
import app.vela.ui.settings.sections.everyonesPlaces
import app.vela.ui.settings.sections.short
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AddAreaTest {
    @Test fun `the places everyone has are told country by country`() {
        assertEquals(
            listOf("Canada: Alberta, Quebec", "France", "Germany", "United States: Ohio, Omaha (Nebraska)"),
            everyonesPlaces(listOf("Omaha, Nebraska, United States", "Ohio, United States", "France", "Alberta, Canada", "Ohio, United States")),
        )
    }

    @Test fun `a country has its name in the driver's language`() {
        assertEquals(
            listOf("Allemagne", "Canada\u00a0: Quebec", "États-Unis\u00a0: Vermont, New Hampshire and Maine", "Wakanda\u00a0: North"),
            everyonesPlaces(listOf("Vermont, New Hampshire and Maine, United States", "North, Wakanda"), java.util.Locale.FRENCH),
        )
    }

    @Test fun `every place in the app's list has a country`() {
        val names = RoadPlaces.parse(File("src/main/assets/places.json").readText())!!.sources.filter { !it.conditions }.map { it.name }
        val countries = java.util.Locale.getISOCountries().map { java.util.Locale("", it).getDisplayCountry(java.util.Locale.ENGLISH) }
        val used = names.map { it.substringAfterLast(", ") }.toSet()
        assertEquals(emptySet<String>(), used - countries.toSet())
        assertEquals((used + "Canada" + "Germany").size, everyonesPlaces(names).size)
    }

    @Test fun `a link for the eye never shows what is after the question mark`() {
        assertEquals("nvroads.com/api/wzdx", short("https://www.nvroads.com/api/wzdx?format=json&key=12"))
        assertEquals("a.org", short("https://a.org/"))
    }
}

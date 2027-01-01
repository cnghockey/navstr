package app.vela.data

import app.vela.core.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** British Columbia's speed cameras that OpenStreetMap does not have. No region is loaded here, so the map has none at all. */
class NotMappedCamerasTest {
    @Test
    fun aDriveOnHarveyAvenueInKelownaMeetsBothAndOneACityAwayMeetsNone() {
        val harvey = listOf(LatLng(49.8823, -119.4900), LatLng(49.8819, -119.4432), LatLng(49.8862, -119.4254), LatLng(49.8930, -119.4000))
        assertEquals(2, RoadFeatures.camerasAlong(harvey, 150.0).size)
        assertTrue(RoadFeatures.camerasAlong(listOf(LatLng(49.90, -119.49), LatLng(49.90, -119.45)), 150.0).isEmpty())
        assertEquals(2, RoadFeatures.camerasInBox(49.8, -119.6, 50.0, -119.3).size)
        assertEquals(1, RoadFeatures.camerasInBox(49.2, -124.1, 49.3, -124.0).size) // Nanaimo
        assertTrue(RoadFeatures.camerasInBox(45.0, -74.0, 46.0, -73.0).isEmpty())
    }
}

package app.vela.ui.place

import app.vela.core.model.Route
import app.vela.core.model.TollNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The words on a route's card say why a driver would take it, and only when it is true ([routeWhy]). */
class RouteWhyTest {
    private fun route(minutes: Double, km: Double) =
        Route(polyline = emptyList(), legs = emptyList(), distanceMeters = km * 1000, durationSeconds = minutes * 60, durationInTrafficSeconds = null)

    private val noTolls = listOf<TollNote?>(null, null, null)

    @Test fun `a route that is alone gives no reason`() {
        assertNull(routeWhy(0, listOf(route(30.0, 34.0)), listOf(2), noTolls))
    }

    @Test fun `the fastest route says so wherever it stands in the list`() {
        val r = listOf(route(33.0, 36.0), route(31.0, 34.0))
        assertEquals(RouteWhy.FASTEST, routeWhy(1, r, listOf(0, 3), noTolls))
        assertEquals(RouteWhy.NO_CAMERAS, routeWhy(0, r, listOf(0, 3), noTolls))
    }

    @Test fun `fewer cameras is not no cameras`() {
        val r = listOf(route(31.0, 34.0), route(33.0, 36.0))
        assertEquals(RouteWhy.FEWER_CAMERAS, routeWhy(1, r, listOf(3, 1), noTolls))
    }

    @Test fun `cameras are not spoken of while they are not counted or are the same`() {
        val r = listOf(route(31.0, 34.0), route(33.0, 36.0))
        assertEquals(RouteWhy.SLOWER, routeWhy(1, r, emptyList(), noTolls))
        assertEquals(RouteWhy.SLOWER, routeWhy(1, r, listOf(0), noTolls))
        assertEquals(RouteWhy.SLOWER, routeWhy(1, r, listOf(0, 0), noTolls))
        assertEquals(RouteWhy.SLOWER, routeWhy(1, r, listOf(1, 2), noTolls))
    }

    @Test fun `no tolls counts only against a fastest route that may have some`() {
        val r = listOf(route(31.0, 34.0), route(33.0, 36.0))
        assertEquals(RouteWhy.NO_TOLLS, routeWhy(1, r, emptyList(), listOf(TollNote.MAY_HAVE_TOLLS, TollNote.NO_TOLLS)))
        assertEquals(RouteWhy.SLOWER, routeWhy(1, r, emptyList(), listOf(TollNote.NO_TOLLS, TollNote.NO_TOLLS)))
        assertEquals(RouteWhy.SLOWER, routeWhy(1, r, emptyList(), listOf(null, TollNote.NO_TOLLS)))
    }

    @Test fun `a way round the toll roads that still pays something has fewer tolls`() {
        val r = listOf(route(31.0, 34.0), route(33.0, 36.0).copy(tolls = TollNote.NO_TOLLS))
        assertEquals(RouteWhy.FEWER_TOLLS, routeWhy(1, r, emptyList(), listOf(TollNote.MAY_HAVE_TOLLS, TollNote.MAY_HAVE_TOLLS)))
    }

    @Test fun `shortest needs a clear margin and must be the shortest of all`() {
        assertEquals(RouteWhy.SHORTEST, routeWhy(1, listOf(route(31.0, 40.0), route(36.0, 30.0)), emptyList(), noTolls))
        assertEquals(RouteWhy.SLOWER, routeWhy(1, listOf(route(31.0, 40.0), route(36.0, 39.0)), emptyList(), noTolls))
        val three = listOf(route(31.0, 40.0), route(36.0, 34.0), route(38.0, 30.0))
        assertEquals(RouteWhy.SLOWER, routeWhy(1, three, emptyList(), noTolls))
        assertEquals(RouteWhy.SHORTEST, routeWhy(2, three, emptyList(), noTolls))
    }

    @Test fun `a slower route with nothing for it says how its time compares`() {
        assertEquals(RouteWhy.SAME, routeWhy(1, listOf(route(31.0, 34.0), route(31.5, 35.0)), emptyList(), noTolls))
        assertEquals(RouteWhy.SLOWER, routeWhy(1, listOf(route(31.0, 34.0), route(35.0, 35.0)), emptyList(), noTolls))
    }
}

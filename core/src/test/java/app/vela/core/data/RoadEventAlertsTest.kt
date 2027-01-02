package app.vela.core.data

import app.vela.core.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZonedDateTime

class RoadEventAlertsTest {
    // North along one meridian: 0.2 degree of latitude, about 22 km. 0.01 degree is about 1.1 km.
    private val route = listOf(LatLng(38.0, -121.0), LatLng(38.1, -121.0), LatLng(38.2, -121.0))
    private val noon = ZonedDateTime.of(2026, 11, 3, 12, 0, 0, 0, QuebecRoadEvents.ZONE).toInstant().toEpochMilli() // a Tuesday

    private fun along(vararg ev: RoadEvent, at: Long = noon) = RoadEventAlerts.onRoute(route, ev.toList(), at)

    private fun radar(lat: Double, lng: Double, vararg dirs: Compass) =
        RoadEvent(RoadEventKind.PHOTO_RADAR, listOf(LatLng(lat, lng)), dirs.toSet())

    private fun line(kind: RoadEventKind, lat1: Double, lat2: Double, lng: Double = -121.0001, vararg dirs: Compass) =
        RoadEvent(kind, listOf(LatLng(lat1, lng), LatLng(lat2, lng)), dirs.toSet())

    @Test
    fun aRadarSiteOnTheRoadIsOnTheRouteAtItsDistance() {
        val out = along(radar(38.1, -121.0003))
        assertEquals(1, out.size)
        assertEquals(RoadEventKind.PHOTO_RADAR, out[0].kind)
        assertEquals(11_130.0, out[0].atM, 60.0)
    }

    @Test
    fun aRadarSiteOneHundredMetersOffIsNotOnTheRoute() {
        assertTrue(along(radar(38.1, -120.9988)).isEmpty())
    }

    @Test
    fun aRadarSiteForTheOtherDirectionIsLeftOut() {
        // The route runs north.
        assertEquals(1, along(radar(38.1, -121.0003, Compass.NORTH)).size)
        assertTrue(along(radar(38.1, -121.0003, Compass.SOUTH)).isEmpty())
        assertEquals(1, along(radar(38.1, -121.0003, Compass.SOUTH, Compass.NORTH)).size)
        // An east-west site is 90 degrees off, inside the tolerance.
        assertEquals(1, along(radar(38.1, -121.0003, Compass.EAST)).size)
    }

    @Test
    fun aWorkZoneAlongTheRoadIsOnTheRouteWithItsLength() {
        val out = along(line(RoadEventKind.WORK, 38.05, 38.06))
        assertEquals(1, out.size)
        assertEquals(5_565.0, out[0].atM, 60.0)
        assertEquals(1_113.0, out[0].lengthM, 60.0)
    }

    @Test
    fun aRoadThatOnlyCrossesTheRouteIsNotOnIt() {
        // East-west across the route, 350 m long: it touches the line at three steps.
        val crossing = RoadEvent(RoadEventKind.CLOSURE, listOf(LatLng(38.1, -121.002), LatLng(38.1, -120.998)))
        assertTrue(along(crossing).isEmpty())
    }

    @Test
    fun aWorkZoneForTheOtherDirectionIsLeftOut() {
        assertTrue(along(line(RoadEventKind.WORK, 38.05, 38.06, dirs = arrayOf(Compass.SOUTH))).isEmpty())
        assertEquals(1, along(line(RoadEventKind.WORK, 38.05, 38.06, dirs = arrayOf(Compass.NORTH))).size)
    }

    @Test
    fun aZoneThatIsNotInForceIsLeftOut() {
        val over = line(RoadEventKind.WORK, 38.05, 38.06).copy(untilMs = noon - 1)
        val weekdays = line(RoadEventKind.WORK, 38.05, 38.06).copy(schedule = Schedule.WEEKDAYS)
        val saturday = ZonedDateTime.of(2026, 11, 7, 12, 0, 0, 0, QuebecRoadEvents.ZONE).toInstant().toEpochMilli()
        assertTrue(along(over).isEmpty())
        assertEquals(1, along(weekdays).size)
        assertTrue(along(weekdays, at = saturday).isEmpty())
    }

    @Test
    fun zonesTheMinistryCutIntoPiecesAreOneAnnouncement() {
        val out = along(line(RoadEventKind.WORK, 38.05, 38.06), line(RoadEventKind.WORK, 38.0605, 38.07))
        assertEquals(1, out.size)
        assertEquals(5_565.0, out[0].atM, 60.0)
        assertEquals(2_226.0, out[0].lengthM, 120.0)
    }

    @Test
    fun differentKindsAreNotMerged() {
        val out = along(line(RoadEventKind.WORK, 38.05, 38.06), line(RoadEventKind.CLOSURE, 38.0605, 38.07))
        assertEquals(listOf(RoadEventKind.WORK, RoadEventKind.CLOSURE), out.map { it.kind })
    }

    @Test
    fun eventsComeInOrderAlongTheRoute() {
        val out = along(radar(38.15, -121.0003), line(RoadEventKind.WORK, 38.02, 38.03))
        assertEquals(listOf(RoadEventKind.WORK, RoadEventKind.PHOTO_RADAR), out.map { it.kind })
        assertTrue(out[0].atM < out[1].atM)
    }

    @Test
    fun aRouteWithoutALineHasNoEvents() {
        assertTrue(RoadEventAlerts.onRoute(listOf(LatLng(38.0, -121.0)), listOf(radar(38.0, -121.0)), noon).isEmpty())
    }

    private val work = RoadEventAlerts.OnRoute(RoadEventKind.WORK, 5_000.0, 800.0)
    private val cam = RoadEventAlerts.OnRoute(RoadEventKind.PHOTO_RADAR, 5_000.0, 0.0)

    @Test
    fun aWorkZoneIsAnnouncedAboutFortyFiveSecondsAhead() {
        // 28 m/s: a lead of 1,260 m.
        assertNull(RoadEventAlerts.due(listOf(work), 3_600.0, 28.0, emptySet()))
        assertEquals(0, RoadEventAlerts.due(listOf(work), 3_800.0, 28.0, emptySet()))
    }

    @Test
    fun aRadarSiteIsAnnouncedWithTheCameraLead() {
        // 28 m/s: a lead of 336 m.
        assertNull(RoadEventAlerts.due(listOf(cam), 4_500.0, 28.0, emptySet()))
        assertEquals(0, RoadEventAlerts.due(listOf(cam), 4_700.0, 28.0, emptySet()))
    }

    @Test
    fun theLeadOfAWorkZoneIsHeldBetweenFiveHundredMetersAndTwoAndAHalfKilometers() {
        assertEquals(500.0, RoadEventAlerts.leadM(RoadEventKind.WORK, 3.0), 0.01)
        assertEquals(2_500.0, RoadEventAlerts.leadM(RoadEventKind.CLOSURE, 60.0), 0.01)
    }

    @Test
    fun anEventIsAnnouncedOnceAndNotWhenPassedOrWhenStopped() {
        val key = RoadEventAlerts.key(work)
        assertNull(RoadEventAlerts.due(listOf(work), 3_800.0, 28.0, setOf(key)))
        assertNull(RoadEventAlerts.due(listOf(work), 5_100.0, 28.0, emptySet()))
        assertNull(RoadEventAlerts.due(listOf(work), 3_800.0, 1.0, emptySet()))
    }

    @Test
    fun theNearestEventDueGoesFirst() {
        val near = RoadEventAlerts.OnRoute(RoadEventKind.CLOSURE, 4_200.0, 100.0)
        assertEquals(1, RoadEventAlerts.due(listOf(work, near), 3_800.0, 28.0, emptySet()))
    }

    @Test
    fun theKeyIsStableAcrossAFewMetersOfDrift() {
        assertEquals(RoadEventAlerts.key(work.copy(atM = 5_002.0)), RoadEventAlerts.key(work.copy(atM = 4_998.0)))
        assertTrue(RoadEventAlerts.key(work) != RoadEventAlerts.key(cam))
    }

    // --- the other agencies' files ---------------------------------------------------------------

    @Test
    fun aStretchGivenByItsTwoEndsNeedsBothOnTheRoute() {
        val on = RoadEvent(RoadEventKind.WORK, listOf(LatLng(38.06, -121.0001), LatLng(38.05, -121.0001)), endsOnly = true)
        val out = along(on).single()
        assertEquals(5_565.0, out.atM, 60.0)
        assertEquals(1_113.0, out.lengthM, 60.0)
        assertTrue(along(on.copy(line = listOf(LatLng(38.05, -121.0001), LatLng(38.06, -121.01)))).isEmpty())
    }

    @Test
    fun aLongStretchWithAnEndOnARampCountsOnTheRoadItNames() {
        // The second end is 87 m west of the route, which runs north.
        val e = RoadEvent(RoadEventKind.WORK, listOf(LatLng(38.045, -121.0001), LatLng(38.06, -121.001)), setOf(Compass.NORTH), endsOnly = true, roads = listOf("I-16"))
        fun on(e: RoadEvent, ref: String?) = RoadEventAlerts.onRoute(route, listOf(e), noon) { null to ref }.size
        assertEquals(1, on(e, "I 16"))
        assertEquals("the road beside it", 0, on(e, "SR 17"))
        assertEquals("a road with no name", 0, on(e, null))
        assertEquals(0, on(e.copy(roads = emptyList()), "I 16"))
        assertEquals("the other way", 0, on(e.copy(directions = setOf(Compass.SOUTH)), "I 16"))
        assertEquals("a block the route turns off before", 0, on(e.copy(line = listOf(LatLng(38.06, -121.0001), LatLng(38.06, -121.001))), "I 16"))
        assertEquals("too far", 0, on(e.copy(line = listOf(LatLng(38.045, -121.0001), LatLng(38.06, -121.003))), "I 16"))
    }

    @Test
    fun aPointBesideAWideRoadCountsOnTheRoadItNames() {
        // 61 m west of the route.
        val e = RoadEvent(RoadEventKind.WORK, listOf(LatLng(38.05, -121.0007)), endsOnly = true, roads = listOf("HWY-2"))
        fun on(e: RoadEvent, ref: String?) = RoadEventAlerts.onRoute(route, listOf(e), noon) { null to ref }.size
        assertEquals(1, on(e, "2"))
        assertEquals(0, on(e, "3"))
        assertEquals(0, on(e, null))
        assertEquals("routes avoid a closure", 0, on(e.copy(kind = RoadEventKind.CLOSURE), "2"))
        assertEquals("too far", 0, on(e.copy(line = listOf(LatLng(38.05, -121.0010))), "2"))
    }

    @Test
    fun aOneWayLineCountsOnlyForItsOwnTraffic() {
        val north = RoadEvent(RoadEventKind.WORK, listOf(LatLng(38.05, -121.0001), LatLng(38.06, -121.0001)), oneWay = true)
        assertEquals(1, along(north).size)
        assertTrue(along(north.copy(line = north.line.reversed())).isEmpty())
    }

    @Test
    fun aPointOnACrossingRoadIsLeftOutByItsDirection() {
        val point = RoadEvent(RoadEventKind.WORK, listOf(LatLng(38.05, -121.0001)), setOf(Compass.NORTH))
        assertEquals(1, along(point).size)
        assertTrue(along(point.copy(directions = setOf(Compass.EAST))).isEmpty())
    }

    @Test
    fun aPointThatNamesItsStreetCountsOnlyOnThatStreet() {
        val e = RoadEvent(RoadEventKind.CLOSURE, listOf(LatLng(38.05, -121.0001)), roads = listOf("Bank"))
        fun on(name: String?) = RoadEventAlerts.onRoute(route, listOf(e), noon) { name to null }.size
        assertEquals(1, on("Bank Street"))
        assertEquals(0, on("Riverside Drive")) // the closed street only crosses the one driven
        assertEquals(0, on(null))
        // With a direction to go by, an unknown road does not drop a work zone. It does a closure.
        fun unknown(kind: RoadEventKind) =
            RoadEventAlerts.onRoute(route, listOf(e.copy(kind = kind, directions = setOf(Compass.NORTH))), noon) { null to null }.size
        assertEquals(1, unknown(RoadEventKind.WORK))
        assertEquals(0, unknown(RoadEventKind.CLOSURE))
    }

    @Test
    fun aLongRouteGivesTheSameMetersAsItsStretchNearTheEvent() {
        val long = (0..4000).map { LatLng(38.0 + it * 0.001, -121.0) }
        val e = line(RoadEventKind.WORK, 41.0, 41.01)
        val out = RoadEventAlerts.onRoute(long, listOf(e), noon).single()
        assertEquals(333_900.0, out.atM, 700.0)
        assertEquals(1_113.0, out.lengthM, 60.0)
    }

    @Test
    fun icySectionsAFewKilometersApartAreOneWarningAndWorkZonesAreNot() {
        // 38.01 to 38.05 and 38.08 to 38.12: 3.3 km between them.
        fun two(kind: RoadEventKind) = along(line(kind, 38.01, 38.05), line(kind, 38.08, 38.12))
        val ice = two(RoadEventKind.SLIPPERY).single()
        assertEquals(1_113.0, ice.atM, 60.0)
        assertEquals(12_240.0, ice.lengthM, 120.0)
        assertEquals(2, two(RoadEventKind.WORK).size)
        // A stretch that the route only touches, where it turns off.
        assertTrue(along(line(RoadEventKind.SLIPPERY, 38.199, 38.3)).isEmpty())
        assertEquals(1, along(line(RoadEventKind.WORK, 38.199, 38.3)).size)
        // Fog on the same stretch is a second warning, and comes later.
        assertEquals(2, along(line(RoadEventKind.SLIPPERY, 38.05, 38.1), line(RoadEventKind.POOR_VISIBILITY, 38.05, 38.1)).size)
        assertEquals(1_260.0, RoadEventAlerts.leadM(RoadEventKind.SLIPPERY, 28.0), 0.01)
        assertEquals(560.0, RoadEventAlerts.leadM(RoadEventKind.POOR_VISIBILITY, 28.0), 0.01)
    }

    @Test
    fun aStretchThatStartsOnTheRoadAcrossAnExitOrRunsTheOtherWayRoundABendIsOnTheRoute() {
        // DriveBC draws the Coquihalla from exit to exit: the first 175 m here are on the road that crosses it.
        val fromExit = RoadEvent(RoadEventKind.SLIPPERY, listOf(LatLng(38.05, -121.002), LatLng(38.05, -121.0001), LatLng(38.1, -121.0001)))
        val out = along(fromExit).single()
        assertEquals(5_565.0, out.atM, 60.0)
        assertEquals(5_565.0, out.lengthM, 60.0)
        // North, then east, and the work zone is drawn from its east end back.
        val bend = listOf(LatLng(38.0, -121.0), LatLng(38.1, -121.0), LatLng(38.1, -120.9))
        val zone = RoadEvent(RoadEventKind.WORK, listOf(LatLng(38.1, -120.99), LatLng(38.1, -121.0), LatLng(38.09, -121.0)))
        assertEquals(1, RoadEventAlerts.onRoute(bend, listOf(zone), noon).size)
    }

    @Test
    fun theSlipperyMetersOfARouteCountAStretchOnceAndNotTheDryPartBetween() {
        fun meters(vararg e: RoadEvent) = RoadEventAlerts.metersOf(RoadEventKind.SLIPPERY, route, e.toList(), noon) { null to null }
        val a = line(RoadEventKind.SLIPPERY, 38.01, 38.05)
        assertEquals(4_453.0, meters(a), 90.0)
        assertEquals(4_453.0, meters(a, a, line(RoadEventKind.SLIPPERY, 38.02, 38.04)), 90.0)
        assertEquals(8_906.0, meters(a, line(RoadEventKind.SLIPPERY, 38.08, 38.12)), 180.0)
        assertEquals(0.0, meters(line(RoadEventKind.POOR_VISIBILITY, 38.01, 38.05)), 0.0)
        assertEquals(0.0, meters(a.copy(untilMs = noon - 1)), 0.0)
    }
}

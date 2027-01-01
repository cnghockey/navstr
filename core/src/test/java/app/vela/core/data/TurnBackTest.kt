package app.vela.core.data

import app.vela.core.model.LatLng
import app.vela.core.model.Maneuver
import app.vela.core.model.ManeuverType
import app.vela.core.model.Route
import app.vela.core.model.RouteLeg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** A reroute's route that takes the car back the way it came turns it round ([RouteGeometry.goesBack]). */
class TurnBackTest {
    // Davis fixture: W 8th St runs east-west at this latitude.
    private val lat = 38.55073
    private val lng = -121.75211
    private val mLat = 111_320.0
    private val mLng = mLat * Math.cos(Math.toRadians(lat))

    /** A point [east] and [north] meters from the car. */
    private fun p(east: Double, north: Double) = LatLng(lat + north / mLat, lng + east / mLng)

    /** The car's track: 300 m driven east along 8th St, ending where it is. */
    private val track = (0..60).map { p(-300.0 + it * 5.0, 0.0) }

    private fun route(poly: List<LatLng>, seconds: Double): Route {
        val ms = listOf(Maneuver(ManeuverType.DEPART, "Head out", poly.first(), 100.0, 0.0), Maneuver(ManeuverType.ARRIVE, "Arrive", poly.last(), 0.0, 0.0))
        return Route(poly, listOf(RouteLeg(1000.0, seconds, null, ms)), 1000.0, seconds, null)
    }

    @Test fun `back to the missed street turns the car round`() {
        // A recorded answer, a car going east just past Oak Avenue: 56 m back west, then right up
        // Oak. Google's line had four vertices, the last a kilometer north.
        val back = listOf(p(0.0, 0.0), LatLng(38.55073, -121.75255), LatLng(38.55073, -121.75275), LatLng(38.56036, -121.75272))
        assertTrue(RouteGeometry.goesBack(back, track))
        assertTrue("read 80 m along the line, not at its next vertex", RouteGeometry.startsAgainst(back, 90.0))
    }

    @Test fun `the way on does not`() {
        // The open router's answer at the same moment: on east, then left up Douglass Avenue.
        val on = listOf(p(0.0, 0.0), LatLng(38.55073, -121.75154), LatLng(38.55072, -121.75145), LatLng(38.55303, -121.75141))
        assertFalse(RouteGeometry.goesBack(on, track))
        assertFalse(RouteGeometry.startsAgainst(on, 90.0))
    }

    @Test fun `a U-turn to the street just passed backs up`() {
        // A recorded answer, a car 15 m past the turn it missed: back to it, then up it.
        val uturn = listOf(p(0.0, 0.0), p(-15.0, 0.0), p(-15.0, 400.0))
        assertTrue(RouteGeometry.startsBehind(uturn, 90.0))
        assertFalse("too short a run back for the track test", RouteGeometry.goesBack(uturn, track))
        assertFalse("and it reads as sideways at 80 m", RouteGeometry.startsAgainst(uturn, 90.0))
        // The car a few meters into the junction, turning there: not backing up.
        assertFalse(RouteGeometry.startsBehind(listOf(p(0.0, 0.0), p(-5.0, 0.0), p(-5.0, 400.0)), 90.0))
        assertFalse(RouteGeometry.startsBehind(listOf(p(0.0, 0.0), p(5.0, 0.0), p(5.0, -400.0)), 90.0))
    }

    @Test fun `a U-turn onto the other side of a divided road turns round`() {
        val uturn = listOf(p(0.0, 0.0), p(30.0, 0.0), p(30.0, 20.0), p(-300.0, 20.0))
        assertTrue(RouteGeometry.goesBack(uturn, track))
    }

    @Test fun `round a small block and back along the road turns round`() {
        // Left 12 m, right 18 m, right 12 m, then back west along the road just driven.
        val loop = listOf(p(0.0, 0.0), p(10.0, 0.0), p(10.0, 12.0), p(28.0, 12.0), p(28.0, 0.0), p(-300.0, 0.0))
        assertTrue(RouteGeometry.goesBack(loop, track))
        assertFalse("it starts the car's way, which is how it got past the old test", RouteGeometry.startsAgainst(loop, 90.0))
    }

    @Test fun `a loop ramp does not`() {
        // A cloverleaf: off to the right, 270 degrees round, and away north over the road.
        val r = 50.0
        val ramp = ArrayList<LatLng>()
        ramp += p(0.0, 0.0); ramp += p(40.0, 0.0)
        for (k in 0..54) {
            val a = Math.toRadians(90.0 - k * 5.0) // clockwise from the top of a circle south of the road
            ramp += p(40.0 + r * Math.cos(a), -r + r * Math.sin(a))
        }
        ramp += p(40.0 - r, 300.0)
        assertFalse(RouteGeometry.goesBack(ramp, track))
        assertFalse(RouteGeometry.startsBehind(ramp, 90.0))
    }

    @Test fun `a turn off the road at once is not going back`() {
        val right = listOf(p(0.0, 0.0), p(5.0, 0.0), p(5.0, -400.0))
        assertFalse(RouteGeometry.goesBack(right, track))
    }

    @Test fun `a forward alternate of the open router leads while it costs little more`() {
        val back = route(listOf(p(0.0, 0.0), p(10.0, 0.0), p(10.0, 12.0), p(28.0, 12.0), p(28.0, 0.0), p(-300.0, 0.0)), 300.0)
        val on = route(listOf(p(0.0, 0.0), p(60.0, 0.0), p(60.0, 400.0)), 380.0)
        val turns = { x: Route -> RouteGeometry.goesBack(x.polyline, track) }
        val (google, open) = RouteGeometry.forwardPick(emptyList(), listOf(back, on), turns)
        assertTrue(google.isEmpty())
        assertSame(on, open.first())
        assertEquals(2, open.size)
        // Ten minutes more is not little: the way back stays first.
        val far = route(on.polyline, 900.0)
        assertSame(back, RouteGeometry.forwardPick(emptyList(), listOf(back, far), turns).second.first())
    }

    @Test fun `when the open route turns round too, Google's best is not set aside for it`() {
        val oBack = route(listOf(p(0.0, 0.0), p(30.0, 0.0), p(30.0, 20.0), p(-300.0, 20.0)), 300.0)
        val gBack = route(listOf(p(0.0, 0.0), p(-300.0, 0.0)), 240.0)
        val turns = { x: Route -> RouteGeometry.goesBack(x.polyline, track) || RouteGeometry.startsAgainst(x.polyline, 90.0) }
        val (google, _) = RouteGeometry.forwardPick(listOf(gBack), listOf(oBack), turns)
        assertSame(gBack, google.single())
        // One that goes on, for little more, is taken over it.
        val gOn = route(listOf(p(0.0, 0.0), p(60.0, 0.0), p(60.0, 400.0)), 300.0)
        assertSame(gOn, RouteGeometry.forwardPick(listOf(gBack, gOn), listOf(oBack), turns).first.single())
    }

    @Test fun `round a block beats turning round where the car is`() {
        val now = { x: Route -> RouteGeometry.startsAgainst(x.polyline, 90.0) || RouteGeometry.startsBehind(x.polyline, 90.0) }
        val turns = { x: Route -> now(x) || RouteGeometry.goesBack(x.polyline, track) }
        // Google: back west at once. The open router: right, right and back west along the road.
        val gHere = route(listOf(p(0.0, 0.0), p(-300.0, 0.0), p(-300.0, 400.0)), 240.0)
        val oBlock = route(listOf(p(0.0, 0.0), p(60.0, 0.0), p(60.0, -80.0), p(-40.0, -80.0), p(-40.0, 0.0), p(-300.0, 0.0), p(-300.0, 400.0)), 250.0)
        assertEquals(2, RouteGeometry.turnRank(gHere, turns, now))
        assertEquals(1, RouteGeometry.turnRank(oBlock, turns, now))
        val (google, open) = RouteGeometry.forwardPick(listOf(gHere), listOf(oBlock), turns, now)
        assertTrue("Google's turn on the spot is set aside", google.isEmpty())
        assertSame(oBlock, open.first())
        // A Google alternate round a block is taken before the open router's.
        val gBlock = route(oBlock.polyline, 270.0)
        assertSame(gBlock, RouteGeometry.forwardPick(listOf(gHere, gBlock), listOf(oBlock), turns, now).first.single())
        // One that goes on beats both.
        val gOn = route(listOf(p(0.0, 0.0), p(60.0, 0.0), p(60.0, 400.0)), 300.0)
        assertSame(gOn, RouteGeometry.forwardPick(listOf(gHere, gBlock, gOn), listOf(oBlock), turns, now).first.single())
        // Minutes more round the block is not little: Google's way stands.
        val far = route(oBlock.polyline, 900.0)
        assertSame(gHere, RouteGeometry.forwardPick(listOf(gHere), listOf(far), turns, now).first.first())
        // Without a test for where the car is, a route that turns round is one rank, as before.
        assertSame(gHere, RouteGeometry.forwardPick(listOf(gHere), listOf(oBlock), turns).first.single())
    }

    @Test fun `one router's answers alone lead with the one that turns round least`() {
        val now = { x: Route -> RouteGeometry.startsAgainst(x.polyline, 90.0) || RouteGeometry.startsBehind(x.polyline, 90.0) }
        val turns = { x: Route -> now(x) || RouteGeometry.goesBack(x.polyline, track) }
        val rank = { x: Route -> RouteGeometry.turnRank(x, turns, now) }
        val here = route(listOf(p(0.0, 0.0), p(-300.0, 0.0), p(-300.0, 400.0)), 240.0)
        val block = route(listOf(p(0.0, 0.0), p(60.0, 0.0), p(60.0, -80.0), p(-40.0, -80.0), p(-40.0, 0.0), p(-300.0, 0.0), p(-300.0, 400.0)), 280.0)
        val on = route(listOf(p(0.0, 0.0), p(60.0, 0.0), p(60.0, 400.0)), 330.0)
        assertSame(on, RouteGeometry.leastTurning(listOf(here, block, on), rank).first())
        assertSame(block, RouteGeometry.leastTurning(listOf(here, block), rank).first())
        assertEquals(2, RouteGeometry.leastTurning(listOf(here, block), rank).size)
        // The best that goes on is left as it is, and so is one whose way on costs minutes more.
        val first = listOf(on, here)
        assertSame(first, RouteGeometry.leastTurning(first, rank))
        val far = route(on.polyline, 900.0)
        assertSame(here, RouteGeometry.leastTurning(listOf(here, far), rank).first())
    }

    @Test fun `a stopped car keeps its course until its track turns off it`() {
        val at = p(0.0, 0.0)
        val before = (0..6).map { p(-30.0 + it * 5.0, 0.0) }
        // Crawled on along the road to a light: still pointing east.
        assertTrue(RouteGeometry.courseStillHeld(90.0, at, before + listOf(p(8.0, 0.5), p(16.0, 0.0), p(21.0, -0.5))))
        // Fixes wandering a few meters at the stop are not a turn.
        assertTrue(RouteGeometry.courseStillHeld(90.0, at, before + listOf(p(3.0, 4.0), p(-2.0, 5.0))))
        // Round a corner to the right at a crawl, stopped in the side street: south now.
        assertFalse(RouteGeometry.courseStillHeld(90.0, at, before + listOf(p(5.0, 0.0), p(7.0, -5.0), p(7.0, -11.0), p(7.0, -16.0))))
        // Turned in the road, the last leg west.
        assertFalse(RouteGeometry.courseStillHeld(90.0, at, before + listOf(p(6.0, 2.0), p(9.0, 6.0), p(3.0, 8.0), p(-12.0, 8.0))))
    }

    @Test fun `after its own U-turn the way on along the road is not turning round`() {
        // Recorded on Covell Blvd in Davis, a divided road: the car drove east past its turn and
        // took the median opening. The reroute from the crossover sent it west to the turn.
        val drove = listOf(
            LatLng(38.56074, -121.75087), LatLng(38.56074, -121.75049), LatLng(38.56073, -121.75011), LatLng(38.56072, -121.74973),
            LatLng(38.56072, -121.74935), LatLng(38.56071, -121.74897), LatLng(38.56071, -121.74859), LatLng(38.56071, -121.74822),
            LatLng(38.56070, -121.74784), LatLng(38.56070, -121.74748), LatLng(38.56078, -121.74744),
        )
        val west = listOf(
            LatLng(38.56080, -121.74749), LatLng(38.56083, -121.74982), LatLng(38.56088, -121.75013), LatLng(38.56090, -121.75021),
            LatLng(38.56094, -121.75028), LatLng(38.56102, -121.75037), LatLng(38.56119, -121.75044), LatLng(38.56178, -121.75043),
        )
        assertTrue("against the whole track it reads as going back", RouteGeometry.goesBack(west, drove))
        assertFalse(RouteGeometry.goesBack(west, RouteGeometry.sinceTurnRound(drove, 270.0)))
    }

    @Test fun `the track since a turn-round still catches going back again`() {
        // East 300 m, a U-turn across a 12 m median, then 100 m west: the car's own course is
        // read from its newest 15 m of track.
        val drove = track + listOf(p(0.0, 6.0), p(0.0, 12.0)) + (1..20).map { p(-it * 5.0, 12.0) }
        val since = RouteGeometry.sinceTurnRound(drove)
        assertTrue("the eastbound stretch is dropped", since.size < 25)
        assertFalse("on west", RouteGeometry.goesBack(listOf(p(-100.0, 12.0), p(-500.0, 12.0)), since))
        assertTrue("back east along it", RouteGeometry.goesBack(listOf(p(-100.0, 12.0), p(300.0, 12.0)), since))
    }

    @Test fun `a corner is not a turn-round`() {
        // East 300 m, then left and 60 m north: the whole track stays.
        val drove = track + (1..12).map { p(0.0, it * 5.0) }
        assertEquals(drove.size, RouteGeometry.sinceTurnRound(drove).size)
        assertEquals(drove.size, RouteGeometry.sinceTurnRound(drove, 0.0).size)
    }

    @Test fun `up a side street to turn round there and back along the road doubles back`() {
        // A divided road: on east 240 m, right down a side street 110 m, a U-turn in it, back up
        // 15 m over, left onto the westbound side 12 m north and west past where the car is.
        val loop = listOf(
            p(0.0, 0.0), p(240.0, 0.0), p(240.0, -110.0), p(255.0, -110.0), p(255.0, 12.0), p(-300.0, 12.0),
        )
        assertFalse("the road back is one the car has not driven within the look", RouteGeometry.goesBack(loop, track))
        assertFalse(RouteGeometry.startsAgainst(loop, 90.0))
        assertTrue(RouteGeometry.doublesBack(loop))
        // Ranked as turning round further on, it gives way to Google's route that goes on.
        val now = { x: Route -> RouteGeometry.startsAgainst(x.polyline, 90.0) || RouteGeometry.startsBehind(x.polyline, 90.0) }
        val turns = { x: Route -> now(x) || RouteGeometry.goesBack(x.polyline, track) || RouteGeometry.doublesBack(x.polyline) }
        val gLoop = route(loop, 856.0)
        val gOn = route(listOf(p(0.0, 0.0), p(240.0, 0.0), p(240.0, -110.0), p(240.0, -900.0)), 860.0)
        assertEquals(1, RouteGeometry.turnRank(gLoop, turns, now))
        assertSame(gOn, RouteGeometry.forwardPick(listOf(gLoop, gOn), emptyList(), turns, now).first.single())
    }

    @Test fun `a U-turn in the road further on doubles back`() {
        val uturn = listOf(p(0.0, 0.0), p(600.0, 0.0), p(600.0, 2.0), p(-300.0, 2.0))
        assertFalse(RouteGeometry.goesBack(uturn, track))
        assertTrue(RouteGeometry.doublesBack(uturn))
        assertFalse("past the end of the first leg it is the next leg's", RouteGeometry.doublesBack(uturn, upToM = 550.0))
        assertFalse("too far on to count", RouteGeometry.doublesBack(listOf(p(0.0, 0.0), p(1600.0, 0.0), p(1600.0, 2.0), p(0.0, 2.0))))
    }

    @Test fun `corners, a loop ramp and a switchback do not double back`() {
        assertFalse(RouteGeometry.doublesBack(listOf(p(0.0, 0.0), p(300.0, 0.0), p(300.0, 500.0), p(600.0, 500.0))))
        assertFalse(RouteGeometry.doublesBack(listOf(p(0.0, 0.0), p(300.0, 0.0), p(300.0, 100.0), p(0.0, 100.0))))
        val r = 50.0
        val ramp = ArrayList<LatLng>()
        ramp += p(0.0, 0.0); ramp += p(40.0, 0.0)
        for (k in 0..54) {
            val a = Math.toRadians(90.0 - k * 5.0)
            ramp += p(40.0 + r * Math.cos(a), -r + r * Math.sin(a))
        }
        ramp += p(40.0 - r, 300.0)
        assertFalse(RouteGeometry.doublesBack(ramp))
        // A hairpin 12 m across whose legs part at 20 degrees.
        val hairpin = ArrayList<LatLng>()
        hairpin += p(-200.0, 0.0); hairpin += p(0.0, 0.0)
        for (k in 1..17) {
            val a = Math.toRadians(-90.0 + k * 10.0)
            hairpin += p(6.0 * Math.cos(a), 6.0 + 6.0 * Math.sin(a))
        }
        val t = Math.toRadians(20.0)
        hairpin += p(-300.0 * Math.cos(t), 12.0 + 300.0 * Math.sin(t))
        assertFalse(RouteGeometry.doublesBack(hairpin))
    }

    /** A car going east that has just passed its left turn: the routers' answers as a recorded
     *  drive had them. Google's best begins on the street just passed, 18 m off. */
    private val passed = route(listOf(p(-8.0, 18.0), p(-8.0, 400.0)), 412.0)
    private val ahead = route(listOf(p(0.0, 0.0), p(300.0, 0.0), p(300.0, 400.0)), 440.0)
    private val aheadLonger = route(ahead.polyline, 470.0)
    private val onAhead = { x: Route -> if (RouteGeometry.startsAgainst(x.polyline, 90.0)) 2 else 0 }
    private val onCross = { x: Route -> RouteGeometry.startsSideways(x.polyline, 90.0) }
    private fun lead(google: List<Route>, open: List<Route>, extraS: Double = 60.0): Route =
        RouteGeometry.straightOn(google, open, onAhead, onCross, extraS).let { (g, o) -> g.firstOrNull() ?: o.first() }

    @Test fun `a route that begins on the cross street just passed is sideways`() {
        assertTrue(RouteGeometry.startsSideways(passed.polyline, 90.0))
        assertTrue("the same to the right", RouteGeometry.startsSideways(listOf(p(-8.0, -5.0), p(-8.0, -400.0)), 90.0))
        assertTrue("a turn under the car", RouteGeometry.startsSideways(listOf(p(0.0, 0.0), p(5.0, 0.0), p(5.0, 400.0)), 90.0))
        assertFalse(RouteGeometry.startsSideways(ahead.polyline, 90.0))
        assertFalse("a turn with room to make it", RouteGeometry.startsSideways(listOf(p(0.0, 0.0), p(25.0, 0.0), p(25.0, 400.0)), 90.0))
        assertFalse("a fork or a ramp", RouteGeometry.startsSideways(listOf(p(0.0, 0.0), p(200.0, 150.0)), 90.0))
        assertFalse("too short to say", RouteGeometry.startsSideways(listOf(p(0.0, 0.0), p(0.0, 10.0)), 90.0))
        // On the far side of a turn the car is half way through, the way out is not sideways.
        assertFalse(RouteGeometry.startsSideways(listOf(p(0.0, 0.0), p(0.0, 400.0)), 45.0))
    }

    @Test fun `a route the car's way leads over one on the street just passed, for up to a minute more`() {
        // The rules for turning round saw nothing wrong with the one on the cross street.
        assertSame(passed, RouteGeometry.forwardPick(listOf(passed, ahead, aheadLonger), listOf(route(ahead.polyline, 357.0)), { onAhead(it) > 0 }).first.first())
        val (google, open) = RouteGeometry.straightOn(listOf(passed, ahead, aheadLonger), listOf(route(ahead.polyline, 357.0)), onAhead, onCross, 60.0)
        assertEquals("left out, not moved down: the answer is put in order of time later", listOf(ahead, aheadLonger), google)
        assertEquals(1, open.size)
        assertEquals("the open route stays, Google's line is built against it", 1, RouteGeometry.straightOn(listOf(passed, ahead), listOf(passed), onAhead, onCross, 60.0).second.size)
        // Over a minute more, the best stands: the driver may still go round for it.
        val far = route(ahead.polyline, 480.0)
        assertSame(passed, lead(listOf(passed, far), emptyList()))
        // With traffic on both, the times with traffic count.
        val jammed = passed.copy(durationInTrafficSeconds = 450.0); val farInTraffic = far.copy(durationInTrafficSeconds = 500.0)
        assertSame(farInTraffic, lead(listOf(jammed, farInTraffic), emptyList()))
        assertSame("the switch off", passed, lead(listOf(passed, ahead), emptyList(), extraS = 0.0))
    }

    @Test fun `the open router's way on is taken when Google has none`() {
        val open = route(ahead.polyline, 380.0)
        val (google, others) = RouteGeometry.straightOn(listOf(passed), listOf(open), onAhead, onCross, 60.0)
        assertTrue(google.isEmpty())
        assertSame(open, others.single())
        // Its clock runs fast: twice as long a way at the same time is not a minute more.
        assertSame(passed, lead(listOf(passed), listOf(open.copy(distanceMeters = 2000.0))))
        // The open router alone, its alternate going on.
        val cross = route(passed.polyline, 350.0)
        assertSame(open, lead(emptyList(), listOf(cross, open)))
    }

    @Test fun `with every route on the cross street, or a best that turns round, nothing changes`() {
        val other = route(passed.polyline, 430.0)
        val google = listOf(passed, other); val open = listOf(route(passed.polyline, 400.0))
        val (g, o) = RouteGeometry.straightOn(google, open, onAhead, onCross, 60.0)
        assertSame(google, g); assertSame(open, o)
        val back = route(listOf(p(0.0, 0.0), p(-300.0, 0.0)), 300.0)
        assertSame("turning round has its own rules", back, lead(listOf(back, ahead), emptyList()))
        // A way on that turns the car round is no way on.
        assertSame(passed, lead(listOf(passed, back), emptyList()))
        assertSame(ahead, lead(listOf(ahead, passed), emptyList()))
    }
}

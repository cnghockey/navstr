package app.vela.core.data

import app.vela.core.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime

/** One trimmed record per case, in the shape each agency served on 2026-12-22. */
class RoadEventFeedsTest {
    private fun ms(zone: String, y: Int, mo: Int, d: Int, h: Int, mi: Int = 0) =
        ZonedDateTime.of(y, mo, d, h, mi, 0, 0, ZoneId.of(zone)).toInstant().toEpochMilli()

    private fun v4(impact: String, road: String = "I-80", type: String = "work-zone", geometry: String = """{"type":"MultiPoint","coordinates":[[-93.51,41.68],[-93.45,41.69]]}""") =
        """{"type":"Feature","properties":{"core_details":{"event_type":"$type","road_names":["$road"],"direction":"eastbound"},"start_date":"2026-08-28T19:00:00Z","end_date":"2026-12-31T21:00:00Z","vehicle_impact":"$impact"},"geometry":$geometry}"""

    private fun feed(vararg f: String) = """{"feed_info":{"version":"4.1"},"type":"FeatureCollection","features":[${f.joinToString()}]}"""

    @Test fun `a work zone reads with its direction, dates and ends`() {
        val e = RoadEventFeeds.parseWzdx(feed(v4("some-lanes-closed"))).single()
        assertEquals(RoadEventKind.WORK, e.kind)
        assertEquals(setOf(Compass.EAST), e.directions)
        assertTrue(e.endsOnly)
        assertEquals(LatLng(41.68, -93.51), e.line.first())
        assertEquals(ms("UTC", 2026, 8, 28, 19), e.fromMs)
        assertEquals(ms("UTC", 2026, 12, 31, 21), e.untilMs)
    }

    @Test fun `every lane closed is a closure, every lane open is nothing`() {
        assertEquals(RoadEventKind.CLOSURE, RoadEventFeeds.parseWzdx(feed(v4("all-lanes-closed", road = "US-63"))).single().kind)
        assertTrue(RoadEventFeeds.parseWzdx(feed(v4("all-lanes-open"))).isEmpty())
    }

    @Test fun `a closure with no road name is left out, and one on an Interstate is told as work`() {
        assertTrue(RoadEventFeeds.parseWzdx(feed(v4("all-lanes-closed", road = ""))).isEmpty())
        assertEquals(RoadEventKind.WORK, RoadEventFeeds.parseWzdx(feed(v4("all-lanes-closed", road = "I-135"))).single().kind)
        assertEquals(RoadEventKind.WORK, RoadEventFeeds.parseWzdx(feed(v4("all-lanes-closed", road = "IS 70"))).single().kind)
    }

    @Test fun `a ramp told only by its lanes or its description is left out`() {
        fun with(impact: String, more: String) = RoadEventFeeds.parseWzdx(feed(v4(impact, road = "SR-826").replace("\"vehicle_impact\"", "$more,\"vehicle_impact\"")))
        val ramp = """"lanes":[{"type":"shoulder","status":"closed"},{"type":"entrance-ramp","status":"closed"}]"""
        assertTrue(with("some-lanes-closed", ramp).isEmpty())
        assertEquals(1, with("some-lanes-closed", ramp.replace("shoulder", "general")).size)
        fun said(impact: String, text: String) = RoadEventFeeds.parseWzdx(feed(v4(impact, road = "US 54").replace("\"direction\"", "\"description\":\"$text\",\"direction\"")))
        assertTrue(said("all-lanes-closed", "Entrance Ramp Closed").isEmpty())
        assertTrue(said("some-lanes-closed", "Ramp Lane Closure on US 54").isEmpty())
        assertEquals(1, said("some-lanes-closed", "Right lane closed past the ramp from US 75").size)
    }

    @Test fun `works that close only a shoulder or a ramp, told in words, are left out`() {
        fun said(text: String, impact: String = "unknown") = RoadEventFeeds.parseWzdx(feed(v4(impact).replace("\"direction\"", "\"description\":\"$text\",\"direction\""))).size
        assertEquals(0, said("Road construction on I-16 eastbound at SR 307/Dean Forest Road. Right shoulder closed."))
        assertEquals(0, said("Road maintenance on I-75 southbound exit to SR 166. Left shoulder closed; right exit ramp 1 of 2 closed."))
        assertEquals(0, said("Exit Ramp Closed, Construction Work"))
        assertEquals(1, said("Road maintenance on I-85 northbound. Left shoulder closed; HOV lanes closed."))
        assertEquals(1, said("Right Shoulder Closed, Left Lane Closed"))
        assertEquals(1, said("Shoulder Closed, Speed Restriction, Construction Work"))
        assertEquals(1, said("Rolling closures on I-16 eastbound. Right shoulder closed."))
        assertEquals(1, said("Road construction on I-16 eastbound past SR 119."))
        // The agency's own word goes first.
        assertEquals(1, said("Right shoulder closed.", impact = "some-lanes-closed"))
    }

    @Test fun `Alberta and the Maritimes tell their lanes in words`() {
        fun said(impact: String, text: String, inWords: Boolean = true) =
            RoadEventFeeds.parseWzdx(feed(v4(impact, road = "HWY-2").replace("\"direction\"", "\"description\":\"$text\",\"direction\"")), inWords).map { it.kind }
        val work = listOf(RoadEventKind.WORK)
        assertEquals(work, said("all-lanes-open", "Construction Work on Deerfoot Trl Both Directions. Speed Restriction: 80km/hr  Activities: Lane closure, Traffic congestion"))
        assertEquals(work, said("all-lanes-open", "Under Construction on HWY-101 at Beaver Dam. Activities: Be prepared to stop, One lane traffic, Traffic lights present"))
        assertEquals("nothing changes", emptyList<RoadEventKind>(), said("all-lanes-open", "Project in Winter Shutdown on HWY-2. Activities: Drive with caution"))
        assertEquals("a ramp", emptyList<RoadEventKind>(), said("all-lanes-open", "Construction Work on ramp from Deerfoot Trl to Bow Bottom Trl SE. Activities: Lane closure"))
        assertEquals("one lane with lights is no closure", work, said("all-lanes-closed", "Under Construction on HWY-10 at Salmon River. All lanes closed. Activities: Local detour, One lane traffic, Traffic lights present"))
        assertEquals(listOf(RoadEventKind.CLOSURE), said("all-lanes-closed", "Bridge Repair on Jalbert Rd. All lanes closed. Activities: Impassable, Local detour."))
        assertEquals("the other agencies fill their lanes in", emptyList<RoadEventKind>(), said("all-lanes-open", "Activities: Lane closure", inWords = false))
    }

    @Test fun `Missouri's bare numbers do not name the highway for the street beside it`() {
        fun names(vararg n: String) = RoadEventFeeds.parseWzdx(feed(v4("all-lanes-closed").replace("[\"I-80\"]", n.joinToString(",", "[", "]") { "\"$it\"" }))).single().roads
        assertEquals(listOf("I-70 DR SE", "OR 70"), names("I-70 DR SE", "70", "OR 70"))
        assertEquals(listOf("005"), names("005"))
    }

    @Test fun `a detour and works on a ramp are left out`() {
        assertTrue(RoadEventFeeds.parseWzdx(feed(v4("all-lanes-closed", type = "detour"))).isEmpty())
        assertTrue(RoadEventFeeds.parseWzdx(feed(v4("all-lanes-closed", road = "RAMP: I-380N TO WRIGHT BROTHERS BOULEVARD"))).isEmpty())
        assertEquals(1, RoadEventFeeds.parseWzdx(feed(v4("all-lanes-closed", road = "Rampart Street"))).size)
    }

    @Test fun `version 3 has the fields on the record itself`() {
        val body = """{"features":[{"type":"Feature","properties":{"event_type":"work-zone","road_names":["Rue X"],"direction":"southbound","event_status":"active","vehicle_impact":"some-lanes-closed","start_date":"2026-12-11T12:00:00Z","end_date":"2027-01-15T22:00:00Z"},"geometry":{"type":"LineString","coordinates":[[-121.0,38.0],[-121.0,37.99]]}}]}"""
        val e = RoadEventFeeds.parseWzdx(body).single()
        assertEquals(setOf(Compass.SOUTH), e.directions)
        assertFalse(e.endsOnly)
        assertTrue(RoadEventFeeds.parseWzdx(body.replace("\"active\"", "\"cancelled\"")).isEmpty())
    }

    @Test fun `British Columbia, an incident with no end and a closed road`() {
        val body = """{"events":[
          {"status":"ACTIVE","schedule":{"intervals":["2026-06-25T00:46/"]},"event_type":"INCIDENT","geography":{"type":"Point","coordinates":[-121.4718,49.3624]},"roads":[{"name":"Other Roads","from":"Silver Skagit Road","direction":"BOTH","state":"ALL_LANES_OPEN"}]},
          {"status":"ACTIVE","schedule":{"intervals":["2026-11-06T15:00/2027-04-01T15:00"]},"event_type":"ROAD_CONDITION","geography":{"type":"LineString","coordinates":[[-122.13208,51.18371],[-122.13418,51.18283]]},"roads":[{"name":"X","direction":"N","state":"CLOSED"}]},
          {"status":"ACTIVE","schedule":{"intervals":["2026-11-06T15:00/"]},"event_type":"ROAD_CONDITION","geography":{"type":"Point","coordinates":[-122.1,51.1]},"roads":[{"name":"X","direction":"BOTH","state":"SOME_LANES_CLOSED"}]}]}"""
        val (incident, closed) = RoadEventFeeds.parseOpen511(body)
        assertEquals(RoadEventKind.INCIDENT, incident.kind)
        assertEquals(ms("UTC", 2026, 6, 25, 0, 46), incident.fromMs)
        assertEquals(null, incident.untilMs)
        assertTrue(incident.directions.isEmpty())
        assertEquals(listOf("Silver Skagit Road"), incident.roads)
        assertEquals(RoadEventKind.CLOSURE, closed.kind)
        assertEquals(setOf(Compass.NORTH), closed.directions)
        assertEquals(listOf("X"), closed.roads)
        assertEquals(2, RoadEventFeeds.parseOpen511(body).size)
    }

    @Test fun `the New York Thruway gives a point, a route and a local end time`() {
        val body = """<?xml version="1.0"?><events><lastupdatetime>12/22/2026 1:09:27 AM</lastupdatetime>
          <event category="roadwork" eventtype="road maintenance operations" latitude="42.24071" longitude="-73.89592" route="I-87 - NYS Thruway" direction="southbound" eventdesc="right lane closed between exit 21 and exit 20 " expirationdatetime="12/22/2026 6:30 AM"></event>
          <event category="incident" latitude="42.83488" longitude="-78.79309" route="I-90 - NYS Thruway" direction="eastbound" eventdesc="disabled vehicle on the exit ramp" expirationdatetime="12/22/2026 6:30 AM"></event></events>"""
        val e = RoadEventFeeds.parseThruway(body).single()
        assertEquals(listOf("I-87"), e.roads)
        assertEquals(setOf(Compass.SOUTH), e.directions)
        assertEquals(ms("America/New_York", 2026, 12, 22, 6, 30), e.untilMs)
    }

    private fun toronto(extra: String) =
        """{"Closure":[{"roadClass":"Expressway","startTime":"1797480000000","endTime":"1798452000000","expired":0,"scheduleMonday":"23:00-05:00","scheduleTuesday":null,"geoPolyline":"[-79.436000,43.700350],[-79.436170,43.700640]",$extra}]}"""

    @Test fun `Toronto night works hold past midnight and not by day`() {
        val e = RoadEventFeeds.parseToronto(toronto(""""type":"CONSTRUCTION","maxImpact":"High"""")).single()
        assertEquals(LatLng(43.70035, -79.436), e.line.first())
        val z = "America/Toronto" // 2026-12-21 is a Monday
        assertTrue(QuebecRoadEvents.inForce(e, ms(z, 2026, 12, 21, 23, 30)))
        assertTrue(QuebecRoadEvents.inForce(e, ms(z, 2026, 12, 22, 4, 30)))
        assertFalse(QuebecRoadEvents.inForce(e, ms(z, 2026, 12, 21, 12)))
        assertFalse(QuebecRoadEvents.inForce(e, ms(z, 2026, 12, 21, 4, 30))) // Sunday has no shift
        assertFalse(QuebecRoadEvents.inForce(e, ms(z, 2026, 12, 22, 23, 30)))
    }

    @Test fun `Toronto low impact works and ramps are left out`() {
        assertTrue(RoadEventFeeds.parseToronto(toronto(""""type":"CONSTRUCTION","maxImpact":"Low"""")).isEmpty())
        assertEquals(RoadEventKind.CLOSURE, RoadEventFeeds.parseToronto(toronto(""""type":"ROAD_CLOSED","maxImpact":"Low"""")).single().kind)
        assertTrue(RoadEventFeeds.parseToronto(toronto(""""type":"ROAD_CLOSED"""").replace("Expressway", "Expressway Ramp")).isEmpty())
    }

    @Test fun `Ottawa gives a street and a point held as text`() {
        fun one(street: String, lanes: String) = """{"events":[{"mainStreet":"$street","schedule":[{"startDateTime":"2026-03-25T07:00","endDateTime":"2026-12-31T17:00"}],"lanes":"$lanes","geodata":{"coordinates":"[-75.666816, 45.377185]","type":"POINT"},"status":"ACTIVE"}]}"""
        val e = RoadEventFeeds.parseOttawa(one("Bank", "lane reductions in both directions")).single()
        assertEquals(RoadEventKind.WORK, e.kind)
        assertEquals(listOf("Bank"), e.roads)
        assertEquals(LatLng(45.377185, -75.666816), e.line.single())
        assertEquals(ms("America/Toronto", 2026, 12, 31, 17), e.untilMs)
        assertEquals(RoadEventKind.CLOSURE, RoadEventFeeds.parseOttawa(one("Byron", "closed")).single().kind)
        assertTrue(RoadEventFeeds.parseOttawa(one("ST-LAURENT, BOUL", "bus lane closed")).isEmpty())
        assertTrue(RoadEventFeeds.parseOttawa(one("174 E/B Off-ramp", "closed")).isEmpty())
    }

    @Test fun `Montreal permits join their impacts, and only traffic lanes count`() {
        val works = "\uFEFFid,occupancy_name,duration_start_date,duration_end_date,duration_days_mon_active,duration_days_mon_all_day_round,duration_days_mon_start_time,duration_days_mon_end_time,duration_days_tue_active,duration_days_tue_all_day_round,longitude,latitude\r\n" +
            "p1,\"Works, \"\"phase 2\"\"\",2026-03-30T20:00:00Z,2026-12-31T18:59:59Z,t,f,07:00,17:00,f,f,-121.0,38.1\r\n"
        val impacts = "id_request,streetimpacttype,shortname\r\n" +
            "p1,Voie de stationnement obstruée,Exemple\r\np1,Voie de stationnement et voie de circulation obstruées,Exemple\r\np1,Rue barrée,Du Test\r\nother,Rue barrée,Exemple\r\n"
        val (work, closed) = RoadEventFeeds.parseMontreal(works, impacts)
        assertEquals(2, RoadEventFeeds.parseMontreal(works, impacts).size)
        assertEquals(RoadEventKind.WORK to listOf("Exemple"), work.kind to work.roads)
        assertEquals(RoadEventKind.CLOSURE to listOf("Du Test"), closed.kind to closed.roads)
        assertEquals(mapOf(DayOfWeek.MONDAY to listOf(420..1020)), work.hours)
        assertEquals(LatLng(38.1, -121.0), work.line.single())
        assertTrue("no zone file", closed.area.isEmpty())
    }

    @Test fun `a closed street in Montreal gets the outline the city drew, lane works do not`() {
        val works = "id,duration_start_date,duration_end_date,longitude,latitude\np1,2026-03-30T20:00:00Z,2026-12-31T18:59:59Z,-121.0,38.1\n"
        val impacts = "id_request,streetimpacttype,shortname\np1,Voie de circulation obstruée,Exemple\np1,Rue barrée,Du Test\n"
        fun zones(id: String, type: String = "Polygon") = """{"type":"FeatureCollection","features":[{"type":"Feature","geometry":{"type":"$type",
            "coordinates":[[[-121.0001,38.1],[-121.0,38.1],[-121.0,38.102],[-121.0001,38.1]]]},"properties":{"id":"$id"}}]}"""
        val (work, closed) = RoadEventFeeds.parseMontreal(works, impacts, zones("p1"))
        assertTrue(work.area.isEmpty())
        assertEquals(LatLng(38.1, -121.0001), closed.area.first())
        assertEquals(4, closed.area.size)
        for (other in listOf(zones("p2"), zones("p1", "Point"), "", "RBAC: access denied"))
            assertEquals(other, listOf(0, 0), RoadEventFeeds.parseMontreal(works, impacts, other).map { it.area.size })
    }

    @Test fun `an Autobahn work zone runs the way its traffic does`() {
        fun one(blocked: String, type: String, future: Boolean = false) = """{"roadworks":[{"isBlocked":"$blocked","future":$future,"display_type":"$type","startTimestamp":"2026-11-12T05:00:00+01:00","coordinate":{"lat":48.8718,"long":11.4677},"description":["Beginn: 12.11.26 um 05:00 Uhr","Ende: 08.03.27 um 06:00 Uhr","(Ende der Gesamtmaßnahme: 02.07.27)"],"geometry":{"type":"LineString","coordinates":[[11.46773,48.871817],[11.4673959,48.8699695]]}}]}"""
        val e = RoadEventFeeds.parseAutobahn(one("false", "ROADWORKS")).single()
        assertEquals(RoadEventKind.WORK, e.kind)
        assertTrue(e.oneWay)
        assertEquals(ms("Europe/Berlin", 2027, 3, 8, 6), e.untilMs)
        assertEquals(RoadEventKind.CLOSURE, RoadEventFeeds.parseAutobahn(one("true", "ROADWORKS")).single().kind)
        assertTrue(RoadEventFeeds.parseAutobahn(one("true", "CLOSURE_ENTRY_EXIT")).isEmpty())
        assertTrue(RoadEventFeeds.parseAutobahn(one("false", "ROADWORKS", future = true)).isEmpty())
    }

    private fun french(type: String, inner: String, status: String = "definedByValidityTimeSpec") =
        """<d2:situation><ns2:situationRecord xsi:type="ns2:$type" id="1" version="4"><ns2:validity><ns2:validityStatus>$status</ns2:validityStatus><ns2:validityTimeSpecification><ns2:overallStartTime>2026-12-01T08:00:00.071+01:00</ns2:overallStartTime></ns2:validityTimeSpecification></ns2:validity><ns2:groupOfLocations xsi:type="ns2:Linear"><ns2:tpegLinearLocation><ns2:tpegDirection>eastBound</ns2:tpegDirection><ns2:to xsi:type="ns2:TpegNonJunctionPoint"><ns2:pointCoordinates><ns2:latitude>48.104973</ns2:latitude><ns2:longitude>-1.7477167</ns2:longitude></ns2:pointCoordinates></ns2:to><ns2:from xsi:type="ns2:TpegNonJunctionPoint"><ns2:pointCoordinates><ns2:latitude>48.102207</ns2:latitude><ns2:longitude>-1.7527946</ns2:longitude></ns2:pointCoordinates></ns2:from></ns2:tpegLinearLocation><ns2:linearElement><ns2:roadNumber>N0024</ns2:roadNumber></ns2:linearElement></ns2:groupOfLocations>$inner</ns2:situationRecord></d2:situation>"""

    @Test fun `a French record gives the two ends of the stretch and the road's number`() {
        val e = RoadEventFeeds.parseDatex(french("MaintenanceWorks", "") + french("Accident", "")).first()
        assertEquals(2, RoadEventFeeds.parseDatex(french("MaintenanceWorks", "") + french("Accident", "")).size)
        assertEquals(RoadEventKind.WORK, e.kind)
        assertEquals(listOf(LatLng(48.102207, -1.7527946), LatLng(48.104973, -1.7477167)), e.line)
        assertTrue(e.endsOnly)
        assertEquals(listOf("N0024"), e.roads)
        assertEquals(setOf(Compass.EAST), e.directions)
    }

    @Test fun `French lane rules count when they change the road, not a weight limit`() {
        fun lanes(what: String) = french("RoadOrCarriagewayOrLaneManagement", "<ns2:roadOrCarriagewayOrLaneManagementType>$what</ns2:roadOrCarriagewayOrLaneManagementType>")
        assertEquals(RoadEventKind.CLOSURE, RoadEventFeeds.parseDatex(lanes("roadClosed")).single().kind)
        assertEquals(RoadEventKind.WORK, RoadEventFeeds.parseDatex(lanes("laneClosures")).single().kind)
        assertTrue(RoadEventFeeds.parseDatex(lanes("weightRestrictionInOperation")).isEmpty())
        assertTrue(RoadEventFeeds.parseDatex(french("MaintenanceWorks", "", status = "suspended")).isEmpty())
    }

    private fun european(type: String, inner: String) =
        """<sit:situationRecord id="1" version="2" xsi:type="sit:$type"><sit:validity><com:validityStatus>active</com:validityStatus></sit:validity>$inner</sit:situationRecord>"""

    private fun managed(what: String, more: String = "") = european(
        "RoadOrCarriagewayOrLaneManagement",
        "$more<loc:roadName>N-400</loc:roadName><loc:tpegDirection>northEastBound</loc:tpegDirection>" +
            """<loc:to xsi:type="loc:TpegNonJunctionPoint"><loc:latitude>39.994</loc:latitude><loc:longitude>-3.605</loc:longitude></loc:to>""" +
            """<loc:from xsi:type="loc:TpegNonJunctionPoint"><loc:latitude>39.993</loc:latitude><loc:longitude>-3.607</loc:longitude></loc:from>""" +
            "<sit:roadOrCarriagewayOrLaneManagementType>$what</sit:roadOrCarriagewayOrLaneManagementType>",
    )

    @Test fun `a Spanish record names its road and one of eight directions`() {
        val e = RoadEventFeeds.parseDatex(managed("laneClosures", "<sit:causeType>roadMaintenance</sit:causeType>")).single()
        assertEquals(RoadEventKind.WORK, e.kind)
        assertEquals(listOf("N-400"), e.roads)
        assertEquals(setOf(Compass.NORTH, Compass.EAST), e.directions)
        assertEquals(listOf(LatLng(39.993, -3.607), LatLng(39.994, -3.605)), e.line)
        assertTrue(e.endsOnly)
        assertFalse(e.oneWay)
        assertEquals(RoadEventKind.INCIDENT, RoadEventFeeds.parseDatex(managed("laneClosures", "<sit:causeType>accident</sit:causeType>")).single().kind)
    }

    @Test fun `a rule for lorries only, and works beside the lanes, are left out`() {
        fun vehicles(vararg v: String) = v.joinToString("", "<sit:forVehiclesWithCharacteristicsOf>", "</sit:forVehiclesWithCharacteristicsOf>") { "<com:vehicleType>\n <com:vehicleType>$it</com:vehicleType></com:vehicleType>" }
        assertTrue(RoadEventFeeds.parseDatex(managed("roadClosed", vehicles("heavyVehicle", "bus"))).isEmpty())
        assertEquals(RoadEventKind.CLOSURE, RoadEventFeeds.parseDatex(managed("roadClosed", vehicles("anyVehicle"))).single().kind)
        fun lanes(vararg l: String) = l.joinToString("") { "<loc:lane><loc:laneUsage>$it</loc:laneUsage></loc:lane>" }
        assertTrue(RoadEventFeeds.parseDatex(managed("laneClosures", lanes("hardShoulder"))).isEmpty())
        assertEquals(1, RoadEventFeeds.parseDatex(managed("laneClosures", lanes("hardShoulder", "rightLane"))).size)
        val lorry = french("VehicleObstruction", "<ns2:vehicleType>lorry</ns2:vehicleType><ns2:lane>hardShoulder</ns2:lane>")
        assertEquals("a lorry that broke down", RoadEventKind.INCIDENT, RoadEventFeeds.parseDatex(lorry).single().kind)
    }

    @Test fun `a Dutch record draws its line the way the traffic goes, and a line in a national grid is no place`() {
        fun drawn(srs: String, vararg parts: String) = european(
            "MaintenanceWorks", parts.joinToString("") { """<loc:gmlLineString srsName="$srs"><loc:posList>$it</loc:posList></loc:gmlLineString>""" },
        )
        val e = RoadEventFeeds.parseDatex(drawn("WGS 84", "51.953 5.127 51.952 5.128 51.951 5.130", "51.950 5.131 51.949 5.133")).single()
        assertEquals(5, e.line.size)
        assertEquals(LatLng(51.953, 5.127), e.line.first())
        assertTrue(e.oneWay)
        assertFalse(e.endsOnly)
        assertTrue(RoadEventFeeds.parseDatex(drawn("EPSG:31370", "68490.75 163944.58 68494.09 163946.77")).isEmpty())
        assertEquals(1, RoadEventFeeds.datexRecords(drawn("EPSG:31370", "68490.75 163944.58"))!!.count)
    }

    @Test fun `a page in place of a file reads as nothing`() {
        val page = "<!DOCTYPE html><html><body>502</body></html>"
        assertTrue(RoadEventFeeds.parseWzdx(page).isEmpty())
        assertTrue(RoadEventFeeds.parseOpen511(page).isEmpty())
        assertTrue(RoadEventFeeds.parseThruway(page).isEmpty())
        assertTrue(RoadEventFeeds.parseMontreal(page, page).isEmpty())
        assertTrue(RoadEventFeeds.parseAutobahn("").isEmpty())
        assertTrue(RoadEventFeeds.parseDatex(page).isEmpty())
    }

    // --- 511 Ontario, from the samples in its documentation -----------------------------------------

    private fun ontario(vararg change: Pair<String, String>): List<RoadEvent> {
        var r = """{"ID":1968,"Organization":"MTO","RoadwayName":"HWY 400","DirectionOfTravel":"Southbound","Description":"Nightly Closure-Construction on HWY 400 Southbound between BASS PRO MILLS DRIVE and HIGHWAY 7.","StartDate":1745802000,"PlannedEndDate":1746262800,"LanesAffected":"4 Alternating Lane(s)","Latitude":43.82064,"Longitude":-79.5456,"LatitudeSecondary":null,"LongitudeSecondary":null,"EventType":"roadwork","IsFullClosure":false,"Comment":"Detailed closure information is as follows: Sun-Thurs: 21:00-06:00, Some lanes may be open during this period. Fri: 21:00-08:00, Some lanes may be open during this period. Nearby ramps may be affected.","EncodedPolyline":null}"""
        for ((a, b) in change) { assertTrue(a, a in r); r = r.replace(a, b) }
        return RoadEventFeeds.parseOntario("""{"source":"Ontario 511","fetched":1745900000,"events":[$r]}""")
    }

    @Test fun `an Ontario work zone reads with its highway, direction, dates and night hours`() {
        val e = ontario().single()
        assertEquals(RoadEventKind.WORK, e.kind)
        assertEquals(listOf("HWY 400"), e.roads)
        assertEquals(true, RoadNames.same(e.roads, null, "ON 400"))
        assertEquals(setOf(Compass.SOUTH), e.directions)
        assertEquals(LatLng(43.82064, -79.5456), e.line.single())
        assertEquals(1_745_802_000_000L, e.fromMs)
        assertEquals(1_746_262_800_000L, e.untilMs)
        val z = "America/Toronto" // 2025-04-28 is a Monday
        assertTrue(QuebecRoadEvents.inForce(e, ms(z, 2025, 4, 28, 22)))
        assertTrue(QuebecRoadEvents.inForce(e, ms(z, 2025, 4, 29, 5, 30)))
        assertFalse(QuebecRoadEvents.inForce(e, ms(z, 2025, 4, 29, 12)))
        assertFalse("past its last day", QuebecRoadEvents.inForce(e, ms(z, 2025, 5, 3, 7)))
        val longer = e.copy(untilMs = null)
        assertTrue(QuebecRoadEvents.inForce(longer, ms(z, 2025, 5, 3, 7))) // Friday's shift ends at 8 on Saturday
        assertFalse(QuebecRoadEvents.inForce(longer, ms(z, 2025, 5, 3, 22))) // Saturday has none
    }

    @Test fun `Ontario hours in other words, or none`() {
        val all = RoadEventFeeds.weekHours("Detailed closure information is as follows: All days: 23:59-05:00")!!
        assertEquals(7, all.size)
        assertEquals(listOf(1439..1740), all[DayOfWeek.SUNDAY])
        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), RoadEventFeeds.weekHours("Mon, Wed: 9:00-15:00")!!.keys)
        assertEquals(null, RoadEventFeeds.weekHours("May 03, 2024 - May 10, 2024"))
    }

    // The live file has no comment at all: the text says "Nightly" or "Daily", and the hours are
    // those of the first start and the last end.
    private val noComment = "\"Comment\":\"Detailed closure information is as follows: Sun-Thurs: 21:00-06:00, Some lanes may be open during this period. Fri: 21:00-08:00, Some lanes may be open during this period. Nearby ramps may be affected.\"" to "\"Comment\":null"

    private fun ontarioWork(from: Long, until: Long, vararg change: Pair<String, String>): RoadEvent =
        ontario(noComment, "1745802000" to "${from / 1000}", "1746262800" to "${until / 1000}", *change).single()

    @Test fun `Ontario night work is not told at noon`() {
        val z = "America/Toronto"
        val e = ontarioWork(ms(z, 2026, 12, 20, 22), ms(z, 2026, 12, 24, 6))
        assertFalse(QuebecRoadEvents.inForce(e, ms(z, 2026, 12, 22, 12, 30)))
        assertTrue(QuebecRoadEvents.inForce(e, ms(z, 2026, 12, 22, 23)))
        assertTrue(QuebecRoadEvents.inForce(e, ms(z, 2026, 12, 23, 5)))
        assertFalse("its last night is over", QuebecRoadEvents.inForce(e, ms(z, 2026, 12, 24, 23)))
        val afterMidnight = ontarioWork(ms(z, 2026, 12, 21, 0), ms(z, 2026, 12, 23, 5))
        assertTrue(QuebecRoadEvents.inForce(afterMidnight, ms(z, 2026, 12, 22, 3)))
        assertFalse(QuebecRoadEvents.inForce(afterMidnight, ms(z, 2026, 12, 22, 22)))
        val morningStart = ontarioWork(ms(z, 2026, 12, 21, 9), ms(z, 2026, 12, 23, 3))
        assertFalse(QuebecRoadEvents.inForce(morningStart, ms(z, 2026, 12, 22, 12)))
        assertTrue(QuebecRoadEvents.inForce(morningStart, ms(z, 2026, 12, 22, 21)))
    }

    @Test fun `Ontario day work is not told at night, and other work is told at any hour`() {
        val z = "America/Toronto"
        val daily = "Nightly Closure-Construction" to "Daily Moving Maintenance Closure"
        val e = ontarioWork(ms(z, 2026, 12, 21, 9), ms(z, 2026, 12, 24, 16), daily)
        assertTrue(QuebecRoadEvents.inForce(e, ms(z, 2026, 12, 22, 12)))
        assertFalse(QuebecRoadEvents.inForce(e, ms(z, 2026, 12, 22, 22)))
        // Summer to winter: 7:00 in July stays 7:00 in December.
        val long = ontarioWork(ms(z, 2026, 7, 27, 7), ms(z, 2026, 12, 31, 19), daily)
        assertFalse(QuebecRoadEvents.inForce(long, ms(z, 2026, 12, 22, 6, 30)))
        assertTrue(QuebecRoadEvents.inForce(long, ms(z, 2026, 12, 22, 7, 30)))
        assertEquals(null, ontarioWork(ms(z, 2026, 10, 4, 23), ms(z, 2026, 12, 23, 23, 59), daily).hours)
        assertEquals(null, ontarioWork(ms(z, 2027, 1, 4, 22), ms(z, 2027, 1, 9, 5), "Nightly Closure-Construction" to "Continuous Construction").hours)
    }

    @Test fun `the QEW names a city for its direction`() {
        fun way(to: String, lat: Double, lng: Double) = ontario("Southbound\"," to "$to Bound\",", "43.82064" to "$lat", "-79.5456" to "$lng").single().directions
        assertEquals(setOf(Compass.NORTH), way("Toronto", 43.5243, -79.6479)) // Mississauga
        assertEquals(setOf(Compass.SOUTH), way("Fort Erie", 43.3417, -79.8224)) // Burlington
        assertEquals(setOf(Compass.WEST), way("Toronto", 43.1700, -79.2500)) // St. Catharines
        assertEquals(setOf(Compass.EAST), way("Fort Erie", 43.1700, -79.2500))
        assertEquals(setOf(Compass.NORTH), way("Toronto", 43.1518, -79.1498)) // Niagara
    }

    @Test fun `an Ontario highway with a city in its name, a transfer lane, and upkeep among the incidents`() {
        assertEquals(listOf("HWY 403"), ontario("\"HWY 400\"" to "\"HWY 403 HAMILTON\"").single().roads)
        assertEquals(listOf("HWY 7A"), ontario("\"HWY 400\"" to "\"HWY 7A\"").single().roads)
        assertTrue(ontario("Southbound between" to "Southbound Transfer at DIXIE ROAD between").isEmpty())
        val incident = "roadwork" to "accidentsAndIncidents"
        assertEquals(RoadEventKind.WORK, ontario(incident, "Nightly Closure-Construction" to "Highway Maintenance").single().kind)
        assertEquals(RoadEventKind.CLOSURE, ontario("roadwork" to "closures", "HIGHWAY 7." to "HIGHWAY 7. All lanes closed.").single().kind)
    }

    @Test fun `an Ontario closure is one only when the whole road is shut`() {
        val shut = "\"IsFullClosure\":false" to "\"IsFullClosure\":true"
        assertEquals(RoadEventKind.CLOSURE, ontario(shut).single().kind)
        assertEquals("the collectors are open", RoadEventKind.WORK, ontario(shut, "Southbound between" to "Southbound Express between").single().kind)
        assertEquals(RoadEventKind.INCIDENT, ontario("roadwork" to "accidentsAndIncidents", "Nightly Closure-Construction" to "Disabled Vehicle").single().kind)
        assertEquals(RoadEventKind.RESTRICTION, ontario("roadwork" to "closures").single().kind)
        assertTrue(ontario("Southbound between" to "Southbound off-ramp at").isEmpty())
        assertTrue(ontario("4 Alternating Lane(s)" to "Right shoulder").isEmpty())
    }

    @Test fun `an Ontario line or second point gives the length`() {
        val drawn = ontario("\"EncodedPolyline\":null" to "\"EncodedPolyline\":\"spmlGztqfNjAbI`@`CtDdVhAjH\"").single()
        assertTrue(drawn.line.size > 3 && !drawn.endsOnly)
        assertEquals(44.147, drawn.line.first().lat, 0.001)
        val ends = ontario("\"LatitudeSecondary\":null,\"LongitudeSecondary\":null" to "\"LatitudeSecondary\":43.80,\"LongitudeSecondary\":-79.54").single()
        assertTrue(ends.endsOnly && ends.line.size == 2)
        assertTrue(RoadEventFeeds.parseOntario("""{"Message":"Invalid Key"}""").isEmpty())
    }

    @Test fun `an Ontario incident ends an hour after the copy was read, and works keep their own dates`() {
        val open = "\"PlannedEndDate\":1746262800" to "\"PlannedEndDate\":null"
        val incident = ontario("roadwork" to "accidentsAndIncidents", "Nightly Closure-Construction" to "Disabled Vehicle", open).single()
        assertEquals(1_745_903_600_000L, incident.untilMs)
        assertEquals(null, ontario(open).single().untilMs)
    }

    @Test fun `British Columbia, the state of the road`() {
        fun kinds(said: String, state: String = "ALL_LANES_OPEN") = RoadEventFeeds.parseOpen511(
            """{"events":[{"status":"ACTIVE","description":"$said","schedule":{"intervals":["2026-12-31T11:51/"]},"event_type":"ROAD_CONDITION","geography":{"type":"LineString","coordinates":[[-120.8,50.0],[-120.8,50.3]]},"roads":[{"name":"Highway 5","from":"Highway 5","direction":"BOTH","state":"$state"}]}]}""",
        ).map { it.kind }
        val ice = listOf(RoadEventKind.SLIPPERY)
        val fog = listOf(RoadEventKind.POOR_VISIBILITY)
        for (s in listOf("Slippery sections", "Compact snow", "Slushy with slippery sections", "Black ice", "Winter driving conditions", "Water pooling")) assertEquals(s, ice, kinds("$s between Exit 336 and Exit 362."))
        for (s in listOf("Fog patches", "Limited visibility with fog", "Blowing snow", "Snowing")) assertEquals(s, fog, kinds("$s between Exit 336 and Exit 362."))
        assertEquals(ice + fog, kinds("Slippery sections and Fog patches between Exit 336 and Exit 362."))
        // What comes after "between" is where, and a place can be called anything.
        assertTrue(kinds("Bare and wet between Icy Creek Road and Fog Lake.").isEmpty())
        // A closed road is that first.
        assertEquals(listOf(RoadEventKind.CLOSURE), kinds("Compact snow between A and B.", state = "CLOSED"))
    }
}

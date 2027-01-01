package app.vela.core.data.google

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import app.vela.core.config.CalibrationStore
import app.vela.core.config.JsTransforms
import app.vela.core.config.TuneOverride
import app.vela.core.data.RouteEngine
import app.vela.core.data.TurnRoundVerdict
import app.vela.core.diag.DiagLog
import app.vela.core.diag.TripLines
import app.vela.core.model.LatLng
import app.vela.core.model.Route
import app.vela.core.model.RouteSource
import app.vela.core.model.TravelMode
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A reroute of a car that has just passed its turn (SPEC 4.6, Rerouting). Davis fixture: the car
 * heads east on Russell Boulevard and has passed the street on its left. Google's fastest route
 * begins on that street; its second, 28 s longer, goes on east.
 */
class SidewaysRerouteTest {
    @After fun reset() {
        TuneOverride.reader = null
        TripLines.sink = null
    }

    private val lat0 = 38.55
    private val lng0 = -121.70
    private val mPerDegLng = 111_320.0 * Math.cos(Math.toRadians(lat0))
    private fun pt(e: Double, n: Double) = LatLng(lat0 + n / 111_320.0, lng0 + e / mPerDegLng)
    private fun line(vararg at: Pair<Double, Double>): List<LatLng> = at.toList().zipWithNext().flatMapIndexed { k, (a, b) ->
        val n = (Math.hypot(b.first - a.first, b.second - a.second) / 20.0).toInt().coerceAtLeast(1)
        (if (k == 0) 0..n else 1..n).map { i -> pt(a.first + (b.first - a.first) * i / n, a.second + (b.second - a.second) * i / n) }
    }

    private val origin = pt(0.0, 0.0)
    private val destination = pt(3000.0, 1500.0)
    private val crossStreet = line(-8.0 to 18.0, -8.0 to 1500.0, 3000.0 to 1500.0)
    private val straightOn = line(0.0 to 0.0, 3000.0 to 0.0, 3000.0 to 1500.0)

    private fun googleReply(vararg routes: Pair<List<LatLng>, Int>): String {
        fun arr(size: Int, vararg at: Pair<Int, String>): String {
            val m = at.toMap()
            return (0 until size).joinToString(",", "[", "]") { m[it] ?: "null" }
        }
        fun geometry(line: List<LatLng>): String {
            var la = 0L; var ln = 0L
            val dLat = line.map { p -> val v = Math.round(p.lat * 1e7); (v - la).also { la = v } }
            val dLng = line.map { p -> val v = Math.round(p.lng * 1e7); (v - ln).also { ln = v } }
            return "[[${dLat.joinToString(",")}],[${dLng.joinToString(",")}]]"
        }
        val summaries = routes.joinToString(",", "[", "]") { (_, s) -> arr(8, 0 to arr(11, 2 to "[4500]", 3 to "[$s]", 10 to "[[$s,\"now\"]]")) }
        return "[" + arr(8, 1 to summaries, 7 to routes.joinToString(",", "[", "]") { geometry(it.first) }) + "]"
    }

    private fun step(type: String, mod: String?, at: LatLng, name: String, dist: Double) =
        """{"maneuver":{"type":"$type"${mod?.let { ",\"modifier\":\"$it\"" } ?: ""},"location":[${at.lng},${at.lat}]},""" +
            """"name":"$name","mode":"driving","distance":$dist,"duration":${dist / 12},"intersections":[{}]}"""

    /** The open router's [routes] and their times, its clock a little fast. */
    private fun openReply(routes: List<Pair<List<LatLng>, Double>>): String {
        val steps = listOf(
            step("depart", null, origin, "Russell Boulevard", 3000.0), step("turn", "left", pt(3000.0, 0.0), "Oak Avenue", 1500.0),
            step("arrive", null, destination, "Oak Avenue", 0.0),
        )
        return """{"code":"Ok","routes":[""" + routes.joinToString(",") { (line, s) ->
            val geometry = PolylineCodec.encode(line, 6).replace("\\", "\\\\")
            """{"geometry":"$geometry","distance":4500.0,"duration":$s,"legs":[{"steps":[${steps.joinToString(",")}]}]}"""
        } + "]}"
    }

    private fun context(): Context {
        val dir = kotlin.io.path.createTempDirectory("vela-sideways").toFile().apply { deleteOnExit() }
        val prefs = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java, SharedPreferences.Editor::class.java)) { proxy, m, args ->
            when (m.name) {
                "edit", "putBoolean", "putString", "putInt", "putLong", "putFloat", "putStringSet", "remove", "clear" -> proxy
                "commit", "equals", "contains" -> false
                "getBoolean", "getString", "getInt", "getLong", "getFloat", "getStringSet" -> args?.getOrNull(1)
                "getAll" -> emptyMap<String, Any>()
                "hashCode" -> 0
                else -> null
            }
        } as SharedPreferences
        return object : ContextWrapper(null) {
            override fun getFilesDir() = dir
            override fun getCacheDir() = dir
            override fun getSharedPreferences(name: String?, mode: Int) = prefs
        }
    }

    private val noEngine = object : RouteEngine {
        override fun isReady(mode: TravelMode) = false
        override fun route(origin: LatLng, destination: LatLng, mode: TravelMode, avoidTolls: Boolean, avoidHighways: Boolean, avoidFerries: Boolean, departBearingDeg: Double?, maxMs: Long?) = emptyList<Route>()
    }

    private fun reply(r: Request, code: Int, body: String = ""): Response =
        Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(code).message("").body(body.toResponseBody()).build()

    private val tripLines = java.util.Collections.synchronizedList(ArrayList<String>())

    /** The route a reroute heading east leads with, Google answering [google] and the open router
     *  [open]; with none, it is down. */
    private fun reroute(
        moving: Boolean, vararg google: Pair<List<LatLng>, Int>, open: List<Pair<List<LatLng>, Double>> = listOf(straightOn to 357.0),
        dials: Map<String, Double> = emptyMap(),
    ): Route {
        TuneOverride.reader = { key -> dials[key] }
        TripLines.sink = { tag, text -> tripLines += "$tag $text" }
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val r = chain.request()
            when {
                r.url.encodedPath == "/maps/preview/directions" -> if (google.isEmpty()) reply(r, 503) else reply(r, 200, googleReply(*google))
                open.isNotEmpty() && "/route/v1/driving/" in r.url.encodedPath && r.url.queryParameter("steps") == "true" -> reply(r, 200, openReply(open))
                else -> reply(r, 503)
            }
        }.build()
        val ctx = context()
        val store = CalibrationStore(ctx, http)
        val source = GoogleMapsDataSource(http, GoogleSession(http, store), store, JsTransforms(store), DiagLog(ctx), noEngine)
        return runBlocking {
            source.directions(
                origin, destination, TravelMode.DRIVE, emptyList(),
                avoidTolls = false, avoidHighways = false, avoidFerries = false, urgent = true,
                departBearingDeg = 90.0, budgetMs = 16_000L, behind = emptyList(), turnRound = TurnRoundVerdict(moving),
            )
        }.first()
    }

    /** Whether [r] has gone 200 m east before it goes north. */
    private fun goesEast(r: Route) = r.polyline.any { it.lng > origin.lng + 200.0 / mPerDegLng && it.lat < origin.lat + 30.0 / 111_320.0 }

    @Test fun `a moving car is sent on, not down the street it has passed`() {
        val r = reroute(moving = true, crossStreet to 412, straightOn to 440)
        assertTrue(goesEast(r))
        assertTrue("the open router's route, which Google's runs along", r.followsGoogle)
        assertEquals(440.0, r.durationInTrafficSeconds!!, 1.0)
        assertTrue("$tripLines", tripLines.any { it.startsWith("RC reroute,google,sideways;aside,412,") })
    }

    @Test fun `the open router's way on is taken, on google's clock, when google has none`() {
        val r = reroute(moving = true, crossStreet to 412, straightOn to 700)
        assertTrue(goesEast(r))
        assertEquals(RouteSource.OSRM, r.source)
        assertEquals(412.0, r.durationInTrafficSeconds!!, 1.0)
    }

    @Test fun `google alone is weighed the same way`() {
        assertTrue(goesEast(reroute(moving = true, crossStreet to 412, straightOn to 440, open = emptyList())))
    }

    @Test fun `a slow car, or the dial at 0, takes the fastest`() {
        assertEquals(false, goesEast(reroute(moving = false, crossStreet to 412, straightOn to 440)))
        assertEquals(false, goesEast(reroute(moving = true, crossStreet to 412, straightOn to 440, dials = mapOf("sidewaysExtraS" to 0.0))))
    }

    @Test fun `the open router's own way back does not lead for being faster`() {
        val back = line(0.0 to 0.0, -400.0 to 0.0, -400.0 to 1500.0, 3000.0 to 1500.0)
        assertTrue(goesEast(reroute(moving = true, open = listOf(back to 300.0, straightOn to 380.0))))
        // Minutes longer, the way on is not worth it and the way back stands.
        assertEquals(false, goesEast(reroute(moving = true, open = listOf(back to 300.0, straightOn to 700.0))))
    }
}

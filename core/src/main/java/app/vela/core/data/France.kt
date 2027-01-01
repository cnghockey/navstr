package app.vela.core.data

import app.vela.core.model.LatLng
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot

/**
 * What the app knows about driving in France, read from one file ([FranceStore]): the government's
 * list of fixed radars, the toll roads with no barrier, and the low-emission zones. It works with no
 * network, and nobody is asked anything about a route.
 */
class France private constructor(
    /** The day something in the file last changed, as 2026-12-31. */
    val made: String,
    /** Latitude, longitude, latitude, sorted by latitude. */
    private val radars: DoubleArray,
    private val gantries: List<Gantry>,
    val zones: List<LowEmissionZone>,
) {
    /** A toll with no barrier: the plate is read, and the driver pays [road]'s toll on [paySite]
     *  within 72 hours. [roadDeg] is the road's direction there, 0 to 179. */
    private class Gantry(val toll: OpenToll, val at: LatLng, val roadDeg: Int)

    /** Whether no part of the file is missing. */
    internal val whole: Boolean get() = radars.isNotEmpty() && gantries.isNotEmpty() && zones.isNotEmpty()

    /** The radars of the official list within [meters] of a point of [line] that are not in [known],
     *  the ones the map has. The two lists put one radar up to [SAME_RADAR_M] apart. */
    fun radarsAlong(line: List<LatLng>, known: List<LatLng>, meters: Double): List<LatLng> {
        if (line.size < 2) return emptyList()
        val pad = meters / M_PER_DEG
        val out = ArrayList<LatLng>()
        val south = line.minOf { it.lat } - pad
        val north = line.maxOf { it.lat } + pad
        var i = firstAt(south)
        val near by lazy { LineIndex(line, meters) }
        while (i < radars.size && radars[i] <= north) {
            val p = LatLng(radars[i], radars[i + 1])
            i += 2
            if (near.holds(p) && known.none { metersBetween(it, p) <= SAME_RADAR_M }) out += p
        }
        return out
    }

    private fun firstAt(lat: Double): Int {
        var lo = 0
        var hi = radars.size / 2
        while (lo < hi) {
            val mid = (lo + hi) / 2
            if (radars[2 * mid] < lat) lo = mid + 1 else hi = mid
        }
        return 2 * lo
    }

    /** The tolls with no barrier that [line] drives through, in the order of the road, each once. A
     *  drive shorter than two points has none. */
    fun openTolls(line: List<LatLng>): List<OpenToll> {
        val found = LinkedHashSet<OpenToll>()
        if (line.size < 2 || gantries.isEmpty()) return emptyList()
        for (i in 1 until line.size) {
            val a = line[i - 1]
            val b = line[i]
            for (g in gantries) {
                // A quick no: this runs for every piece of a route across the country.
                if (abs(g.at.lat - a.lat) > QUICK_DEG + abs(b.lat - a.lat) || abs(g.at.lng - a.lng) > QUICK_DEG + abs(b.lng - a.lng)) continue
                if (offSegment(g.at, a, b) <= GANTRY_M && along(a, b, g.roadDeg)) found += g.toll
            }
        }
        return found.toList()
    }

    /** The zones [line] drives into while their rule for [vehicle] ([VehicleKind.critAir]) is in force
     *  between [from] and [to], the strictest rule of a city only. */
    fun zonesOn(line: List<LatLng>, vehicle: String, from: ZonedDateTime, to: ZonedDateTime): List<ZoneRule> {
        if (line.isEmpty()) return emptyList()
        val box = Box.of(line)
        return zones.mapNotNull { z ->
            val rule = z.rules[vehicle] ?: return@mapNotNull null
            if (!z.box.meets(box) || !z.inForce(from.withZoneSameInstant(PARIS).toLocalDate()) || !rule.appliesBetween(from, to)) return@mapNotNull null
            if (z.enteredBy(line)) ZoneRule(z.city, rule) else null
        }.groupBy { it.city }.map { (_, all) -> all.minBy { it.rule.from.ordinal } }
    }

    companion object {
        val PARIS: ZoneId = ZoneId.of("Europe/Paris")
        const val SAME_RADAR_M = 300.0

        /** A lane or two, the hard shoulder and the drift of a phone's position. */
        const val GANTRY_M = 40.0
        private const val QUICK_DEG = 0.002

        fun parse(json: String): France? = runCatching {
            val o = Json.parseToJsonElement(json).jsonObject
            val flat = o.getValue("radars").jsonArray.map { it.jsonPrimitive.double }
            val radars = flat.chunked(2).filter { it.size == 2 }.sortedBy { it[0] }.flatten().toDoubleArray()
            val tolls = o.getValue("tolls").jsonObject.mapValues { (road, pay) -> OpenToll(road, pay.jsonPrimitive.content) }
            val gantries = o.getValue("gantries").jsonArray.mapNotNull { g ->
                val a = g.jsonArray
                Gantry(tolls[a[0].jsonPrimitive.content] ?: return@mapNotNull null, LatLng(a[1].jsonPrimitive.double, a[2].jsonPrimitive.double), a[3].jsonPrimitive.int)
            }
            France(o["made"]?.jsonPrimitive?.content.orEmpty(), radars, gantries, o.getValue("zones").jsonArray.mapNotNull { LowEmissionZone.parse(it.jsonObject) })
        }.getOrNull()
    }
}

/** A toll road with no barrier, and the site where its toll is paid. */
data class OpenToll(val road: String, val paySite: String)

/** The rule of a city's low-emission zone on a trip. */
data class ZoneRule(val city: String, val rule: LowEmissionZone.Rule)

/** A low-emission zone: who may not drive inside [rings], from [since] to [until]. */
class LowEmissionZone(val city: String, private val since: LocalDate?, private val until: LocalDate?, val rules: Map<String, Rule>, private val rings: List<List<LatLng>>) {
    internal val box = Box.of(rings.flatten())

    /** The cleanest sticker that is turned away: with [CritAir.FOUR], so are 5 and no sticker at all.
     *  [days] has a bit a day, Monday first, and [minutes] the hours of each. */
    data class Rule(val from: CritAir, val days: Int, val minutes: List<IntRange>) {
        val always: Boolean get() = days == EVERY_DAY && minutes == listOf(0..1440)

        fun turnsAway(sticker: CritAir): Boolean = sticker.ordinal >= from.ordinal

        /** Whether the rule is in force at any time of a trip, looked at every quarter of an hour. */
        fun appliesBetween(from: ZonedDateTime, to: ZonedDateTime): Boolean {
            var t = from.withZoneSameInstant(France.PARIS)
            val end = to.withZoneSameInstant(France.PARIS)
            var steps = 0
            while (steps++ < WEEK_OF_QUARTERS) {
                val minute = t.hour * 60 + t.minute
                if (days and (1 shl (t.dayOfWeek.value - 1)) != 0 && minutes.any { minute >= it.first && minute < it.last }) return true
                if (!t.isBefore(end)) return false
                t = t.plusMinutes(15).let { if (it.isAfter(end)) end else it }
            }
            return false
        }
    }

    internal fun inForce(day: LocalDate) = (since == null || !day.isBefore(since)) && (until == null || !day.isAfter(until))

    fun holds(p: LatLng): Boolean = box.holds(p) && rings.any { ring ->
        var inside = false
        for (i in ring.indices) {
            val a = ring[i]
            val b = ring[(i + 1) % ring.size]
            if ((a.lat > p.lat) != (b.lat > p.lat) && p.lng < (b.lng - a.lng) * (p.lat - a.lat) / (b.lat - a.lat) + a.lng) inside = !inside
        }
        inside
    }

    /** Inside and not on the edge, which in most cities is a ring road that is not in the zone. Both
     *  lines are rounded, so a drive along it is a few meters in and out. */
    private fun wellInside(p: LatLng): Boolean {
        if (!holds(p)) return false
        val dLat = EDGE_M / M_PER_DEG
        val dLng = dLat / cos(Math.toRadians(p.lat))
        return holds(LatLng(p.lat + dLat, p.lng)) && holds(LatLng(p.lat - dLat, p.lng)) && holds(LatLng(p.lat, p.lng + dLng)) && holds(LatLng(p.lat, p.lng - dLng))
    }

    /** Whether [line] is [wellInside] for [ENTERED_M] without a break. */
    internal fun enteredBy(line: List<LatLng>): Boolean {
        if (line.size == 1) return holds(line[0])
        var insideM = 0.0
        for (i in 1 until line.size) {
            val a = line[i - 1]
            val b = line[i]
            if (!box.meets(Box.of(listOf(a, b)))) { insideM = 0.0; continue }
            val length = metersBetween(a, b)
            val pieces = (length / STEP_M).toInt() + 1
            for (k in 1..pieces) {
                val t = k.toDouble() / pieces
                if (wellInside(LatLng(a.lat + (b.lat - a.lat) * t, a.lng + (b.lng - a.lng) * t))) insideM += length / pieces else insideM = 0.0
                if (insideM >= ENTERED_M) return true
            }
        }
        return false
    }

    companion object {
        const val EVERY_DAY = 127
        private const val WEEK_OF_QUARTERS = 7 * 96
        private const val STEP_M = 50.0
        private const val ENTERED_M = 200.0
        private const val EDGE_M = 80.0

        internal fun parse(o: JsonObject): LowEmissionZone? = runCatching {
            fun day(k: String) = o.getValue(k).jsonPrimitive.content.takeIf { it.isNotEmpty() }?.let(LocalDate::parse)
            LowEmissionZone(
                city = o.getValue("city").jsonPrimitive.content,
                since = day("since"),
                until = day("until"),
                rules = o.getValue("rules").jsonObject.mapNotNull { (kind, r) ->
                    val rule = r.jsonObject
                    kind to Rule(
                        CritAir.of(rule.getValue("from").jsonPrimitive.content) ?: return@mapNotNull null,
                        rule.getValue("days").jsonPrimitive.int,
                        rule.getValue("minutes").jsonArray.map { it.jsonArray[0].jsonPrimitive.int..it.jsonArray[1].jsonPrimitive.int },
                    )
                }.toMap(),
                rings = o.getValue("rings").jsonArray.map { ring -> ring.jsonArray.map { it.jsonPrimitive.double }.chunked(2).map { LatLng(it[0], it[1]) } },
            )
        }.getOrNull()
    }
}

internal class Box(private val south: Double, private val west: Double, private val north: Double, private val east: Double) {
    fun holds(p: LatLng) = p.lat in south..north && p.lng in west..east
    fun meets(o: Box) = o.south <= north && o.north >= south && o.west <= east && o.east >= west

    companion object {
        fun of(line: List<LatLng>) = Box(line.minOf { it.lat }, line.minOf { it.lng }, line.maxOf { it.lat }, line.maxOf { it.lng })
    }
}

/** The pieces of a line by the cell they are near, so a point is measured to a few of them. */
private class LineIndex(private val line: List<LatLng>, private val meters: Double) {
    private val cells = HashMap<Long, MutableList<Int>>()

    init {
        for (i in 1 until line.size) {
            val a = line[i - 1]
            val b = line[i]
            val padLat = meters / M_PER_DEG
            val padLng = padLat / cos(Math.toRadians(a.lat)).coerceAtLeast(0.1)
            for (r in cell(minOf(a.lat, b.lat) - padLat)..cell(maxOf(a.lat, b.lat) + padLat))
                for (c in cell(minOf(a.lng, b.lng) - padLng)..cell(maxOf(a.lng, b.lng) + padLng)) cells.getOrPut(key(r, c)) { ArrayList() }.add(i)
        }
    }

    fun holds(p: LatLng): Boolean = cells[key(cell(p.lat), cell(p.lng))]?.any { offSegment(p, line[it - 1], line[it]) <= meters } == true

    private fun cell(v: Double) = Math.floor(v * 100).toLong()
    private fun key(r: Long, c: Long) = (r shl 32) xor (c and 0xffffffffL)
}

private const val M_PER_DEG = 111_320.0

private fun metersBetween(a: LatLng, b: LatLng): Double =
    hypot((b.lng - a.lng) * M_PER_DEG * cos(Math.toRadians((a.lat + b.lat) / 2)), (b.lat - a.lat) * M_PER_DEG)

private fun offSegment(p: LatLng, a: LatLng, b: LatLng): Double {
    val mLng = M_PER_DEG * cos(Math.toRadians(p.lat))
    val bx = (b.lng - a.lng) * mLng
    val by = (b.lat - a.lat) * M_PER_DEG
    val px = (p.lng - a.lng) * mLng
    val py = (p.lat - a.lat) * M_PER_DEG
    val len2 = bx * bx + by * by
    val t = if (len2 == 0.0) 0.0 else ((px * bx + py * by) / len2).coerceIn(0.0, 1.0)
    return hypot(px - t * bx, py - t * by)
}

/** Whether the way from [a] to [b] runs along a road that lies at [roadDeg] (0 to 179), either way. */
private fun along(a: LatLng, b: LatLng, roadDeg: Int): Boolean {
    val dy = b.lat - a.lat
    val dx = (b.lng - a.lng) * cos(Math.toRadians((a.lat + b.lat) / 2))
    if (dx == 0.0 && dy == 0.0) return false
    val turn = (Math.toDegrees(atan2(dx, dy)) + 360.0) % 180.0
    val off = abs(turn - roadDeg)
    return minOf(off, 180.0 - off) <= 40.0
}

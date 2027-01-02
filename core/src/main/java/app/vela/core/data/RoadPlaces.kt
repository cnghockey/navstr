package app.vela.core.data

import app.vela.core.data.RoadEventSources.Area
import app.vela.core.data.RoadEventSources.Source
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * The places whose road works everyone gets: a list made from one small text file each in road-data's
 * places/ folder, where anyone can suggest one. A place needs no code, only an address and one of the
 * shared formats, so a new one reaches every phone with no new version of the app.
 */
object RoadPlaces {
    enum class Format(val key: String, val title: String) {
        WZDX("wzdx", "WZDx"), WZDX_WORDS("wzdx-words", "WZDx"), OPEN511("open511", "Open511"), DATEX2("datex2", "DATEX II");

        fun read(body: String): List<RoadEvent> = when (this) {
            WZDX -> RoadEventFeeds.parseWzdx(body)
            WZDX_WORDS -> RoadEventFeeds.parseWzdx(body, inWords = true)
            OPEN511 -> RoadEventFeeds.parseOpen511(body)
            DATEX2 -> RoadEventFeeds.parseDatex(body)
        }

        companion object {
            fun of(key: String?): Format? = entries.firstOrNull { it.key == key }
        }
    }

    class Listed(val version: Long, val sources: List<Source>)

    private val json = Json { ignoreUnknownKeys = true }
    private const val MOST = 1_000

    /** The list in [text], or null when it is not one. A place this version cannot use, such as one in a
     *  format that came later, is left out and the others stay. */
    fun parse(text: String): Listed? {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        val version = (root["version"] as? JsonPrimitive)?.longOrNull ?: return null
        val sources = (root["places"] as? JsonArray).orEmpty().take(MOST).mapNotNull { el -> (el as? JsonObject)?.let(::place) }.distinctBy { it.id }
        return if (sources.isEmpty()) null else Listed(version, sources)
    }

    private fun place(o: JsonObject): Source? {
        fun str(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null }
        val link = str("link")?.takeIf { it.startsWith("https://") } ?: return null
        val areas = (o["areas"] as? JsonArray).orEmpty().mapNotNull { a -> area((a as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.doubleOrNull }) }
        val id = str("id")
        val format = Format.of(str("format"))
        if (id == null || format == null || areas.isEmpty()) return null
        return source(
            id, str("name") ?: id, link, format, areas, (o["every"] as? JsonPrimitive)?.longOrNull ?: 30,
            conditions = (o["conditions"] as? JsonPrimitive)?.booleanOrNull == true,
        )
    }

    /** South, west, north and east, as the list and the phone's own file have them. */
    fun area(v: List<Double>): Area? =
        if (v.size != 4 || v[0] >= v[2] || v[1] >= v[3] || v[0] < -90 || v[2] > 90 || v[1] < -180 || v[3] > 180) null else Area(v[0], v[1], v[2], v[3])

    /** Nobody is asked more often than every ten minutes, whatever the list says. */
    fun source(id: String, name: String, link: String, format: Format, areas: List<Area>, everyMin: Long, conditions: Boolean = false, onlyWarns: Boolean = false): Source =
        Source(id, areas, everyMin.coerceIn(10, 1_440) * 60_000, listOf(link), conditions = conditions, name = name, onlyWarns = onlyWarns) { format.read(it[0]) }
}

/** A place the driver added on this phone ("Add my area"). Nobody else has checked its file, so it warns
 *  and never changes a route. [suggested]: the driver sent it in for everyone. */
data class MyArea(val name: String, val link: String, val format: RoadPlaces.Format, val area: Area, val everyMin: Long, val suggested: Boolean = false) {
    fun source(): Source = RoadPlaces.source("mine:$link", name, link, format, listOf(area), everyMin, onlyWarns = true)

    companion object {
        const val MAX_NAME = 80
        private val json = Json { ignoreUnknownKeys = true }

        fun of(name: String, f: FeedLook.Found) = MyArea(name.trim().take(MAX_NAME), f.link, f.format, f.area, f.everyMin)

        fun write(all: List<MyArea>): String = JsonArray(
            all.map { m ->
                buildJsonObject {
                    put("name", m.name)
                    put("link", m.link)
                    put("format", m.format.key)
                    putJsonArray("area") { listOf(m.area.south, m.area.west, m.area.north, m.area.east).forEach { add(it) } }
                    put("every", m.everyMin)
                    put("suggested", m.suggested)
                }
            },
        ).toString()

        fun read(text: String?): List<MyArea> = (text?.let { runCatching { json.parseToJsonElement(it) }.getOrNull() } as? JsonArray).orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            fun str(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull?.ifEmpty { null }
            MyArea(
                str("name") ?: return@mapNotNull null,
                str("link") ?: return@mapNotNull null,
                RoadPlaces.Format.of(str("format")) ?: return@mapNotNull null,
                RoadPlaces.area((o["area"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.doubleOrNull }) ?: return@mapNotNull null,
                (o["every"] as? JsonPrimitive)?.longOrNull ?: 30,
                (o["suggested"] as? JsonPrimitive)?.booleanOrNull == true,
            )
        }

        /** What "Suggest it to everyone" sends: the name of the place and the link, and nothing else. */
        fun suggestion(name: String, link: String): String = buildJsonObject { put("name", name); put("link", link) }.toString()
    }
}

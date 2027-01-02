package app.vela.core.data

import app.vela.core.data.RoadEventSources.Area
import app.vela.core.model.LatLng
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient

/**
 * What is behind a link that a driver pasted for their own area ("Add my area"): a road agency's data
 * file, or its page for drivers, which often has the file behind it. road-data's robot does the same for
 * a place suggested on GitHub (places.py there).
 */
object FeedLook {
    /** A file that can be used. [records]: all that is in it; [events]: what a driver is told of, now or
     *  on a later day. [area] is around the records, with room for works that are not there today. */
    class Found(val link: String, val format: RoadPlaces.Format, val records: Int, val events: List<RoadEvent>, val area: Area, val bytes: Int) {
        /** A big file is not asked for on every half hour of a drive. */
        val everyMin: Long get() = if (bytes > BIG) 120 else 30

        /** How many of [events] a driver meets at [nowMs], and how many start later. */
        fun now(nowMs: Long): Int = events.count { QuebecRoadEvents.inForce(it, nowMs) }
        fun later(nowMs: Long): Int = events.count { (it.fromMs ?: 0L) > nowMs }
    }

    enum class Problem {
        /** The text has no address in it. */
        NOT_A_LINK,
        NO_ANSWER,

        /** The agency asks for a key, or keeps apps out. */
        REFUSED,
        TOO_BIG,

        /** A page for people with no file behind it that can be read. */
        PAGE,

        /** A file in a format with no reader yet. */
        OTHER_FORMAT,

        /** The right format with nothing in it today, so nothing says where it is about. */
        EMPTY,
    }

    class Answer(val found: Found?, val problem: Problem?)

    private val KEY = Regex("(^|[_-])(key|token|secret|password|pwd|apikey|sig|signature|code)$", RegexOption.IGNORE_CASE)

    /** The address in what was typed or pasted: "www.nvroads.com" is one too. */
    fun link(typed: String): HttpUrl? {
        val t = typed.trim().trim('<', '>', '"')
        if (t.isEmpty() || t.any { it.isWhitespace() }) return null
        val url = (if ("://" in t) t.replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://") else "https://$t").toHttpUrlOrNull() ?: return null
        return url.takeIf { it.isHttps && '.' in it.host && it.username.isEmpty() && it.password.isEmpty() }
    }

    /** A key in a link belongs to one person: such a link works here, and must not go to everyone. */
    fun hasKey(link: String): Boolean = link.toHttpUrlOrNull()?.queryParameterNames.orEmpty().any { KEY.containsMatchIn(it) }

    /** What [body] is, or null when none of the formats fits. [Found.area] needs at least one place. */
    fun read(link: String, body: String): Answer {
        val (format, r) = RoadEventFeeds.wzdxRecords(body)?.let { (if (RoadEventFeeds.tellsInWords(body)) RoadPlaces.Format.WZDX_WORDS else RoadPlaces.Format.WZDX) to it }
            ?: RoadEventFeeds.open511Records(body)?.let { RoadPlaces.Format.OPEN511 to it }
            ?: RoadEventFeeds.datexRecords(body)?.let { RoadPlaces.Format.DATEX2 to it }
            ?: return Answer(null, if (RoadEventSources.isPage(body)) Problem.PAGE else Problem.OTHER_FORMAT)
        if (r.count == 0) return Answer(null, Problem.EMPTY)
        // DATEX II with its lines in the country's own grid has records, and no place for them.
        if (r.points.isEmpty()) return Answer(null, Problem.OTHER_FORMAT)
        return Answer(Found(link, format, r.count, format.read(body), around(r.points, if (body.length > BIG) 1.0 else 5.0), body.length), null)
    }

    private const val BIG = 1_000_000

    /** A box around [points] with [margin] degrees to spare, without the odd record whose place is wrong. The
     *  works of one quiet day can all be in a corner of the province, so a small file gets a wide margin:
     *  the area only says which drives ask for it. */
    internal fun around(points: List<LatLng>, margin: Double): Area {
        fun ends(v: List<Double>): Pair<Double, Double> = v.sorted().let { s -> s[s.size / 50] to s[s.size - 1 - s.size / 50] }
        val (s, n) = ends(points.map { it.lat })
        val (w, e) = ends(points.map { it.lng })
        return Area((s - margin).coerceAtLeast(-90.0), (w - margin).coerceAtLeast(-180.0), (n + margin).coerceAtMost(90.0), (e + margin).coerceAtMost(180.0))
    }

    private val HREF = Regex("(?:href|src)=[\"']([^\"'#\\s]+)[\"']", RegexOption.IGNORE_CASE)
    private val DATA = Regex("wzdx|workzonefeed|datex|open511|roadworks?\\.(json|xml)|situationpublication", RegexOption.IGNORE_CASE)
    private const val MAX_OTHERS = 5

    /** Where the data file of a road agency's page can be: the address that many of them have it at, then
     *  what the page links to. */
    internal fun others(page: String, at: HttpUrl): List<String> {
        val usual = at.newBuilder().encodedPath("/api/wzdx").query(null).fragment(null).build()
        val linked = HREF.findAll(page).mapNotNull { at.resolve(it.groupValues[1].replace("&amp;", "&")) }.filter { it.isHttps && DATA.containsMatchIn(it.toString()) }
        return (sequenceOf(usual) + linked).map { it.toString() }.distinct().filter { it != at.toString() }.take(MAX_OTHERS).toList()
    }

    /** Blocking: asks for [url] as a drive would, and when it is a page, for the files it can have. */
    fun look(http: OkHttpClient, url: HttpUrl): Answer {
        val first = RoadEventSources.ask(http, url.toString())
        val here = first.body?.let { read(url.toString(), it) } ?: Answer(
            null,
            when (first.code) {
                401, 403, 407 -> Problem.REFUSED
                in 200..299 -> Problem.TOO_BIG
                else -> Problem.NO_ANSWER
            },
        )
        // A page that turns us away can have its data file open to all.
        if (here.problem != Problem.PAGE && here.problem != Problem.REFUSED) return here
        val at = first.at.toHttpUrlOrNull() ?: url
        return others(first.body.orEmpty(), at).firstNotNullOfOrNull { o -> RoadEventSources.ask(http, o).body?.let { read(o, it) }?.takeIf { it.found != null } } ?: here
    }
}

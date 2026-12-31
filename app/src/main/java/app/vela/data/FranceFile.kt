package app.vela.data

import android.content.Context
import app.vela.core.data.France
import app.vela.core.data.SpeedCamera
import app.vela.core.model.LatLng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The [France] file the app carries, read the first time something in France needs it and never
 *  anywhere else. */
object FranceFile {
    @Volatile private var loaded: France? = null
    private val lock = Mutex()

    /** Read already, or null: for a caller that cannot wait. */
    val now: France? get() = loaded

    fun near(p: LatLng) = p.lat in 41.2..51.3 && p.lng in -5.5..9.8

    suspend fun get(context: Context): France? = loaded ?: lock.withLock {
        loaded ?: withContext(Dispatchers.IO) {
            runCatching { context.assets.open("france.json").bufferedReader().use { it.readText() } }.getOrNull()?.let(France::parse)
        }.also { loaded = it }
    }

    /** [found], the map's cameras within [meters] of [line], and the radars of France's official list
     *  that are not among them. They are said as any radar there is: a zone, and no spot. */
    suspend fun withOfficialRadars(context: Context, line: List<LatLng>, found: List<SpeedCamera>, meters: Double): List<SpeedCamera> {
        if (line.none(::near)) return found
        val more = get(context)?.radarsAlong(line, found.map { it.loc }, meters).orEmpty()
        return found + more.map(::SpeedCamera)
    }
}

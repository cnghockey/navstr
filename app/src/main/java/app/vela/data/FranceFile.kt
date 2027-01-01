package app.vela.data

import android.content.Context
import app.vela.core.data.France
import app.vela.core.data.FranceStore
import app.vela.core.data.SpeedCamera
import app.vela.core.model.LatLng
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** The [France] file ([FranceStore]), read the first time something in France needs it and never
 *  anywhere else. That is also when a newer one is looked for, at most once a week. */
object FranceFile {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http by lazy { OkHttpClient.Builder().callTimeout(60, TimeUnit.SECONDS).build() }
    @Volatile private var store: FranceStore? = null

    /** Read already, or null: for a caller that cannot wait. */
    val now: France? get() = store?.now

    fun near(p: LatLng) = p.lat in 41.2..51.3 && p.lng in -5.5..9.8

    private fun store(context: Context): FranceStore = store ?: synchronized(this) {
        store ?: context.applicationContext.let { app ->
            FranceStore({ File(app.filesDir, "france") }, http, { app.assets.open("france.json").bufferedReader().use { it.readText() } })
        }.also { store = it }
    }

    suspend fun get(context: Context): France? {
        val store = store(context)
        return store.get().also { scope.launch { store.refresh() } }
    }

    /** [found], the map's cameras within [meters] of [line], and the radars of France's official list
     *  that are not among them. They are said as any radar there is: a zone, and no spot. */
    suspend fun withOfficialRadars(context: Context, line: List<LatLng>, found: List<SpeedCamera>, meters: Double): List<SpeedCamera> {
        if (line.none(::near)) return found
        val more = get(context)?.radarsAlong(line, found.map { it.loc }, meters).orEmpty()
        return found + more.map(::SpeedCamera)
    }
}

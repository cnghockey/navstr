package app.vela.ui.map

import android.content.Context
import app.vela.core.data.BitcoinList
import app.vela.core.data.BitcoinPlaceStore
import app.vela.core.data.BitcoinPlaces
import app.vela.core.data.CategoryFilter
import app.vela.core.model.LatLng
import app.vela.core.model.Place
import app.vela.offline.StorageLocation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Places that take bitcoin (SPEC 5.9). A search for them is answered by [near] and [along] from the
 * list on the phone. Once that list is there, every other search result and the open place that are
 * on it say so too: this watches them as [UkFuelPrices] does. It never fetches the list for that.
 *
 * Construct it ABOVE the view model's `init` and call [bind] from there.
 */
internal class BitcoinSpots(
    appContext: Context,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<MapUiState>,
    http: okhttp3.OkHttpClient,
) {
    private val store = storeFor(appContext, http)
    private var job: Job? = null

    fun bind() {
        scope.launch {
            state.map { it.results to it.selected }
                .distinctUntilChanged { a, b -> a.first === b.first && a.second === b.second }
                .collect { (results, selected) -> if (results.any { it.bitcoin == null } || (selected != null && selected.bitcoin == null)) mark() }
        }
    }

    private fun mark() {
        job?.cancel()
        job = scope.launch {
            val list = store.load() ?: return@launch
            val s = state.value
            val (results, selected) = withContext(Dispatchers.Default) {
                BitcoinPlaces.annotateAll(s.results, list, PoiIcons::groupFor) to s.selected?.let { BitcoinPlaces.annotate(it, list, PoiIcons::groupFor) }
            }
            // Only over what was read: results that changed meanwhile start their own pass.
            state.update { now ->
                val r = if (now.results === s.results) results else now.results
                val p = if (now.selected === s.selected) selected else now.selected
                if (r === now.results && p === now.selected) now else now.copy(results = r, selected = p)
            }
        }
    }

    /** The list. [onFetch] runs first when the phone has none and it has to come from BTC Map. Null
     *  when that fails. A list already here answers at once and is brought up to date behind it. */
    suspend fun list(onFetch: () -> Unit): BitcoinList? {
        store.load()?.let { have -> scope.launch { store.refresh() }; return have }
        onFetch()
        store.refresh()
        return store.current
    }

    companion object {
        /** The places around [at] from [list]; [seenM] is how far the map shows. */
        suspend fun near(list: BitcoinList, at: LatLng, ask: BitcoinPlaces.Ask, seenM: Double = 0.0): List<Place> =
            withContext(Dispatchers.Default) { CategoryFilter.applyIfEnabled(BitcoinPlaces.near(list, at, ask, seenM)) }

        /** The places near [route] from [list], for `RouteCorridor.alongRoute` to measure. */
        suspend fun along(list: BitcoinList, route: List<LatLng>, ask: BitcoinPlaces.Ask): List<Place> =
            withContext(Dispatchers.Default) { CategoryFilter.applyIfEnabled(BitcoinPlaces.close(list, route, ask)) }

        /** The answer for the car, whose screens have no shared state. */
        suspend fun forCar(context: Context, http: okhttp3.OkHttpClient, at: LatLng?, ask: BitcoinPlaces.Ask): List<Place> {
            val store = storeFor(context.applicationContext, http)
            if (store.load() == null) store.refresh()
            val list = store.current ?: return emptyList()
            return if (at == null) emptyList() else near(list, at, ask)
        }

        // One store per process, so a recreated view model and the car share the list.
        @Volatile private var shared: BitcoinPlaceStore? = null

        private fun storeFor(context: Context, http: okhttp3.OkHttpClient): BitcoinPlaceStore = shared ?: synchronized(this) {
            shared ?: BitcoinPlaceStore(
                dir = { File(StorageLocation.root(context), BitcoinPlaceStore.FOLDER) },
                // A download client per CLAUDE.md: the shared client's call timeout cuts a body short.
                http = http.newBuilder()
                    .callTimeout(java.time.Duration.ZERO)
                    .readTimeout(java.time.Duration.ofSeconds(60))
                    .addInterceptor(app.vela.diag.NetCount)
                    .build(),
            ).also { s ->
                shared = s
                app.vela.ui.MemoryPressure.register { level -> if (app.vela.ui.MemoryPressure.isSevere(level)) s.release() }
            }
        }
    }
}

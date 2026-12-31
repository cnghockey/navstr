package app.vela.ui.map

import android.content.Context
import app.vela.core.data.FuelFeed
import app.vela.core.data.FuelGb
import app.vela.core.data.FuelGbStations
import app.vela.core.data.FuelGbStore
import app.vela.core.model.Place
import app.vela.offline.StorageLocation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/**
 * Fuel prices on the gas stations of the UK, France and Quebec (SPEC 5.8). Watches the search results
 * and the open place, and when a gas station among them has no price and its government publishes one
 * ([FuelFeed]), fills it from that file, which
 * [FuelGbStore] downloads the first time it is needed and checks again at most every 3 hours.
 * Results show at once; the prices land when the file is ready. Whatever made the places
 * (Google, the downloaded packs, the places archives, a tapped open-data place) goes through the
 * same state, so this needs no hook in any of them, and works with Google off. The car's screens
 * have no shared state and call [fill] instead.
 *
 * Construct it ABOVE the view model's `init` and call [bind] from there: the collector's first
 * pass runs inline.
 */
internal class UkFuelPrices(
    appContext: Context,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<MapUiState>,
    private val http: okhttp3.OkHttpClient,
) {
    private val context = appContext
    private val byCategory: (Place) -> Boolean = { isFuelByCategory(it) }
    private val jobs = HashMap<FuelFeed, Job>()

    fun bind() {
        scope.launch {
            state.map { it.results to it.selected }
                .distinctUntilChanged { a, b -> a.first === b.first && a.second === b.second }
                .collect { (results, selected) -> onPlaces(results, selected) }
        }
    }

    private fun onPlaces(results: List<Place>, selected: Place?) {
        for (feed in FuelFeed.entries) {
            if (results.none { FuelGb.wants(it, byCategory, feed) } && (selected == null || !FuelGb.wants(selected, byCategory, feed))) continue
            val store = storeFor(context, http, feed)
            store.current?.let(::apply)
            if (jobs[feed]?.isActive == true) continue
            jobs[feed] = scope.launch {
                if (store.ensure()) store.current?.let(::apply)
            }
        }
    }

    private fun apply(data: FuelGbStations) {
        val now = System.currentTimeMillis() / 1000
        val reader = app.vela.ui.MyVehicle.fuelReader()
        state.update { s ->
            val results = FuelGb.annotateAll(s.results, data, now, byCategory, reader)
            val selected = s.selected?.let { FuelGb.annotate(it, data, now, byCategory, reader) }
            if (results === s.results && selected === s.selected) s else s.copy(results = results, selected = selected)
        }
    }

    companion object {
        /** The fallback gas-station test for a place without Google's type (open data, the place
         *  packs): the map's own icon rule, without the chargers that share its group. */
        fun isFuelByCategory(p: Place): Boolean =
            PoiIcons.groupFor(p.name, p.category) == "fuel" &&
                p.category?.lowercase()?.contains("charg") != true

        /** [places] with the prices of the shared stores, for the car's result rows.
         *  Downloads a feed's file first when a gas station needs it; the same list otherwise. */
        suspend fun fill(context: Context, http: okhttp3.OkHttpClient, places: List<Place>): List<Place> =
            FuelFeed.entries.fold(places) { list, feed ->
                FuelGb.fill(list, System.currentTimeMillis() / 1000, ::isFuelByCategory, feed, app.vela.ui.MyVehicle.fuelReader()) {
                    val store = storeFor(context.applicationContext, http, feed)
                    store.ensure()
                    store.current
                }
            }

        // One store a feed per process, so a recreated view model and the car share the parsed file.
        private val shared = java.util.concurrent.ConcurrentHashMap<FuelFeed, FuelGbStore>()

        private fun storeFor(context: Context, http: okhttp3.OkHttpClient, feed: FuelFeed): FuelGbStore = shared[feed] ?: synchronized(this) {
            shared[feed] ?: FuelGbStore(
                dir = { File(StorageLocation.root(context), FuelGbStore.folderOf(feed)) },
                // A download client per CLAUDE.md: the shared client's call timeout cuts a body short.
                http = http.newBuilder()
                    .callTimeout(java.time.Duration.ZERO)
                    .readTimeout(java.time.Duration.ofSeconds(60))
                    .addInterceptor(app.vela.diag.NetCount)
                    .build(),
                baseUrl = FuelGbStore.urlOf(feed),
                feed = feed,
            ).also { s ->
                shared[feed] = s
                app.vela.ui.MemoryPressure.register { level -> if (app.vela.ui.MemoryPressure.isSevere(level)) s.release() }
            }
        }
    }
}

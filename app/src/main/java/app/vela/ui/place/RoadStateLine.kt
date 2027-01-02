package app.vela.ui.place

import androidx.compose.ui.platform.LocalContext
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import app.vela.R
import app.vela.core.data.RoadEventKind
import app.vela.core.data.RoadNames
import app.vela.core.data.RoadEventAlerts
import app.vela.core.data.RoadEventSources
import app.vela.core.model.Route
import app.vela.core.nav.RouteProjection
import app.vela.ui.RoadEventAlert
import app.vela.ui.SheetPalette
import app.vela.ui.Units
import app.vela.ui.icons.SymOutlined
import app.vela.ui.theme.isAppInDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import kotlin.math.roundToInt

/** The meters of a route that the road agencies report as slippery, and with poor visibility. */
internal class RoadState(val slipperyM: Double, val poorVisibilityM: Double)

/** What the agencies say now about the roads of [r], for a driver about to leave. Null while it is not
 *  known, where no agency tells, and for a trip later than [SOON_MS]: the roads will be different. */
@Composable
internal fun rememberRoadState(r: Route, http: OkHttpClient?): RoadState? {
    val leaveMs = tollLeaveMs(r)
    val on = RoadEventAlert.works.value
    val context = LocalContext.current
    val state by produceState<RoadState?>(null, System.identityHashCode(r.polyline), leaveMs, on, http) {
        value = null
        if (http != null && on) value = roadState(context, http, r, leaveMs)
    }
    return state
}

private suspend fun roadState(context: Context, http: OkHttpClient, r: Route, leaveMs: Long?): RoadState? = withContext(Dispatchers.Default) {
    val now = System.currentTimeMillis()
    if (app.vela.core.data.LowDataMode.enabled || leaveMs != null && leaveMs - now > SOON_MS) return@withContext null
    app.vela.data.PlacesFile.ready(context)
    val sources = RoadEventSources.conditionsFor(r.polyline).ifEmpty { return@withContext null }
    val events = RoadEventSources.load(http, sources).events
    val roadAt = RoadNames.along(r, RouteProjection.cumulative(r.polyline).last())
    fun meters(kind: RoadEventKind) = RoadEventAlerts.metersOf(kind, r.polyline, events, now, roadAt)
    RoadState(meters(RoadEventKind.SLIPPERY), meters(RoadEventKind.POOR_VISIBILITY))
}

/** "Slippery road on 62 km · Poor visibility on 12 km", under a route's facts, on every route so the
 *  ways can be compared. Nothing when there is nothing to say: that is not a promise of a dry road. */
@Composable
internal fun RoadStateLine(state: RoadState) {
    val unitM = if (Units.imperial.value) 1609.344 else 1000.0
    fun length(m: Double): String? = (m / unitM).roundToInt().takeIf { it > 0 }?.let { "$it\u00A0${if (Units.imperial.value) "mi" else "km"}" }
    val slippery = length(state.slipperyM)?.let { stringResource(R.string.route_slippery, it) }
    val visibility = length(state.poorVisibilityM)?.let { stringResource(R.string.route_poor_visibility, it) }
    // A narrow card breaks between the two facts, not inside one.
    val text = listOfNotNull(slippery, visibility).joinToString(" \u00B7 ") { it.replace(' ', '\u00A0') }.ifEmpty { return }
    NoteLine(if (slippery != null) SymOutlined.AcUnit else SymOutlined.Foggy, text, SheetPalette.sayAmber(isAppInDarkTheme()))
}

private const val SOON_MS = 6 * 3_600_000L

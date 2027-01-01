package app.vela.ui

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.vector.ImageVector
import app.vela.R
import app.vela.core.data.RoadEventAlerts
import app.vela.core.data.RoadEventKind
import app.vela.ui.icons.Sym
import kotlin.math.roundToInt

/**
 * Whether work zones, closures and photo radar sites on the route are announced while navigating
 * in Quebec, from the transport ministry's open data ([app.vela.core.data.QuebecRoadEvents]).
 * Both ask the ministry only when a route enters Quebec, and never send a position.
 *
 * [works] covers work zones, closures, lane restrictions and the state of the road. On by default, like the bridge
 * openings: it is a plain road notice. [radar] covers the photo radar sites. Off by default, like
 * the speed cameras: the audience that wants radar warnings opts in. The card and the spoken line
 * follow the spoken-directions setting like every other prompt.
 */
object RoadEventAlert {
    val works = mutableStateOf(true)
    val radar = mutableStateOf(false)

    /** The picture on the card, the same as for a driver's report of the same thing
     *  ([RoadReport.icon]). */
    fun icon(kind: RoadEventKind): ImageVector = when (kind) {
        RoadEventKind.PHOTO_RADAR -> Sym.SpeedCamera
        RoadEventKind.WORK -> Sym.Construction
        RoadEventKind.CLOSURE -> Sym.DoNotDisturbOn
        RoadEventKind.RESTRICTION, RoadEventKind.INCIDENT -> Sym.Warning
        RoadEventKind.SLIPPERY -> Sym.AcUnit
        RoadEventKind.POOR_VISIBILITY -> Sym.Foggy
    }

    /** What the card and the voice say about [e]. The state of a road comes with its length: it is
     *  often tens of kilometers. */
    fun message(context: Context, e: RoadEventAlerts.OnRoute): String {
        val miles = Units.imperial.value
        val whole = (e.lengthM / if (miles) 1609.344 else 1000.0).roundToInt()
        fun forTheNext(ahead: Int, km: Int, mi: Int) = if (whole < 2) context.getString(ahead) else context.getString(if (miles) mi else km, whole)
        return when (e.kind) {
            RoadEventKind.PHOTO_RADAR -> context.getString(R.string.nav_photo_radar_ahead)
            RoadEventKind.WORK -> context.getString(R.string.nav_road_work_ahead)
            RoadEventKind.CLOSURE -> context.getString(R.string.nav_road_closure_ahead)
            RoadEventKind.RESTRICTION -> context.getString(R.string.nav_road_restriction_ahead)
            RoadEventKind.INCIDENT -> context.getString(R.string.nav_road_incident_ahead)
            RoadEventKind.SLIPPERY -> forTheNext(R.string.nav_slippery_ahead, R.string.nav_slippery_km, R.string.nav_slippery_miles)
            RoadEventKind.POOR_VISIBILITY -> forTheNext(R.string.nav_visibility_ahead, R.string.nav_visibility_km, R.string.nav_visibility_miles)
        }
    }

    fun init(context: Context) {
        val p = prefs(context)
        works.value = p.getBoolean(KEY_WORKS, true)
        radar.value = p.getBoolean(KEY_RADAR, false)
    }

    fun setWorks(context: Context, value: Boolean) {
        works.value = value
        prefs(context).edit().putBoolean(KEY_WORKS, value).apply()
    }

    fun setRadar(context: Context, value: Boolean) {
        radar.value = value
        prefs(context).edit().putBoolean(KEY_RADAR, value).apply()
    }

    private fun prefs(c: Context) = c.getSharedPreferences("vela_settings", Context.MODE_PRIVATE)
    private const val KEY_WORKS = "road_event_works"
    private const val KEY_RADAR = "road_event_radar"
}

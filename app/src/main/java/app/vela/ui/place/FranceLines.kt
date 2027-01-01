package app.vela.ui.place

import android.content.Context
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.vela.R
import app.vela.core.data.CritAir
import app.vela.core.data.LowEmissionZone
import app.vela.core.data.OpenToll
import app.vela.core.data.TollDue
import app.vela.core.data.VehicleKind
import app.vela.core.data.ZoneRule
import app.vela.core.model.Route
import app.vela.core.model.TravelMode
import app.vela.data.FranceFile
import app.vela.ui.AppLocale
import app.vela.ui.MyVehicle
import app.vela.ui.OpenTollWatch
import app.vela.ui.SheetPalette
import app.vela.ui.icons.SymOutlined
import app.vela.ui.theme.isAppInDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.format.TextStyle

/** What a drive in France meets that the driver has to know before it: the tolls with no barrier, and
 *  the low-emission zones in force when they get there. */
internal class FranceNotes(val tolls: List<OpenToll>, val zones: List<ZoneRule>)

/** [r]'s notes, null until worked out and for a route outside France. Off the main thread. */
@Composable
internal fun rememberFranceNotes(r: Route): FranceNotes? {
    val context = LocalContext.current
    val leaveMs = tollLeaveMs(r)
    val kind = MyVehicle.kind.value
    val notes by produceState<FranceNotes?>(null, System.identityHashCode(r.polyline), leaveMs, kind) {
        value = franceNotes(context, r, leaveMs, kind)
    }
    return notes
}

private suspend fun franceNotes(context: Context, r: Route, leaveMs: Long?, kind: VehicleKind): FranceNotes? = withContext(Dispatchers.Default) {
    if (r.polyline.none(FranceFile::near)) return@withContext null
    val france = FranceFile.get(context) ?: return@withContext null
    val from = Instant.ofEpochMilli(maxOf(leaveMs ?: 0L, System.currentTimeMillis())).atZone(app.vela.core.data.France.PARIS)
    val to = from.plusSeconds((r.durationInTrafficSeconds ?: r.durationSeconds).toLong())
    FranceNotes(france.openTolls(r.polyline), france.zonesOn(r.polyline, kind.critAir, from, to))
}

/** Under a route's facts: each city that turns the driver's sticker away, on every route so the ways
 *  around it can be compared, and on the picked one the tolls to pay later and the zones of a driver
 *  who has not said which sticker they have. */
@Composable
internal fun FranceLines(notes: FranceNotes, picked: Boolean, dim: Color) {
    val amber = SheetPalette.sayAmber(isAppInDarkTheme())
    val sticker = MyVehicle.sticker.value
    notes.zones.forEach { z ->
        val away = sticker != null && z.rule.turnsAway(sticker)
        if (away || picked && sticker == null) NoteLine(SymOutlined.Warning, zoneText(z, sticker), if (away) amber else dim)
    }
    if (picked && notes.tolls.isNotEmpty() && !MyVehicle.tollBadge.value) {
        NoteLine(SymOutlined.Toll, stringResource(R.string.route_open_toll, notes.tolls.joinToString(", ") { it.road }), dim)
    }
}

@Composable
internal fun NoteLine(icon: ImageVector, text: String, color: Color) {
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

/** "Paris: your vehicle is not allowed Mon to Fri, 8:00 to 20:00", or who is not for a driver who has
 *  not said which sticker they have. A rule that never sleeps has no "when" ([zoneWhen]). */
@Composable
private fun zoneText(z: ZoneRule, sticker: CritAir?): String {
    val at = zoneWhen(z.rule)
    return when {
        z.rule.from == CritAir.NONE || sticker == CritAir.NONE -> stringResource(R.string.zone_sticker_needed, z.city, at)
        sticker != null -> stringResource(R.string.zone_not_allowed, z.city, at)
        else -> stringResource(R.string.zone_who, z.city, stickersFrom(z.rule.from), at)
    }.trimEnd(' ', ',')
}

/** "3, 4 or 5": the stickers turned away with [worst] and the ones after it. */
@Composable
private fun stickersFrom(worst: CritAir): String {
    val numbers = CritAir.entries.filter { it.ordinal >= worst.ordinal && it.code.startsWith("V") }.map { it.code.drop(1) }
    return if (numbers.size < 2) numbers.joinToString() else stringResource(R.string.zone_or, numbers.dropLast(1).joinToString(", "), numbers.last())
}

@Composable
private fun zoneWhen(rule: LowEmissionZone.Rule): String {
    if (rule.always) return ""
    val hours = rule.minutes.map { stringResource(R.string.zone_hours, clock(it.first), clock(it.last)) }.joinToString(", ")
    if (rule.days == LowEmissionZone.EVERY_DAY) return stringResource(R.string.zone_every_day, hours)
    val days = DayOfWeek.entries.filter { rule.days and (1 shl (it.value - 1)) != 0 }
    fun name(d: DayOfWeek) = d.getDisplayName(TextStyle.SHORT, AppLocale.effective())
    return stringResource(R.string.zone_days, name(days.first()), name(days.last()), hours)
}

/** As the signs of the zone write it: "8 h" in French, "8:00" elsewhere. */
private fun clock(minute: Int): String {
    val h = minute / 60
    val m = minute % 60
    return if (AppLocale.effective().language == "fr") if (m == 0) "$h\u00A0h" else "$h\u00A0h\u00A0%02d".format(m) else "%d:%02d".format(h, m)
}

/** The sticker question closed with "Not now", until the app is opened again. */
private val notNow = mutableStateOf(false)

/** Asks for the Crit'Air sticker, over the route chooser, the first time one of [routes] enters a zone
 *  that turns some away. The answer is kept in [MyVehicle]. */
@Composable
fun CritAirQuestionGate(routes: List<Route>, mode: TravelMode, starting: () -> Boolean) {
    if (mode != TravelMode.DRIVE || routes.isEmpty() || MyVehicle.sticker.value != null || notNow.value) return
    val context = LocalContext.current
    val kind = MyVehicle.kind.value
    val city by produceState<String?>(null, routes.map { System.identityHashCode(it.polyline) }, kind) {
        value = if (starting()) null else routes.firstNotNullOfOrNull { r -> franceNotes(context, r, tollLeaveMs(r), kind)?.zones?.firstOrNull()?.city }
    }
    ChoiceDialog(
        title = stringResource(R.string.critair_ask),
        why = stringResource(R.string.critair_ask_why, city ?: return),
        choices = CritAir.entries.map { s ->
            when (s) {
                CritAir.ELECTRIC -> stringResource(R.string.critair_electric)
                CritAir.NONE -> stringResource(R.string.critair_none)
                else -> stringResource(R.string.critair_ask_number, s.code.drop(1))
            } to { MyVehicle.setSticker(context, s) }
        },
        onLater = { notNow.value = true },
    )
}

/**
 * The tolls with no barrier still to pay ([OpenTollWatch]), asked about when the driver ends a drive or
 * opens the app, and never on the move: a drive with no route has no end to wait for. One pay site at
 * a time.
 */
@Composable
fun OpenTollGate(driving: Boolean, moving: Boolean) {
    val context = LocalContext.current
    val dues by OpenTollWatch.dues.collectAsState()
    var opened by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { opened++; onPauseOrDispose { } }
    val stillMoving by rememberUpdatedState(moving)
    var asked by remember { mutableStateOf<List<TollDue>>(emptyList()) }
    LaunchedEffect(driving, opened) {
        asked = emptyList()
        if (driving) return@LaunchedEffect
        delay(3_000) // the first position says whether the car moves
        if (!stillMoving) asked = OpenTollWatch.toAsk()
    }
    val open = asked.filter { it in dues }
    val site = open.firstOrNull()?.paySite ?: return
    val here = open.filter { it.paySite == site }
    val later = { OpenTollWatch.later(context); asked = emptyList() }
    ChoiceDialog(
        title = stringResource(R.string.open_toll_title, OpenTollWatch.roads(here)),
        why = stringResource(R.string.open_toll_why) + " " + OpenTollWatch.until(context, here),
        choices = listOf(
            stringResource(R.string.open_toll_pay) to { OpenTollWatch.openSite(context, site); later() },
            stringResource(R.string.open_toll_already) to { OpenTollWatch.paid(context, listOf(site)) },
            stringResource(R.string.open_toll_badge) to { MyVehicle.setTollBadge(context, true) },
        ),
        onLater = later,
        later = stringResource(R.string.open_toll_later),
    )
}

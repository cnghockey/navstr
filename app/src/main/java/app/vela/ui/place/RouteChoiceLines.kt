package app.vela.ui.place

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.core.data.TollPrice
import app.vela.core.model.Route
import app.vela.core.model.TollNote
import app.vela.core.model.TravelMode
import app.vela.ui.dpadHighlight
import app.vela.ui.icons.SymOutlined
import kotlin.math.roundToInt

/** Old figures stand at this strength while new routes are on their way. */
internal const val OLD_FIGURES_ALPHA = 0.4f

/** In place of the routes while there are none: the search, or that it ended with nothing. */
@Composable
internal fun NoRouteYet(notFound: Boolean, ink: Color, dim: Color) {
    if (!notFound) return SearchingLine(stringResource(R.string.place_finding_route), dim)
    Column {
        Text(stringResource(R.string.route_none_found), style = MaterialTheme.typography.titleMedium, color = ink)
        Text(stringResource(R.string.route_none_found_why), style = MaterialTheme.typography.bodyMedium, color = dim)
    }
}

/** Over routes that are being replaced, from the tap on a chip until the new ones are in. */
@Composable
internal fun RoutesUpdatingLine(avoidTolls: Boolean, ink: Color) =
    SearchingLine(stringResource(if (avoidTolls) R.string.route_updating_no_tolls else R.string.route_updating), ink)

@Composable
private fun SearchingLine(text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

/** The avoid choices that are on, for the row above the routes. */
internal enum class AvoidOn { TOLLS, HIGHWAYS, FERRIES, SEVERAL }

internal fun avoidOn(tolls: Boolean, highways: Boolean, ferries: Boolean): AvoidOn? = when {
    listOf(tolls, highways, ferries).count { it } > 1 -> AvoidOn.SEVERAL
    tolls -> AvoidOn.TOLLS
    highways -> AvoidOn.HIGHWAYS
    ferries -> AvoidOn.FERRIES
    else -> null
}

/**
 * Above the routes while an avoid choice is on. The choice stays on from trip to trip and its chips
 * are under the fold, so "No tolls" on every card read as a fact about the roads. One choice is
 * turned off right here; with more than one, [onChange] opens the chips.
 */
@Composable
internal fun AvoidOnRow(
    tolls: Boolean,
    highways: Boolean,
    ferries: Boolean,
    onTolls: (Boolean) -> Unit,
    onHighways: (Boolean) -> Unit,
    onFerries: (Boolean) -> Unit,
    onChange: () -> Unit,
    ink: Color,
    modifier: Modifier = Modifier,
) {
    val on = avoidOn(tolls, highways, ferries) ?: return
    val several = listOfNotNull(
        if (tolls) stringResource(R.string.place_avoid_short_tolls) else null,
        if (highways) stringResource(R.string.place_avoid_short_highways) else null,
        if (ferries) stringResource(R.string.place_avoid_short_ferries) else null,
    ).joinToString()
    val (words, action) = when (on) {
        AvoidOn.TOLLS -> stringResource(R.string.route_avoid_tolls_on) to stringResource(R.string.route_show_toll_roads)
        AvoidOn.HIGHWAYS -> stringResource(R.string.route_avoid_highways_on) to stringResource(R.string.route_show_highways)
        AvoidOn.FERRIES -> stringResource(R.string.route_avoid_ferries_on) to stringResource(R.string.route_show_ferries)
        AvoidOn.SEVERAL -> stringResource(R.string.drive_options_avoiding, several) to stringResource(R.string.mapscreen_menu_change)
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(SymOutlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(words, style = MaterialTheme.typography.bodyMedium, color = ink, modifier = Modifier.weight(1f))
        TextButton(
            onClick = {
                when (on) {
                    AvoidOn.TOLLS -> onTolls(false)
                    AvoidOn.HIGHWAYS -> onHighways(false)
                    AvoidOn.FERRIES -> onFerries(false)
                    AvoidOn.SEVERAL -> onChange()
                }
            },
            modifier = Modifier.dpadHighlight(CircleShape),
        ) { Text(action) }
    }
}

/** What a route's line says about tolls: the price, that it may have some, or that it has none.
 *  With "Avoid tolls" on, a route that kept to it says "No tolls" too. Only a car pays them.
 *  [openTolls]: it goes through a French toll with no barrier, so it does have some. */
@Composable
internal fun routeTollWords(r: Route, mode: TravelMode, avoidTolls: Boolean, openTolls: Boolean = false): String? {
    if (mode != TravelMode.DRIVE) return null
    val price = rememberTollPrice(r)
    return tollPriceText(price)?.let { carPrice(it) } ?: when (tollNote(r, price, avoidTolls)) {
        TollNote.MAY_HAVE_TOLLS -> stringResource(if (openTolls) R.string.route_has_tolls else R.string.route_may_have_tolls)
        TollNote.NO_TOLLS -> stringResource(R.string.route_no_tolls)
        null -> null
    }
}

/** The note for a drive whose [price] holds no charge. The toll files know places Google does not
 *  count as a toll, such as Manhattan's congestion charge, so a [price] that is not complete comes
 *  before Google's "No tolls". Until the price is worked out (null) nothing is said to be free. */
internal fun tollNote(r: Route, price: TollPrice?, avoidTolls: Boolean): TollNote? = when {
    price?.complete == false || r.tolls == TollNote.MAY_HAVE_TOLLS -> TollNote.MAY_HAVE_TOLLS
    price == null -> null
    r.tolls == TollNote.NO_TOLLS || (avoidTolls && !r.avoidNotHonored) -> TollNote.NO_TOLLS
    else -> null
}

/** The minutes the [other] route takes over the [fastest], as the two times on screen differ. */
internal fun minutesLonger(fastest: Route, other: Route): Int {
    fun min(r: Route) = ((r.durationInTrafficSeconds ?: r.durationSeconds) / 60.0).roundToInt()
    return min(other) - min(fastest)
}

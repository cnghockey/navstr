package app.vela.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.ui.SheetPalette
import app.vela.ui.TripSharing
import app.vela.ui.dpadHighlight
import app.vela.ui.icons.Sym
import app.vela.ui.theme.isAppInDarkTheme

/** While the trip is shared, in words: in how many browsers its link was opened. */
@Composable
private fun openedWords(): String = when (val n = TripSharing.opened.value) {
    0 -> stringResource(R.string.trip_share_opened_none)
    1 -> stringResource(R.string.trip_share_opened_once)
    else -> stringResource(R.string.trip_share_opened_by, n)
}

/** What a screen reader says for [TripBadge]. */
@Composable
fun tripBadgeWords(): String = stringResource(R.string.trip_share_on_title) + ". " + openedWords()

/** In the drive's bar while the trip is shared: an eye and how many browsers opened the link, on
 *  the green the route has then. The figures it stands in take the tap, which opens the list. */
@Composable
fun TripBadge() {
    val words = tripBadgeWords()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .background(Color(android.graphics.Color.parseColor(TripSharing.LINE)), CircleShape)
            .padding(horizontal = 9.dp, vertical = 2.dp)
            .clearAndSetSemantics { contentDescription = words },
    ) {
        Icon(Sym.Visibility, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(4.dp))
        Text(TripSharing.opened.value.toString(), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
    }
}

/** "Share my trip" in the drive's list, under the stops: a tap asks who gets the link. While the
 *  trip is shared the row says so, in the green the route has then, with the link again and Stop.
 *  [onShare] null draws it for the bar's drag preview, where nothing takes a tap. */
@Composable
fun TripShareRow(onShare: (() -> Unit)?) {
    val dark = isAppInDarkTheme() || LocalStepsOnDark.current
    val shared = TripSharing.on.value
    val green = if (dark) Color(0xFF4CAF50) else Color(0xFF188038)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .dpadHighlight(RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = onShare != null && !shared) { onShare?.invoke() }
            .padding(top = 10.dp, bottom = 10.dp, end = 12.dp),
    ) {
        Icon(Sym.Share, contentDescription = null, tint = if (shared) green else MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(if (shared) R.string.trip_share_on_title else R.string.trip_share_title),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                color = if (shared) green else SheetPalette.ink(dark),
            )
            if (shared) Text(openedWords(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = SheetPalette.ink(dark))
            Text(
                stringResource(if (shared) R.string.trip_share_on_hint else R.string.trip_share_hint),
                style = MaterialTheme.typography.bodyMedium, color = SheetPalette.dim(dark),
            )
            if (shared) Row(Modifier.offset(x = (-12).dp)) {
                TextButton(onClick = { onShare?.invoke() }, enabled = onShare != null, modifier = Modifier.dpadHighlight(RoundedCornerShape(12.dp))) {
                    Text(stringResource(R.string.trip_share_again))
                }
                TextButton(onClick = TripSharing::stop, enabled = onShare != null, modifier = Modifier.dpadHighlight(RoundedCornerShape(12.dp))) {
                    Text(stringResource(R.string.trip_share_stop))
                }
            }
        }
    }
}

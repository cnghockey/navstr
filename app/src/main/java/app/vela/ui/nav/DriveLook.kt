package app.vela.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.ui.SheetPalette
import app.vela.ui.dpadHighlight
import app.vela.ui.icons.Sym
import app.vela.ui.theme.NavStrPurple
import app.vela.ui.theme.isAppInDarkTheme
import app.vela.ui.theme.isAppInAmoled
import app.vela.ui.theme.wallpaperColorsInUse

/** The drive's own purples. The app's night buttons are a pale lavender, which glares in a dark
 *  car, so what is filled in a drive at night is a deep purple with white on it. */
internal object DriveInk {
    /** The turn card, by the map's theme: the logo's purple, and a deeper one at night. */
    val Card = NavStrPurple
    val CardNight = Color(0xFF4A1491)
    /** The filled buttons at night. */
    val ActNight = Color(0xFF6A31BF)
    /** A step looked at ahead of time: gray, so it never passes for the live turn. */
    val Preview = Color(0xFF5B5B66)
    val PreviewStrip = Color(0xFF45454F)
}

/** The mini map's cards, in the turn card's purple, and the ink on them. */
@Composable
internal fun driveCard(): Color = when {
    wallpaperColorsInUse() -> MaterialTheme.colorScheme.primaryContainer
    app.vela.ui.theme.isMapDark() -> DriveInk.CardNight
    else -> DriveInk.Card
}

@Composable
internal fun driveOnCard(): Color = if (wallpaperColorsInUse()) MaterialTheme.colorScheme.onPrimaryContainer else Color.White

/** The fill of the one button a drive's card is about, and the ink on it. */
@Composable
internal fun driveAct(): Color = if (isAppInDarkTheme() && !wallpaperColorsInUse()) DriveInk.ActNight else MaterialTheme.colorScheme.primary

@Composable
internal fun driveOnAct(): Color = if (wallpaperColorsInUse()) MaterialTheme.colorScheme.onPrimary else Color.White

/** The ground of the drive's quiet buttons, on the sheet. */
@Composable
internal fun driveQuiet(): Color =
    if (wallpaperColorsInUse()) MaterialTheme.colorScheme.surfaceContainerHighest
    else if (isAppInDarkTheme()) SheetPalette.row(true, isAppInAmoled()) else MaterialTheme.colorScheme.surfaceContainer

/** A pill of the drive's sheet: tall, the words in the middle. [act] is the one that does what the
 *  card asks about. */
@Composable
internal fun DrivePill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    act: Boolean = false,
    tall: Boolean = true,
    said: String = label,
) {
    val fill = if (act) driveAct() else driveQuiet()
    val ink = if (act) driveOnAct() else navBarLook().ink
    Button(
        onClick = onClick,
        modifier = modifier.height(if (tall) 60.dp else 52.dp).dpadHighlight(CircleShape).semantics { contentDescription = said },
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = fill, contentColor = ink),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
        }
        // Letters that do not fit get smaller: a cut label can hide how many sats a tap sends.
        val style = MaterialTheme.typography.titleMedium
        var size by remember(label, style) { mutableStateOf(style.fontSize) }
        Text(
            label, style = style, fontSize = size, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (it.hasVisualOverflow && size.value > 11f) size *= 0.93f },
        )
    }
}

/** A picture on a pale purple disc, at the start of a card of the drive. */
@Composable
internal fun DriveDisc(icon: ImageVector, size: androidx.compose.ui.unit.Dp = 48.dp) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.size(size).background(scheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = scheme.onPrimaryContainer, modifier = Modifier.size(size * 0.54f))
    }
}

/** What the drive's sheet holds over the trip's figures: a question about a report, then the
 *  player. The open list draws it too, so nothing jumps when the list opens. On a short screen (a
 *  phone on its side) the two do not fit under the turn card, so the question stands alone. */
@Composable
internal fun DriveSheetTop() {
    Column(Modifier.fillMaxWidth().onSizeChanged { DriveSheet.topPx.intValue = it.height }) {
        RoadReportAsk()
        if (!askOnShort()) MediaStrip()
    }
}

@Composable
internal fun shortScreen(): Boolean = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 500

/** A question or a warning is up on a short screen: it takes the player's place, and the turn card's
 *  "Then". */
@Composable
internal fun askOnShort(): Boolean = app.vela.ui.RoadReport.ask.value != null && shortScreen()

/** A thin line between two parts of the drive's sheet. */
@Composable
internal fun DriveSheetLine() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(navBarLook().dim.copy(alpha = 0.22f)))
}

internal object DriveSheet {
    /** The height of [DriveSheetTop], px: the open list leaves that much less room for its rows. */
    val topPx = mutableIntStateOf(0)
}

/** The two things a driver opens the list for, at its top: a stop on the way, and a break. [onPause]
 *  is null when the bar has the button: with "Pause button on the navigation bar" on, and for as
 *  long as the drive is paused, so going on is one tap. */
@Composable
internal fun DriveActions(onFindStop: () -> Unit, onPause: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp, end = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        DrivePill(stringResource(R.string.drive_find_stop), onFindStop, Modifier.weight(1.35f), icon = Sym.Search, tall = false)
        if (onPause != null) DrivePill(
            stringResource(R.string.drive_pause), onPause, Modifier.weight(1f), icon = Sym.Pause, tall = false, said = stringResource(R.string.nav_pause),
        )
    }
}

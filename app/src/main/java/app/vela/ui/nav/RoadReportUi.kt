package app.vela.ui.nav

import android.view.Gravity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import app.vela.R
import app.vela.core.data.RoadReportType
import app.vela.ui.RoadReport
import app.vela.ui.SheetPalette
import app.vela.ui.dpadHighlight
import app.vela.ui.icons.Sym
import app.vela.ui.theme.isAppInAmoled
import kotlinx.coroutines.delay

/**
 * The drive's Report button, the one filled in purple, nearest the thumb: a tap opens a grid of
 * large category buttons at the bottom of the screen, each with a picture over its name, and a
 * second tap on one sends the report at the car's position. Under the grid, one tap marks a place where
 * the app itself is wrong ([app.vela.ui.WrongNotes]), and the questions wait for the arrival. Shows while Settings > Driving >
 * "Road reports from drivers" is on.
 */
@Composable
internal fun RoadReportButton(here: app.vela.core.model.LatLng?, onPick: (RoadReportType) -> Unit, onWrong: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    NavFab(onClick = { open = true }, modifier = Modifier.dpadHighlight(CircleShape), act = true) {
        Icon(Sym.Warning, contentDescription = stringResource(R.string.road_report_button), modifier = Modifier.size(30.dp))
    }
    if (open) RoadReportPicker(remember { RoadReport.picker(here).map { it to RoadReport.label(it, here) } }, onPick = { open = false; onPick(it) }, onWrong = { open = false; onWrong() }, onDismiss = { open = false })
}

@Composable
private fun RoadReportPicker(types: List<Pair<RoadReportType, Int>>, onPick: (RoadReportType) -> Unit, onWrong: () -> Unit, onDismiss: () -> Unit) {
    val look = navBarLook()
    val cfg = LocalConfiguration.current
    // On its side the phone has room for two rows of six, not for four of three.
    val landscape = cfg.screenWidthDp > cfg.screenHeightDp
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // Upright, the grid opens at the bottom, under the thumb that opened it.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setGravity(if (landscape) Gravity.CENTER else Gravity.BOTTOM) }
        Card(
            modifier = if (landscape) Modifier.fillMaxWidth(0.92f) else Modifier.fillMaxWidth().padding(horizontal = 10.dp).navigationBarsPadding().padding(bottom = 10.dp),
            shape = RoundedCornerShape(32.dp),
            border = if (isAppInAmoled()) BorderStroke(1.dp, SheetPalette.BorderAmoled) else null,
            colors = CardDefaults.cardColors(containerColor = look.bg, contentColor = look.ink),
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.road_report_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f).padding(start = 4.dp),
                    )
                    app.vela.ui.place.HeaderCircleButton(Sym.Close, stringResource(R.string.mapscreen_cancel), look.ink, look.ink, size = 48.dp, onClick = onDismiss)
                }
                val tile = RoundedCornerShape(24.dp)
                val columns = if (landscape) 6 else 3
                for (row in types.chunked(columns)) {
                    // One height for the row: the tallest name's.
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for ((t, name) in row) {
                            // The whole tile takes the tap; its disc and picture are what is looked for.
                            Button(
                                onClick = { onPick(t) },
                                modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 100.dp).dpadHighlight(tile),
                                shape = tile,
                                colors = ButtonDefaults.buttonColors(containerColor = driveQuiet(), contentColor = look.ink),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp),
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(Modifier.size(48.dp).background(driveAct(), CircleShape), contentAlignment = Alignment.Center) {
                                        Icon(RoadReport.icon(t), contentDescription = null, tint = driveOnAct(), modifier = Modifier.size(28.dp))
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(stringResource(name), textAlign = TextAlign.Center, maxLines = 2, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        // A short last row keeps the size of the tiles above it.
                        val missing = columns - row.size
                        if (missing > 0) Spacer(Modifier.weight(missing.toFloat()).padding(start = 10.dp * (missing - 1)))
                    }
                }
                DrivePill(stringResource(R.string.wrong_here), onClick = onWrong, modifier = Modifier.fillMaxWidth(), icon = Sym.Edit, tall = false)
            }
        }
    }
}

/**
 * A report on the way, at the top of the drive's sheet. While the report is ahead it says what and
 * how old, with an X. Once the car has passed it the same words ask "Still there?": Yes sends a
 * confirmation, Gone a denial. It leaves by itself after a few seconds; no answer sends nothing.
 * The driver's own older report has no zap: it would pay themselves.
 */
@Composable
internal fun RoadReportAsk() {
    val ask = RoadReport.ask.value ?: return
    LaunchedEffect(ask) {
        val wait = (ask.untilMs ?: return@LaunchedEffect) - System.currentTimeMillis()
        if (wait > 0) delay(wait)
        if (RoadReport.ask.value == ask) RoadReport.ask.value = null
    }
    val look = navBarLook()
    val short = shortScreen()
    Column(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = if (short) 10.dp else 16.dp, bottom = if (short) 8.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(if (short) 8.dp else 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DriveDisc(RoadReport.icon(ask.type))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                val title = stringResource(if (ask.untilMs == null) R.string.road_report_ahead else R.string.road_report_still_there_q, stringResource(RoadReport.label(ask.type)))
                val titleStyle = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold)
                // On a phone on its side a second line would push the sheet over the turn card: there
                // the question shrinks to one ("Signalé : Nid-de-poule. Toujours là ?").
                if (short) FitText(title, titleStyle, look.ink) else Text(title, style = titleStyle)
                // Every driver who reports goes by one name: nobody knows who it was.
                Text(
                    stringResource(R.string.road_report_seen, RoadReport.age(LocalContext.current, System.currentTimeMillis() / 1000 - ask.createdAt)),
                    style = MaterialTheme.typography.bodyLarge, color = look.dim,
                )
            }
            if (ask.untilMs == null) {
                Spacer(Modifier.width(8.dp))
                app.vela.ui.place.HeaderCircleButton(Sym.Close, stringResource(R.string.mapscreen_dismiss), look.ink, look.ink, size = 52.dp, onClick = { RoadReport.onClose?.invoke() })
            }
        }
        if (ask.untilMs != null) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // With zaps set up, the button says what the tap sends. It is the wider one:
            // "Yes, zap 1,000 sats" stays on one line.
            val zap = app.vela.ui.RoadZap.ready && !ask.own
            DrivePill(
                if (zap) stringResource(R.string.road_report_still_there_zap, app.vela.ui.RoadZap.sats.value) else stringResource(R.string.road_report_still_there),
                onClick = { RoadReport.onVote?.invoke(true) }, modifier = Modifier.weight(if (zap) 2f else 1.5f), icon = if (zap) Sym.Bolt else Sym.Check, act = true, tall = !short,
            )
            DrivePill(stringResource(R.string.road_report_gone), onClick = { RoadReport.onVote?.invoke(false) }, modifier = Modifier.weight(1f), tall = !short)
        }
    }
    DriveSheetLine()
}

package app.vela.ui.settings.sections

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape as DpadShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.core.data.RoadBadges
import app.vela.core.data.RoadWeek
import app.vela.ui.RoadBadge
import app.vela.ui.RoadBadgePicture
import app.vela.ui.RoadReport
import app.vela.ui.dpadClickable
import app.vela.ui.dpadHighlight
import app.vela.ui.icons.Sym
import app.vela.ui.map.MapViewModel
import app.vela.ui.settings.Hint
import app.vela.ui.settings.PageIntro
import app.vela.ui.settings.SettingsGroup
import app.vela.ui.settings.SettingsScaffold
import app.vela.ui.settings.ToggleRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat

/** Road reports and zaps: the reports' switch, and with them on, what all drivers did this week, the
 *  driver's badges, what a zap sends, who pays it and where yours arrive. */
@Composable
internal fun RoadReportSettingsScreen(vm: MapViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    SettingsScaffold(stringResource(R.string.settings_reports), onBack) { topRow ->
        Spacer(Modifier.height(4.dp))
        PageIntro(stringResource(R.string.settings_reports_intro))
        SettingsGroup {
            ToggleRow(
                label = stringResource(R.string.settings_road_reports),
                checked = RoadReport.on.value,
                onCheckedChange = { RoadReport.set(context, it) },
                hint = stringResource(R.string.settings_road_reports_hint),
                switchModifier = topRow,
            )
        }
        if (RoadReport.on.value) {
            Spacer(Modifier.height(8.dp))
            RoadWeekGroup(vm)
            RoadBadgesGroup()
            Spacer(Modifier.height(8.dp))
            SettingsGroup { RoadZapRows(vm) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** The week of every driver together. Nothing shows until a relay has answered. */
@Composable
private fun RoadWeekGroup(vm: MapViewModel) {
    var week by remember { mutableStateOf<RoadWeek.Total?>(null) }
    LaunchedEffect(Unit) { week = vm.roadWeek() }
    val w = week ?: return
    val number = NumberFormat.getIntegerInstance()
    SettingsGroup(stringResource(R.string.road_week)) {
        Hint(
            if (w.reports < RoadWeek.SHOW_FROM) stringResource(R.string.road_week_early)
            else listOfNotNull(
                stringResource(R.string.road_week_reports, number.format(w.reports)),
                if (w.sats > 0) stringResource(R.string.road_week_sats, number.format(w.sats)) else null,
            ).joinToString(" "),
        )
    }
}

/** The driver's badges: earned ones in color, each with its share sheet, the others with how far. */
@Composable
private fun RoadBadgesGroup() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { RoadBadge.load(context) } }
    val tally = RoadBadge.tally.value
    SettingsGroup(stringResource(R.string.road_badges)) {
        for (b in RoadBadges.Badge.entries) BadgeRow(b, tally.have(b))
        Hint(stringResource(R.string.road_badges_hint))
    }
}

@Composable
private fun BadgeRow(badge: RoadBadges.Badge, have: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val earned = have >= badge.goal
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val row = if (!earned) Modifier else Modifier.dpadHighlight(DpadShape(10.dp)).dpadClickable(onClick = {
        scope.launch { context.startActivity(withContext(Dispatchers.IO) { RoadBadgePicture.share(context, badge) }) }
    })
    Row(Modifier.fillMaxWidth().then(row).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(48.dp).background(if (earned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            val ink = if (earned) MaterialTheme.colorScheme.onPrimary else muted
            val icon = RoadBadge.icon(badge)
            if (icon != null) Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(28.dp))
            else Text(stringResource(RoadBadge.name(badge)), color = ink, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(stringResource(RoadBadge.name(badge)), style = MaterialTheme.typography.bodyLarge, color = if (earned) MaterialTheme.colorScheme.onSurface else muted)
            // Earned: what the driver did, the words of the shared picture. Before that: what it takes.
            val line = if (earned) stringResource(RoadBadge.mine(badge)).replaceFirstChar { it.uppercase() } else stringResource(RoadBadge.how(badge))
            Text(line, style = MaterialTheme.typography.bodyMedium, color = muted)
        }
        if (earned) Icon(Sym.Share, contentDescription = stringResource(R.string.road_badge_share), tint = muted)
        else if (badge.goal > 1) Text(stringResource(R.string.road_badge_progress, have, badge.goal), style = MaterialTheme.typography.bodyMedium, color = muted)
    }
}

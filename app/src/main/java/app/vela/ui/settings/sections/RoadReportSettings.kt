package app.vela.ui.settings.sections

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.ui.RoadReport
import app.vela.ui.map.MapViewModel
import app.vela.ui.settings.PageIntro
import app.vela.ui.settings.SettingsGroup
import app.vela.ui.settings.SettingsScaffold
import app.vela.ui.settings.ToggleRow

/** Road reports and zaps: the reports' switch, and with them on, what a zap sends, who pays it and where yours arrive. */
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
            SettingsGroup { RoadZapRows(vm) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

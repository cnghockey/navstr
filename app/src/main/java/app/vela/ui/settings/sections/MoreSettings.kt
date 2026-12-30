package app.vela.ui.settings.sections

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.ui.icons.SymOutlined
import app.vela.ui.settings.GroupDivider
import app.vela.ui.settings.SettingRow
import app.vela.ui.settings.SettingsGroup
import app.vela.ui.settings.SettingsScaffold
import app.vela.ui.settings.SettingsSection

/** Settings > More: the pages a driver seldom needs. */
@Composable
internal fun MoreSettingsScreen(onBack: () -> Unit, onOpen: (SettingsSection) -> Unit) {
    SettingsScaffold(stringResource(R.string.set_more), onBack) { topRow ->
        SettingsGroup {
            // The top focusable row: Back routes its DOWN here, UP from here goes back to Back.
            SettingRow(SymOutlined.Backup, stringResource(SettingsSection.BACKUP.title), stringResource(R.string.settings_hub_backup_sub), topRow) { onOpen(SettingsSection.BACKUP) }
            GroupDivider()
            SettingRow(SymOutlined.Speed, stringResource(SettingsSection.PERFORMANCE.title), stringResource(R.string.settings_hub_performance_sub)) { onOpen(SettingsSection.PERFORMANCE) }
            GroupDivider()
            SettingRow(SymOutlined.BugReport, stringResource(SettingsSection.DIAGNOSTICS.title), stringResource(R.string.settings_hub_diagnostics_sub)) { onOpen(SettingsSection.DIAGNOSTICS) }
            GroupDivider()
            SettingRow(SymOutlined.Info, stringResource(SettingsSection.ABOUT.title), stringResource(R.string.set_about_state)) { onOpen(SettingsSection.ABOUT) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

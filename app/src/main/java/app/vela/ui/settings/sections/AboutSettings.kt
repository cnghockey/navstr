package app.vela.ui.settings.sections

import app.vela.ui.icons.Sym

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.ui.DpadRingBox // D-pad-only operation (docs/dpad.md)
import app.vela.ui.Onboarding
import app.vela.ui.settings.Hint
import app.vela.ui.settings.SettingsGroup
import app.vela.ui.settings.SettingsScaffold
import app.vela.ui.dpadHighlight

/** Settings > More > About: NavSTR's page on GitHub and tips, then what it is built on. */
@Composable
internal fun AboutSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    SettingsScaffold(stringResource(R.string.settings_about), onBack) { topRow ->
        fun open(url: String) = runCatching {
            context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
        }
        // The project itself (issue #739): people go back and forth between the app and GitHub.
        SettingsGroup(title = stringResource(R.string.app_name)) {
            Hint(stringResource(R.string.settings_navstr_hint))
            LinkButton(stringResource(R.string.settings_project_github_button), modifier = topRow) { open(app.vela.core.config.VelaLinks.repo()) }
            LinkButton(stringResource(R.string.wrong_button), Sym.Edit) { app.vela.ui.WrongNotes.openFirst() }
            LinkButton(stringResource(R.string.settings_navstr_report)) { open(app.vela.ui.NavStr.NEW_ISSUE) }
        }

        SettingsGroup(title = stringResource(R.string.settings_support)) {
            Hint(stringResource(R.string.settings_support_hint))
            LinkButton(stringResource(R.string.settings_support_button), Sym.Favorite) { Onboarding.donating.value = true }
            CopyLine(app.vela.ui.NavStr.TIP_ADDRESS, stringResource(R.string.settings_support_copied))
        }

        // The app NavSTR is made from, with its own site and its own author to thank.
        SettingsGroup(title = stringResource(R.string.settings_built_on)) {
            Hint(stringResource(R.string.settings_about_hint))
            LinkButton(stringResource(R.string.settings_built_on_site)) { open(app.vela.core.config.VelaLinks.site()) }
            LinkButton(stringResource(R.string.settings_built_on_thank), Sym.Favorite) {
                open(app.vela.core.config.VelaLinks.default(app.vela.core.config.VelaLinks.DONATE))
            }
        }

        // Where the map comes from (issue #302): the ODbL credit belongs in About as well as on
        // the map, and people asked where the streets come from when they differ from Google.
        SettingsGroup(title = stringResource(R.string.settings_map_data)) {
            Hint(stringResource(R.string.settings_map_data_hint))
            LinkButton(stringResource(R.string.settings_map_data_button)) { open("https://www.openstreetmap.org/copyright") }
            LinkButton(stringResource(R.string.settings_map_data_overture_button)) { open("https://cdla.dev/permissive-2-0/") }
            // UK fuel prices (SPEC 5.8): the Open Government Licence asks for its attribution line.
            Hint(stringResource(R.string.settings_map_data_fuel_gb))
            Hint(stringResource(R.string.settings_map_data_france))
            LinkButton(stringResource(R.string.settings_map_data_ogl_button)) { open("https://www.nationalarchives.gov.uk/doc/open-government-licence/version/3/") }
        }

        Spacer(Modifier.height(24.dp))
    }
}

/** A button on a line of its own that opens something outside the app. */
@Composable
private fun LinkButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, modifier: Modifier = Modifier, onClick: () -> Unit) {
    DpadRingBox(androidx.compose.material3.ButtonDefaults.filledTonalShape, Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) {
        FilledTonalButton(onClick = onClick, modifier = modifier) {
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
            Text(label)
        }
    }
}

/** A line that a tap copies, and says so. */
@Composable
internal fun CopyLine(text: String, copied: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        modifier = modifier
            .fillMaxWidth()
            .dpadHighlight()
            .clickable {
                clipboard.setText(androidx.compose.ui.text.AnnotatedString(text))
                android.widget.Toast.makeText(context, copied, android.widget.Toast.LENGTH_SHORT).show()
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

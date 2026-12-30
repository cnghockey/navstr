package app.vela.ui.map

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.net.TorLink
import app.vela.ui.GoogleFree
import app.vela.ui.HideAddress
import app.vela.ui.SheetPalette
import app.vela.ui.VelaMark
import app.vela.ui.dpadHighlight
import app.vela.ui.icons.Sym
import app.vela.ui.icons.SymOutlined
import app.vela.ui.settings.SettingsSection
import app.vela.ui.settings.privacyLine
import app.vela.ui.theme.NavStrOrange
import app.vela.ui.theme.isAppInDarkTheme
import app.vela.wallet.ZapWallet
import java.text.NumberFormat

/** Opens a settings page from the map, the hub one Back away. Set by `VelaRoot`: `MapScreen` takes
 *  no new parameter. */
internal object SettingsDoor {
    @Volatile var open: ((SettingsSection) -> Unit)? = null
}

private val LABEL_HEIGHT = 44.dp

/**
 * The browse map's top edge over [WherePanel]: what stands between the driver and Google, the sats
 * in the zap wallet, and the settings. Tor off or no wallet shows nothing: a label says what is on
 * and never asks for something.
 */
@Composable
internal fun BoxScope.TopLabels() {
    AnimatedVisibility(
        visible = SearchGates.whereLive.value,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(90)),
        modifier = Modifier.align(Alignment.TopCenter),
    ) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) { if (HideAddress.on.value || GoogleFree.on.value) PrivacyLabel() }
            if (ZapWallet.on.value) Label({ SettingsDoor.open?.invoke(SettingsSection.ZAPS) }, PaddingValues(start = 10.dp, end = 14.dp)) {
                Icon(Sym.Bolt, contentDescription = null, tint = NavStrOrange, modifier = Modifier.size(20.dp))
                Text(
                    stringResource(R.string.top_sats, NumberFormat.getIntegerInstance().format(ZapWallet.balance.value)),
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1,
                )
            }
            val dark = isAppInDarkTheme()
            Surface(color = mapButtonColor(dark), shape = CircleShape, border = mapButtonRing(dark), shadowElevation = 3.dp, modifier = Modifier.size(LABEL_HEIGHT).dpadHighlight(CircleShape)) {
                IconButton(onClick = { SettingsDoor.open?.invoke(SettingsSection.HUB) }) {
                    Icon(SymOutlined.Tune, contentDescription = stringResource(R.string.search_settings_cd), tint = SheetPalette.ink(dark), modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

@Composable
private fun PrivacyLabel() {
    val connected = GoogleFree.on.value || (!HideAddress.paused.value && TorLink.state.value == TorLink.State.CONNECTED)
    Label({ SettingsDoor.open?.invoke(SettingsSection.PRIVACY) }, PaddingValues(start = 8.dp, end = 12.dp)) {
        VelaMark(28.dp)
        Text(
            // "Tor is on" of the settings page, one word shorter.
            if (connected && !GoogleFree.on.value) stringResource(R.string.top_tor_on) else privacyLine(),
            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Icon(Sym.Shield, contentDescription = null, tint = if (connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun Label(onClick: () -> Unit, pad: PaddingValues, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val dark = isAppInDarkTheme()
    Surface(color = mapButtonColor(dark), contentColor = SheetPalette.ink(dark), shape = CircleShape, border = mapButtonRing(dark), shadowElevation = 3.dp) {
        Row(
            Modifier.dpadHighlight(CircleShape).clickable(onClick = onClick).height(LABEL_HEIGHT).padding(pad),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

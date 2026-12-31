package app.vela.ui.nav

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.net.TorLink
import app.vela.ui.HideAddress
import app.vela.ui.SheetPalette
import app.vela.ui.TimedPromptButton
import app.vela.ui.theme.isAppInDarkTheme

/** Google was needed and Tor is not connected, or Google does not answer through it
 *  ([HideAddress.asks]). It has no clock and no X: it goes when Google can be asked again, or when
 *  the user goes on without Tor. "Reconnect" says "Reconnecting…" from the tap until that start is
 *  through: the rest of the card can look the same before and after a tap. */
@Composable
internal fun TorCard(driving: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val dark = isAppInDarkTheme()
    val ink = SheetPalette.ink(dark)
    val bg = SheetPalette.bg(dark)
    val trying = TorLink.state.value == TorLink.State.CONNECTING
    val percent = TorLink.percent.value
    var tapped by remember { mutableStateOf(false) }
    LaunchedEffect(trying) { if (!trying) tapped = false }
    Card(modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = bg, contentColor = ink)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                when {
                    TorLink.state.value == TorLink.State.CONNECTED -> stringResource(R.string.tor_card_silent)
                    !trying -> stringResource(R.string.tor_card_title)
                    percent in 1..99 -> stringResource(R.string.hide_address_connecting_percent, percent)
                    else -> stringResource(R.string.hide_address_connecting)
                },
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            )
            Text(stringResource(R.string.tor_card_body), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(if (driving) R.string.tor_card_cost_driving else R.string.tor_card_cost),
                style = MaterialTheme.typography.bodyMedium, color = SheetPalette.dim(dark),
            )
            Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                TimedPromptButton(
                    label = stringResource(R.string.tor_card_without), onClick = { HideAddress.goWithout(context) }, countdown = null,
                    modifier = Modifier.weight(1f), ink = ink, card = bg,
                )
                Spacer(Modifier.width(8.dp))
                TimedPromptButton(
                    label = stringResource(if (tapped) R.string.tor_card_again_now else R.string.tor_card_again),
                    onClick = { if (!tapped) { TorLink.retry(); tapped = true } }, countdown = null,
                    modifier = Modifier.weight(1f), primary = !tapped, ink = ink, card = bg,
                )
            }
        }
    }
}

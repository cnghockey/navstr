package app.vela.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.vela.R
import app.vela.ui.map.MapViewModel
import app.vela.ui.settings.sections.fmtMb
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The question before a download on mobile data: a map, a voice, a new version (SPEC 7.1). It sits
 *  at the root, over the map and over Settings, because downloads start from both. */
@Composable
internal fun MobileDataPrompt(vm: MapViewModel) {
    val asked by remember(vm) { vm.state.map { it.mobileDataAsk }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(vm.state.value.mobileDataAsk)
    val mb = asked ?: return
    VelaDialog(
        onDismissRequest = { vm.answerMobileData(false) },
        title = stringResource(R.string.mobile_data_title),
        confirmText = stringResource(R.string.routing_offer_download),
        onConfirm = { vm.answerMobileData(true) },
        dismissText = stringResource(R.string.root_not_now),
        onDismiss = { vm.answerMobileData(false) },
        text = {
            Text(
                if (mb > 0) stringResource(R.string.mobile_data_body, fmtMb(mb))
                else stringResource(R.string.mobile_data_body_no_size),
            )
        },
    )
}

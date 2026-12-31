package app.vela.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.vela.BuildConfig
import app.vela.R
import app.vela.core.data.HomeShield
import app.vela.core.data.WrongKind
import app.vela.core.data.WrongNote
import app.vela.core.model.LatLng
import app.vela.diag.LogSender
import app.vela.ui.settings.ChipChoices
import app.vela.ui.settings.ToggleRow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

/**
 * "Something wrong?" (SPEC 14.6): how a driver tells the maker of the app about an error, with no
 * account. On a drive it is one tap, which keeps the place and what the screen said ([mark]); the
 * question what was wrong waits for the arrival. From a route, a place or the About page it opens at
 * once ([open]). The driver sees every line before it goes, encrypted, the way "Send a log" does
 * ([LogSender]).
 */
object WrongNotes {
    val notes = mutableStateOf<List<WrongNote>>(emptyList())

    /** The note [WrongDialog] asks about, and whether it is near Home or Work. */
    internal val asking = mutableStateOf<Ask?>(null)

    internal class Ask(val note: WrongNote, val nearHome: Boolean)

    private var http: OkHttpClient? = null
    private const val FILE = "vela_wrong" // not in the backup: it says where the driver was
    private const val KEY = "notes"

    fun init(context: Context, http: OkHttpClient) {
        this.http = http
        notes.value = WrongNote.read(prefs(context).getString(KEY, null))
    }

    fun mark(context: Context, at: LatLng?, shown: Map<String, String>) {
        keep(context, WrongNote.add(notes.value, WrongNote(System.currentTimeMillis(), at, shown.filterValues { it.isNotBlank() })))
        Toast.makeText(context, context.getString(R.string.wrong_marked), Toast.LENGTH_LONG).show()
    }

    /** Asks about something on the screen now. [also] is another place it would show, a route's start. */
    fun open(at: LatLng?, shown: Map<String, String>, kind: WrongKind, also: LatLng? = null) =
        ask(WrongNote(System.currentTimeMillis(), at, shown.filterValues { it.isNotBlank() }, kind), also)

    /** The oldest note that was marked on a drive, or an empty one. */
    fun openFirst() = ask(notes.value.firstOrNull() ?: WrongNote(System.currentTimeMillis(), null, emptyMap()))

    private fun ask(note: WrongNote, also: LatLng? = null) {
        asking.value = Ask(note, listOfNotNull(note.at, also).any(HomeShield::silent))
    }

    /** Whether a relay took it. */
    internal suspend fun send(lines: List<Pair<String, String>>): Boolean = http?.let { LogSender.send(it, WrongNote.json(lines)) } != null

    /** [note] is sent or deleted: on to the next one of the drive. */
    internal fun done(context: Context, note: WrongNote) {
        val wasKept = note in notes.value
        keep(context, notes.value - note)
        val next = notes.value.firstOrNull()?.takeIf { wasKept }
        if (next == null) asking.value = null else ask(next)
    }

    /** "Clear history": a note not sent yet says where the driver was. */
    fun clear(context: Context) = keep(context, emptyList())

    private fun keep(context: Context, all: List<WrongNote>) {
        notes.value = all
        prefs(context).edit().putString(KEY, WrongNote.write(all)).apply()
    }

    private fun prefs(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    internal fun label(k: WrongKind): Int = when (k) {
        WrongKind.TURN -> R.string.wrong_turn
        WrongKind.SPEED_LIMIT -> R.string.wrong_speed_limit
        WrongKind.ROAD -> R.string.wrong_road
        WrongKind.TOLL -> R.string.wrong_toll
        WrongKind.FUEL -> R.string.wrong_fuel
        WrongKind.PLACE -> R.string.wrong_place
        WrongKind.VOICE -> R.string.wrong_voice
        WrongKind.OTHER -> R.string.wrong_other
    }
}

/** The one question: what was wrong. Closed, it keeps a note of the drive for later. */
@Composable
internal fun WrongDialog() {
    val ask = WrongNotes.asking.value ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val note = ask.note
    var kind by remember(ask) { mutableStateOf(note.kind) }
    var text by remember(ask) { mutableStateOf("") }
    var withPlace by remember(ask) { mutableStateOf(note.at != null && !ask.nearHome) }
    var sending by remember(ask) { mutableStateOf(false) }
    var failed by remember(ask) { mutableStateOf(false) }
    var empty by remember(ask) { mutableStateOf(false) }
    val lines = note.lines(
        kind ?: WrongKind.OTHER, text, withPlace,
        app = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", language = AppLocale.effective().language,
    )
    VelaDialog(
        onDismissRequest = { if (!sending) WrongNotes.asking.value = null },
        title = stringResource(R.string.wrong_title),
        confirmText = stringResource(if (sending) R.string.wrong_sending else R.string.wrong_send),
        onConfirm = {
            empty = kind == null && text.isBlank()
            if (sending || empty) return@VelaDialog
            sending = true
            failed = false
            scope.launch {
                if (WrongNotes.send(lines)) {
                    Toast.makeText(context, context.getString(R.string.wrong_sent), Toast.LENGTH_LONG).show()
                    WrongNotes.done(context, note)
                } else failed = true
                sending = false
            }
        },
        dismissText = stringResource(R.string.wrong_delete),
        onDismiss = { if (!sending) WrongNotes.done(context, note) },
        dismissLowEmphasis = true,
    ) {
        Column {
            ChipChoices(title = null, choices = WrongKind.entries.map { it to stringResource(WrongNotes.label(it)) }, selected = { kind == it }) { kind = it }
            OutlinedTextField(
                value = text, onValueChange = { text = it.take(WrongNote.MAX_TEXT) }, maxLines = 4,
                label = { Text(stringResource(R.string.wrong_text)) },
                modifier = Modifier.fillMaxWidth().dpadFieldEscape(),
            )
            if (note.at != null) ToggleRow(
                label = stringResource(R.string.wrong_with_place), checked = withPlace, onCheckedChange = { withPlace = it },
                hint = stringResource(if (ask.nearHome) R.string.wrong_near_home else R.string.wrong_with_place_hint),
            )
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.wrong_exactly), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                lines.joinToString("\n") { (k, v) -> "$k: $v" },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 6.dp).fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(12.dp)).padding(12.dp),
            )
            if (empty || failed) Text(stringResource(if (empty) R.string.wrong_empty else R.string.wrong_failed), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

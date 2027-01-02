package app.vela.ui.settings.sections

import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.core.data.FeedLook
import app.vela.core.data.MyArea
import app.vela.core.data.RoadEventSources
import app.vela.data.PlacesFile
import app.vela.ui.AppLocale
import app.vela.ui.MyAreas
import app.vela.ui.VelaDialog
import app.vela.ui.dpadFieldEscape
import app.vela.ui.dpadHighlight
import app.vela.ui.icons.SymOutlined
import app.vela.ui.settings.GroupDivider
import app.vela.ui.settings.Hint
import app.vela.ui.settings.PageIntro
import app.vela.ui.settings.RowEnd
import app.vela.ui.settings.SettingRow
import app.vela.ui.settings.SettingsGroup
import app.vela.ui.settings.SettingsScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator
import java.text.NumberFormat
import java.util.Locale

private const val GUIDE = "https://github.com/cnghockey/road-data/blob/main/places/README.md"
private const val FORM = "https://github.com/cnghockey/road-data/issues/new?template=add_place.yml"

/** Under "Add my area" on the page that leads to it: what it is for, then how many there are. */
@Composable
internal fun areaLine(): String =
    MyAreas.all.value.size.let { if (it == 0) stringResource(R.string.settings_add_area_sub) else pluralStringResource(R.plurals.settings_add_area_mine, it, it) }

/**
 * Settings > Navigation > Add my area: a driver pastes the link of their road agency, the phone tests it
 * and shows what it found, and uses it from the next drive on. "Suggest it to everyone" sends the link
 * in, with no account.
 */
@Composable
internal fun AddAreaSettingsScreen(onBack: () -> Unit, onOpenReports: () -> Unit) {
    val context = LocalContext.current
    var known by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { PlacesFile.ready(context) }
        known = everyonesPlaces(RoadEventSources.ALL.filter { !it.conditions }.map { it.name }, AppLocale.effective())
    }
    fun browse(url: String) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    SettingsScaffold(stringResource(R.string.settings_add_area), onBack) { topRow ->
        PageIntro(stringResource(R.string.area_intro))
        SettingsGroup { TestALink(topRow) { browse(FORM) } }
        val mine = MyAreas.all.value
        if (mine.isNotEmpty()) SettingsGroup(stringResource(R.string.area_mine)) {
            mine.forEachIndexed { i, m ->
                if (i > 0) GroupDivider()
                MineRow(m)
            }
        }
        SettingsGroup(stringResource(R.string.area_where)) {
            Hint(stringResource(R.string.area_where_hint))
            SettingRow(SymOutlined.Link, stringResource(R.string.area_guide), null, end = { RowEnd(SymOutlined.OpenInNew) }) { browse(GUIDE) }
        }
        SettingsGroup(stringResource(R.string.area_none)) {
            Hint(stringResource(R.string.area_none_hint))
            SettingRow(SymOutlined.Warning, stringResource(R.string.set_reports), null, onClick = onOpenReports)
        }
        if (known.isNotEmpty()) SettingsGroup(stringResource(R.string.area_everyone)) {
            known.forEach { Hint(it) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** "Ohio, United States" and "Omaha, Nebraska, United States" as "United States: Ohio, Omaha (Nebraska)",
 *  with the two countries whose files are not in the list, and each country's name in [locale]. */
internal fun everyonesPlaces(names: List<String>, locale: Locale = Locale.ENGLISH): List<String> =
    (names + listOf("Quebec, Canada", "Germany")).distinct()
        .groupBy { countryName(it.substringAfterLast(", "), locale) }.toSortedMap(Collator.getInstance(locale))
        .map { (country, all) ->
            val parts = all.filter { ", " in it }.map { it.substringBeforeLast(", ").replace(CITY, " ($1)") }.sorted()
            if (parts.isEmpty()) country else country + (if (locale.language == "fr") "\u00a0: " else ": ") + parts.joinToString()
        }

/** The state after a city's name, and not "Vermont, New Hampshire and Maine". */
private val CITY = Regex(", ((?!.* and ).+)$")

/** The list has the names in English. */
private fun countryName(english: String, locale: Locale): String =
    Locale.getISOCountries().map { Locale("", it) }.firstOrNull { it.getDisplayCountry(Locale.ENGLISH) == english }?.getDisplayCountry(locale) ?: english

@Composable
private fun TestALink(topRow: Modifier, onForm: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    var name by rememberSaveable { mutableStateOf("") }
    var link by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf<FeedLook.Answer?>(null) }
    val ready = !busy && name.isNotBlank() && link.isNotBlank()
    fun test() {
        if (!ready) return
        keyboard?.hide()
        busy = true
        answer = null
        scope.launch { answer = MyAreas.look(link); busy = false }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        OutlinedTextField(
            value = name, onValueChange = { name = it.replace('\n', ' ').take(MyArea.MAX_NAME) }, singleLine = true,
            label = { Text(stringResource(R.string.area_name)) },
            placeholder = { Text(stringResource(R.string.area_name_example)) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            shape = RoundedCornerShape(16.dp),
            modifier = topRow.fillMaxWidth().dpadFieldEscape(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = link, onValueChange = { link = it.trim().take(500); answer = null }, singleLine = true,
            label = { Text(stringResource(R.string.area_link)) },
            placeholder = { Text("https://") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { test() }),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().dpadFieldEscape(),
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(enabled = ready, modifier = Modifier.dpadHighlight(CircleShape), onClick = { test() }) { Text(stringResource(R.string.area_test)) }
            if (busy) {
                Spacer(Modifier.width(14.dp))
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.area_testing), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val a = answer ?: return@Column
        Spacer(Modifier.height(12.dp))
        val found = a.found
        if (found != null) {
            Found(found, link) {
                MyAreas.add(context, MyArea.of(name, found))
                answer = null
                name = ""
                link = ""
            }
            return@Column
        }
        val problem = a.problem ?: return@Column
        Text(stringResource(problemText(problem)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        // A person can help with these two, where trying again cannot.
        if (problem == FeedLook.Problem.OTHER_FORMAT || problem == FeedLook.Problem.TOO_BIG) {
            Spacer(Modifier.height(8.dp))
            FilledTonalButton(modifier = Modifier.dpadHighlight(CircleShape), onClick = onForm) { Text(stringResource(R.string.area_form)) }
        }
    }
}

/** What the file has, and the button that puts it to use. */
@Composable
private fun Found(f: FeedLook.Found, typed: String, onUse: () -> Unit) {
    val context = LocalContext.current
    val number = NumberFormat.getIntegerInstance()
    val (now, later) = remember(f) { System.currentTimeMillis().let { f.now(it) to f.later(it) } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(SymOutlined.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(10.dp))
        Text(stringResource(R.string.area_works), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
    val lines = listOfNotNull(
        listOfNotNull(
            pluralStringResource(R.plurals.area_found, f.records, number.format(f.records)),
            if (now == 0) stringResource(R.string.area_found_none) else pluralStringResource(R.plurals.area_found_now, now, number.format(now)),
            if (later > 0) pluralStringResource(R.plurals.area_found_later, later, number.format(later)) else if (now == 0) stringResource(R.string.area_found_quiet) else null,
        ).joinToString(" "),
        if (f.link != FeedLook.link(typed)?.toString()) stringResource(R.string.area_behind, short(f.link)) else null,
        if (f.bytes > 1_000_000) stringResource(R.string.area_size, Formatter.formatShortFileSize(context, f.bytes.toLong())) else null,
        if (FeedLook.hasKey(f.link)) stringResource(R.string.area_key) else null,
        stringResource(R.string.area_only_warns),
    )
    for (l in lines) Text(l, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
    Spacer(Modifier.height(12.dp))
    Button(modifier = Modifier.fillMaxWidth().dpadHighlight(CircleShape), onClick = onUse) { Text(stringResource(R.string.area_use)) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MineRow(m: MyArea) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    val shared = RoadEventSources.places.any { m.link in it.urls }
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)) {
        Text(m.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        val state = when {
            shared -> R.string.area_shared
            FeedLook.hasKey(m.link) -> R.string.area_key
            m.suggested -> R.string.area_suggested
            else -> R.string.area_in_use
        }
        Text(short(m.link), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(state), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state == R.string.area_in_use) {
                Button(modifier = Modifier.dpadHighlight(CircleShape), onClick = { asking = true }) { Text(stringResource(R.string.area_suggest)) }
            }
            FilledTonalButton(modifier = Modifier.dpadHighlight(CircleShape), onClick = { MyAreas.remove(context, m) }) { Text(stringResource(R.string.settings_road_key_remove)) }
        }
    }
    if (asking) VelaDialog(
        onDismissRequest = { if (!sending) asking = false },
        title = stringResource(R.string.area_suggest),
        confirmText = stringResource(if (sending) R.string.wrong_sending else R.string.wrong_send),
        onConfirm = {
            if (sending) return@VelaDialog
            sending = true
            scope.launch {
                val sent = MyAreas.suggest(context, m)
                sending = false
                asking = false
                Toast.makeText(context, context.getString(if (sent) R.string.area_sent else R.string.wrong_failed), Toast.LENGTH_LONG).show()
            }
        },
        dismissText = stringResource(R.string.list_cancel),
        onDismiss = { if (!sending) asking = false },
    ) {
        Column {
            Text(stringResource(R.string.area_suggest_body), style = MaterialTheme.typography.bodyMedium)
            Text(
                "${m.name}\n${m.link}",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(vertical = 10.dp).fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(12.dp)).padding(12.dp),
            )
            Text(stringResource(R.string.area_suggest_nothing), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A link for the eye: no https://, no www., and nothing after a question mark. */
internal fun short(link: String): String = link.removePrefix("https://").removePrefix("www.").substringBefore('?').trimEnd('/')

@StringRes
private fun problemText(p: FeedLook.Problem): Int = when (p) {
    FeedLook.Problem.NOT_A_LINK -> R.string.area_not_link
    FeedLook.Problem.NO_ANSWER -> R.string.area_no_answer
    FeedLook.Problem.REFUSED -> R.string.area_refused
    FeedLook.Problem.TOO_BIG -> R.string.area_too_big
    FeedLook.Problem.PAGE -> R.string.area_page
    FeedLook.Problem.OTHER_FORMAT -> R.string.area_other_format
    FeedLook.Problem.EMPTY -> R.string.area_empty
}

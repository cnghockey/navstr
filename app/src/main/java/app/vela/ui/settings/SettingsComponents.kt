package app.vela.ui.settings

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.ui.VelaSwitch
import app.vela.ui.dpadClickable // D-pad-only operation (docs/dpad.md)
import app.vela.ui.dpadHighlight
import app.vela.ui.dpadRowSibling
import app.vela.ui.icons.Sym
import app.vela.ui.rememberDpadMode
import app.vela.ui.theme.card
import java.text.BreakIterator
import java.util.Locale
import androidx.compose.foundation.shape.RoundedCornerShape as DpadShape

// The parts every Settings page is made of: cards on the page, rows in a card with a thin line
// between them. A row says what the setting is and, under it, how it is set now.

/** The row label a settings-search result asked for (issue #426). A section reads it through
 *  [settingsAnchor]: the matching row scrolls into view and glows for a moment, then the glow
 *  fades. Null when the spoke was opened from the hub rows. */
internal val LocalSettingsHighlight = androidx.compose.runtime.compositionLocalOf<String?> { null }

/** Marks a row or title by its visible [label]. When that label is the search result the user
 *  tapped, the element is brought into view (the scaffold's scroll column honors the request)
 *  and painted with a primary tint that fades after a beat. A no-op for every other row. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.settingsAnchor(label: String, glow: Boolean = true): Modifier {
    val target = LocalSettingsHighlight.current
    if (target == null || !target.equals(label, ignoreCase = true)) return this
    if (!glow) {
        // Scroll only: a titled group brings its WHOLE card into view (a title alone would
        // land on the bottom edge with the rows below the fold); the title paints the glow.
        val req = androidx.compose.runtime.remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
        androidx.compose.runtime.LaunchedEffect(label) {
            kotlinx.coroutines.delay(150)
            runCatching { req.bringIntoView() }
        }
        return this.bringIntoViewRequester(req)
    }
    val requester = androidx.compose.runtime.remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val glow = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(label) {
        kotlinx.coroutines.delay(150)
        runCatching { requester.bringIntoView() }
        kotlinx.coroutines.delay(250)
        glow.snapTo(1f)
        kotlinx.coroutines.delay(1400)
        glow.animateTo(0f, androidx.compose.animation.core.tween(900))
    }
    val tint = MaterialTheme.colorScheme.primary
    return this
        .bringIntoViewRequester(requester)
        .drawBehind {
            if (glow.value > 0f) drawRoundRect(
                color = tint.copy(alpha = 0.18f * glow.value),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(12.dp.toPx()),
            )
        }
}

/** A title above a card. */
@Composable
internal fun SubHead(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.settingsAnchor(text).padding(start = 4.dp, top = 14.dp, bottom = 4.dp),
    )
}

/** A title above the choices or chips in a card. */
@Composable
internal fun RowTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.settingsAnchor(text).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
    )
}

/** The mark of a choice: a filled circle with a check, or an empty one. */
@Composable
internal fun ChoiceMark(selected: Boolean, enabled: Boolean = true) {
    val scheme = MaterialTheme.colorScheme
    val on = if (enabled) scheme.primary else scheme.onSurface.copy(alpha = 0.38f)
    Box(
        Modifier.size(24.dp).then(if (selected) Modifier.background(on, CircleShape) else Modifier.border(2.dp, scheme.outline.copy(alpha = if (enabled) 1f else 0.38f), CircleShape)),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(Sym.Check, contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(18.dp))
    }
}

/** One of several choices. The row is the single focus stop: a mark that took focus by itself made
 *  two, and a horizontal key move into it cleared focus with no way back (dpad audit 2026-07-08). */
@Composable
internal fun SelectableRow(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Row(
        modifier
            .fillMaxWidth()
            .settingsAnchor(label)
            .dpadHighlight(DpadShape(10.dp))
            .dpadClickable(enabled = enabled, onClick = onClick)
            .semantics { this.selected = selected; role = Role.RadioButton }
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Disabled: grayed with Material's disabled content alpha, and the row is no focus stop.
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) Color.Unspecified else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        ChoiceMark(selected, enabled)
    }
}

/** A title and its choices, one row each. */
@Composable
internal fun <T> ChoiceRows(@StringRes title: Int, choices: List<Pair<T, Int>>, picked: T, onPick: (T) -> Unit) {
    RowTitle(stringResource(title))
    choices.forEach { (value, label) -> SelectableRow(stringResource(label), picked == value, { onPick(value) }) }
}

/** A choice out of a few short ones: chips under [title], more than one line of them if need be.
 *  [inset] is the space on either side, which a dialog has already. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> ChipChoices(title: String?, choices: List<Pair<T, String>>, selected: (T) -> Boolean, hint: String? = null, inset: Dp = 16.dp, onPick: (T) -> Unit) {
    Column((if (title != null) Modifier.settingsAnchor(title) else Modifier).fillMaxWidth().padding(horizontal = inset, vertical = 8.dp)) {
        if (title != null) Text(title, style = MaterialTheme.typography.bodyLarge)
        // D-pad: the page swallows bare LEFT/RIGHT, so the chips drive their own (dpadRowSibling).
        val focus = remember(choices.size) { List(choices.size) { FocusRequester() } }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            choices.forEachIndexed { i, (value, label) ->
                FilterChip(
                    selected = selected(value),
                    onClick = { onPick(value) },
                    label = { Text(label) },
                    shape = CircleShape,
                    modifier = Modifier.dpadHighlight(CircleShape).dpadRowSibling(focus, i),
                )
            }
        }
        if (hint != null) Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * A card of settings, with an optional [SubHead] above it. Its color is a theme color
 * ([app.vela.ui.theme.card]), so the wallpaper's colors and AMOLED black reach it. No focus behavior
 * of its own.
 */
@Composable
internal fun SettingsGroup(
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(if (title != null) Modifier.settingsAnchor(title, glow = false) else Modifier) {
        if (title != null) SubHead(title)
        Surface(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            shape = DpadShape(24.dp),
            color = MaterialTheme.colorScheme.card,
        ) {
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), content = content)
        }
    }
}

/** The page-level "what this page is" caption. */
@Composable
internal fun PageIntro(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
    )
}

@Composable
internal fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

/** The thin line between two rows of a card. */
@Composable
internal fun GroupDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest))
}

/** The most lines of a [ToggleRow]'s hint before a tap on it. */
private const val HINT_LINES = 3

/** The first sentence of a hint, in the language of the app: a hint cut in the middle of one says nothing. */
internal fun firstSentence(text: String, locale: Locale = Locale.getDefault()): String {
    val ends = BreakIterator.getSentenceInstance(locale).apply { setText(text) }
    val end = ends.next()
    return if (end == BreakIterator.DONE) text else text.substring(0, end).trim()
}

/**
 * A "label + switch" settings row with its [hint] under the label. A long hint shows its first
 * sentence and "More", and the rest on a tap; with keys it shows whole, for a keypad has no way to tap on text. One focus
 * stop: the ring lives on the [VelaSwitch] track (docs/dpad.md - a menu toggle row rings the
 * switch, not the row). [switchModifier] exists so a page can attach its top-row focus bridge to
 * its first switch.
 */
@Composable
internal fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    hint: String? = null,
    switchModifier: Modifier = Modifier,
    /** A marker the row stands for, drawn before the label: the map badge a camera setting turns on. */
    leading: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().settingsAnchor(label).heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Box(Modifier.padding(end = 12.dp)) { leading() }
        }
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (hint != null) {
                var whole by remember { mutableStateOf(false) }
                var cut by remember { mutableStateOf(false) }
                var room by remember(hint) { mutableStateOf(true) } // for the word "More" on the last line
                val all = whole || rememberDpadMode()
                val first = remember(hint) { firstSentence(hint) }
                val more = stringResource(R.string.place_review_more)
                val rest = first.length < hint.trimEnd().length
                Text(
                    if (all || !rest) AnnotatedString(hint) else buildAnnotatedString {
                        append(first)
                        append(" ")
                        if (room) withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)) { append(more) } else append("…")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (all) Int.MAX_VALUE else HINT_LINES,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = {
                        if (!all && it.hasVisualOverflow) {
                            cut = true
                            room = false
                        }
                    },
                    // dpad-ok: with keys the hint is whole already, and the switch is the row's one stop.
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .semantics { contentDescription = hint } // A screen reader says all of it.
                        .pointerInput(rest || cut) { if (rest || cut) detectTapGestures { whole = !whole } },
                )
            }
        }
        VelaSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = switchModifier,
        )
    }
}

/** A row that opens something: what it is, and under it how it is set now ([state]). */
@Composable
internal fun SettingRow(
    icon: ImageVector?,
    title: String,
    state: String?,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
    /** The name the settings search finds this row by. */
    anchor: String = title,
    end: @Composable () -> Unit = { RowEnd(Sym.ChevronRight) },
    onClick: () -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .settingsAnchor(anchor)
            .dpadHighlight(DpadShape(20.dp))
            .dpadClickable(onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            if (state != null) Text(state, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(10.dp))
        end()
    }
}

@Composable
internal fun RowEnd(icon: ImageVector) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
}

/** A row that only says something: no tap, no state to change. */
@Composable
internal fun InfoRow(icon: ImageVector, title: String, says: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(says, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The name of the [SettingsFold] that is open on this page: one at a time. */
internal val LocalOpenFold = compositionLocalOf<MutableState<String?>> { mutableStateOf(null) }

/** A [SettingRow] whose settings open under it, in the same card. The line that was open closes. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FoldRow(
    fold: SettingsFold,
    icon: ImageVector,
    state: String?,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
    content: @Composable ColumnScope.() -> Unit,
) {
    val open = LocalOpenFold.current
    val isOpen = open.value == fold.name
    val title = stringResource(fold.title)
    val says = stringResource(if (isOpen) R.string.settings_collapse else R.string.settings_expand)
    // A line about one setting is found by that setting's own name too.
    val alias = fold.labels.singleOrNull()?.let { stringResource(it) }?.takeIf { it.equals(LocalSettingsHighlight.current, ignoreCase = true) }
    val motion = app.vela.ui.PageTransitions.enabled.value
    val requester = remember { BringIntoViewRequester() }
    var tapped by remember { mutableStateOf(false) }
    // The line above that closed took its height away, and a line at the bottom opens below the edge.
    LaunchedEffect(isOpen) {
        if (isOpen && tapped) {
            kotlinx.coroutines.delay(if (motion) FOLD_MS + 50L else 50L)
            runCatching { requester.bringIntoView() }
        }
    }
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(requester)) {
        SettingRow(
            icon, title, state,
            modifier = modifier.semantics { stateDescription = says },
            tint = tint,
            anchor = alias ?: title,
            end = { RowEnd(if (isOpen) Sym.ExpandLess else Sym.ExpandMore) },
            onClick = { tapped = true; open.value = if (isOpen) null else fold.name },
        )
        // Under the title, where the screen is wide enough for it.
        val indent = if (LocalConfiguration.current.screenWidthDp >= 340) 40.dp else 0.dp
        AnimatedVisibility(
            isOpen,
            enter = if (motion) expandVertically(tween(FOLD_MS)) + fadeIn(tween(FOLD_MS)) else androidx.compose.animation.EnterTransition.None,
            exit = if (motion) shrinkVertically(tween(FOLD_MS)) + fadeOut(tween(FOLD_MS / 2)) else androidx.compose.animation.ExitTransition.None,
        ) {
            Column(Modifier.fillMaxWidth().padding(start = indent, bottom = 12.dp), content = content)
        }
    }
}

private const val FOLD_MS = 200

/** The look of a text field on a settings page: a soft filled field with no outline. Pass with
 *  `shape = CircleShape` for single-line fields, a 20dp round rect for multi-line ones. */
@Composable
internal fun settingsFieldColors() = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Color.Transparent,
    unfocusedBorderColor = Color.Transparent,
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
)

package app.vela.ui.map

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.core.model.LatLng
import app.vela.core.model.SavedPlace
import app.vela.core.model.distanceTo
import app.vela.core.model.ShortcutKind
import app.vela.ui.CategoryChipsPref
import app.vela.ui.HomeChip
import app.vela.ui.QuickCategories
import app.vela.ui.SheetFold
import app.vela.ui.SheetPalette
import app.vela.ui.VelaMenu
import app.vela.ui.VoiceSearch
import app.vela.ui.dpadHighlight
import app.vela.ui.formatDistance
import app.vela.ui.icons.Sym
import app.vela.ui.icons.SymOutlined
import app.vela.ui.item
import app.vela.ui.place.sheetDragGestures
import app.vela.ui.theme.NavStrOrange
import app.vela.ui.theme.isAppInAmoled
import app.vela.ui.theme.isAppInDarkTheme
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The browse map's panel: "Where to?", the search field, Home, Work and the category chips, all
 * under the thumb (SPEC 10.1). A pull down folds it to the search field alone. `SearchGates.wherePanel`
 * says when it draws; where it does not fit (landscape, a keypad phone, a short window) the search
 * bar stays at the top, as before.
 */
internal object WherePanel {
    /** Open, or folded to the search field. Memory only: the app opens with the panel open. */
    val open = mutableStateOf(true)

    /** 1 open, 0 folded. Read in layout blocks only. */
    val fold = Animatable(1f)

    private val base = mutableIntStateOf(0)
    private val title = mutableIntStateOf(0)
    private val more = mutableIntStateOf(0)

    /** How far the map's own buttons rise to stand on the panel, px over the navigation bar. */
    fun liftPx(): Int = if (!SearchGates.whereLive.value) 0 else base.intValue + folding(fold.value)

    private fun folding(f: Float) = (title.intValue * f).roundToInt() + (more.intValue * f).roundToInt()

    fun titleHeight(px: Int) { title.intValue = px }
    fun moreHeight(px: Int) { more.intValue = px }
    fun height(px: Int) { base.intValue = px - folding(fold.value) }

    fun dragged(dy: Float): Float = (fold.value - dy / (title.intValue + more.intValue).coerceAtLeast(1)).coerceIn(0f, 1f)

    /** The window it fits: upright, driven by touch, and tall enough to leave a map over it. */
    fun fits(landscape: Boolean, keysFirst: Boolean, heightDp: Int) = !landscape && !keysFirst && heightDp >= 600
}

/**
 * The search page's door. The panel's field is a button: a tap opens the page, whose own field takes
 * the focus. `MapScreen` keeps the page's state and takes no new parameter, so the ways in are here.
 */
internal object SearchDoor {
    private var page: MutableState<Boolean> = mutableStateOf(false)
    private var lists: MutableState<Boolean> = mutableStateOf(false)
    private var focus = false

    /** The voice search `MapScreen` runs; null while it is off. */
    @Volatile var mic: (() -> Unit)? = null

    fun page(): MutableState<Boolean> = mutableStateOf(false).also { page = it }
    fun lists(): MutableState<Boolean> = mutableStateOf(false).also { lists = it }

    fun open() { focus = true; page.value = true }
    fun openLists() { lists.value = true }

    /** Whether the page was opened from the panel, once: its field then takes the focus. */
    fun takeFocus(): Boolean = focus.also { focus = false }
}

/** Lifts a map button, the scale and the credit over the panel. Read in layout, so they ride with
 *  the finger and nothing recomposes. */
internal fun Modifier.whereLift(): Modifier = offset { IntOffset(0, -WherePanel.liftPx()) }

/** A pull faster than this (dp a second) folds or opens the panel whatever the distance. */
private const val FLING_DPS = 180f

@Composable
internal fun BoxScope.WhereSheet(state: MapUiState, vm: MapViewModel) {
    AnimatedVisibility(
        visible = SearchGates.whereLive.value,
        enter = slideInVertically(tween(220)) { it / 3 } + fadeIn(tween(160)),
        exit = fadeOut(tween(90)),
        modifier = Modifier.align(Alignment.BottomCenter),
    ) { Panel(state, vm) }
}

@Composable
private fun Panel(state: MapUiState, vm: MapViewModel) {
    val dark = isAppInDarkTheme()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val fold = WherePanel.fold
    LaunchedEffect(WherePanel.open.value) {
        val to = if (WherePanel.open.value) 1f else 0f
        if (fold.targetValue != to) fold.animateTo(to, spring(dampingRatio = 0.85f, stiffness = 420f))
    }
    val unfolded by remember { derivedStateOf { fold.value > 0.001f } }
    Surface(
        color = SheetPalette.bg(dark, isAppInAmoled()),
        contentColor = SheetPalette.ink(dark),
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        shadowElevation = 12.dp,
        modifier = Modifier
            .fillMaxWidth()
            .coversMap() // docs/dpad.md, map keys
            .pointerInput(Unit) {
                // dpad-ok: OK on the handle folds and opens the panel, the same as this drag.
                sheetDragGestures(
                    dragBy = { dy -> scope.launch { fold.snapTo(WherePanel.dragged(dy)) } },
                    settle = { v ->
                        val open = if (v > FLING_DPS * density) false else if (v < -FLING_DPS * density) true else fold.value > 0.5f
                        scope.launch { fold.animateTo(if (open) 1f else 0f, spring(dampingRatio = 0.85f, stiffness = 420f)) }
                        WherePanel.open.value = open
                    },
                )
            },
    ) {
        Column(Modifier.navigationBarsPadding().onSizeChanged { WherePanel.height(it.height) }) {
            Handle()
            SheetFold(composed = unfolded, fraction = { fold.value }) {
                Text(
                    stringResource(R.string.where_to),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.onSizeChanged { WherePanel.titleHeight(it.height) }.padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
                )
            }
            Field(state, vm)
            SheetFold(composed = unfolded, fraction = { fold.value }) {
                Column(Modifier.onSizeChanged { WherePanel.moreHeight(it.height) }) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Shortcut(Sym.Home, R.string.shortcut_home, R.string.where_add_home, state.home, state.myLocation, Modifier.weight(1f)) {
                            if (state.home != null) HomeChip.open?.invoke() else { vm.beginAssignShortcut(ShortcutKind.HOME); SearchDoor.open() }
                        }
                        Shortcut(Sym.Work, R.string.shortcut_work, R.string.where_add_work, state.work, state.myLocation, Modifier.weight(1f)) {
                            if (state.work != null) HomeChip.work?.invoke() else { vm.beginAssignShortcut(ShortcutKind.WORK); SearchDoor.open() }
                        }
                    }
                    Chips(vm::quickSearch)
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun Handle() {
    val label = stringResource(if (WherePanel.open.value) R.string.where_less else R.string.where_more)
    Box(
        Modifier
            .fillMaxWidth()
            .dpadHighlight(RoundedCornerShape(16.dp))
            .clickable(onClickLabel = label) { WherePanel.open.value = !WherePanel.open.value }
            .semantics { contentDescription = label }
            .padding(top = 10.dp, bottom = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(width = 36.dp, height = 4.dp).clip(CircleShape).background(SheetPalette.dim(isAppInDarkTheme()).copy(alpha = 0.4f)))
    }
}

/** The search field, drawn; the real one is on the page it opens. */
@Composable
private fun Field(state: MapUiState, vm: MapViewModel) {
    val dark = isAppInDarkTheme()
    val dim = SheetPalette.dim(dark)
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(SheetPalette.row(dark, isAppInAmoled()))
            .dpadHighlight(shape)
            .clickable { SearchDoor.open() }
            .heightIn(min = 56.dp)
            .padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.searching) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        else Icon(Sym.Search, contentDescription = null, tint = dim, modifier = Modifier.size(22.dp))
        Text(
            state.query.ifEmpty { stringResource(R.string.where_field) },
            style = MaterialTheme.typography.bodyLarge,
            color = if (state.query.isEmpty()) dim else SheetPalette.ink(dark),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp),
        )
        if (state.offline) {
            IconButton(onClick = vm::recheckConnectivity, modifier = Modifier.size(40.dp)) {
                Icon(Sym.PublicOff, contentDescription = stringResource(R.string.search_offline_recheck), tint = dim, modifier = Modifier.size(20.dp))
            }
        }
        if (state.query.isNotEmpty()) {
            IconButton(onClick = vm::clearSearch, modifier = Modifier.size(40.dp)) {
                Icon(Sym.Close, contentDescription = stringResource(R.string.search_clear_cd), tint = dim)
            }
        } else {
            IconButton(onClick = SearchDoor::openLists, modifier = Modifier.size(40.dp)) {
                Icon(SymOutlined.Bookmarks, contentDescription = stringResource(R.string.mapscreen_section_lists), tint = dim)
            }
            if (VoiceSearch.enabled.value) {
                Box(
                    Modifier
                        .padding(start = 4.dp)
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                        .dpadHighlight(CircleShape)
                        .clickable { SearchDoor.mic?.invoke() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(SymOutlined.Mic, contentDescription = stringResource(R.string.search_voice_cd), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

/** Home or Work: how far it is, and the routes to it on a tap. Not saved yet, it asks for the address. */
@Composable
private fun Shortcut(icon: ImageVector, name: Int, add: Int, place: SavedPlace?, me: LatLng?, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(22.dp)
    val ink = if (place != null) scheme.onPrimary else scheme.primary
    Row(
        modifier
            .clip(shape)
            .background(if (place != null) scheme.primary else scheme.primary.copy(alpha = 0.14f))
            .dpadHighlight(shape)
            .clickable(onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                stringResource(if (place != null) name else add),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = ink,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            // The phone works this out itself, as the crow flies: no request, so no travel time.
            if (place != null && me != null) Text(
                stringResource(R.string.where_away, formatDistance(place.location.distanceTo(me))),
                style = MaterialTheme.typography.bodySmall, color = ink.copy(alpha = 0.85f),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The quick searches, as Settings > Map > Buttons on the map has them: the row, one button or none. */
@Composable
private fun Chips(onPick: (String) -> Unit) {
    val mode = CategoryChipsPref.mode.value
    if (mode == CategoryChipsPref.Mode.HIDDEN) return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (mode == CategoryChipsPref.Mode.ROW) QuickCategories.all().forEach { c -> Chip(c.icon, stringResource(c.label)) { onPick(c.query) } }
        // Every chip, the ones switched off included (issue #779).
        var open by remember { mutableStateOf(false) }
        val (icon, label) = if (mode == CategoryChipsPref.Mode.ROW) Sym.MoreHoriz to R.string.cat_more else Sym.Category to R.string.cat_menu
        Box {
            Chip(icon, stringResource(label)) { open = true }
            VelaMenu(expanded = open, onDismissRequest = { open = false }) {
                val all = if (mode == CategoryChipsPref.Mode.ROW) QuickCategories.arranged() else QuickCategories.all()
                all.forEach { c -> item(stringResource(c.label), c.icon) { open = false; onPick(c.query) } }
            }
        }
    }
}

@Composable
private fun Chip(icon: ImageVector, label: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .clip(CircleShape)
            .background(SheetPalette.row(isAppInDarkTheme(), isAppInAmoled()))
            .dpadHighlight(CircleShape)
            .clickable(onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(start = 12.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Orange is bitcoin's, here as everywhere.
        Icon(icon, contentDescription = null, tint = if (icon === Sym.CurrencyBitcoin) NavStrOrange else scheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

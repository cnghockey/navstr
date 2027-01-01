package app.vela.ui.place

import app.vela.ui.icons.Sym
import app.vela.ui.icons.SymOutlined

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vela.R
import app.vela.core.model.Route
import app.vela.core.model.TollNote
import app.vela.core.model.TravelMode
import app.vela.ui.SheetPalette
import app.vela.ui.dpadHighlight
import app.vela.ui.formatDistance
import app.vela.ui.formatDuration
import app.vela.ui.map.coversMap
import app.vela.ui.nav.StepRow
import app.vela.ui.nav.StopDividerRow
import app.vela.ui.theme.isAppInDarkTheme
import kotlinx.coroutines.launch

/**
 * The route chooser: the travel modes, a card for each route that says why a driver would take it,
 * and one big Start (SPEC 10.2, Route picker).
 *
 * - The modes are four equal parts of one bar, each with its time. The endpoints card at the top
 *   holds the way back, the stops and the swap ([RouteTopCard]).
 * - Every route has a card, in sight from the first frame: its time in the traffic color, the
 *   reason to take it ([routeWhy]), its distance, roads, tolls and cameras. The same routes can be
 *   picked from their time bubbles on the map ([app.vela.ui.map.RouteBubble]) or by their line.
 * - Pulled up, the other cards fold away and the time and avoid chips, "add a stop along the way"
 *   and the turn list come in.
 * - Start, the options and Share stay at the bottom.
 *
 * Transit keeps [DirectionsPanel]: its list is a different one entirely.
 */
@Composable
fun GoogleStyleDirectionsPanel(
    currentMode: TravelMode,
    routes: List<Route>,
    activeRoute: Route?,
    flockOnRoute: List<Int> = emptyList(),
    modeEtas: Map<TravelMode, String> = emptyMap(),
    onModeSelected: (TravelMode) -> Unit,
    avoidTolls: Boolean = false,
    avoidHighways: Boolean = false,
    avoidFerries: Boolean = false,
    onAvoidTolls: (Boolean) -> Unit = {},
    onAvoidTollsThisTrip: () -> Unit = {},
    onAvoidHighways: (Boolean) -> Unit = {},
    onAvoidFerries: (Boolean) -> Unit = {},
    onStartNav: () -> Unit,
    onSearchAlongRoute: (String) -> Unit,
    onTimeSelected: (Int, Long?) -> Unit = { _, _ -> },
    onSelectRoute: (Int) -> Unit = {},
    onShare: () -> Unit,
    onStep: (Int) -> Unit = {},
    destName: String? = null,
    destAddress: String? = null,
    legStarts: List<Pair<Int, String>> = emptyList(),
    minimizeTick: Int = 0,
    onCollapsedChange: (Boolean) -> Unit = {},
    bodyMaxDp: Float? = null,
    /** Landscape: the column is short, so the card tightens up and its middle scrolls. */
    compact: Boolean = false,
    modifier: Modifier = Modifier,
    onShowTraffic: (() -> Unit)? = null,
    /** New routes are on their way: the ones here are old, and Start waits for the new ones. */
    updating: Boolean = false,
    /** The search ended with no route. */
    noRoute: Boolean = false,
    /** For the state of the roads on each route ([rememberRoadState]). */
    http: okhttp3.OkHttpClient? = null,
) {
    val dark = isAppInDarkTheme()
    val ink = SheetPalette.ink(dark)
    val dim = SheetPalette.dim(dark)
    val collapsed = remember { mutableStateOf(true) } // opens at the cards, not the turn list
    val firstFocus = app.vela.ui.rememberDpadAutoFocus() // D-pad: the panel opens on the Drive tab
    // Start asks first on a drive with tolls while "Warn before a route with tolls" is on (#909).
    val startClick = tollCheckedStart(currentMode, activeRoute, avoidTolls, onAvoidTollsThisTrip, onStartNav)
    // A third, smaller state below the cards (issue #616): the time and Start on one line, so a
    // small screen can see the route. Handle tap: cards <-> minimized (list -> cards); swipe
    // down from the cards minimizes, swipe up restores; a map pan minimizes.
    val minimized = remember { mutableStateOf(false) }
    // Back on the minimized picker brings the picker back; only the next Back leaves the route.
    RoutePanelBack(minimized.value) { minimized.value = false }
    var downPull by remember { mutableStateOf(0f) }
    // A state, so the drag handlers kept from the first frame read the height of today: the room
    // over the panel is known only once the endpoints card has been measured.
    val bodyMax by rememberUpdatedState((LocalConfiguration.current.screenHeightDp * 0.58f).let { cap -> bodyMaxDp?.let { minOf(cap, it) } ?: cap })
    val bodyH = remember { Animatable(0f) }
    val settleSpec = remember { spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 350f) }
    val decay = remember { exponentialDecay<Float>(frictionMultiplier = 1.6f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val bodyScroll = rememberScrollState()
    LaunchedEffect(collapsed.value) {
        onCollapsedChange(collapsed.value)
        val target = if (collapsed.value) 0f else bodyMax
        if (bodyH.targetValue != target) bodyH.animateTo(target, settleSpec)
    }
    fun dragBy(dyPx: Float) {
        val dyDp = with(density) { dyPx.toDp().value }
        if (minimized.value) { downPull += dyDp; return }
        if (bodyH.value <= 0f && dyDp > 0f) downPull += dyDp else if (dyDp < 0f) downPull = 0f
        scope.launch { bodyH.snapTo((bodyH.value - dyDp).coerceIn(0f, bodyMax)) }
    }
    fun settle(velocityPxPerSec: Float) {
        val vDp = with(density) { velocityPxPerSec.toDp().value }
        val pulled = downPull; downPull = 0f
        if (minimized.value) {
            if (vDp < -FLING_COMMIT_DPS || pulled < -40f) minimized.value = false
            return
        }
        if (bodyH.value <= 0f && (vDp > FLING_COMMIT_DPS || pulled > 40f)) { minimized.value = true; return }
        val naturalEnd = decay.calculateTargetValue(bodyH.value, -vDp)
        val target = when {
            vDp < -FLING_COMMIT_DPS -> bodyMax
            vDp > FLING_COMMIT_DPS -> 0f
            else -> if (kotlin.math.abs(naturalEnd) < kotlin.math.abs(bodyMax - naturalEnd)) 0f else bodyMax
        }
        scope.launch {
            bodyH.animateTo(target, settleSpec, initialVelocity = -vDp)
            collapsed.value = target == 0f
        }
    }
    val conn = remember {
        object : NestedScrollConnection {
            private var dragging = false
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0f && bodyScroll.value == 0 && bodyH.value > 0f) { dragging = true; dragBy(available.y); return available }
                if (available.y < 0f && bodyH.value < bodyMax) { dragging = true; dragBy(available.y); return available }
                return Offset.Zero
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (dragging) { dragging = false; settle(available.y); return available }
                return Velocity.Zero
            }
        }
    }
    // The cards scroll only when they do not all fit. What their scroll leaves over moves the panel.
    val cardsScroll = rememberScrollState()
    val cardsConn = remember {
        object : NestedScrollConnection {
            private var dragging = false
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y == 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                dragging = true
                dragBy(available.y)
                return available
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (dragging) { dragging = false; settle(available.y); return available }
                return Velocity.Zero
            }
        }
    }
    var seenTick by remember { mutableStateOf(minimizeTick) }
    LaunchedEffect(minimizeTick) {
        if (minimizeTick == seenTick) return@LaunchedEffect
        seenTick = minimizeTick
        if (collapsed.value) { minimized.value = true; return@LaunchedEffect }
        bodyH.animateTo(0f, settleSpec)
        collapsed.value = true
    }

    Card(
        modifier.coversMap().fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        colors = CardDefaults.cardColors(containerColor = SheetPalette.bg(dark), contentColor = ink),
    ) {
        Column(
            Modifier
                .navigationBarsPadding()
                .pointerInput(Unit) { sheetDragGestures(dragBy = { dragBy(it) }, settle = { settle(it) }) }
                .padding(top = if (compact) 2.dp else 6.dp, bottom = if (compact) 6.dp else 12.dp),
        ) {
            Box(
                Modifier.fillMaxWidth().dpadHighlight(RoundedCornerShape(8.dp)).clickable {
                    if (!collapsed.value) collapsed.value = true else minimized.value = !minimized.value
                }
                    .padding(vertical = if (compact) 2.dp else 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.width(36.dp).height(4.dp).clip(CircleShape).background(dim.copy(alpha = 0.4f)))
            }
            if (minimized.value) {
                val r = activeRoute ?: routes.firstOrNull()
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (r == null) {
                        NoRouteYet(noRoute, ink, dim)
                    } else {
                        val eta = r.durationInTrafficSeconds ?: r.durationSeconds
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = trafficEtaColor(r, dark) ?: ink, fontWeight = FontWeight.Bold, fontSize = 20.sp)) { append(formatDuration(eta)) }
                                withStyle(SpanStyle(color = dim, fontSize = 16.sp)) { append(" (${formatDistance(r.distanceMeters)})") }
                            },
                            modifier = Modifier.weight(1f).alpha(if (updating) OLD_FIGURES_ALPHA else 1f),
                        )
                        Button(onClick = startClick, enabled = !updating) {
                            Icon(Sym.Navigation, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.place_start))
                        }
                    }
                }
                return@Column
            }
            ModeTabs(
                currentMode, modeEtas, onModeSelected,
                Modifier.padding(horizontal = 16.dp), compact = compact, firstFocus = firstFocus,
            )
            val route = activeRoute ?: routes.firstOrNull()
            // LANDSCAPE (compact): everything between the tabs and the action bar scrolls, so a
            // short column can never push the Start button off the card or grow over the endpoints
            // card above it (user 2026-09-17).
            Column(
                if (compact) Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()) else Modifier,
            ) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = if (compact) 6.dp else 10.dp)) {
                    // Bike tab: the "Bike share" chip and its trips above the routes, in sight
                    // without opening the options (SPEC 8, Bike share in directions).
                    if (currentMode == TravelMode.BICYCLE) {
                        BikeShareTripsChip()
                        BikeShareTripCards(ink, dim, dark)
                        Spacer(Modifier.height(10.dp))
                    }
                    // Pulled up for the turn list, only the picked route keeps its card, and the
                    // avoid chips themselves come into sight.
                    val othersShown = { if (bodyMax > 0f) (1f - bodyH.value / bodyMax).coerceIn(0f, 1f) else 1f }
                    if (currentMode == TravelMode.DRIVE) {
                        val rowIn by remember { derivedStateOf { othersShown() > 0.01f } }
                        app.vela.ui.SheetFold(rowIn, othersShown) {
                            AvoidOnRow(
                                avoidTolls, avoidHighways, avoidFerries, onAvoidTolls, onAvoidHighways, onAvoidFerries,
                                onChange = { collapsed.value = false }, ink = ink,
                            )
                        }
                    }
                    if (route == null) {
                        NoRouteYet(noRoute, ink, dim)
                    } else {
                        RouteCards(
                            routes, route, flockOnRoute, currentMode, avoidTolls, updating, onSelectRoute, http,
                            othersShown = othersShown,
                            modifier = if (compact) Modifier else Modifier
                                .heightIn(max = (LocalConfiguration.current.screenHeightDp * CARDS_MAX_PART).dp)
                                .nestedScroll(cardsConn)
                                // A scroll with nothing to scroll would still take the drag, and the
                                // panel could not be pulled by its cards.
                                .verticalScroll(cardsScroll, enabled = cardsScroll.maxValue in 1 until Int.MAX_VALUE),
                        )
                        if (onShowTraffic != null) TrafficOnTapRow(onShowTraffic, ink, Modifier.padding(top = 2.dp))
                    }
                }
                // Expandable body: options, add-along-the-way, and the inline turn list.
                val bodyComposed by remember { derivedStateOf { !collapsed.value || bodyH.value > 1f } }
                if (bodyComposed && route != null) {
                    Column(
                        Modifier
                            .graphicsLayer {
                                alpha = (bodyH.value / 120f).coerceIn(0f, 1f)
                                clip = true
                                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                            }
                            .layout { measurable, constraints ->
                                val cap = bodyH.value.dp.roundToPx().coerceAtLeast(0)
                                val pl = measurable.measure(constraints.copy(maxHeight = minOf(constraints.maxHeight, cap)))
                                layout(pl.width, pl.height) { pl.place(0, 0) }
                            },
                    ) {
                        Column(Modifier.nestedScroll(conn).verticalScroll(bodyScroll).padding(top = 12.dp)) {
                            Box(Modifier.padding(horizontal = 16.dp)) {
                                DepartTimeChooser(route, dim, isTransit = false, onTimeSelected = onTimeSelected)
                            }
                            if (currentMode == TravelMode.DRIVE) {
                                val camerasOn = app.vela.ui.FlockRouteAlert.on.value
                                val ctx = androidx.compose.ui.platform.LocalContext.current
                                AvoidChipsRow(
                                    avoidTolls, avoidHighways, avoidFerries, camerasOn,
                                    onAvoidTolls, onAvoidHighways, onAvoidFerries,
                                    onCameras = { toggleAvoidCameras(ctx, it) },
                                    labelColor = dim,
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                                )
                                if ((avoidTolls || avoidHighways || avoidFerries) && routes.isNotEmpty() && routes.all { it.avoidNotHonored }) {
                                    Row(Modifier.padding(start = 20.dp, end = 16.dp, top = 8.dp), verticalAlignment = Alignment.Top) {
                                        Icon(SymOutlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(stringResource(R.string.place_avoid_not_honored), style = MaterialTheme.typography.bodyMedium, color = ink)
                                    }
                                }
                            }
                            Text(
                                stringResource(R.string.exp_chooser_along),
                                style = MaterialTheme.typography.titleSmall,
                                color = ink,
                                modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 8.dp),
                            )
                            Row(
                                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                app.vela.ui.QuickCategories.all().map { Triple(it.label, it.query, it.icon) }.forEach { (labelRes, query, icon) ->
                                    FilterChip(
                                        selected = false,
                                        onClick = { onSearchAlongRoute(query) },
                                        label = { Text(stringResource(labelRes)) },
                                        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = dim) },
                                        shape = CircleShape,
                                    )
                                }
                            }
                            if (route.maneuvers.isNotEmpty()) {
                                Text(
                                    stringResource(R.string.place_steps),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ink,
                                    modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 4.dp),
                                )
                                // A street in a script the app's language cannot read shows the
                                // Latin name the route brought for it (Route.roadNamesLatin, SPEC 9.2).
                                val uiLang = app.vela.ui.AppLocale.effective().language
                                val latin = route.roadNamesLatin
                                Column(Modifier.padding(start = 20.dp, end = 8.dp)) {
                                    route.maneuvers.forEachIndexed { i, m ->
                                        legStarts.firstOrNull { it.first == i }?.let { (_, name) -> StopDividerRow(name) }
                                        StepRow(
                                            m = m, active = false, highlighted = false,
                                            romanize = { s -> if (s.isEmpty() || latin.isEmpty()) s else app.vela.core.voice.SpokenScript.forDisplay(s, uiLang, latin) },
                                            destName = destName, destAddress = destAddress,
                                            // The list drops to the summary, or it covers the map
                                            // the step is shown on. Keys go back to the Drive tab.
                                            onClick = {
                                                onStep(i)
                                                collapsed.value = true
                                                runCatching { firstFocus.requestFocus() }
                                            },
                                        )
                                    }
                                }
                            }
                            androidx.compose.material3.TextButton(
                                onClick = {
                                    app.vela.ui.WrongNotes.open(
                                        route.polyline.lastOrNull(),
                                        mapOf(
                                            "route" to listOfNotNull(formatDistance(route.distanceMeters), formatDuration(route.etaSeconds), route.summary).joinToString(", "),
                                            "from" to route.polyline.firstOrNull()?.let { "%.3f, %.3f".format(java.util.Locale.US, it.lat, it.lng) }.orEmpty(),
                                        ),
                                        app.vela.core.data.WrongKind.TURN, also = route.polyline.firstOrNull(),
                                    )
                                },
                                modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp).dpadHighlight(CircleShape),
                            ) { Text(stringResource(R.string.wrong_button)) }
                        }
                    }
                }
            }
            // Start, the options and Share, always in sight.
            if (route != null) {
                val barHeight = if (compact) 44.dp else 56.dp
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = if (compact) 6.dp else 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(onClick = startClick, enabled = !updating, modifier = Modifier.weight(1f).height(barHeight)) {
                        Icon(Sym.Navigation, contentDescription = null, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.place_start), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    BarAction(Sym.Tune, stringResource(R.string.exp_chooser_options), barHeight, dark) {
                        collapsed.value = false
                        scope.launch { bodyScroll.animateScrollTo(0) }
                    }
                    BarAction(Sym.Share, stringResource(R.string.place_share), barHeight, dark, onClick = onShare)
                }
            }
        }
    }
}

/** The most of the screen's height the route cards take before they scroll. */
private const val CARDS_MAX_PART = 0.32f

/**
 * One card per route. The picked one is filled and edged in the accent, with a check. Under its
 * time stand the distance, the roads, the tolls and the cameras; beside it, why to take it.
 * [othersShown] is how much of the other cards shows (1 = all), read only as they are laid out.
 */
@Composable
private fun RouteCards(
    routes: List<Route>,
    picked: Route,
    cameras: List<Int>,
    mode: TravelMode,
    avoidTolls: Boolean,
    updating: Boolean,
    onSelectRoute: (Int) -> Unit,
    http: okhttp3.OkHttpClient?,
    othersShown: () -> Float,
    modifier: Modifier = Modifier,
) {
    val tolls = routes.map { r ->
        if (mode != TravelMode.DRIVE) null else {
            val price = rememberTollPrice(r)
            if (tollPriceText(price) != null) TollNote.MAY_HAVE_TOLLS else tollNote(r, price, avoidTolls)
        }
    }
    val fastest = routes.minBy { it.etaSeconds }
    val othersIn by remember { derivedStateOf { othersShown() > 0.01f } }
    Column(modifier) {
        routes.forEachIndexed { i, r ->
            val mine = r === picked
            val card = @Composable {
                val france = if (mode == TravelMode.DRIVE) rememberFranceNotes(r) else null
                val roads = if (mode == TravelMode.DRIVE) rememberRoadState(r, http) else null
                RouteCard(
                    r, mine, updating, avoidTolls,
                    why = routeWhy(i, routes, cameras, tolls),
                    longerMin = minutesLonger(fastest, r),
                    cameras = cameras.getOrElse(i) { 0 },
                    tollWords = routeTollWords(r, mode, avoidTolls, openTolls = france?.tolls?.isNotEmpty() == true),
                    france = france,
                    roads = roads,
                    onClick = { onSelectRoute(i) },
                )
            }
            if (mine) card() else app.vela.ui.SheetFold(othersIn, othersShown, card)
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun RouteCard(
    route: Route,
    picked: Boolean,
    updating: Boolean,
    avoidTolls: Boolean,
    why: RouteWhy?,
    longerMin: Int,
    cameras: Int,
    tollWords: String?,
    france: FranceNotes?,
    roads: RoadState?,
    onClick: () -> Unit,
) {
    val dark = isAppInDarkTheme()
    val ink = SheetPalette.ink(dark)
    val dim = SheetPalette.dim(dark)
    val accent = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(20.dp)
    // Picked from its bubble on the map while the cards scroll: its card comes into sight.
    val sight = remember { BringIntoViewRequester() }
    if (picked) LaunchedEffect(route) { sight.bringIntoView() }
    Row(
        Modifier
            .bringIntoViewRequester(sight)
            .padding(vertical = 4.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(if (picked) accent.copy(alpha = 0.12f) else SheetPalette.row(dark))
            .then(if (picked) Modifier.border(2.dp, accent, shape) else Modifier)
            .dpadHighlight(shape)
            .clickable(enabled = !updating, onClick = onClick)
            .semantics { selected = picked }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            route.savedName?.let { SavedRouteChip(it, Modifier.padding(bottom = 4.dp)) }
            Row(Modifier.alpha(if (updating) OLD_FIGURES_ALPHA else 1f), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    formatDuration(route.etaSeconds),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = trafficEtaColor(route, dark) ?: ink,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    routeWhyText(why, longerMin, now = route.durationInTrafficSeconds != null && DepartPick.timed.value == null),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (picked) FontWeight.SemiBold else FontWeight.Normal,
                    color = ink,
                )
            }
            // While new routes are on their way the line says so, in the place of the old facts.
            if (updating && picked) RoutesUpdatingLine(avoidTolls, ink)
            else Text(
                buildAnnotatedString {
                    append(
                        listOfNotNull(
                            formatDistance(route.distanceMeters),
                            route.summary?.takeIf { it.isNotBlank() },
                            // "No tolls" goes to the next line whole, as the cameras do. A price with
                            // its range and fee is too long for that.
                            tollWords.takeIf { why != RouteWhy.NO_TOLLS }?.let { if (it.length <= TOLL_WHOLE) it.replace(' ', '\u00A0') else it },
                        ).joinToString(" · "),
                    )
                    if (cameras > 0) {
                        append(" · ")
                        withStyle(SpanStyle(color = SheetPalette.sayAmber(dark))) {
                            // Goes to the next line whole: "7" and "cameras" are one fact.
                            append(androidx.compose.ui.res.pluralStringResource(R.plurals.route_cameras, cameras, cameras).replace(' ', '\u00A0'))
                        }
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = dim,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.alpha(if (updating) OLD_FIGURES_ALPHA else 1f),
            )
            if (france != null && !updating) FranceLines(france, picked, dim)
            if (roads != null && !updating) RoadStateLine(roads)
        }
        if (picked) {
            Spacer(Modifier.width(10.dp))
            Icon(Sym.Check, contentDescription = null, tint = accent, modifier = Modifier.size(24.dp))
        }
    }
}

/** A round button beside Start. */
@Composable
private fun BarAction(icon: ImageVector, label: String, size: Dp, dark: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).background(SheetPalette.row(dark)).dpadHighlight(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = label, tint = SheetPalette.ink(dark), modifier = Modifier.size(24.dp)) }
}

internal val Route.etaSeconds: Double get() = durationInTrafficSeconds ?: durationSeconds

/** Toll words up to this long stay on one line. */
private const val TOLL_WHOLE = 20

/** Why a driver would take a route: the words beside its time. */
internal enum class RouteWhy { FASTEST, NO_CAMERAS, FEWER_CAMERAS, NO_TOLLS, FEWER_TOLLS, SHORTEST, SAME, SLOWER }

/** How much shorter than the fastest route the shortest one must be to be called so. */
private const val SHORTEST_PART = 0.95

/**
 * What the card of route [i] says in its favor, against the fastest route. A slower route says the
 * first of these that is true: no cameras while the fastest has some, fewer cameras, no or fewer
 * tolls while the fastest may have some, the shortest by a clear margin. With nothing to say for it, it says how
 * its time compares ([routeTimeWord]). [cameras] is empty while they are not counted. Null for a
 * route that is alone.
 */
internal fun routeWhy(i: Int, routes: List<Route>, cameras: List<Int>, tolls: List<TollNote?>): RouteWhy? {
    if (routes.size < 2) return null
    val first = routes.indices.minBy { routes[it].etaSeconds }
    if (i == first) return RouteWhy.FASTEST
    if (cameras.size == routes.size && cameras[i] < cameras[first]) {
        return if (cameras[i] == 0) RouteWhy.NO_CAMERAS else RouteWhy.FEWER_CAMERAS
    }
    if (tolls.getOrNull(first) == TollNote.MAY_HAVE_TOLLS) {
        if (tolls.getOrNull(i) == TollNote.NO_TOLLS) return RouteWhy.NO_TOLLS
        // Google found a way round the toll roads, and the toll files still know of a charge on it.
        if (routes[i].tolls == TollNote.NO_TOLLS) return RouteWhy.FEWER_TOLLS
    }
    val meters = routes[i].distanceMeters
    if (meters <= routes.minOf { it.distanceMeters } && meters < routes[first].distanceMeters * SHORTEST_PART) return RouteWhy.SHORTEST
    return when (routeTimeWord(false, routes[i].etaSeconds, routes[first].etaSeconds)) {
        RouteTimeWord.FASTEST, RouteTimeWord.SAME -> RouteWhy.SAME
        RouteTimeWord.SLOWER -> RouteWhy.SLOWER
    }
}

/** [now] while the time comes from the traffic of this moment. */
@Composable
private fun routeWhyText(why: RouteWhy?, longerMin: Int, now: Boolean): String = when (why) {
    null -> stringResource(R.string.exp_chooser_alts_none)
    RouteWhy.FASTEST -> stringResource(if (now) R.string.route_fastest_now else R.string.route_fastest)
    RouteWhy.NO_CAMERAS -> stringResource(R.string.route_no_cameras)
    RouteWhy.FEWER_CAMERAS -> stringResource(R.string.route_fewer_cameras)
    RouteWhy.NO_TOLLS -> stringResource(R.string.route_no_tolls)
    RouteWhy.FEWER_TOLLS -> stringResource(R.string.route_fewer_tolls)
    RouteWhy.SHORTEST -> stringResource(R.string.route_shortest)
    RouteWhy.SAME -> stringResource(R.string.exp_chooser_alts_same)
    RouteWhy.SLOWER -> stringResource(R.string.route_longer, formatDuration(longerMin * 60.0))
}

/** What a route's time says beside the fastest route's: under [SAME_TIME_S] slower is about the
 *  same time. */
internal enum class RouteTimeWord { FASTEST, SAME, SLOWER }

internal const val SAME_TIME_S = 60.0

internal fun routeTimeWord(isFastest: Boolean, etaS: Double, fastestS: Double): RouteTimeWord = when {
    isFastest -> RouteTimeWord.FASTEST
    etaS - fastestS < SAME_TIME_S -> RouteTimeWord.SAME
    else -> RouteTimeWord.SLOWER
}

/** Whether the route picker on screen is minimized. MapScreen reads it to leave Back to the
 *  picker (it cannot take another argument: the method size limit). */
internal object RoutePanelState {
    val minimized = mutableStateOf(false)
}

/** A minimized route picker takes Back to restore itself (user 2026-10-06: a back swipe while
 *  looking at the route on the map closed the route and brought the place card back). */
@Composable
internal fun RoutePanelBack(minimized: Boolean, restore: () -> Unit) {
    androidx.compose.runtime.DisposableEffect(minimized) {
        RoutePanelState.minimized.value = minimized
        onDispose { RoutePanelState.minimized.value = false }
    }
    androidx.activity.compose.BackHandler(enabled = minimized && app.vela.ui.LocalSheetActive.current, onBack = restore)
}

/** The travel modes in one bar, four equal parts: a glyph over the time, or over the mode's name
 *  while its time is not known. The picked one is filled in the accent. */
@Composable
internal fun ModeTabs(
    currentMode: TravelMode,
    modeEtas: Map<TravelMode, String>,
    onModeSelected: (TravelMode) -> Unit,
    modifier: Modifier = Modifier,
    /** Landscape: a lower bar. */
    compact: Boolean = false,
    /** D-pad: where focus lands when the panel opens (the Drive tab). */
    firstFocus: androidx.compose.ui.focus.FocusRequester? = null,
) {
    val dark = isAppInDarkTheme()
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(SheetPalette.row(dark)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(
            Triple(TravelMode.DRIVE, R.string.place_mode_drive, Sym.DirectionsCar),
            Triple(TravelMode.TRANSIT, R.string.place_mode_transit, Sym.DirectionsBus),
            Triple(TravelMode.WALK, R.string.place_mode_walk, Sym.DirectionsWalk),
            Triple(TravelMode.BICYCLE, R.string.place_mode_bike, Sym.DirectionsBike),
        ).forEach { (mode, label, icon) ->
            val sel = mode == currentMode
            val shape = RoundedCornerShape(18.dp)
            val name = stringResource(label)
            val eta = modeEtas[mode]
            Column(
                (if (mode == TravelMode.DRIVE && firstFocus != null) Modifier.focusRequester(firstFocus) else Modifier)
                    .weight(1f)
                    .heightIn(min = if (compact) 42.dp else 54.dp)
                    .clip(shape)
                    .background(if (sel) scheme.primary else androidx.compose.ui.graphics.Color.Transparent)
                    .dpadHighlight(shape)
                    .clickable { onModeSelected(mode) }
                    .semantics(mergeDescendants = true) {
                        contentDescription = if (eta != null) "$name, $eta" else name
                        selected = sel
                    }
                    .padding(horizontal = 2.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                val tint = if (sel) scheme.onPrimary else SheetPalette.ink(dark)
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(if (compact) 18.dp else 22.dp))
                Text(
                    eta ?: name,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                    color = tint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** A saved route's mark in the route lists (issue #622): its name in a filled pill, so it reads
 *  as YOURS at a glance instead of as one more "via". */
@Composable
internal fun SavedRouteChip(name: String, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.tertiaryContainer)
            .padding(horizontal = 10.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Sym.Bookmark, contentDescription = null,
            tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            stringResource(R.string.route_saved_label, name),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}

/** The per-trip door to Settings > Driving > "Avoid surveillance cameras" (discussion #676: it
 *  was switched on once in Settings and forgotten, and a route that was not the fastest led the
 *  list with no way to say "not this time" where the other avoid options are). Same switch, same
 *  stickiness as the tolls, highways and ferries chips beside it. */
@Composable
internal fun AvoidCamerasChip() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val on = app.vela.ui.FlockRouteAlert.on.value
    AvoidChip(R.string.place_avoid_short_cameras, on) { toggleAvoidCameras(context, it) }
}

/** The pickers' "Avoid cameras": flips the saved switch and asks for the routes again. */
internal fun toggleAvoidCameras(context: android.content.Context, on: Boolean) {
    app.vela.ui.FlockRouteAlert.set(context, on)
    app.vela.ui.RouteActions.camerasChanged?.invoke()
}

/** One avoid chip: a stadium pill with a focus ring; a tap asks for the other state. */
@Composable
private fun AvoidChip(label: Int, selected: Boolean, onChange: (Boolean) -> Unit) {
    FilterChip(
        selected = selected,
        onClick = { onChange(!selected) },
        label = { Text(stringResource(label)) },
        shape = CircleShape,
        modifier = Modifier.dpadHighlight(CircleShape),
    )
}

/**
 * The route picker's avoid row: one "Avoid" label and four short chips, tolls, highways, ferries
 * and cameras (with "Avoid" on every chip the fourth sat off the edge of a phone, unseen). It
 * scrolls sideways when the four do not fit. The step list's Drive options draw the same row
 * (issue #1121); each caller decides what a change does.
 */
@Composable
internal fun AvoidChipsRow(
    tolls: Boolean,
    highways: Boolean,
    ferries: Boolean,
    cameras: Boolean,
    onTolls: (Boolean) -> Unit,
    onHighways: (Boolean) -> Unit,
    onFerries: (Boolean) -> Unit,
    onCameras: (Boolean) -> Unit,
    labelColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).then(modifier),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.place_avoid_label), style = MaterialTheme.typography.labelLarge, color = labelColor)
        AvoidChip(R.string.place_avoid_short_tolls, tolls, onTolls)
        AvoidChip(R.string.place_avoid_short_highways, highways, onHighways)
        AvoidChip(R.string.place_avoid_short_ferries, ferries, onFerries)
        AvoidChip(R.string.place_avoid_short_cameras, cameras, onCameras)
    }
}

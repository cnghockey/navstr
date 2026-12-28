package app.vela.ui

import android.content.Context
import android.util.Log
import androidx.compose.runtime.mutableStateOf
import app.vela.R
import app.vela.core.data.TripShare
import app.vela.core.model.Route
import app.vela.core.nav.NavSession
import app.vela.core.nav.RouteProjection
import app.vela.core.nostr.NostrOutbox
import app.vela.core.nostr.NostrRelays
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient

/**
 * "Share my trip": the drive under way, on a web page for whoever has the link ([TripShare]).
 * While [on], the route is drawn in [LINE] on the phone and on the car's screen, so a driver who
 * shares is reminded of it for as long as it lasts. It ends with the drive or when the driver says
 * so, and the next drive starts unshared. For the whole process, not for a screen: a drive goes on
 * with the app closed.
 */
object TripSharing {
    /** The route's color while the trip is shared; the line on the web page has it too. */
    const val LINE = "#0B8F4D"

    val on = mutableStateOf(false)

    /** How many browsers opened the page of this trip. One person with a phone and a laptop is two. */
    val opened = mutableStateOf(0)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var trip: TripShare.Trip? = null

    /** Share the drive of [nav], or go on sharing it, and give the message that carries the link.
     *  Null when there is no drive. [unheard]: no relay has taken anything yet, which is said once.
     *  [simulated]: nobody is driving, and the page says so. [note]: for the diagnostics, how many
     *  updates went out, and nothing that leads to the page. [seen]: one more browser opened the
     *  page, with how many that makes; it is called on a relay's thread. */
    @Synchronized
    fun start(
        context: Context, http: OkHttpClient, nav: NavSession, simulated: Boolean, note: (String) -> Unit, unheard: () -> Unit, seen: (Int) -> Unit,
    ): String? {
        val ns = nav.state.value
        if (!ns.navigating) return null
        val t = trip ?: TripShare.newTrip().also { new ->
            trip = new
            on.value = true
            opened.value = 0
            job = scope.launch {
                try { follow(new, http, nav, simulated, note, unheard, seen) } finally { synchronized(this@TripSharing) { if (trip === new) { trip = null; on.value = false } } }
            }
        }
        val at = formatArrivalClock(ns.remainingDuration)
        val link = t.link(NavStr.TRIP_PAGE)
        return TripShare.name(nav.goingTo, ns.destinationLabel)
            ?.let { context.getString(R.string.trip_share_message_to, it, at, link) }
            ?: context.getString(R.string.trip_share_message, at, link)
    }

    /** Stop sharing. The page is told, and the place is taken off the relays. */
    @Synchronized
    fun stop() {
        job?.cancel()
        trip = null
        on.value = false
    }

    /** [who] opened the page of [of]: null when it is known already, or when that trip is over. */
    @Synchronized
    private fun count(of: TripShare.Trip, who: String, known: MutableSet<String>): Int? {
        if (trip !== of || known.size >= OPENED_MAX || !known.add(who)) return null
        opened.value = known.size
        return known.size
    }

    private suspend fun follow(
        trip: TripShare.Trip, http: OkHttpClient, nav: NavSession, simulated: Boolean, note: (String) -> Unit, unheard: () -> Unit, seen: (Int) -> Unit,
    ) {
        val browsers = HashSet<String>()
        val outbox = NostrOutbox(http, NostrRelays.DEFAULT, TripShare.KIND, trip.seenId) { e -> trip.opener(e)?.let { count(trip, it, browsers) }?.let(seen) }
        var route: Route? = null
        var lineAt = 0L
        fun now() = System.currentTimeMillis() / 1000
        val began = now()
        var hopeUntil: Long? = began + UNHEARD_S
        note("sharing the trip")
        fun say(state: TripShare.State) {
            val ns = nav.state.value
            trip.position(
                TripShare.position(
                    state, nav.here, now() + ns.remainingDuration.toLong(), ns.remainingDistance,
                    nav.goingTo, ns.destinationLabel, simulated, now(),
                ),
                now(),
            )?.let(outbox::send)
        }
        try {
            while (nav.state.value.navigating) {
                val ns = nav.state.value
                val r = ns.route
                if (r != null && (r.polyline !== route?.polyline || now() - lineAt >= TripShare.LINE_AGAIN_S)) {
                    route = r; lineAt = now()
                    trip.line(TripShare.line(ahead(r, ns.nav.traveledM)), lineAt)?.let(outbox::send)
                }
                say(if (ns.paused) TripShare.State.PAUSED else TripShare.State.ON)
                withTimeoutOrNull(TripShare.EVERY_S * 1000) {
                    nav.state.first { !it.navigating || it.paused != ns.paused || it.route?.polyline !== r?.polyline }
                }
                if (hopeUntil?.let { now() >= it } == true) {
                    if (outbox.taken() == 0) unheard()
                    hopeUntil = null
                }
            }
        } finally {
            withContext(NonCancellable) {
                say(if (nav.state.value.arrived) TripShare.State.ARRIVED else TripShare.State.ENDED)
                trip.line(TripShare.NO_LINE, now())?.let(outbox::send)
                // On a dead spot the last word waits for the network for a while. A relay that never
                // hears it drops the trip by itself, within the hour.
                val end = now() + LAST_WORD_S
                while (outbox.waiting() && now() < end) { outbox.retry(); delay(1_000) }
                val over = "shared trip over after ${(now() - began) / 60} min, ${outbox.taken()} update(s) taken, opened in ${browsers.size} browser(s)" + if (outbox.waiting()) ", the end not by every relay" else ""
                Log.i("VelaTrip", over)
                note(over)
                outbox.close()
            }
        }
    }

    /** [r]'s line from where the car is. What lies behind is nobody's business. */
    private fun ahead(r: Route, traveledM: Double) = r.polyline.let { line ->
        val cum = RouteProjection.cumulative(line)
        if (line.size < 2 || traveledM <= 0) line else listOf(RouteProjection.pointAt(line, cum, traveledM)) + line.filterIndexed { i, _ -> cum[i] > traveledM }
    }

    private const val UNHEARD_S = 15L
    private const val LAST_WORD_S = 60L
    /** Somebody with the link could send notes without end. */
    private const val OPENED_MAX = 99
}

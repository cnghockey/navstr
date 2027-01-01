package app.vela.net

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.TrafficStats
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.mutableStateOf
import app.vela.core.net.NetTimes
import app.vela.core.net.SecondNetwork
import app.vela.ui.AppTune
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Dns
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * A drive that starts on Wi-Fi (SPEC 2, Leaving Wi-Fi). A phone holds on to the Wi-Fi of the house
 * while the car drives away from it, and for that time nothing is answered: the turn the driver did
 * not take gets its new route late. So when the car first moves this asks Android for mobile data
 * beside the Wi-Fi, and once the signal is weak the new routes go over it, ahead of the phone.
 *
 * Only three things take it: Tor ([TorLink.take]), the open routers ([SecondNetwork]) and a Google
 * request without Tor ([bind]). ⛔ Never the whole process (`bindProcessToNetwork`): every "is this
 * Wi-Fi?" of the app reads the phone's own network, so a map or an update would come over mobile data
 * with no question. [LeaveRule] ends it after 5 MB or 2 minutes, whatever Android does.
 */
object LeavingWifi {
    /** Settings > Driving > Routes. On by default. */
    val on = mutableStateOf(true)
    private const val KEY = "leave_wifi_early"

    /** Mobile data while the small requests take it, else null. */
    @Volatile var network: Network? = null
        private set
    @Volatile private var client: OkHttpClient? = null
    /** Mobile data as Android holds it for this, taken or not. */
    @Volatile private var held: Network? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var job: Job? = null
    /** Looked at once a drive: where it starts is where the phone may leave a Wi-Fi. */
    private var looked = false
    @Volatile private var ready = false
    @Volatile private var silent = false

    private fun prefs(context: Context) = context.getSharedPreferences("vela_settings", Context.MODE_PRIVATE)

    fun init(context: Context) {
        on.value = prefs(context).getBoolean(KEY, true)
        SecondNetwork.client = { client }
        SecondNetwork.onSilent = { silent() }
    }

    fun set(context: Context, v: Boolean) {
        on.value = v
        prefs(context).edit().putBoolean(KEY, v).apply()
        if (!v) stop()
    }

    /** One GPS fix. The first one at speed in a drive is the car leaving. */
    @Synchronized
    fun onFix(context: Context, speedMps: Double?, driving: Boolean) {
        if (!driving) { if (looked) { looked = false; stop() }; return }
        if (looked || (speedMps ?: 0.0) < MOVING_MPS) return
        looked = true
        // Below Android 10 the signal is not told.
        if (!on.value || Build.VERSION.SDK_INT < 29) return
        val networks = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return
        // "Data Saver" is the user's word that mobile data is scarce.
        if (networks.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED) return
        if (wifi(networks) != true) return
        silent = false
        job = scope.launch { leave(networks) }
    }

    @Synchronized private fun stop() { job?.cancel(); job = null }

    /** A request got no answer. True when the next ones go over mobile data because of it. */
    fun silent(): Boolean {
        if (!ready || network != null) return false
        silent = true
        wake.trySend(Unit)
        return true
    }

    /** A request of Cronet that goes to Google directly. Through Tor it goes to this phone itself. */
    fun bind(request: org.chromium.net.UrlRequest.Builder) {
        network?.let { request.bindToNetwork(it.networkHandle) }
    }

    /** Is the phone's own network a Wi-Fi? Null while it has none, which lasts a moment between two.
     *  Under a VPN nothing may go past it, so that is a no. */
    private fun wifi(networks: ConnectivityManager): Boolean? {
        val c = networks.getNetworkCapabilities(networks.activeNetwork) ?: return null
        return c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }

    /** In dBm, or null when Android does not say. */
    @SuppressLint("NewApi") // onFix
    private fun signal(networks: ConnectivityManager): Int? =
        AppTune.local("weakWifi")?.let { -it.toInt() } // a test phone's Wi-Fi never fades
            ?: networks.getNetworkCapabilities(networks.activeNetwork)?.signalStrength?.takeIf { it != NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED }

    /** Everybody's bytes over mobile data, then this app's over every network, Tor's too. Null when
     *  the phone does not count. */
    private fun mobileBytes(): Long? = TrafficStats.getMobileRxBytes().takeIf { it > 0 }?.plus(TrafficStats.getMobileTxBytes())
    private fun ownBytes(): Long? = Process.myUid().let { me -> TrafficStats.getUidRxBytes(me).takeIf { it > 0 }?.plus(TrafficStats.getUidTxBytes(me)) }

    @SuppressLint("MissingPermission") // CHANGE_NETWORK_STATE, which lint does not see
    private suspend fun leave(networks: ConnectivityManager) {
        val from = now()
        val rule = LeaveRule(from)
        val hears = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { held = network }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                // Android refuses a request that names roaming, so it is looked at here.
                val works = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING)
                if (works && !ready) note("mobile data is ready beside it after ${now() - from} ms")
                ready = works
                wake.trySend(Unit)
            }
            override fun onLost(network: Network) { ready = false; held = null; wake.trySend(Unit) }
        }
        var why = "the drive ended"
        try {
            networks.requestNetwork(
                NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build(),
                hears,
            )
            while (true) {
                val signal = signal(networks)
                when (rule.look(now(), wifi(networks), signal, ready, silent, mobileBytes(), ownBytes())) {
                    LeaveRule.Step.WAIT -> Unit
                    LeaveRule.Step.TAKE -> if (network == null) held?.let {
                        take(it)
                        note("new routes go over mobile data, " + if (silent) "no answer over Wi-Fi" else "Wi-Fi at $signal dBm")
                    }
                    LeaveRule.Step.END -> { why = rule.why; break }
                }
                withTimeoutOrNull(LOOK_MS) { wake.receive() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) { // Android refused the request
            why = NetTimes.why(e)
        } finally {
            if (network != null) note("over after ${rule.used / 1000} kB: $why") else note("not needed: $why")
            if (network != null) take(null)
            ready = false
            held = null
            runCatching { networks.unregisterNetworkCallback(hears) }
        }
    }

    private fun take(to: Network?) {
        val old = client
        client = to?.let { n ->
            OkHttpClient.Builder()
                .socketFactory(n.socketFactory)
                .dns(object : Dns { override fun lookup(hostname: String) = n.getAllByName(hostname).toList() })
                .callTimeout(12, TimeUnit.SECONDS) // as the shared client
                .build()
        }
        network = to
        old?.connectionPool?.evictAll()
        TorLink.take(to)
    }

    private fun note(what: String) { Log.i("VelaLeaving", what); NetTimes.request("leaving Wi-Fi: $what") }

    private fun now() = SystemClock.elapsedRealtime()

    /** 11 km/h: out of the driveway, and no walk around the car. */
    private const val MOVING_MPS = 3.0
    private const val LOOK_MS = 1_000L
}

/** When the small requests of a drive leave the Wi-Fi it started on. Only reads what it is told. */
internal class LeaveRule(private val start: Long) {
    enum class Step { WAIT, TAKE, END }

    var why = ""
        private set
    /** At most this much mobile data went to the app since it was taken: no more than everybody had
     *  over mobile data, and no more than the app had over every network. */
    var used = 0L
        private set
    private var took = 0L
    private var mobile: Long? = null
    private var own: Long? = null

    /** [onWifi] null: the phone is between two networks. [mobileBytes] and [ownBytes] only ever
     *  grow, null when the phone does not count them. */
    fun look(now: Long, onWifi: Boolean?, signalDbm: Int?, ready: Boolean, silent: Boolean, mobileBytes: Long?, ownBytes: Long?): Step {
        if (took > 0) used = listOfNotNull(since(mobile, mobileBytes), since(own, ownBytes)).minOrNull() ?: 0L
        return when {
            onWifi == false -> end("the phone left Wi-Fi after ${now - start} ms")
            took > 0 -> when {
                !ready -> end("mobile data is gone")
                used > USE_BYTES -> end("its data is used up")
                now - took > USE_MS -> end("the phone stays on Wi-Fi")
                else -> Step.TAKE
            }
            now - start > HOLD_MS -> end("Wi-Fi stayed good")
            ready && (silent || signalDbm != null && signalDbm <= WEAK_DBM) -> { took = now; mobile = mobileBytes; own = ownBytes; Step.TAKE }
            else -> Step.WAIT
        }
    }

    private fun since(then: Long?, now: Long?): Long? = if (then != null && now != null) now - then else null

    private fun end(reason: String): Step { why = reason; return Step.END }

    companion object {
        /** From here down Android itself calls a Wi-Fi poor. A parked phone may stay there for
         *  hours, but this only runs in a car that moves. */
        const val WEAK_DBM = -70
        /** How long mobile data is kept ready. It carries nothing in that time. */
        const val HOLD_MS = 180_000L
        /** And how long it is used: a phone that is still on that Wi-Fi then drives with it. */
        const val USE_MS = 120_000L
        /** A route is some 10 to 300 kB. */
        const val USE_BYTES = 5_000_000L
    }
}

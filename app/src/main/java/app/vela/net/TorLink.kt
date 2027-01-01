package app.vela.net

import android.app.ActivityManager
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.ConnectivityManager
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.net.Network
import android.os.Build
import android.os.IBinder
import android.os.Process
import android.util.Log
import androidx.compose.runtime.mutableStateOf
import app.vela.core.net.GoogleViaTor
import app.vela.core.net.NetTimes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import net.freehaven.tor.control.RawEventListener
import net.freehaven.tor.control.TorControlConnection
import org.torproject.jni.TorService
import java.io.File
import java.io.IOException

/**
 * Tor inside the app, for "Tor: hide my IP from Google" ([app.vela.ui.HideAddress]). The
 * Guardian Project's library runs Tor as a bound service; this starts it, tells [GoogleViaTor] when
 * its tunnel is ready and on which port, and ends it when the setting goes off.
 *
 * Tor has a process of its own (`:tor` in the manifest), and is ended by ending that. The library
 * is not made to start Tor twice in one process: after a slow first start each later one waited for
 * it for good, and the second time Tor ended, its own threads aborted the process, which was the
 * app's (both 2026-12-30). A process also ends when Tor does not answer any more.
 *
 * Tor is asked for its state when it says something changed ([RawEventListener]), every half second
 * while it connects and once a minute after that. A new network (home Wi-Fi to cell) closes its
 * connections and opens them again: left alone, Tor keeps waiting on the ones the old network took
 * with it, and measured on a laptop the restart costs 1 to 2 s. The tunnel's port is another one
 * after that. When it gets nowhere all the same, [TorPatience] says when to help it, up to a new
 * start of Tor, which is also what [retry] asks for.
 */
object TorLink {
    enum class State { OFF, CONNECTING, CONNECTED, UNREACHABLE, UNSUPPORTED }

    val state = mutableStateOf(State.OFF)

    /** How far Tor's start is, 0 to 100. */
    val percent = mutableStateOf(0)

    /** Whether the phone has had a network for [SETTLE_MS]. Tor connects to a new one within 2 s,
     *  and a card that comes and goes in that time cannot be read. */
    val online = mutableStateOf(true)

    /** Something was not asked of Google since Tor was last connected ([GoogleViaTor.onMissed]). */
    val missed = mutableStateOf(false)

    /** Tor is connected and Google does not answer through it, also after it was opened again. */
    val silent = mutableStateOf(false)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private val wake = Channel<Unit>(Channel.CONFLATED)
    @Volatile private var control: TorControlConnection? = null
    /** The run of Tor going on: [serve]. */
    @Volatile private var run: Job? = null
    private val patience = TorPatience()
    @Volatile private var again = false
    @Volatile private var doubt = false
    private var doubtFrom = 0L
    /** The network Tor's connections are to take, null for the phone's own. */
    @Volatile private var road: Network? = null

    /** Is Tor's library in this APK? It has none for 32-bit x86. */
    fun supported(context: Context): Boolean =
        (context.classLoader as? dalvik.system.BaseDexClassLoader)?.findLibrary("tor") != null

    @Synchronized
    fun start(context: Context) {
        if (job?.isActive == true) return
        val app = context.applicationContext
        if (!supported(app)) { state.value = State.UNSUPPORTED; return }
        GoogleViaTor.connecting()
        GoogleViaTor.onMissed = { missed.value = true }
        GoogleViaTor.onAnswer = ::heard
        state.value = State.CONNECTING
        percent.value = 0
        again = false
        doubt = false
        patience.begin(now())
        val before = job
        job = scope.launch {
            before?.join() // it ends its own Tor
            while (isActive) {
                try {
                    coroutineScope { run = coroutineContext.job; serve(app) }
                } catch (e: CancellationException) {
                    ensureActive() // or "Reconnect" was tapped
                } catch (e: Throwable) { // a library that does not load is an Error
                    Log.w(TAG, "Tor stopped: ${e.message}")
                    NetTimes.request("tor stopped: ${NetTimes.why(e)}")
                }
                ensureActive()
                // One that was connected and died is started again at once.
                if (again || state.value == State.CONNECTED) {
                    GoogleViaTor.connecting()
                    percent.value = 0
                    state.value = State.CONNECTING
                } else {
                    GoogleViaTor.lost()
                    state.value = State.UNREACHABLE
                    val until = now() + RESTART_MS
                    while (!again && now() < until) withTimeoutOrNull(until - now()) { wake.receive() }
                }
                again = false
            }
        }
    }

    @Synchronized
    fun stop() {
        job?.cancel()
        GoogleViaTor.lost()
        state.value = State.OFF
        missed.value = false
        silent.value = false
    }

    /**
     * Google answered through Tor, or did not. While a network fades (a car that leaves home Wi-Fi)
     * Tor says it is connected for as long as that lasts, 40 s in a test, so a request without an
     * answer is what tells. Tor's connections are then opened again, once a minute at most: on a
     * network that works it is back within 2 s, on a dead one it now says so.
     */
    @Synchronized
    private fun heard(answer: Boolean) {
        if (answer) { silent.value = false; return }
        if (doubt || job?.isActive != true) return
        if (LeavingWifi.silent()) { missed.value = true; return } // over mobile data it is back at once
        if (now() < doubtFrom) { silent.value = true; return }
        doubtFrom = now() + DOUBT_MS
        doubt = true
        GoogleViaTor.connecting()
        wake.trySend(Unit)
    }

    /** Tor's connections are opened again over [network], or over the phone's own ([LeavingWifi]). */
    fun take(network: Network?) {
        road = network
        wake.trySend(Unit)
    }

    /** "Reconnect": ends Tor, whatever it is doing, and starts it again. */
    @Synchronized
    fun retry() {
        if (job?.isActive != true) return
        NetTimes.request("tor: Reconnect tapped")
        patience.begin(now())
        missed.value = true
        silent.value = false
        percent.value = 0
        state.value = State.CONNECTING
        again = true
        run?.cancel()
        wake.trySend(Unit)
    }

    /** Is this the process that only runs Tor? The app's own start has no business there. */
    fun isTorProcess(app: Context): Boolean {
        val name = if (Build.VERSION.SDK_INT >= 28) Application.getProcessName()
        else runCatching { File("/proc/self/cmdline").readText().trimEnd('\u0000') }.getOrNull()
        return name == app.packageName + PROCESS
    }

    /** Ends Tor's process. False when there is none. */
    private fun endTor(app: Context): Boolean {
        val tor = app.getSystemService(ActivityManager::class.java)?.runningAppProcesses
            ?.firstOrNull { it.processName == app.packageName + PROCESS } ?: return false
        Process.killProcess(tor.pid)
        return true
    }

    /**
     * What Tor answers to [ask], or an [IOException] after [ANSWER_MS]. The library waits for good,
     * also when Tor's end resets the connection, and lets one caller in at a time. So nothing may ask
     * past this: it waits on another thread, and interrupts that one when it is not needed any more.
     */
    private suspend fun <T> answered(ask: () -> T): T {
        val answer = scope.async { runInterruptible { ask() } }
        try {
            withTimeoutOrNull(ANSWER_MS) { answer.join() } ?: throw IOException("no answer on its control connection")
            return answer.await()
        } finally {
            answer.cancel()
        }
    }

    /** Sets what the app sees of Tor, unless this run was ended meanwhile. */
    private fun Job.show(set: () -> Unit) = synchronized(this@TorLink) {
        if (!isActive) throw CancellationException()
        set()
    }

    /** A new way out for new connections. The ones open now keep theirs, so they are dropped too. */
    fun newPath() {
        runCatching { control?.let { runBlocking { answered { it.signal("NEWNYM") } } } }
            .onFailure { Log.w(TAG, "no new path: ${it.message}") }
        CronetHolder.dropTor()
    }

    /** The control connection of a Tor that has just been started, once it takes one. */
    private suspend fun open(socket: LocalSocket, path: String): TorControlConnection {
        val from = now()
        while (true) {
            try {
                socket.connect(LocalSocketAddress(path, LocalSocketAddress.Namespace.FILESYSTEM))
                break
            } catch (e: IOException) { // not there yet
                if (now() - from > START_MS) throw IOException("no control connection")
            }
            delay(100)
        }
        if (now() - from > SLOW_START_MS) NetTimes.request("tor: control connection after ${now() - from} ms")
        val control = TorControlConnection(socket.inputStream, socket.outputStream)
        answered {
            control.launchThread(true)
            control.authenticate(ByteArray(0))
            control.setEvents(listOf("STATUS_CLIENT"))
        }
        return control
    }

    /** One run of the service, until it fails or the setting goes off. */
    private suspend fun serve(app: Context) {
        val me = currentCoroutineContext().job
        // Where TorService looks. Not asked of it: that would load Tor in this process.
        val dir = app.getDir("TorService", Context.MODE_PRIVATE)
        File(dir, "torrc").writeText(TORRC)
        // One that is left of a run before this, of the app too, holds the directory.
        for (i in 1..GONE_TRIES) { if (!endTor(app)) break; delay(100) }
        val bound = CompletableDeferred<Unit>()
        val socket = LocalSocket()
        val link = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) { bound.complete(Unit) }
            override fun onServiceDisconnected(name: ComponentName?) { wake.trySend(Unit) }
        }
        val networks = app.getSystemService(ConnectivityManager::class.java)
        val changes = NetworkChanges(networks?.activeNetwork)
        val door = Door()
        var taken: Network? = null // what Tor's process was told
        var over = changes.now // what its connections are open on, null for no network
        try {
            if (!app.bindService(Intent(app, TorService::class.java), link, Context.BIND_AUTO_CREATE)) throw IOException("the service did not start")
            withTimeoutOrNull(START_MS) { bound.await() } ?: throw IOException("the service did not answer")
            val control = open(socket, File(dir, "data/ControlSocket").path)
            this.control = control
            // Called on the thread that also reads Tor's answers, so it must not ask anything itself.
            control.addRawEventListener(RawEventListener { _, _ -> wake.trySend(Unit) })
            runCatching { networks?.registerDefaultNetworkCallback(changes) }
            suspend fun reopen() = answered {
                control.setConf("DisableNetwork", "1")
                if (over != null) control.setConf("DisableNetwork", "0")
            }
            var since = now()
            var settled = since
            while (true) {
                val way = road
                if (way != taken && answered { door.take(app, way) }) {
                    taken = way
                    // The phone has followed to the network Tor is on already: its connections stay.
                    if (way == null && networks?.activeNetwork == over) changes.now = over
                }
                val next = taken ?: changes.now
                if (next != over) {
                    over = next
                    doubt = false
                    if (over != null) GoogleViaTor.connecting() else GoogleViaTor.lost()
                    NetTimes.request(if (over == null) "tor: no network" else if (taken != null) "tor: over mobile data" else "tor: another network")
                    reopen()
                    since = now()
                    settled = since + SETTLE_MS
                    patience.begin(since)
                } else if (doubt) {
                    doubt = false
                    Log.i(TAG, "no answer from Google: opened again")
                    NetTimes.request("tor: no answer, opened again")
                    reopen()
                    missed.value = true
                    since = now()
                    settled = since + DOUBT_SETTLE_MS
                    patience.begin(since)
                }
                online.value = over != null && now() >= settled
                val port = answered {
                    if (control.getInfo("status/circuit-established") == "1") TorAnswers.port(control.getInfo("net/listeners/httptunnel")) else 0
                }
                if (port > 0) {
                    me.show {
                        if (GoogleViaTor.port != port) {
                            Log.i(TAG, "connected after ${now() - since} ms")
                            NetTimes.request("tor connected ${now() - since} ms")
                        }
                        GoogleViaTor.connected(port)
                        state.value = State.CONNECTED
                        missed.value = false
                        online.value = true
                    }
                    // Asked now and then all the same: a Tor that died says nothing.
                    withTimeoutOrNull(ALIVE_MS) { wake.receive() }
                    since = now()
                    patience.begin(since)
                    continue
                }
                if (state.value == State.CONNECTED) { if (over != null) GoogleViaTor.connecting(); Log.i(TAG, "connection lost"); NetTimes.request("tor lost") }
                percent.value = TorAnswers.percent(answered { control.getInfo("status/bootstrap-phase") })
                val late = now() - since > GIVE_UP_MS
                me.show { state.value = if (late || over == null) State.UNREACHABLE else State.CONNECTING }
                if (over == null) { wake.receive(); continue } // nothing to try without a network
                when (patience.look(now(), percent.value)) {
                    TorPatience.Help.NONE -> withTimeoutOrNull(if (late) SLOW_LOOK_MS else LOOK_MS) { wake.receive() }
                    TorPatience.Help.REOPEN -> { Log.i(TAG, "no progress: opened again"); NetTimes.request("tor stuck at ${percent.value}: opened again"); reopen() }
                    TorPatience.Help.RESTART -> { again = true; throw IOException("no progress at ${percent.value}") }
                }
            }
        } finally {
            control = null
            runCatching { networks?.unregisterNetworkCallback(changes) }
            endTor(app) // before the service is let go: the library would end Tor its own way then
            runCatching { app.unbindService(link) }
            runCatching { app.unbindService(door) }
            runCatching { socket.close() }
        }
    }

    /** The phone's own network, null for none, and a wake-up when it changes. */
    private class NetworkChanges(@Volatile var now: Network?) : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { now = network; wake.trySend(Unit) }

        override fun onLost(network: Network) {
            if (now != network) return // the one before, and its successor is here
            now = null
            wake.trySend(Unit)
        }
    }

    /** The way into Tor's process, opened the first time it is needed ([TorRoad]). */
    private class Door : ServiceConnection {
        private val opened = java.util.concurrent.CompletableFuture<IBinder>()
        private var asked = false

        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) { binder?.let { opened.complete(it) } }
        override fun onServiceDisconnected(name: ComponentName?) = Unit

        /** Blocks. */
        fun take(app: Context, network: Network?): Boolean {
            if (!asked) asked = app.bindService(Intent(app, TorRoad::class.java), this, Context.BIND_AUTO_CREATE)
            return asked && TorRoad.take(opened.get(), network)
        }
    }

    private fun now() = android.os.SystemClock.elapsedRealtime()

    private const val TAG = "VelaTor"
    private const val PROCESS = ":tor"
    /** A start has its control connection within 1 s. A slow one on a phone needed more than 10. */
    private const val START_MS = 30_000L
    private const val SLOW_START_MS = 3_000L
    private const val ANSWER_MS = 10_000L
    private const val GONE_TRIES = 20
    private const val LOOK_MS = 500L
    private const val SLOW_LOOK_MS = 5_000L
    private const val ALIVE_MS = 60_000L
    private const val SETTLE_MS = GoogleViaTor.START_WAIT_MS
    private const val DOUBT_MS = 60_000L
    /** Shorter: the request before it already took 10 s. */
    private const val DOUBT_SETTLE_MS = 3_000L
    /** From here on the setting says Tor cannot be reached. It is still tried. */
    private const val GIVE_UP_MS = 45_000L
    private const val RESTART_MS = 10_000L

    /** No SOCKS port, a tunnel on a port that is free, never a relay for others, no addresses in
     *  its log, and little traffic of its own while nothing is asked. */
    private val TORRC = """
        SocksPort 0
        HTTPTunnelPort auto
        ClientOnly 1
        AvoidDiskWrites 1
        SafeLogging 1
        DormantCanceledByStartup 1
        ReducedConnectionPadding 1
    """.trimIndent() + "\n"
}

/**
 * When a Tor that gets nowhere is helped. It comes back from a dead network by itself within 2 s of
 * the network's return (measured on a laptop), so this is for what no test showed: first its
 * connections are opened again, after that it is started again, each time after a longer wait.
 * While it loads its directory the same percent can stand for long on a slow network, and starting
 * again would throw the load away. At 100 there is nothing to throw away: after two of five changes
 * of network a phone stood there for 12 s, and a new start took 2.3 s. So that comes first and soon,
 * inside the time that a request waits for Tor.
 */
internal class TorPatience {
    enum class Help { NONE, REOPEN, RESTART }

    private var percent = -1
    private var since = 0L
    private var helped = 0

    /** Tor is connected, or begins on another network. */
    @Synchronized fun begin(now: Long) { percent = -1; since = now; helped = 0 }

    @Synchronized fun look(now: Long, percent: Int): Help {
        if (percent > this.percent) { this.percent = percent; since = now; return Help.NONE }
        val loaded = percent >= 100
        val wait = ((if (loaded) LOADED_MS else FIRST_MS) shl helped.coerceAtMost(3)) * (if (percent in DIRECTORY) 4 else 1)
        if (now - since < wait) return Help.NONE
        this.percent = -1
        since = now
        return if (helped++ == 0 && !loaded) Help.REOPEN else Help.RESTART
    }

    private companion object {
        const val FIRST_MS = 12_000L
        /** A change that worked was done in 2.8 s at most. */
        const val LOADED_MS = 4_000L
        val DIRECTORY = 20..74
    }
}

/** Tor's answers on its control connection. */
internal object TorAnswers {
    /** `"127.0.0.1:61867"`, several separated by spaces, or nothing. */
    fun port(listeners: String?): Int =
        listeners.orEmpty().trim().substringBefore(' ').trim('"').substringAfterLast(':', "").toIntOrNull()?.takeIf { it in 1..65535 } ?: 0

    /** `NOTICE BOOTSTRAP PROGRESS=75 TAG=enough_dirinfo SUMMARY="..."` */
    fun percent(phase: String?): Int =
        phase.orEmpty().substringAfter("PROGRESS=", "").takeWhile { it.isDigit() }.toIntOrNull()?.coerceIn(0, 100) ?: 0
}

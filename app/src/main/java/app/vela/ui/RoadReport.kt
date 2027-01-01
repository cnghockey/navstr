package app.vela.ui

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.vector.ImageVector
import app.vela.R
import app.vela.core.data.RoadReportType
import app.vela.core.nostr.Hex
import app.vela.core.nostr.Schnorr
import app.vela.ui.icons.Pothole
import app.vela.ui.icons.Sym
import app.vela.wallet.ZapWallet
import app.vela.wallet.ZapWallet.Line
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.SecureRandom

/**
 * Road reports from drivers, on Nostr in the format Roadstr and Roadbeacon share
 * ([app.vela.core.data.RoadReports]). [on] lets a drive read the reports along the route and
 * shows the Report button. [ask] is the card for one report: a warning until the car has passed
 * it, then "Still there?". The drive sets [onVote] and [onClose] to what a tap on it does.
 */
object RoadReport {
    val on = mutableStateOf(true)

    /** The report the card is about, made at [createdAt] (seconds) by the key [by], which is this
     *  phone's when it is their [own]: then no zap goes with the answer. [untilMs] is null while
     *  the report is ahead, else the time at which the question leaves. */
    data class Ask(val reportId: String, val type: RoadReportType, val createdAt: Long, val by: String, val own: Boolean, val untilMs: Long?)

    val ask = mutableStateOf<Ask?>(null)

    /** The reports on the route of the drive, which the map draws ([app.vela.ui.map.RoadReportMapLayer]). */
    val onMap = mutableStateOf<List<app.vela.core.data.RoadReport>>(emptyList())

    @Volatile var onVote: ((Boolean) -> Unit)? = null
    @Volatile var onClose: (() -> Unit)? = null

    fun init(context: Context) {
        on.value = prefs(context).getBoolean(KEY_ON, true)
    }

    fun set(context: Context, value: Boolean) {
        on.value = value
        prefs(context).edit().putBoolean(KEY_ON, value).apply()
        if (!value) ask.value = null
    }

    /** The categories the Report button offers, in the order of its grid. */
    val PICKER = listOf(
        RoadReportType.POLICE, RoadReportType.ACCIDENT, RoadReportType.HAZARD,
        RoadReportType.TRAFFIC_JAM, RoadReportType.CONSTRUCTION, RoadReportType.ROAD_CLOSURE,
        RoadReportType.SPEED_CAMERA, RoadReportType.POTHOLE, RoadReportType.ICE,
        RoadReportType.FOG, RoadReportType.ANIMAL, RoadReportType.ROAD_CONDITION,
    )

    /** [PICKER] at [here]: no police where the law may ask to hide them ([RadarLaw.police]), and in
     *  its place the one report for both ([RadarLaw.oneReport]). */
    fun picker(here: app.vela.core.model.LatLng?): List<RoadReportType> = when {
        here == null || RadarLaw.police(here) -> PICKER
        RadarLaw.oneReport(here) -> listOf(RoadReportType.SPEED_CAMERA) + (PICKER - RoadReportType.POLICE - RoadReportType.SPEED_CAMERA)
        else -> PICKER - RoadReportType.POLICE
    }

    /** The name of a [type] reported at [at]. */
    fun label(type: RoadReportType, at: app.vela.core.model.LatLng?): Int =
        if (type == RoadReportType.SPEED_CAMERA && at != null && RadarLaw.oneReport(at)) R.string.road_report_police_radar else label(type)

    fun label(type: RoadReportType): Int = when (type) {
        RoadReportType.POLICE -> R.string.road_report_police
        RoadReportType.SPEED_CAMERA -> R.string.road_report_speed_camera
        RoadReportType.TRAFFIC_JAM -> R.string.road_report_traffic_jam
        RoadReportType.ACCIDENT -> R.string.road_report_accident
        RoadReportType.ROAD_CLOSURE -> R.string.road_report_road_closure
        RoadReportType.CONSTRUCTION -> R.string.road_report_construction
        RoadReportType.HAZARD -> R.string.road_report_hazard
        RoadReportType.ROAD_CONDITION -> R.string.road_report_road_condition
        RoadReportType.POTHOLE -> R.string.road_report_pothole
        RoadReportType.FOG -> R.string.road_report_fog
        RoadReportType.ICE -> R.string.road_report_ice
        RoadReportType.ANIMAL -> R.string.road_report_animal
        RoadReportType.POLICE_STATION -> R.string.road_report_police_station
        RoadReportType.SURVEILLANCE_CAMERA -> R.string.road_report_surveillance_camera
        RoadReportType.OTHER -> R.string.road_report_other
    }

    /** The picture beside [label], so a category is found at a glance: on the Report button's grid,
     *  on the card for a report ahead and on "Still there?". */
    fun icon(type: RoadReportType): ImageVector = when (type) {
        RoadReportType.POLICE, RoadReportType.POLICE_STATION -> Sym.LocalPolice
        RoadReportType.SPEED_CAMERA -> Sym.SpeedCamera
        RoadReportType.TRAFFIC_JAM -> Sym.TrafficJam
        RoadReportType.ACCIDENT -> Sym.CarCrash
        RoadReportType.ROAD_CLOSURE -> Sym.DoNotDisturbOn
        RoadReportType.CONSTRUCTION -> Sym.Construction
        RoadReportType.HAZARD, RoadReportType.OTHER -> Sym.Warning
        RoadReportType.ROAD_CONDITION -> Sym.UnpavedRoad
        RoadReportType.POTHOLE -> Pothole
        RoadReportType.FOG -> Sym.Foggy
        RoadReportType.ICE -> Sym.AcUnit
        RoadReportType.ANIMAL -> Sym.Pets
        RoadReportType.SURVEILLANCE_CAMERA -> Sym.Videocam
    }

    /** The picture on the card for a report ahead. Where the law leaves only a danger zone to
     *  announce ([RadarLaw]), the picture says no more than the words do. */
    fun alertIcon(type: RoadReportType, zoneKm: Int): ImageVector = if (zoneKm > 0) Sym.Warning else icon(type)

    /** How long ago, in words a voice can read: minutes, then hours, then days. */
    fun age(context: Context, seconds: Long): String {
        val r = context.resources
        val min = (seconds / 60).coerceAtLeast(1)
        return when {
            min < 60 -> r.getQuantityString(R.plurals.road_report_minutes, min.toInt(), min.toInt())
            min < 48 * 60 -> (min / 60).toInt().let { r.getQuantityString(R.plurals.road_report_hours, it, it) }
            else -> (min / (24 * 60)).toInt().let { r.getQuantityString(R.plurals.road_report_days, it, it) }
        }
    }

    private fun prefs(c: Context) = c.getSharedPreferences("vela_settings", Context.MODE_PRIVATE)
    private const val KEY_ON = "road_reports_on"
}

/**
 * The key the driver's road reports and votes are signed with. Made on the first report, kept in
 * the app's no-backup folder: it never goes into a device backup or a phone-to-phone transfer,
 * and it is used for nothing else. Blocking file and math work: call off the main thread.
 */
object RoadReportKey {
    private const val FILE = "road_report_key"

    private fun file(c: Context) = File(c.noBackupFilesDir, FILE)

    /** The secret key when one was made already, or null. */
    fun existingSecret(context: Context): ByteArray? = existing(context)

    /** The secret key, made and saved on first use. */
    @Synchronized
    fun secret(context: Context): ByteArray {
        existing(context)?.let { return it }
        val rnd = SecureRandom()
        var key: ByteArray
        do { key = ByteArray(32).also { rnd.nextBytes(it) } } while (!Schnorr.validSecret(key))
        file(context).writeText(Hex.encode(key))
        return key
    }

    /** The public key of a key already made, or null before the first report. */
    fun existingPublic(context: Context): String? = existing(context)?.let { Schnorr.publicKey(it) }?.let(Hex::encode)

    private fun existing(context: Context): ByteArray? =
        runCatching { file(context).takeIf { it.exists() }?.readText()?.trim()?.let(Hex::decode) }.getOrNull()
            ?.takeIf { Schnorr.validSecret(it) }
}

/**
 * When to ask the relays to delete this phone's own road reports
 * ([app.vela.core.data.RoadReportCleanup]). The relays are only asked while a report may be due,
 * so a phone that never reported, or whose reports are gone, connects to none for it.
 */
object RoadReportClean {
    private val running = java.util.concurrent.atomic.AtomicBoolean(false)

    /** A report of [type] made at [createdAt] is about to be sent: it is due once it stops showing. */
    fun sent(context: Context, type: RoadReportType, createdAt: Long) {
        val p = prefs(context)
        val due = createdAt + type.lifetimeS
        p.edit().putLong(KEY_LAST, createdAt).putLong(KEY_NEXT, minOf(p.getLong(KEY_NEXT, due), due)).commit()
    }

    /** The driver said that a report of their own is gone: look at [at] (seconds) if a relay still
     *  holds it. It is asked for again until none does, also after the app was closed. */
    fun due(context: Context, at: Long) {
        val p = prefs(context)
        p.edit().putLong(KEY_NEXT, minOf(p.getLong(KEY_NEXT, at), at)).commit()
    }

    /**
     * Blocking: ask for the reports that are due to be deleted, when any may be. Null when
     * nothing was due or no relay answered. The first call on a phone that has reported before
     * also takes every report made until then: those were sent with no guard around Home and Work.
     */
    fun run(context: Context, http: okhttp3.OkHttpClient): app.vela.core.data.RoadReportCleanup.Pass? {
        val p = prefs(context)
        val now = System.currentTimeMillis() / 1000
        if (now < p.getLong(KEY_NEXT, 0)) return null
        val secret = RoadReportKey.existingSecret(context) ?: return null
        if (!running.compareAndSet(false, true)) return null
        try {
            if (!p.contains(KEY_BEFORE)) {
                // With a first report from this version there is a key, and nothing older to take.
                val before = if (p.contains(KEY_LAST)) 0L else now
                p.edit().putLong(KEY_BEFORE, before).putLong(KEY_LAST, p.getLong(KEY_LAST, now)).commit()
            }
            val last = p.getLong(KEY_LAST, now)
            val pass = app.vela.core.data.RoadReportCleanup.pass(
                http, app.vela.core.nostr.NostrRelays.DEFAULT, secret, now, p.getLong(KEY_BEFORE, 0), last,
            ) ?: return null
            // A report sent meanwhile is not in this pass: the time it is due stands.
            if (p.getLong(KEY_LAST, now) == last) p.edit().putLong(KEY_NEXT, pass.nextS).commit()
            return pass
        } finally {
            running.set(false)
        }
    }

    /** When the newest report was sent (seconds), 0 for never. */
    fun lastSent(context: Context): Long = prefs(context).getLong(KEY_LAST, 0)

    private fun prefs(c: Context) = c.getSharedPreferences("vela_settings", Context.MODE_PRIVATE)
    // The word "at" keeps these times out of the settings line of a log. The 2: until 0.5.50037 a
    // relay that missed a "Gone" kept the report for its whole lifetime, so every phone looks once.
    private const val KEY_NEXT = "road_reports_clean2_at"
    private const val KEY_BEFORE = "road_reports_clean_before_at"
    private const val KEY_LAST = "road_reports_last_at"
}

/**
 * "Your report helped": what other drivers made of this phone's own reports
 * ([app.vela.core.data.RoadThanks]). The relays are asked for a day after the last report and no
 * longer, since each question shows them this phone's IP beside the key of its reports.
 */
object RoadReportThanks {
    private const val WATCH_S = 86_400L
    private const val GAP_S = 600L

    /** Blocking: ask, unless the last report is over a day old or the last question under
     *  [GAP_S] ago ([atOnce] asks anyway). Null when nothing was asked or no relay answered. */
    fun check(context: Context, http: okhttp3.OkHttpClient, atOnce: Boolean): app.vela.core.data.RoadThanks.Thanks? {
        val p = context.getSharedPreferences("vela_settings", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis() / 1000
        val asked = p.getLong(KEY_ASKED, 0)
        if (!RoadReport.on.value || now - RoadReportClean.lastSent(context) > WATCH_S || (!atOnce && now - asked < GAP_S)) return null
        val secret = RoadReportKey.existingSecret(context) ?: return null
        // What comes to the zap wallet's own address, the wallet counts itself.
        val address = RoadZap.receive.value?.takeIf { it != app.vela.wallet.ZapWallet.address.value }
        val thanks = app.vela.core.data.RoadThanks.check(
            http, app.vela.core.nostr.NostrRelays.DEFAULT, secret, address, maxOf(asked, now - WATCH_S), now,
        ) ?: return null
        p.edit().putLong(KEY_ASKED, now).apply()
        return thanks
    }

    /** The card for the reports in [new], which helped for the first time, the [sats] other
     *  drivers zapped, and what the zap wallet [received], from whomever. Null for nothing to say. */
    fun words(context: Context, new: List<app.vela.core.data.RoadThanks.Helped>, sats: Long, received: Long): String? {
        val r = context.resources
        val drivers = new.flatMap { it.by }.toSet().size
        val helped = when {
            new.isEmpty() -> null
            new.size > 1 -> r.getQuantityString(R.plurals.road_thanks_many, drivers, drivers)
            drivers == 1 -> r.getString(R.string.road_thanks_one, r.getString(RoadReport.label(new[0].report.type, new[0].report.at)))
            else -> r.getQuantityString(R.plurals.road_thanks_some, drivers, r.getString(RoadReport.label(new[0].report.type, new[0].report.at)), drivers)
        }
        return listOfNotNull(
            helped,
            if (sats > 0) r.getString(R.string.road_thanks_sats, sats) else null,
            if (received > 0) r.getString(R.string.zap_wallet_received, received) else null,
        ).takeIf { it.isNotEmpty() }?.joinToString(" ")
    }

    private const val KEY_ASKED = "road_reports_thanks_at"
}

/**
 * Zaps for road reports: a Yes on "Still there?" sends [sats] to the driver who made the report,
 * paid by the zap wallet in the app ([app.vela.wallet.ZapWallet]), or by the driver's own wallet
 * through the connection pasted in the settings (Nostr Wallet Connect) when [ownWallet]. Nothing
 * is sent while that wallet is missing or [sats] is 0. The connection string can spend from the
 * wallet up to the budget the wallet gave it: it is kept in the app's no-backup folder and never
 * logged.
 */
object RoadZap {
    val sats = mutableStateOf(app.vela.core.data.RoadZaps.DEFAULT_SATS)

    /** The connected wallet's first relay, shown in the settings; null when none is connected. */
    val wallet = mutableStateOf<String?>(null)

    /** True when the driver's own connected wallet pays, false when the zap wallet does. */
    val ownWallet = mutableStateOf(false)

    val ready: Boolean get() = when {
        ownWallet.value -> sats.value > 0 && wallet.value != null
        else -> app.vela.wallet.ZapWallet.on.value && app.vela.core.data.ZapWalletRules.canZap(app.vela.wallet.ZapWallet.balance.value, sats.value)
    }

    /** True when the zap wallet has sats, but too few for a zap. */
    val low: Boolean get() = !ready && !ownWallet.value && sats.value > 0 && app.vela.wallet.ZapWallet.balance.value > 0

    /** The Lightning address published on the report key's profile, so other drivers can zap
     *  this driver's reports; null when none is published. */
    val receive = mutableStateOf<String?>(null)

    /** True once the driver chose, with a zap wallet on the phone, where their zaps arrive. */
    val receiveChosen = mutableStateOf(false)

    fun chooseReceive(context: Context) {
        receiveChosen.value = true
        prefs(context).edit().putBoolean(KEY_CHOSEN, true).apply()
    }

    fun init(context: Context) {
        val p = prefs(context)
        // A restored settings file may hold any number.
        sats.value = p.getInt(KEY_SATS, app.vela.core.data.RoadZaps.DEFAULT_SATS).coerceIn(0, app.vela.core.data.RoadZaps.MAX_SATS)
        wallet.value = p.getString(KEY_WALLET_LABEL, null)
        receive.value = p.getString(KEY_RECEIVE, null)
        receiveChosen.value = p.getBoolean(KEY_CHOSEN, false)
        ownWallet.value = !app.vela.wallet.ZapWallet.supported || p.getBoolean(KEY_PAYER, wallet.value != null)
    }

    fun setOwnWallet(context: Context, value: Boolean) {
        ownWallet.value = value
        prefs(context).edit().putBoolean(KEY_PAYER, value).apply()
    }

    /** Blocking: publish [address] (null clears it) on the profile of the report key, so other
     *  drivers can zap this driver's reports. False when no relay took it. */
    fun publish(context: Context, http: okhttp3.OkHttpClient, address: String?): Boolean {
        val profile = app.vela.core.nostr.NostrEvent.signed(
            RoadReportKey.secret(context), System.currentTimeMillis() / 1000, 0, emptyList(), app.vela.core.nostr.Zap.profileContent(address),
        ) ?: return false
        val accepted = app.vela.core.nostr.NostrRelays.publish(http, app.vela.core.nostr.NostrRelays.PROFILE, profile)
        android.util.Log.i("VelaRoadReports", "profile ${if (address == null) "cleared" else "published"}, accepted by $accepted relay(s)")
        if (accepted == 0) return false
        receive.value = address
        if (ZapWallet.on.value) chooseReceive(context)
        prefs(context).edit().putString(KEY_RECEIVE, address).putBoolean(KEY_DECLINED, address == null).apply()
        return true
    }

    /** True once the driver took the address off: the zap wallet then publishes none by itself. */
    fun receiveDeclined(context: Context): Boolean = prefs(context).getBoolean(KEY_DECLINED, false)

    fun setSats(context: Context, value: Int) {
        sats.value = value
        prefs(context).edit().putInt(KEY_SATS, value).apply()
    }

    /** Blocking: keep [uri] as the wallet connection. False when it is not a valid one. */
    fun connect(context: Context, uri: String): Boolean {
        val conn = app.vela.core.nostr.WalletConnect.parse(uri) ?: return false
        file(context).writeText(uri.trim())
        val label = conn.relays.first().removePrefix("wss://").removePrefix("WSS://").substringBefore('/')
        prefs(context).edit().putString(KEY_WALLET_LABEL, label).apply()
        wallet.value = label
        return true
    }

    fun disconnect(context: Context) {
        file(context).delete()
        prefs(context).edit().remove(KEY_WALLET_LABEL).apply()
        wallet.value = null
    }

    /** Blocking: the kept wallet connection, or null. */
    fun connection(context: Context): app.vela.core.nostr.WalletConnect.Connection? =
        runCatching { file(context).takeIf { it.exists() }?.readText() }.getOrNull()?.let(app.vela.core.nostr.WalletConnect::parse)

    /** True when [reportId] was zapped already: the ledger, read only. */
    fun zapped(context: Context, reportId: String): Boolean =
        reportId in app.vela.core.data.RoadZaps.Ledger.decode(prefs(context).getString(KEY_LEDGER, null)).ids

    /** Claim a zap of [reportId] for today. OK is saved before it returns, so the payment that
     *  follows can never be made twice. */
    @Synchronized
    fun claim(context: Context, reportId: String): app.vela.core.data.RoadZaps.Claim {
        val p = prefs(context)
        val today = java.time.LocalDate.now().toEpochDay()
        val (claim, ledger) = app.vela.core.data.RoadZaps.claim(
            app.vela.core.data.RoadZaps.Ledger.decode(p.getString(KEY_LEDGER, null)), reportId, today,
        )
        if (claim == app.vela.core.data.RoadZaps.Claim.OK) p.edit().putString(KEY_LEDGER, ledger.encode()).commit()
        return claim
    }

    /**
     * The test in the settings: zap this driver's own key, along the way another driver's zap
     * takes. The address is looked up on the relays and the driver's wallet pays, so it shows that
     * they can send and that others can reach them. It names no report: no badge and no weekly
     * total counts it. What happened, or what is missing; [note] gets the result for the log.
     */
    suspend fun zapMyself(context: Context, http: okhttp3.OkHttpClient, note: (String) -> Unit): Line = withContext(Dispatchers.IO) {
        val n = sats.value
        val me = RoadReportKey.existingPublic(context)
        val address = receive.value
        if (address == null || me == null) return@withContext Line(R.string.zap_self_no_address)
        // First what is on its way already, so that what comes in later is this zap.
        if (!ownWallet.value) ZapWallet.sync()
        if (!ready) return@withContext if (ownWallet.value) Line(R.string.zap_self_no_wallet) else Line(R.string.zap_self_no_sats, n + app.vela.core.data.ZapWalletRules.FEE_SATS)
        val wallet = if (ownWallet.value) connection(context) ?: return@withContext Line(R.string.zap_self_no_wallet) else null
        val before = ZapWallet.balance.value
        val prepared = app.vela.core.nostr.Zap.prepare(
            http, app.vela.core.nostr.NostrRelays.PROFILE, RoadReportKey.secret(context), me, null, app.vela.core.data.RoadReports.KIND_REPORT, n * 1000L, wallet,
        )
        val result = when (prepared) {
            is app.vela.core.nostr.Zap.Prepared.Stopped -> prepared.result
            is app.vela.core.nostr.Zap.Prepared.Ready -> if (wallet != null) app.vela.core.nostr.Zap.pay(http, wallet, prepared) else ZapWallet.payZap(prepared, n.toLong())
        }
        note("to myself, $n sats, ${if (wallet == null) "zap wallet" else "own wallet"}: $result")
        when (result) {
            is app.vela.core.nostr.Zap.Result.Paid -> Unit
            app.vela.core.nostr.Zap.Result.NoAddress -> return@withContext Line(R.string.zap_self_not_found)
            is app.vela.core.nostr.Zap.Result.Failed ->
                return@withContext result.said?.let { Line(R.string.zap_self_refused, it) } ?: Line(R.string.road_zap_failed)
            app.vela.core.nostr.Zap.Result.NoAnswer -> return@withContext Line(R.string.road_zap_no_answer)
        }
        if (!ZapWallet.on.value || address != ZapWallet.address.value) return@withContext Line(R.string.zap_self_elsewhere, n, address)
        var back = 0L
        for (i in 1..BACK_TRIES) {
            back += ZapWallet.sync()
            if (back >= n) break
            kotlinx.coroutines.delay(BACK_WAIT_MS)
        }
        note("to myself: $back sats came back")
        when {
            back < n -> Line(R.string.zap_self_wait)
            wallet != null -> Line(R.string.zap_self_received, back)
            else -> Line(R.string.zap_self_back, n, maxOf(0L, before + back - n - ZapWallet.balance.value))
        }
    }

    private const val BACK_TRIES = 8
    private const val BACK_WAIT_MS = 3_000L

    private fun file(c: Context) = File(c.noBackupFilesDir, "road_zap_wallet")
    private fun prefs(c: Context) = c.getSharedPreferences("vela_settings", Context.MODE_PRIVATE)
    private const val KEY_SATS = "road_zap_sats"
    private const val KEY_WALLET_LABEL = "road_zap_wallet_label"
    private const val KEY_LEDGER = "road_zap_ledger"
    private const val KEY_RECEIVE = "road_zap_receive_address"
    private const val KEY_CHOSEN = "road_zap_receive_chosen"
    private const val KEY_DECLINED = "road_zap_receive_declined"
    private const val KEY_PAYER = "road_zap_payer"
}

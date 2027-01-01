package app.vela.ui

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.getSystemService
import app.vela.R
import app.vela.core.data.TollDue
import app.vela.core.data.TollDues
import app.vela.core.model.LatLng
import app.vela.core.model.distanceTo
import app.vela.data.FranceFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * The French tolls with no barrier (SPEC 5.10): a camera reads the plate, nobody stops, and a driver who
 * does not pay within 72 hours owes more. Every position the app takes while driving, on the phone or
 * the car screen, with a route or without, is checked against the gantries the app carries. A toll
 * driven through is kept on the phone until the driver says it is paid, with a notification 48 hours
 * after it. Nothing is sent to anybody, and nothing is kept for a driver whose badge pays
 * ([MyVehicle.tollBadge]).
 */
object OpenTollWatch {
    private const val TAG = "VelaOpenToll"
    private const val FILE = "vela_tolls_due" // not in the backup: it says where the driver was
    private const val KEY = "dues"
    private const val KEY_LATER = "ask_after"
    private const val CHANNEL = "toll_reminders"
    private const val NOTE_TAG = "open_toll"

    /** Two positions further apart than this are not one drive past a gantry. */
    private const val MAX_STEP_M = 1_500.0
    private const val MAX_STEP_MS = 45_000L
    private const val LATER_MS = 12 * 3_600_000L

    // A flow, not snapshot state: the car screen's feed can be the first to touch it (CLAUDE.md, Compose traps).
    private val _dues = MutableStateFlow<List<TollDue>>(emptyList())
    val dues: StateFlow<List<TollDue>> = _dues.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var last: LatLng? = null
    private var lastMs = 0L

    /** The dialog waits until here after "Later". */
    private var askAfterMs = 0L

    fun init(context: Context) {
        _dues.value = TollDues.read(prefs(context).getString(KEY, null))
        askAfterMs = prefs(context).getLong(KEY_LATER, 0L)
        if (_dues.value.isNotEmpty()) schedule(context)
    }

    /** A position the car was at. The phone and the car screen both call it. */
    fun onFix(context: Context, here: LatLng, nowMs: Long = System.currentTimeMillis()) {
        if (MyVehicle.tollBadge.value || !FranceFile.near(here)) { last = null; return }
        val from = synchronized(this) {
            val before = last?.takeIf { nowMs - lastMs in 0..MAX_STEP_MS }
            // A crawl is measured from where it began, so a jam under the gantry still has a direction.
            if (before != null && before.distanceTo(here) < 15.0) return
            last = here
            lastMs = nowMs
            before?.takeIf { it.distanceTo(here) <= MAX_STEP_M }
        } ?: return
        val app = context.applicationContext
        val file = FranceFile.now
        if (file != null) passed(app, file.openTolls(listOf(from, here)), nowMs)
        else scope.launch { FranceFile.get(app)?.let { passed(app, it.openTolls(listOf(from, here)), nowMs) } }
    }

    private fun passed(context: Context, tolls: List<app.vela.core.data.OpenToll>, nowMs: Long) {
        if (tolls.isEmpty()) return
        val before = _dues.value
        val after = tolls.fold(before) { l, t -> TollDues.add(l, t, nowMs) }
        if (after == before) return
        android.util.Log.i(TAG, "a toll with no barrier: ${tolls.joinToString { it.road }}")
        askAfterMs = 0L
        keep(context, after)
    }

    /** The driver paid on [sites], or says they do not have to. */
    fun paid(context: Context, sites: Collection<String>) {
        keep(context, _dues.value.filter { it.paySite !in sites })
        sites.forEach { context.getSystemService<NotificationManager>()?.cancel(NOTE_TAG, it.hashCode()) }
    }

    /** What to ask about now that the drive is over: everything new, and what "Later" put off. */
    fun toAsk(nowMs: Long = System.currentTimeMillis()): List<TollDue> = if (nowMs < askAfterMs) emptyList() else _dues.value

    fun later(context: Context) {
        val now = System.currentTimeMillis()
        val reminder = _dues.value.minOfOrNull { TollDues.remindAt(it, ZoneId.systemDefault()) } ?: return
        askAfterMs = if (reminder > now) reminder else now + LATER_MS
        prefs(context).edit().putLong(KEY_LATER, askAfterMs).apply()
    }

    private fun keep(context: Context, dues: List<TollDue>) {
        _dues.value = dues
        prefs(context).edit().putString(KEY, TollDues.write(dues)).putLong(KEY_LATER, askAfterMs).apply()
        schedule(context)
    }

    /** One alarm, for the next reminder. The system may hold it back a few minutes to save the battery,
     *  so it needs no special permission. It is gone after a restart of the phone: [TollReminder] sets it
     *  again, and so does every start of the app. */
    private fun schedule(context: Context) {
        val alarms = context.getSystemService<AlarmManager>() ?: return
        val pending = PendingIntent.getBroadcast(
            context, 0, Intent(context, TollReminder::class.java).setAction(TollReminder.REMIND),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val said = prefs(context).getLong(KEY_SAID, 0L)
        val next = _dues.value.map { TollDues.remindAt(it, ZoneId.systemDefault()) }.filter { it > said }.minOrNull()
        if (next == null) alarms.cancel(pending)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pending)
    }

    private const val KEY_SAID = "reminded_to"

    /** Posts the reminders whose time has come, one a pay site, and sets the alarm for the next. */
    fun remind(context: Context, nowMs: Long = System.currentTimeMillis()) {
        val zone = ZoneId.systemDefault()
        val said = prefs(context).getLong(KEY_SAID, 0L)
        val due = _dues.value.filter { TollDues.remindAt(it, zone) in (said + 1)..nowMs }
        if (due.isNotEmpty()) {
            prefs(context).edit().putLong(KEY_SAID, nowMs).apply()
            due.map { it.paySite }.distinct().forEach { site -> post(context, _dues.value.filter { it.paySite == site }, nowMs) }
        }
        schedule(context)
    }

    private fun post(context: Context, dues: List<TollDue>, nowMs: Long) {
        val nm = context.getSystemService<NotificationManager>() ?: return
        val words = AppLocale.wrap(context)
        val site = dues.first().paySite
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) nm.createNotificationChannel(
            NotificationChannel(CHANNEL, words.getString(R.string.open_toll_channel), NotificationManager.IMPORTANCE_HIGH),
        )
        val id = site.hashCode()
        val pay = PendingIntent.getActivity(
            context, id, Intent(Intent.ACTION_VIEW, Uri.parse(site)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val paid = PendingIntent.getBroadcast(
            context, id, Intent(context, TollReminder::class.java).setAction(TollReminder.PAID).putExtra(TollReminder.SITE, site),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val text = until(words, dues, nowMs)
        val note = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_nav)
            .setColor(app.vela.service.NavGlyphs.PURPLE)
            .setContentTitle(words.getString(R.string.open_toll_title, roads(dues)))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(pay)
            .addAction(0, words.getString(R.string.open_toll_pay), pay)
            .addAction(0, words.getString(R.string.open_toll_paid), paid)
            .build()
        // Refused notifications: the app asks the next time it opens ([toAsk]).
        runCatching { nm.notify(NOTE_TAG, id, note) }
    }

    fun openSite(context: Context, site: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(site)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun roads(dues: List<TollDue>): String = dues.joinToString(", ") { it.road }

    /** "Pay on sanef.com before Thursday 2:05 PM.", or that the 72 hours are over. */
    fun until(context: Context, dues: List<TollDue>, nowMs: Long = System.currentTimeMillis()): String {
        val first = dues.minBy { it.atMs }
        val site = Uri.parse(first.paySite).host.orEmpty().removePrefix("www.")
        if (first.lateAt(nowMs)) return context.getString(R.string.open_toll_late, site)
        val end = DateTimeFormatter.ofPattern("EEEE", AppLocale.effective()).format(Instant.ofEpochMilli(first.untilMs).atZone(ZoneId.systemDefault())) + " " + formatClock(first.untilMs)
        return context.getString(R.string.open_toll_until, site, end)
    }

    private fun prefs(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}

/** The reminder's alarm, "Paid" on its notification, and the phone's restart, which drops every alarm. */
class TollReminder : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            REMIND, Intent.ACTION_BOOT_COMPLETED -> OpenTollWatch.remind(context.applicationContext)
            PAID -> intent.getStringExtra(SITE)?.let { OpenTollWatch.paid(context.applicationContext, listOf(it)) }
        }
    }

    companion object {
        const val REMIND = "app.vela.TOLL_REMIND"
        const val PAID = "app.vela.TOLL_PAID"
        const val SITE = "site"
    }
}

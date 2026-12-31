package app.vela.core.data

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** A toll with no barrier the driver went through and has not paid yet: when they first did. */
data class TollDue(val road: String, val paySite: String, val atMs: Long) {
    /** The toll can be paid with no extra until here. */
    val untilMs: Long get() = atMs + HOURS_TO_PAY * HOUR_MS

    fun lateAt(nowMs: Long) = nowMs >= untilMs

    companion object {
        const val HOURS_TO_PAY = 72L
        internal const val HOUR_MS = 3_600_000L
    }
}

/** The tolls still to pay, and when to say so. */
object TollDues {
    private const val REMIND_AFTER_H = 48L
    private const val FORGET_AFTER_H = 60 * 24L
    private val MORNING = LocalTime.of(9, 0)
    private val EVENING = LocalTime.of(21, 0)

    /** [dues] with a drive through [toll] at [nowMs]. A road already there keeps its first time: that
     *  is the one the 72 hours run from. */
    fun add(dues: List<TollDue>, toll: OpenToll, nowMs: Long): List<TollDue> {
        val kept = dues.filter { nowMs - it.atMs < FORGET_AFTER_H * TollDue.HOUR_MS }
        return if (kept.any { it.road == toll.road }) kept else kept + TollDue(toll.road, toll.paySite, nowMs)
    }

    /** 48 hours after the drive, and by day: a reminder that falls between 21:00 and 9:00 waits for the
     *  morning, which still leaves half a day to pay. */
    fun remindAt(due: TollDue, zone: ZoneId): Long {
        val t = Instant.ofEpochMilli(due.atMs + REMIND_AFTER_H * TollDue.HOUR_MS).atZone(zone)
        val at = t.toLocalTime()
        return when {
            at < MORNING -> t.with(MORNING)
            at >= EVENING -> t.plusDays(1).with(MORNING)
            else -> t
        }.toInstant().toEpochMilli()
    }

    /** One line a due, for the phone's own storage. */
    fun write(dues: List<TollDue>): String = dues.joinToString("\n") { "${it.road}\t${it.paySite}\t${it.atMs}" }

    fun read(text: String?): List<TollDue> = text.orEmpty().lines().mapNotNull { l ->
        val f = l.split('\t')
        if (f.size != 3) null else f[2].toLongOrNull()?.let { TollDue(f[0], f[1], it) }
    }
}

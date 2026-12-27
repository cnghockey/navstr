package app.vela.ui

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.vector.ImageVector
import app.vela.R
import app.vela.core.data.RoadBadges
import app.vela.core.data.RoadBadges.Badge
import app.vela.ui.icons.Sym
import java.io.File

/**
 * The badges of this phone's driver ([RoadBadges]). The count is a file in the app's no-backup
 * folder, beside the key of the reports ([RoadReportKey]): it names reports, so it goes into no
 * backup, no log and no request. A new phone starts from zero.
 */
object RoadBadge {
    val tally = mutableStateOf(RoadBadges.Tally())
    private var loaded = false

    /** Blocking: read the count, once. */
    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        tally.value = RoadBadges.Tally.decode(runCatching { file(context).readText() }.getOrNull())
        loaded = true
    }

    /** Blocking: count what just happened, and say which badges that earned. */
    @Synchronized
    fun count(context: Context, change: (RoadBadges.Tally) -> RoadBadges.Tally): List<Badge> {
        load(context)
        val before = tally.value
        val now = change(before)
        if (now == before) return emptyList()
        // Written beside and moved over, so a crash halfway leaves the old count.
        val part = File(context.noBackupFilesDir, "$FILE.part")
        part.writeText(now.encode())
        part.renameTo(file(context))
        tally.value = now
        return now.earned - before.earned.toSet()
    }

    /** "New badge: Pizza Day", or null when there is none. */
    fun news(context: Context, new: List<Badge>): String? =
        new.takeIf { it.isNotEmpty() }?.let { context.getString(R.string.road_badge_new, it.joinToString { b -> context.getString(name(b)) }) }

    fun name(b: Badge): Int = when (b) {
        Badge.GENESIS -> R.string.road_badge_genesis
        Badge.PIZZA -> R.string.road_badge_pizza
        Badge.TWENTY_ONE -> R.string.road_badge_21
        Badge.FULL_NODE -> R.string.road_badge_node
    }

    /** What it takes, to the driver. */
    fun how(b: Badge): Int = when (b) {
        Badge.GENESIS -> R.string.road_badge_genesis_how
        Badge.PIZZA -> R.string.road_badge_pizza_how
        Badge.TWENTY_ONE -> R.string.road_badge_21_how
        Badge.FULL_NODE -> R.string.road_badge_node_how
    }

    /** What it took, in the driver's own words, on the picture they share. */
    fun mine(b: Badge): Int = when (b) {
        Badge.GENESIS -> R.string.road_badge_genesis_mine
        Badge.PIZZA -> R.string.road_badge_pizza_mine
        Badge.TWENTY_ONE -> R.string.road_badge_21_mine
        Badge.FULL_NODE -> R.string.road_badge_node_mine
    }

    /** The drawing on the medal; null for [Badge.TWENTY_ONE], which wears its number. */
    fun icon(b: Badge): ImageVector? = when (b) {
        Badge.GENESIS -> Sym.DeployedCode
        Badge.PIZZA -> Sym.LocalPizza
        Badge.TWENTY_ONE -> null
        Badge.FULL_NODE -> Sym.Hub
    }

    private fun file(c: Context) = File(c.noBackupFilesDir, FILE)
    private const val FILE = "road_badges"
}

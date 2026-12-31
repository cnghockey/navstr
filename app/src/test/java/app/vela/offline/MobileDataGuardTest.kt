package app.vela.offline

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A download that began on Wi-Fi does not go on over mobile data (SPEC 7.1). */
class MobileDataGuardTest {
    private var mobile = false
    private var now = 10_000L
    private var looks = 0
    private var onPause: () -> Unit = { }
    private val guard = MobileDataGuard({ looks++; mobile }, { now }, { now += it; onPause() })

    @Test fun aDownloadOnWifiGoesOn() {
        guard.begin(agreed = false)
        repeat(20) { assertFalse(guard.stops()); now += 700 }
    }

    @Test fun leavingWifiStopsItWithinHalfASecond() {
        guard.begin(agreed = false)
        assertFalse(guard.stops())
        mobile = true
        now += MobileDataGuard.LOOK_EVERY_MS
        assertTrue(guard.stops())
    }

    @Test fun itStaysStoppedWhenWifiComesBackUntilTheNextStart() {
        guard.begin(agreed = false)
        mobile = true
        assertTrue(guard.stops())
        mobile = false
        now += 60_000
        assertTrue(guard.stops())
        guard.begin(agreed = false)
        assertFalse(guard.stops())
    }

    @Test fun aYesToMobileDataIsForOneDownload() {
        mobile = true
        guard.begin(agreed = true)
        now += 60_000
        assertFalse(guard.stops())
        guard.begin(agreed = false)
        assertTrue(guard.stops())
    }

    @Test fun beforeAnyStartItStopsNothing() {
        mobile = true
        assertFalse(guard.stops())
    }

    @Test fun aPieceOfAFileDoesNotAskThePhoneEachTime() {
        guard.begin(agreed = false)
        repeat(1000) { guard.stops() }
        assertEquals(1, looks)
    }

    /** Wi-Fi goes: the open file fails while the phone has no network, and mobile data comes later. */
    @Test fun aFailedFileWaitsForTheNextNetwork() = runBlocking {
        guard.begin(agreed = false)
        assertFalse(guard.stops())
        val wentAt = now
        onPause = { if (now - wentAt >= 1_500) mobile = true }
        assertTrue(guard.stopsAfterFailure())
        assertTrue(now - wentAt <= MobileDataGuard.SETTLE_MS)
    }

    @Test fun aFileThatFailsOnWifiIsNoStop() = runBlocking {
        guard.begin(agreed = false)
        val failedAt = now
        assertFalse(guard.stopsAfterFailure())
        assertEquals(MobileDataGuard.SETTLE_MS, now - failedAt)
    }

    @Test fun afterAYesAFailedFileWaitsForNothing() = runBlocking {
        mobile = true
        guard.begin(agreed = true)
        val failedAt = now
        assertFalse(guard.stopsAfterFailure())
        assertEquals(failedAt, now)
    }

    /** Every file of a region, whole or patch, goes through the one question [MobileDataGuard]
     *  answers. A new file with only the Cancel flag, or with nothing, would open the hole again. */
    @Test fun everyRegionFileStopsOnMobileData() {
        val source = File("src/main/java/app/vela/ui/map/MapViewModel.kt").readText()
        val transfer = Regex("""\b(?:obfStore|poiPackStore|cellStore|overlayStore|placesStore|basemapStore|store)\.(?:download|updateWithDelta|applyDelta|ensureWorld)\(""")
        val calls = transfer.findAll(source).map { m -> callAt(source, m.range.first, m.range.last) }.toList()
        assertTrue("found ${calls.size} calls", calls.size >= 13)
        assertEquals(emptyList<String>(), calls.filter { "active = { regionGoes() }" !in it })
    }

    /** The voices, the speech model and the app: each asks its own guard, which its own start began. */
    @Test fun everyVoiceAndUpdateDownloadStopsOnMobileData() {
        val source = File("src/main/java/app/vela/ui/map/MapViewModel.kt").readText()
        val transfer = Regex("""\b(?:kokoroInstaller|selfUpdater)\.download\(""")
        val guards = transfer.findAll(source).map { m ->
            Regex("""active = \{ !(\w+)Cancel\.get\(\) && !(\w+)Guard\.stops\(\) \}""").find(callAt(source, m.range.first, m.range.last))
                ?.let { if (it.groupValues[1] == it.groupValues[2]) it.groupValues[1] else null }
        }.toList()
        assertEquals(listOf("asr", "update", "voice"), guards.map { it ?: "none" }.sorted())
        for (g in guards) assertEquals(1, Regex("${g}Guard\\.begin\\(agreed\\)").findAll(source).count())
    }

    /** The call that starts at [from], up to the parenthesis that closes the one at [open]. */
    private fun callAt(source: String, from: Int, open: Int): String {
        var depth = 0
        for (i in open until source.length) {
            if (source[i] == '(') depth++
            if (source[i] == ')' && --depth == 0) return source.substring(from, i + 1)
        }
        return source.substring(from)
    }
}

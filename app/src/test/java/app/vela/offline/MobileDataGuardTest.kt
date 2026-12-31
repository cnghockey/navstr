package app.vela.offline

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A map download that began on Wi-Fi does not go on over mobile data (SPEC 7.1). */
class MobileDataGuardTest {
    private var mobile = false
    private var now = 10_000L
    private var looks = 0
    private val guard = MobileDataGuard({ looks++; mobile }, { now })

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

    /** Every file of a region, whole or patch, goes through the one question [MobileDataGuard]
     *  answers. A new file with only the Cancel flag, or with nothing, would open the hole again. */
    @Test fun everyRegionFileStopsOnMobileData() {
        val source = File("src/main/java/app/vela/ui/map/MapViewModel.kt").readText()
        val transfer = Regex("""\b(?:obfStore|poiPackStore|cellStore|overlayStore|placesStore|basemapStore|store)\.(?:download|updateWithDelta|applyDelta|ensureWorld)\(""")
        val calls = transfer.findAll(source).map { m -> callAt(source, m.range.first, m.range.last) }.toList()
        assertTrue("found ${calls.size} calls", calls.size >= 13)
        assertEquals(emptyList<String>(), calls.filter { "active = { regionGoes() }" !in it })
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

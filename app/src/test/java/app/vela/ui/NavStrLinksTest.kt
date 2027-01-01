package app.vela.ui

import app.vela.core.config.VelaLinks
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What names NavSTR opens NavSTR's own pages, whatever the base app's settings file says. */
class NavStrLinksTest {
    private val releases = "https://api.github.com/repos/cnghockey/navstr"

    @After fun reset() { VelaLinks.own = emptyMap(); VelaLinks.overrides = emptyMap() }

    @Test fun `the base app's settings file cannot move NavSTR's links`() {
        VelaLinks.own = NavStr.links(releases)
        VelaLinks.overrides = VelaLinks.keys.associateWith { "https://vela.example/$it" }
        assertEquals("$releases/releases/latest", VelaLinks.api("/releases/latest"))
        val shown = listOf(VelaLinks.repo(), VelaLinks.privacy(), VelaLinks.keepUpdatingGuide(), VelaLinks.androidAutoGuide())
        assertTrue(shown.toString(), shown.all { it.startsWith("https://github.com/cnghockey/navstr") })
        assertEquals(NavStr.TIP_PAGE, VelaLinks.donate())
        assertEquals("https://cnghockey.github.io/road-data/tolls-manifest.json", VelaLinks.tollsManifest())
    }

    @Test fun `the map files and the settings file still follow the base app`() {
        VelaLinks.own = NavStr.links(releases)
        assertEquals("https://github.com/PimpinPumpkin/Vela/releases/download/obf-regions/obf-manifest.json", VelaLinks.obfManifest())
        assertEquals("https://velamaps.org/calibration.json", VelaLinks.calibrationMirror())
        VelaLinks.overrides = mapOf(VelaLinks.RELEASES to "https://vela.example/files")
        assertEquals("https://vela.example/files/obf-regions/obf-manifest.json", VelaLinks.obfManifest())
    }

    @Test fun `the tip page and the tip address are the same account`() {
        assertEquals(NavStr.TIP_ADDRESS.substringBefore('@'), NavStr.TIP_PAGE.substringAfterLast('/'))
    }

    @Test fun `the guides the app opens exist`() {
        val root = generateSequence(java.io.File("").absoluteFile) { it.parentFile }.first { java.io.File(it, "docs/navstr").isDirectory }
        NavStr.links(releases).values.filter { "/blob/navstr/" in it }
            .also { assertEquals(3, it.size) }
            .forEach { assertTrue(it, java.io.File(root, it.substringAfter("/blob/navstr/")).isFile) }
    }
}

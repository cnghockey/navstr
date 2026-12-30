package app.vela.ui.settings

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsFoldTest {
    /** A search result opens the first line that knows its name, so a name in two lines of a page
     *  would open the wrong one of them. */
    @Test fun `a setting's name is in one line of a page`() {
        for ((page, folds) in SettingsFold.entries.groupBy { it.page }) {
            val names = folds.flatMap { f -> (f.labels.toList() + f.title).distinct() }
            assertEquals("$page", names.toSet().size, names.size)
        }
    }

    @Test fun `every page but the first has its name in the search`() {
        val found = settingsSearchIndex(carReadiness = false).toSet()
        for (page in SettingsSection.entries - SettingsSection.HUB) assertTrue("$page", (page.title to page) in found)
    }

    @Test fun `the newest version is claimed only after a check of the last day that found nothing`() {
        val now = 1_800_000_000_000L
        val hour = 3_600_000L
        assertFalse("never checked, or a newer one is known", knownNewest(prefs(0L), now))
        assertTrue("checked an hour ago", knownNewest(prefs(now - hour), now))
        assertFalse("checked two days ago", knownNewest(prefs(now - 48 * hour), now))
        assertFalse("the clock went back", knownNewest(prefs(now + hour), now))
    }

    private fun prefs(foundNothingAt: Long): SharedPreferences =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, method, args ->
            if (method.name == "getLong" && args[0] == "update_none_ms") foundNothingAt else error(method.name)
        } as SharedPreferences
}

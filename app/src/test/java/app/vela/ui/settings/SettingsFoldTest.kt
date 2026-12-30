package app.vela.ui.settings

import android.content.SharedPreferences
import app.vela.BuildConfig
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
        assertFalse("never checked", knownNewest(prefs(checked = 0L), now))
        assertTrue("checked an hour ago", knownNewest(prefs(checked = now - hour), now))
        assertFalse("checked two days ago", knownNewest(prefs(checked = now - 48 * hour), now))
        assertFalse("the clock went back", knownNewest(prefs(checked = now + hour), now))
        assertFalse("a newer one was put aside", knownNewest(prefs(checked = now - hour, putAside = BuildConfig.VERSION_CODE + 1), now))
        assertTrue("this one was put aside, then installed", knownNewest(prefs(checked = now - hour, putAside = BuildConfig.VERSION_CODE), now))
    }

    private fun prefs(checked: Long, putAside: Int = 0): SharedPreferences =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, method, args ->
            when (method.name) {
                "getLong" -> { assertEquals("last_update_check_ms", args[0]); checked }
                "getInt" -> { assertEquals("update_dismissed_code", args[0]); putAside }
                else -> error(method.name)
            }
        } as SharedPreferences
}

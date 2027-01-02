package app.vela.ui.settings

import app.vela.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every setting on a settings page is found by the settings search (SPEC 12). The search knows only
 * the names it is given ([SettingsFold.labels] and the list in `SettingsHub.kt`), and a new row whose
 * name was forgotten there looks fine everywhere else. Read from the sources: a page is a
 * composable, which a JVM test cannot compose. The choices of a setting ([SelectableRow]) are not
 * asked for: its title is.
 */
class SettingsSearchCoverageTest {
    /** Each row that carries a setting's name, and which of its arguments the name is. */
    private val rows = mapOf(
        "ToggleRow" to ("label" to 0), "SettingRow" to ("title" to 1),
        "RowTitle" to ("text" to 0), "ChipChoices" to ("title" to 0),
    )

    /** Names of rows that are no setting. */
    private val noSetting = setOf(
        "set_zaps_open_reports", // there only while road reports are off, and leads to their page
        "area_guide", // opens a web page; "Add my area" itself is found
    )

    /** Rows with no fixed name to look up: how many each file has. */
    private val unnamed = mapOf(
        "MoreSettings.kt" to 4, // pages: SettingsFoldTest asks for their names
        "NavigationSettings.kt" to 1, // the car's colors, under the choice of the car
        "PrivacySettings.kt" to 1, // the three answers to "What Google gets", each in the search list
    )

    private val files = File("src/main/java/app/vela/ui/settings/sections").listFiles()!!.filter { it.extension == "kt" }.sortedBy { it.name }

    /** The arguments of the call whose first one starts at [from]. */
    private fun arguments(text: String, from: Int): List<String> {
        val out = mutableListOf(StringBuilder())
        var depth = 0
        var quoted = false
        for (i in from until text.length) {
            val c = text[i]
            if (c == '"' && text[i - 1] != '\\') quoted = !quoted
            if (!quoted) {
                if (c in "([{") depth++
                if (c in ")]}" && depth-- == 0) break
                if (c == ',' && depth == 0) { out += StringBuilder(); continue }
            }
            out.last().append(c)
        }
        return out.map { it.toString().trim() }
    }

    /** (file, line, the string resources its name can be) of each row. */
    private fun named(): List<Triple<String, Int, List<String>>> = files.flatMap { file ->
        val text = file.readText().lines().joinToString("\n") { it.replace(Regex("""(^|\s)//.*"""), "") }
        Regex("""(?<!fun )\b(${rows.keys.joinToString("|")})\(""").findAll(text).map { call ->
            val (name, place) = rows.getValue(call.groupValues[1])
            val given = arguments(text, call.range.last + 1)
            fun of(key: String) = given.firstOrNull { Regex("""^$key\s*=""").containsMatchIn(it) }
            // `anchor` is the name that the search finds a row by, when it is not the one shown.
            val title = of("anchor") ?: of(name) ?: given.getOrElse(place) { "" }
            Triple(file.name, text.substring(0, call.range.first).count { it == '\n' } + 1, Regex("""R\.string\.(\w+)""").findAll(title).map { it.groupValues[1] }.toList())
        }.toList()
    }

    @Test fun `every setting on a page is found by the search`() {
        val found = settingsSearchIndex(carReadiness = true, openSoon = true).map { it.first }.toSet()
        val missing = named().flatMap { (file, line, names) ->
            names.filter { it !in noSetting && R.string::class.java.getField(it).getInt(null) !in found }.map { "$file:$line $it" }
        }
        assertEquals("give each its name in SettingsFold, or in SEARCH_INDEX", emptyList<String>(), missing)
    }

    /** Else a row that this test cannot read would pass as found. */
    @Test fun `the rows are read, and only the known ones have no fixed name`() {
        val all = named()
        assertTrue("${all.size} rows", all.size > 120)
        assertEquals(unnamed, all.filter { it.third.isEmpty() }.groupingBy { it.first }.eachCount())
        assertEquals("a name that is not used any more", emptySet<String>(), noSetting - all.flatMap { it.third }.toSet())
    }
}

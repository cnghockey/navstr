package app.vela.ui

import app.vela.ui.settings.sections.fmtMb
import app.vela.ui.settings.sections.fmtUpdateMb
import java.io.File
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** A size is in "Mo" and "Go" in French, and in "MB" and "GB" in every other language. */
class SizeUnitTest {
    private val language = AppLocale.language.value
    private val locale = Locale.getDefault()

    @After fun back() { AppLocale.language.value = language; Locale.setDefault(locale) }

    private fun sizes(tag: String): List<String> {
        AppLocale.language.value = tag
        Locale.setDefault(Locale.forLanguageTag(tag))
        return listOf(fmtMb(67), fmtMb(27238), fmtUpdateMb(0.4), fmtUpdateMb(3.2), "12 " + sizeUnit("KB"))
    }

    @Test fun frenchSaysMo() {
        assertEquals(listOf("67 Mo", "26,6 Go", "0,4 Mo", "4 Mo", "12 ko"), sizes("fr"))
        assertEquals(listOf("67 Mo", "26,6 Go", "0,4 Mo", "4 Mo", "12 ko"), sizes("fr-CA"))
        assertEquals(listOf("67 MB", "26.6 GB", "0.4 MB", "4 MB", "12 KB"), sizes("en"))
    }

    /** A unit typed after a number in the code stays English in every language. The log is English. */
    @Test fun noScreenTypesItsOwn() {
        val typed = Regex("""(\}|\df|\${'$'}\w+) ?[KMG]B\b""")
        val found = File("src/main/java/app/vela/ui").walk().filter { it.extension == "kt" }
            .flatMap { f -> f.readLines().filter { typed.containsMatchIn(it) && "note(" !in it }.map { "${f.name}: ${it.trim()}" } }
        assertEquals(emptyList<String>(), found.toList())
    }
}

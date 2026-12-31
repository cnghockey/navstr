package app.vela.update

import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseTagsTest {
    @Test fun `app tags come back newest run first with their real names`() {
        val refs = listOf(
            "refs/tags/v0.4.2360", "refs/tags/v0.4.2374", "refs/tags/v0.3.812", "refs/tags/canary",
            "refs/tags/v0.4.2372", "refs/tags/obf-regions", "refs/tags/v0.4.2374-rc",
        )
        assertEquals(
            listOf(2374 to "v0.4.2374", 2372 to "v0.4.2372", 2360 to "v0.4.2360", 812 to "v0.3.812"),
            appReleaseTags(refs),
        )
    }

    @Test fun `a new version line is found without a code change`() {
        val refs = listOf("refs/tags/v0.4.2374", "refs/tags/v0.5.2380", "refs/tags/v0.5.2391")
        assertEquals(listOf(2391 to "v0.5.2391", 2380 to "v0.5.2380", 2374 to "v0.4.2374"), appReleaseTags(refs))
    }

    @Test fun `a run tagged under two lines keeps the higher line`() {
        assertEquals(listOf(2380 to "v0.5.2380"), appReleaseTags(listOf("refs/tags/v0.4.2380", "refs/tags/v0.5.2380")))
    }

    @Test fun `version tags sort as versions, and the runs are no versions`() {
        val refs = listOf("v1.9", "v1.10", "v0.5.50043", "v1.2", "v1.2.1", "v2.0", "v1", "v1.2.3.4", "v1.2-rc", "voices").map { "refs/tags/$it" }
        assertEquals(listOf("v2.0", "v1.10", "v1.9", "v1.2.1", "v1.2"), versionTags(refs))
        assertEquals(listOf(50043 to "v0.5.50043"), appReleaseTags(refs))
    }

    @Test fun `a release's code comes from its tag, else from its build line`() {
        assertEquals(52043, releaseCode("v0.5.50043", ""))
        assertEquals("the tag wins", 52043, releaseCode("v0.5.50043", "build: 99"))
        assertEquals(52044, releaseCode("v1.2", "Notes\r\n\r\nbuild: 44\r\n"))
        for (body in listOf("", "build 44", "build: 0", "build: 50044", "the build: 44", "build: 44 or so")) assertEquals(body, null, releaseCode("v1.2", body))
        assertEquals(null, releaseCode("canary", "build: 44"))
    }
}

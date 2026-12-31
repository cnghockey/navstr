package app.vela.update

/**
 * Which APK on a release fits this phone (2026-09-23). A release carries either one all-in-one
 * APK (every build before the per-chip split, and the fallback after it) or one APK per chip type
 * named `<prefix>-<tag>.apk` next to `<prefix>-all.apk`. The all-in-one name sorts FIRST on
 * purpose: GitHub lists release assets alphabetically and updaters older than this file take the
 * first `.apk`, so they keep installing something that runs on every phone.
 */
object ApkChoice {
    /** Android ABI name to the tag in the file name, in the digit order of the versionCode. */
    val TAGS = linkedMapOf(
        "armeabi-v7a" to "armv7",
        "arm64-v8a" to "arm64",
        "x86" to "x86",
        "x86_64" to "x86_64",
    )

    /** The asset to download from [names], trying [supportedAbis] in the phone's own order
     *  (`Build.SUPPORTED_ABIS`), then the all-in-one APK, then null when there is no APK. */
    fun pick(names: List<String>, supportedAbis: List<String>): String? {
        val apks = names.filter { it.endsWith(".apk") }
        for (abi in supportedAbis) {
            val tag = TAGS[abi] ?: continue
            apks.firstOrNull { it.endsWith("-$tag.apk") }?.let { return it }
        }
        return apks.firstOrNull { name -> TAGS.values.none { name.endsWith("-$it.apk") } }
    }
}

/** A versionCode folded onto the legacy `2000 + run` scale: codes from the per-chip scheme,
 *  `(2000 + run) * 10 + digit`, are 20000 and up; anything below is already legacy (or a local
 *  dev build, kept under 1000). */
fun legacyCode(versionCode: Int): Int = if (versionCode >= 20000) versionCode / 10 else versionCode

/** The build's own number, which Settings > Update shows beside the version and which the release's
 *  tag ends in: 41 for version code 520412, from run 50041. A dev build's code is its number. */
fun buildNumber(versionCode: Int): Int = legacyCode(versionCode).let { if (it > NAVSTR_RUNS) it - NAVSTR_RUNS else it }

/** NavSTR's runs start at 50000, past every one of Vela's, on [legacyCode]'s `2000 + run` scale. */
private const val NAVSTR_RUNS = 52_000

/** The tag that carries the run: `v0.<minor>.<run>`. */
private val RUN_TAG = Regex("""^v0\.(\d+)\.(\d+)$""")

/** The tag that is the version people read: `v1.2` or `v1.2.1`. */
private val VERSION_TAG = Regex("""^v([1-9]\d*)\.(\d+)(?:\.(\d+))?$""")

/** The build of a release whose tag does not carry it, a line of its notes: "build: 44". */
internal val BUILD_LINE = Regex("""(?m)^build:[ \t]*([1-9]\d{0,3})[ \t\r]*$""")

/**
 * A release's code on [legacyCode]'s scale, from its [tag] or, when the tag is the version alone,
 * from the "build: 44" line of its notes ([body]). Null when neither says it.
 */
fun releaseCode(tag: String, body: String): Int? {
    RUN_TAG.find(tag)?.let { return it.groupValues[2].toIntOrNull()?.plus(2000) }
    if (!VERSION_TAG.matches(tag)) return null
    return BUILD_LINE.find(body)?.let { NAVSTR_RUNS + it.groupValues[1].toInt() }
}

/**
 * The tags the release this build came from can have, the likelier first. A build does not know
 * which form its release got: `v1.2`, or `v0.5.<run>` as every NavSTR release up to the one that
 * taught the updater to read both.
 */
fun releaseTags(versionName: String, versionCode: Int): List<String> =
    if (versionName.startsWith("0.") || versionCode < 20000) listOf("v$versionName")
    else listOf("v$versionName", "v0.5.${legacyCode(versionCode) - 2000}")

/** The version people read, from a release's title: "NavSTR 1.1 (a word or two)" is 1.1. Else its
 *  [tag]'s, as every release before 1.0. */
fun releaseVersion(title: String, tag: String): String =
    Regex("""^NavSTR (\d+\.\d+(?:\.\d+)?)(?![\d.])""").find(title)?.groupValues?.get(1) ?: tag.removePrefix("v")

/**
 * The app's release tags out of a tag-refs listing, as run number to tag, newest run first. The
 * tag is kept as GitHub names it, so a release is fetched by its real tag and a new version line
 * (`v0.5.<run>`) needs no change here. A run that appears under two lines keeps the higher one.
 */
fun appReleaseTags(refs: List<String>): List<Pair<Int, String>> =
    refs.mapNotNull { ref ->
        val m = RUN_TAG.find(ref.removePrefix("refs/tags/")) ?: return@mapNotNull null
        Triple(m.groupValues[2].toIntOrNull() ?: return@mapNotNull null, m.groupValues[1].toIntOrNull() ?: 0, m.value)
    }
        .sortedWith(compareByDescending<Triple<Int, Int, String>> { it.first }.thenByDescending { it.second })
        .distinctBy { it.first }
        .map { it.first to it.third }

/** The tags of a tag-refs listing that are versions, `v1.10` before `v1.9.2`. Each is newer than
 *  every [appReleaseTags] of the same repository. */
fun versionTags(refs: List<String>): List<String> =
    refs.mapNotNull { VERSION_TAG.find(it.removePrefix("refs/tags/")) }
        .sortedWith(compareByDescending<MatchResult> { it.number(1) }.thenByDescending { it.number(2) }.thenByDescending { it.number(3) })
        .map { it.value }

private fun MatchResult.number(group: Int): Int = groupValues[group].toIntOrNull() ?: 0

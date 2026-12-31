package app.vela.update

import app.vela.core.config.VelaLinks
import org.json.JSONArray
import org.json.JSONObject

/**
 * Which release [SelfUpdater.check] offers on each channel, with GitHub behind [get] (a URL to its
 * body, throwing on any failure) so a test can stand in for it. One instance per check: each list
 * and release is asked for at most once.
 *
 * Three repositories answer. The main one ([VelaLinks.api]) holds the stables, and the nightlies
 * and the `canary` release cut before they moved out. The nightly repository
 * ([VelaLinks.apiNightly]) holds every nightly as a full release, the newest marked Latest. The
 * canary repository ([VelaLinks.apiCanary]) holds the one `canary` release. Tags in those two point
 * at their own commits, so a release's commit is the `commit:` line of its notes ([commitOf]).
 *
 * - Stable: the main repository's `releases/latest`.
 * - Nightly: the higher of the nightly repository's `releases/latest` and the main repository's
 *   (a stable is a promoted nightly, so normally the nightly). While the nightly repository has no
 *   release, the newest app tag in the main repository that has one, nightly or stable, as before.
 * - Canary: the higher of the two `canary` releases (the main one stops moving once the move is
 *   done), or the nightly in its place when that is newer and holds canary's commit ([canaryPick]).
 *
 * The releases list is never fetched: the data releases in the main repository carry about 450
 * assets each. Tags come from `git/matching-refs/tags/v` and releases one tag at a time.
 *
 * A tag is `v0.<minor>.<run>`, or the version alone, `v1.2`, with the run in the notes ([releaseCode]).
 */
internal class UpdateCheck(
    private val get: (String) -> String,
    private val abis: List<String>,
    private val log: (String) -> Unit = {},
) {
    private fun json(url: String): JSONObject? = runCatching { JSONObject(get(url)) }.getOrNull()

    fun releaseToInfo(o: JSONObject): SelfUpdater.UpdateInfo? {
        if (o.optBoolean("draft")) return null
        val tag = o.optString("tag_name")
        val code = releaseCode(tag, o.optString("body")) ?: return null
        val apk = pickApk(o.optJSONArray("assets") ?: return null) ?: return null
        return SelfUpdater.UpdateInfo(
            releaseVersion(o.optString("name"), tag), code, apk.getString("browser_download_url"), apk.optLong("size"),
            notesOf(o), ApkCheck.digestOf(apk.optString("digest")), commitOf(o),
        )
    }

    /** The release asset for this phone's chip type, else the all-in-one APK. */
    private fun pickApk(assets: JSONArray): JSONObject? {
        val all = (0 until assets.length()).map { assets.getJSONObject(it) }
        val name = ApkChoice.pick(all.map { it.getString("name") }, abis) ?: return null
        return all.first { it.getString("name") == name }
    }

    private fun refsAt(api: (String) -> String): List<String> = runCatching {
        val arr = JSONArray(get(api("/git/matching-refs/tags/v")))
        (0 until arr.length()).map { arr.getJSONObject(it).optString("ref") }
    }.getOrDefault(emptyList())

    private val mainRefs: List<String> by lazy { refsAt(VelaLinks::api) }
    private val nightlyRefs: List<String> by lazy { refsAt(VelaLinks::apiNightly) }

    /** The tags in [refs] of the releases that can be newer than legacy code [current], newest
     *  first. A version tag does not say its code, so its release is asked. */
    private fun tagsAfter(refs: List<String>, current: Int): List<String> =
        versionTags(refs) + appReleaseTags(refs).filter { (run, _) -> 2000 + run > current }.map { it.second }

    private val mainLatest: SelfUpdater.UpdateInfo? by lazy { json(VelaLinks.api("/releases/latest"))?.let(::releaseToInfo) }

    /** The rolling canary release at [api]: the tag is always "canary", so the version comes from
     *  the versionName/versionCode lines CI writes into its notes each push. */
    private fun canaryAt(api: (String) -> String): SelfUpdater.UpdateInfo? = runCatching {
        val o = json(api("/releases/tags/canary")) ?: return null
        if (o.optBoolean("draft")) return null
        val body = notesOf(o)
        val code = Regex("""versionCode:\s*(\d+)""").find(body)?.groupValues?.get(1)?.toIntOrNull()?.let(::legacyCode) ?: return null
        val name = Regex("""versionName:\s*(\S+)""").find(body)?.groupValues?.get(1) ?: "canary"
        val apk = pickApk(o.getJSONArray("assets")) ?: return null
        SelfUpdater.UpdateInfo(name, code, apk.getString("browser_download_url"), apk.optLong("size"), body, ApkCheck.digestOf(apk.optString("digest")), commitOf(o))
    }.getOrNull()

    fun canaryInfo(): SelfUpdater.UpdateInfo? =
        listOfNotNull(canaryAt(VelaLinks::apiCanary), canaryAt(VelaLinks::api)).maxByOrNull { it.versionCode }

    /** Whether [nightlyInfo] came from the nightly repository, which decides where its notes'
     *  history is read. */
    private var nightlyFromRepo = false

    val nightlyInfo: SelfUpdater.UpdateInfo? by lazy {
        val fromRepo = json(VelaLinks.apiNightly("/releases/latest"))?.let(::releaseToInfo)
        if (fromRepo != null) {
            nightlyFromRepo = true
            val stable = mainLatest
            if (stable != null && stable.versionCode > fromRepo.versionCode) { nightlyFromRepo = false; stable } else fromRepo
        } else {
            // Before the nightly repository has a release: the newest app tag here that has a
            // published one (a nightly, or a stable that was a nightly).
            tagsAfter(mainRefs, 0).take(3).firstNotNullOfOrNull { tag -> json(VelaLinks.api("/releases/tags/$tag"))?.let(::releaseToInfo) }
        }
    }

    /** Does the nightly built from [nightlyCommit] hold [canaryCommit]? Asked of the main
     *  repository, where both commits live. Compared with the nightly as base, a canary it holds is
     *  "behind" or "identical". Page 2 of one commit per page leaves out the file list: about 10 KB
     *  either way, where page 1 of a canary ahead of main carried its whole diff (450 KB measured). */
    fun nightlyHolds(nightlyCommit: String, canaryCommit: String): Boolean? =
        json(VelaLinks.api("/compare/$nightlyCommit...$canaryCommit?per_page=1&page=2"))
            ?.let { compareHolds(it.optString("status")) }
            .also { log("nightly ${nightlyCommit.take(9)} holds canary ${canaryCommit.take(9)}: $it") }

    /** The release offered on [channel] to a build at legacy code [current], with the notes of the
     *  releases in between, or null. Throws when the stable channel's one request fails, and when
     *  its release cannot be read: a phone that says "latest version" there would never be told of
     *  another one. */
    fun pick(channel: String, current: Int): SelfUpdater.UpdateInfo? {
        val candidate = when (channel) {
            SelfUpdater.CHANNEL_CANARY -> canaryPick(canaryInfo(), nightlyInfo, ::nightlyHolds)
            SelfUpdater.CHANNEL_NIGHTLY -> nightlyInfo
            else -> JSONObject(get(VelaLinks.api("/releases/latest"))).let { releaseToInfo(it) ?: error("cannot read release ${it.optString("tag_name")}") }
        }
        val picked = candidate?.takeIf { it.versionCode > current } ?: return null
        // Canary's rolling release carries its own list already.
        if (channel == SelfUpdater.CHANNEL_CANARY) return picked
        // Every release between the one installed and the one offered, newest first (issue #330),
        // one small fetch each, capped so a phone many releases behind does not spend its API
        // allowance. A failure falls back to the single release's notes.
        val history = runCatching {
            val nightlyRepo = channel == SelfUpdater.CHANNEL_NIGHTLY && nightlyFromRepo
            val refs = if (nightlyRepo) nightlyRefs else mainRefs
            val api: (String) -> String = if (nightlyRepo) VelaLinks::apiNightly else VelaLinks::api
            tagsAfter(refs, current).asSequence()
                .filter { tag -> releaseCode(tag, "").let { it == null || it <= picked.versionCode } }
                .take(SelfUpdater.HISTORY_MAX_RELEASES)
                .mapNotNull { tag -> json(api("/releases/tags/$tag")) }
                // A version tag's release says its code only now: the first one this phone has ends the list.
                .takeWhile { o -> releaseCode(o.optString("tag_name"), o.optString("body")).let { it == null || it > current } }
                .filterNot { it.optBoolean("draft") }
                // Here, stables and the nightlies cut before the move are told apart by the flag.
                // Every release in the nightly repository is a nightly.
                .filter { nightlyRepo || it.optBoolean("prerelease") == (channel != SelfUpdater.CHANNEL_STABLE) }
                .mapNotNull { o -> releaseToInfo(o)?.let { it to it.notes } }
                .toList()
        }.getOrDefault(emptyList())
        return picked.copy(notes = cumulativeNotes(history, current, picked))
    }
}

/** A release's commit in the main repository: the `commit: <sha>` line of its notes, which every
 *  release in the nightly and canary repositories carries (their tags point at their own
 *  commits), else its `target_commitish` when that is a full SHA (CI creates every release in the
 *  main repository on the commit it was built from). */
internal fun commitOf(release: JSONObject): String? =
    COMMIT_LINE.find(release.optString("body"))?.groupValues?.get(1)
        ?: release.optString("target_commitish").takeIf { SHA.matches(it) }

/** A release's notes as people read them: without the `commit:` and `build:` lines, which are for
 *  the updater. */
internal fun notesOf(release: JSONObject): String =
    release.optString("body").replace(COMMIT_LINE, "").replace(BUILD_LINE, "").trimEnd()

private val SHA = Regex("^[0-9a-f]{40}$")
private val COMMIT_LINE = Regex("""(?m)^commit:[ \t]*([0-9a-f]{40})[ \t\r]*$""")

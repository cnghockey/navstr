package app.vela.ui

import app.vela.core.config.VelaLinks
import app.vela.core.data.FuelGbStore

/** Where NavSTR itself lives. The map files, the speed limits and the remote settings still come from the base app's addresses. */
internal object NavStr {
    const val REPO = "https://github.com/cnghockey/navstr"
    const val NEW_ISSUE = "$REPO/issues/new/choose"

    /** Donations to NavSTR. The app gets an invoice from the address itself; [TIP_PAGE] is its web page. */
    const val TIP_ADDRESS = "sats4ai@blink.sv"
    const val TIP_PAGE = "https://pay.blink.sv/sats4ai"

    /** Shows a shared trip ([TripSharing]). Its source is web/trip in this repository. */
    const val TRIP_PAGE = "https://cnghockey.github.io/navstr/trip/"

    private const val DOCS = "$REPO/blob/navstr/docs/navstr"

    /** For [VelaLinks.own]. [releases]: the API address of the repository this build updates from. */
    fun links(releases: String): Map<String, String> = mapOf(
        VelaLinks.API to releases,
        VelaLinks.API_NIGHTLY to releases,
        VelaLinks.API_CANARY to releases,
        VelaLinks.REPO to REPO,
        VelaLinks.PRIVACY to "$DOCS/PRIVACY.md",
        VelaLinks.KEEP_UPDATING_GUIDE to "$DOCS/keep-updating.md",
        VelaLinks.ANDROID_AUTO_GUIDE to "$DOCS/android-auto.md",
        VelaLinks.DONATE to TIP_PAGE,
        // Made from this repository's own list, so a price written there needs no new version of the app.
        VelaLinks.TOLLS_MANIFEST to "${FuelGbStore.OPEN_DATA_URL}/tolls-manifest.json",
    )
}

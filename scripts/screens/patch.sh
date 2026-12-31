#!/usr/bin/env bash
# Makes the checked-out app one for the picture kit: it asks this machine only, and shows what a test phone does not have.
set -e
# Ask the relay on this machine, and no other.
f=core/src/main/java/app/vela/core/nostr/NostrRelays.kt
sed -i -E 's#listOf\("wss://[^)]*\)#listOf("ws://127.0.0.1:7777", "ws://127.0.0.1:7778")#; s#DEFAULT \+ "wss://[^"]*"#DEFAULT#' $f
if grep -n '"wss://' $f; then exit 1; fi
grep -n 'val DEFAULT\|val PROFILE' $f
# Show a zap wallet that isn't there. Its library runs on arm64 phones only, and no sats belong in a picture kit. With kit_wallet set, the
# screens see one.
f=app/src/main/java/app/vela/wallet/ZapWallet.kt
sed -i 's#^    val supported: Boolean get() = .*#    val supported: Boolean get() = true#; s#^        backedUp.value = on.value .. p.getBoolean(KEY_BACKED_UP, false)$#&\n        if (p.getBoolean("kit_wallet", false)) { on.value = true; balance.value = 187; backedUp.value = true; address.value = "npub1" + "q".repeat(58) + "@npub.cash" }#' $f
[ $(grep -c 'kit_wallet\|supported: Boolean get() = true' $f) = 2 ]
# Ask the releases on this machine (github.py).
f=app/src/main/java/app/vela/VelaApp.kt
sed -i 's#"https://api.github.com/repos/cnghockey/"#"http://127.0.0.1:7790/repos/cnghockey/"#' $f
[ $(grep -c '127.0.0.1:7790' $f) = 1 ]
# Tor reads one more file at its start. The part "slow" makes it wait there.
f=app/src/main/java/app/vela/net/TorLink.kt
sed -i 's#^        ReducedConnectionPadding 1$#&\n        ${if (java.io.File("/data/data/app.vela.dev/app_TorService/slow").exists()) "%include /data/data/app.vela.dev/app_TorService/slow" else ""}#' $f
[ $(grep -c 'app_TorService/slow' $f) = 1 ]
# Ask this machine for the gas prices of France and Quebec too (github.py). An older app has none.
f=core/src/main/java/app/vela/core/data/FuelGbStore.kt
if grep -q OPEN_DATA_URL $f; then sed -i 's#"https://cnghockey.github.io/road-data"#"http://127.0.0.1:7790/road-data"#' $f; [ $(grep -c '127.0.0.1:7790' $f) = 1 ]; fi

# Keep NavSTR updating

Google is adding a check to Android called developer verification. On phones with Google's verifier, Android refuses to install or update an app whose developer has not given an identity to Google, unless you turned on a setting. NavSTR is not registered with Google. This page shows how to turn the setting on.

## Who it affects

- **Most phones sold with Google Play** get the check. NavSTR shows a notice once on a phone that has Google's verifier.
- **GrapheneOS and LineageOS** ship without it, so nothing changes there. Settings > Update > Keep NavSTR updating is then gray and says that there is nothing to do.
- **An install from a computer with adb** is never checked.

## When it starts

- From January 2027, installs from the app stores that take part are checked worldwide. Then, country by country, every way to install is checked by March 2027.
- Google has moved these dates before.

An app that is already on the phone keeps running. With the setting off, an update fails and the old version stays.

## Turn on the setting

You do this once per phone: a few minutes, then a wait of one day. The names of the screens can differ a little from phone to phone.

1. Turn on Developer options: open Settings, then About phone, and tap Build number seven times. On some phones, Build number is under Software information.
2. In Developer options, turn on "Allow apps from unverified developers".
3. Android asks you to confirm that nobody is telling you to do this, for example on a call. Confirm, then restart the phone.
4. Wait 24 hours. This wait happens only once. Then confirm with your screen lock, and choose how long the setting stays on: 7 days, or always.
5. From then on, an install or an update of NavSTR shows a warning about an unverified developer. Tap "Install anyway".

Settings > Update > Keep NavSTR updating has a button that opens Developer options, or the About phone page while they are off. No shortcut opens the setting itself.

## If an update did not install

NavSTR downloads the update and hands it to Android's installer. If it is not installed the next time you open the app, NavSTR says "The update didn't install" and links here. It can't tell an update that Android blocked from one that you canceled.

Obtainium hands updates to the same installer, so the same setting covers it.

## What NavSTR checks

NavSTR looks for Google's verifier (`com.google.android.verifier`) on the phone, to decide whether to show the notice. That stays on the phone. Android does not let an app read whether the setting is on.

## Google's own pages

- [Android developer verification](https://developer.android.com/developer-verification), for developers
- [Google's help page](https://support.google.com/android/answer/17065026), for phone users

*Based on the guide of [Vela Maps](../keep-updating.md), the app NavSTR is made from.*

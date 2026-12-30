# NavSTR on Android Auto

NavSTR has the car screens of Vela Maps, the app it is made from: search, routes with live traffic, and turn-by-turn directions on the car's screen. The hard part is to make Android Auto list it, because Google hides navigation apps that don't come from the Play Store.

**We have not tested NavSTR in a car on Android Auto yet.** The steps below come from drivers who use the base app. If you try, [tell us what happened](https://github.com/cnghockey/navstr/issues/new/choose).

## First, the setting

1. Open the Android Auto settings on the phone (Settings, Connected devices, Android Auto).
2. Scroll to the bottom and tap **Version** ten times. This unlocks the developer settings.
3. Open the three-dot menu, then **Developer settings**, and turn on **Unknown sources**.
4. Connect to the car again. NavSTR should be under **Customize vehicle launcher**.

## If NavSTR is still not there

On many phones the setting is not enough: Android Auto also asks the Play Store who installed the app. Drivers of the base app got past this with King Installer or Shizuku, which record the Play Store as the installer.

⚠ An update from inside the app removes that record. NavSTR then offers the update as a file, so you can install it with the same tool. Settings > Update shows who installed the app.

## GrapheneOS and other phones without Google

Android Auto lists only apps from the Play Store there. [Gearslip](https://github.com/twinksoftware/Gearslip) and [AARE](https://github.com/prototux/AARE), free apps made by other people, can put a map on the car's screen without Android Auto.

## The full story

[Android Auto for Vela Maps](../ANDROID-AUTO.md) has the list of cars that work, how to take a log, and why Google's check behaves this way. What it says about Vela is also true for NavSTR.

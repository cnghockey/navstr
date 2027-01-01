**NavSTR 1.0.6. The news, in short.**

- **"What's new" is a short list.** Tap "Read more" for the details, like these. The update card on the map does the same.
- **Tolls with no barrier, low-emission zones and radars in France stay fresh without an update.** Once a week, if you or a route are in or near France, NavSTR looks for a newer list. It is one small file for the whole country, so nobody learns where you drive. A new toll road with no barrier reaches your phone that way too. With no network, NavSTR uses the list it has.
- **The A-30 bridge costs $4.50 from February 1.** NavSTR has the 2027 price. From now on, a new price of the A-25, the A-30 or the 407 ETR reaches your phone within a day or two, without an update.

What came before is in the [list of versions](https://github.com/cnghockey/navstr/releases).

Coming from Vela Test? NavSTR is its new name. It installs over it and keeps your settings, your wallet, your offline maps and your voices.

NavSTR is based on [Vela Maps](https://github.com/PimpinPumpkin/Vela), with extra features. It is **not an official Vela release** and is not made or checked by Vela's author. Please do not report problems with this build there.

Added to Vela's `canary` version:

- When you drive from or to your saved Home or Work, Google gets a street 250 to 750 m away in its place, always the same one, and your phone works out the last streets with its own map. Your phone needs the roads of your region for this: NavSTR offers the download, about 80 MB for Quebec. Without them, an open router gets the real place. Not covered: public transit, shared bikes, and an address that you type in the normal search box. [All the details](https://github.com/cnghockey/navstr/blob/v1.0.3/docs/navstr/PRIVACY.md).
- Google can be asked through [Tor](https://www.torproject.org). It is inside the app: no other app, no account, nothing to pay. Only what NavSTR asks Google uses it. Google still sees the search or the trip, but not your IP. Most answers took 1 to 2.5 seconds in our test, some 10 or more. When Tor isn't connected, a card says so and stays: "Reconnect", or "Go on without Tor".
- "Go around?" On a route without Google's traffic, NavSTR asks when an official notice says that a road ahead is closed. You decide, because some roads are "closed" on paper for years while cars drive past the notice every day.
- During a drive: controls for the music, video or podcast app that is playing, with its speed and 30-second jumps. It works with any app that has controls in the phone's notifications. Android asks you to give NavSTR notification access for this.
- A test for tunnels, off by default: "Listen for tunnel beacons", in Settings > Navigation. NavSTR only counts the Bluetooth beacons it hears. It keeps no beacon number and no place.
- A "Drive extras" page introduces the experimental features: road reports, the zap wallet and the media controls. It is the last step of a new install.
- A Home chip on the map. One tap opens the routes home.
- Distances in meters count down in round steps.
- Alerts for road works, closures and incidents ahead, from the agencies that run the roads. When you start a drive, NavSTR downloads the files of every area your route crosses, and asks again while you drive.
  - Canada: Quebec's autoroutes and numbered routes, Ontario's highways, Montreal, Quebec City, Ottawa, Toronto and British Columbia.
  - United States: the New York Thruway, Delaware, Florida, Idaho, Indiana, Iowa, Kansas, Kentucky, Maine, Maryland, Minnesota, Mississippi, Missouri, New Hampshire, North Dakota, South Dakota, Vermont, Washington and Wisconsin.
  - Europe: the German motorways and the French state's national roads.
  - New York State's other roads, such as I-87 north of Albany, with a free login that the state gives on request.
- Ontario's data contains information licensed under the [Open Government Licence - Ontario](https://www.ontario.ca/page/open-government-licence-ontario).
- Alerts for Quebec's photo radar sites, off until you turn them on.
- Speed cameras and police reports follow the law of the place. In France, NavSTR says "Danger zone" for the next 2 or 4 kilometers and never gives the spot. In Germany, Switzerland, Liechtenstein, Cyprus, North Macedonia and Kuwait it says nothing and shows no camera.
- Toll prices around New York, beside those Vela already has for Highway 407 and for the A-25 and A-30 bridges. The MTA plans an increase in 2027, so its prices stop after February 28, 2027 until an update brings the new ones. When a price depends on it, NavSTR asks once if you have an E-ZPass or a transponder. "Toll at least" means that the route also uses a toll road with no price in NavSTR yet, such as the New Jersey Turnpike.
- A search along your route can leave out places that add too many minutes.
- Road reports from other drivers on Nostr, the same ones Roadstr and Roadbeacon show. During a drive, NavSTR shows the reports on your route as pins and announces each one, then asks if it is still there after you pass it. A Report button sends your own. A report you send is public and shows exactly where you were, so none is sent near your saved Home or Work. Turn it off in Settings.
- Zap a road report you confirm: a few sats go to the driver who made it. One zap per report, at most 20 a day.
- Optional and experimental: a zap wallet in the app, with no signup. It pays your zaps and receives the zaps for your own reports. Add sats from any Lightning wallet, and take them out to any Lightning address, in Settings > Road reports and zaps. **It is an ecash (Cashu) wallet: a mint, a service run by other people, holds the sats, not your phone.** If the mint closes or cheats, the sats are lost, so keep only small change in it, and write down its 12 words. It runs on arm64 phones only.
- You can use your own wallet instead, through Nostr Wallet Connect. A phone that already has one connected stays on it.
- The Lightning address that receives your zaps is public, and anyone can link it to every report this phone sends. The zap wallet publishes its own when you have none. You can remove it, or publish another one, in the same settings.

This app contains Tor, packed for Android by the [Guardian Project](https://github.com/guardianproject/tor-android). NavSTR is not made or endorsed by the Tor Project.

The source code is this release's tag. License: GPL-3.0.

build: 48

# What NavSTR's own features send, and to whom

The base app's requests are in [PRIVACY.md](../../PRIVACY.md). This page lists what NavSTR adds. NavSTR has no server of its own that sees your trips.

| Feature | Who gets what |
|---|---|
| **Driving from or to your saved Home or Work** | No server gets that place, if the roads of your region are on the phone. Google and routing.openstreetmap.de, an open router, get another point: a street 250 to 750 m away, picked at random once and then always the same. The phone works out the last streets itself. Without those roads, the open router is asked for the last streets, and it gets the real place. More below |
| **Google, through Tor** (asked at the first start; Settings > What Google gets) | Google gets the same searches and trips, but from the address of a Tor computer. Your internet provider sees that the phone uses Tor, and not what for. The first Tor computer sees your address and not what you ask. The last one sees that somebody asks Google, and not who. More below |
| **Hearing road reports** (Settings > Road reports) | Four public Nostr relays (relay.damus.io, nos.lol, relay.primal.net, offchain.pub) are asked for the reports in the squares of about 20 by 40 km along your route, every 5 minutes during a drive. They see your IP and those squares |
| **Sending a report, or answering "Still there?"** | The same relays, and everyone who reads them: the kind of report, the exact place, the time, and a key that your phone made. All reports from your phone carry the same key. Nothing is sent around your saved Home or Work: not within 1 km of the other point (see the first row), so the empty circle on the map doesn't have your home in its middle |
| **After a report expires** | NavSTR asks the relays to delete it, the next time the app opens. A relay can refuse. At the same time it asks them for the answers other drivers gave to your reports |
| **"Your report helped"** | For a day after you send a report, the same relays are asked if other drivers confirmed or zapped it: when you open the app and at the end of a drive. They see your IP next to the key of your reports, as they do when you send one. If a zap went to your own Lightning address, its provider is asked for the key that signs its receipts |
| **Share my trip** (only when you tap it during a drive) | **The person with the link:** where you are every 20 seconds, the line ahead, the arrival time and the name of the place you go to. Within 1 km of the other point for your Home or Work (see the first row) they get the arrival time only. If you go there, they don't get its name, its place or the distance left either. **The app you send the link with** carries the key too, so pick one you trust. **The relays** get a locked text that they can't read, your IP, and a key made for this trip only. They keep the last text and no trail. It is replaced when the trip ends, and it expires after an hour. **You** see in how many browsers the page was opened, and not by whom: each browser sends back a locked note, with a random name it made for this trip, and the page says so. The relays can count those notes, and they expire after an hour too. **Who opens the page** shows their IP to GitHub, where the page is, to the relays, and to OpenFreeMap, which draws the map and so sees the area they look at |
| **Your badges** | Nobody. They are counted on your phone, and no list of drivers exists anywhere. A badge leaves the phone only when you share it, as a picture with no name, date or place on it |
| **"Satoshi, last 7 days"** (when you open Settings > Road reports) | The same relays are asked for all road reports of the week, with no place in the question. They see your IP |
| **Receiving zaps** | Your Lightning address becomes public, linked to the key of your reports. It goes to the relays above and to nostr.oxtr.dev. Remove it in the same settings |
| **Sending a zap** | The relays (to find the driver's address), the service behind that Lightning address, and your wallet. A zap can be public. The same goes for "Zap yourself", the test in the settings |
| **The wallet in the app** (optional: there is none until you create it) | The mint that holds the sats (mint.minibits.cash unless you change it) and npub.cash, which keeps zaps for you while the app is closed |
| **A donation to NavSTR** (only when you ask for one) | blink.sv, which makes the invoice: the amount and your IP. The dollars beside sats come with the app, so no price service is asked |
| **Your own wallet** | The relay that your Nostr Wallet Connect text names |
| **Road works and closures** | The road agencies whose area your route crosses, when you start. British Columbia's also when you look at a route there, for its icy roads. NavSTR downloads whole-area files, so your position is not in the request. The files of Ontario, Montreal, Georgia, Omaha and Austin come from copies on GitHub Pages. About once a day GitHub also sends the list of all places that NavSTR knows, a few KB, the same for everyone |
| **"Add my area"** (Settings > Navigation) | **Test the link:** the address you pasted is asked from your phone, as your browser would, and sees your IP. If it is a web page, NavSTR also tries the links on it that look like road data. **Use it:** that address is asked again on your drives there. The link stays on this phone and is not in its backup. **Suggest it to everyone** (only when you tap Send): the name of the place and the link become public, on four Nostr relays and then on GitHub. They are signed with a key made for that one note, so nothing ties them to you or to your reports. The relays see your IP. A link with a key in it can't be suggested |
| **Gas prices in France and Quebec** (when a gas station there is on your screen) | GitHub sends one file with every station of the country or the province, at most every 3 hours. It sees your IP, never which station |
| **Tolls with no barrier, low-emission zones and radars in France** | GitHub sends one file with the lists of the whole country, at most once a week, and only if you or a route are in or near France. It sees your IP, never where you drive. The app comes with a copy, so it works without that. A toll you drove through is kept on your phone until you say it is paid, and not in your phone's backup. "Pay" opens the site of the motorway in your browser, and that site sees what you type there |
| **My vehicle** (Settings > Driving) | Nobody. The type, the fuel and the sticker stay on your phone, and in its backup like your other settings |
| **"Something wrong?"** (only when you tap Send) | The people who make NavSTR get what is on your screen at that moment: the kind of error, your words, the time, the version and the language, and the place unless you turn that off. Near your Home or Work it starts off. It is encrypted, with a key made for that note alone, so two notes can't be tied together. Four public relays carry it and see your IP |
| **"Go around?"** at a closed road | When you tap "Go around": valhalla1.openstreetmap.de, an open router, gets the start, stops and end of the trip (the other point for your Home or Work), and the part of the road to leave out. Then the way around is asked for like any other route |
| **Places that take bitcoin** (the Bitcoin button) | BTC Map (api.btcmap.org) sends its whole list, every place in the world, the first time you ask. After that it sends what changed, once a week at most. It sees your IP and that you use NavSTR, never where you are or what you look for: the phone searches the list itself. If you open one of the places, NavSTR looks up its Google page, as for any place |
| **Media controls** | Nobody. NavSTR reads the player's title and state on the phone |
| **Listen for tunnel beacons** (a test, off by default) | Nobody. The phone listens to Bluetooth during a drive and keeps counts for the last ten drives: how many beacons, how many tunnels, how many other devices. No beacon's number, no device's address, no place |
| **Send a log** (Settings > More > Logs and tests) | Only when you tap it: how long searches and requests took, and the tunnel beacon counts, encrypted for the people who make NavSTR. No words, places or addresses, unless you turned on "Share diagnostics" (off by default). Then your recent searches, routes and destinations go too, with positions rounded to about 1 km, what your wallet said about your last zaps, and which road reports you heard and how you answered, without their place. The app says which of the two it is before you send. "Redact places in exports" takes the words and places out |

## Home and Work

There is nothing to switch on. Save a place as Home or Work, and from then on:

- **A drive from or to it** goes to Google and to the open router with the other point in its place. You keep Google's traffic for the trip, except on the last few streets. The phone finds those by itself.
- **Near it** (within 1 km of the other point), Google does not get your position: not in a route, not in a check during the drive, not in a search.
- **On foot or by bicycle** from or to it, the phone finds the way alone. No server is asked.
- **A pin on it** is looked up on your phone only.

The phone needs the roads of your region for this. NavSTR offers the download when you save the place (about 80 MB for Quebec). If you say no, Google still gets only the other point, but the open router gets the real place for the last streets.

**How to set it:** stand there, or pick it on the map. An address you type while you set Home or Work is looked up on your phone only. An address you type in the normal search box goes to Google, so don't look for your home there.

This is what others can still learn:

- Your IP, unless you turn on Tor (next part). It gives your provider and often your city.
- The address of your home, when you type it in the normal search box, or when you searched for it or put a pin on it before you saved it. Opening the page of a place next door comes close to it.
- The part of the map you look at, when you turn on the traffic layer, zoom in far on the satellite map, or open Street View.
- That the same phone often drives to the same street near your home.
- **Public transit and shared bikes:** Transitous, the open trip planner, gets the real place. It needs it to find your stop.

"No Google" (Settings > What Google gets) stops what Google gets. Transitous is still asked.

## Tor: your IP

NavSTR asks once: "Turn on Tor for NavSTR?" You can change the answer in Settings > What Google gets. What NavSTR asks Google then goes through [Tor](https://www.torproject.org), a free network that passes a request along three computers so that the last one doesn't know who asked. There is nothing else to install, no account and nothing to pay.

- **Only Google.** The map, the open routers, the road agencies and the road reports are asked as before. They see your IP.
- **Never directly.** While Tor isn't connected, NavSTR doesn't ask Google. Search and routes then use open map data, without Google's traffic. A card says so and stays until Tor is back, with two choices: "Reconnect", or "Go on without Tor". Only the second one lets Google see your IP, and only until your trip ends or you leave NavSTR.
- **A little slower.** Most answers took 1 to 2.5 seconds in our test, some 10 or more. About one path in 30 was refused by Google. NavSTR then tries another one.
- **Google still sees what you ask,** and ties your requests together for as long as one Google session lasts. That is a setting on the same page.
- **It doesn't cover** what Android itself sends to Google, or a link you open in your browser.

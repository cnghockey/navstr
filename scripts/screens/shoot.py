"""Takes the pictures of the README on an emulator: the real app, a simulated drive, sample reports (relay.py), a sample podcast."""
import os, re, subprocess, sys, time
PKG, OUT = "app.vela.dev", "screens-out"
os.makedirs(OUT, exist_ok=True)
T0 = time.time()
part = os.environ.get("PART", "all")
# The walk through the settings is long: "look-b" takes the second half of the pages, "look" the first.
HALF, part = ("b", part[:-2]) if part.startswith("look") and part.endswith("-b") else ("a", part)
NIGHT = part in ("night", "look-night", "v2-night", "d3-night", "avoid-night")

def adb(*a, out=False, ok=True):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=90)
    if out: return r.stdout
    t = (r.stdout + r.stderr).decode(errors="replace").strip()
    if not ok or r.returncode: print("  adb", " ".join(a)[:90], "->", t[:200])
    return t
def sh(c, **k): return adb("shell", c, **k)
def shot(name):
    with open(f"{OUT}/{name}.png", "wb") as f: f.write(adb("exec-out", "screencap", "-p", out=True))
    print(f"[{time.time()-T0:5.0f}s] {name}", flush=True)
def dev(cmd, arg=None):
    q = lambda s: "'" + s.replace("'", "'\\''") + "'"
    t = sh(f"am broadcast -a app.vela.DEV -p {PKG} --es cmd {q(cmd)}" + (f" --es arg {q(arg)}" if arg else ""))
    m = re.search(r'data="(.*)"', t, re.S)
    print("  dev", cmd, "->", (m[1] if m else t)[:160], flush=True)
    return m[1] if m else ""
def nodes():
    # A dump that fails must not leave the list of an earlier screen behind.
    sh("rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml")
    x = sh("cat /sdcard/u.xml") if "u.xml" in sh("ls /sdcard/u.xml 2>/dev/null; true") else ""
    return [(m[0], [int(v) for v in re.findall(r"\d+", re.search(r'bounds="([^"]*)"', m[0])[1])]) for m in re.finditer(r"<node[^>]*>", x)]
def find(label):
    for n, b in nodes():
        for k in ("text", "content-desc"):
            m = re.search(rf'\b{k}="([^"]*)"', n)
            if m and re.fullmatch(label, m[1]): return (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
def tap(label, tries=4):
    for _ in range(tries):
        p = find(label)
        if p: sh(f"input tap {p[0]} {p[1]}"); return p
        clear(); time.sleep(2)
    print("  not on the screen:", label, "| there is:", [re.search(r'text="([^"]*)"', n)[1] for n, _ in nodes() if 'text=""' not in n][:25])
def clear():
    """The test phone's own launcher can stop answering, and its pop-up would cover the pictures."""
    for _ in range(5):
        if not find(".*isn.t responding"): return
        p = find("Close app") or find("Wait")
        if p: sh(f"input tap {p[0]} {p[1]}")
        time.sleep(2)
FAILS = []
def must(ok, what):
    """A part that measured nothing, or measured the wrong thing, may not pass."""
    if not ok: FAILS.append(what); print("  FAILED:", what, flush=True)
class Long(int): pass
def prefs(name, **kv):
    row = lambda k, v: (f'<boolean name="{k}" value="{str(v).lower()}" />' if isinstance(v, bool) else
                        f'<long name="{k}" value="{v}" />' if isinstance(v, Long) else
                        f'<int name="{k}" value="{v}" />' if isinstance(v, int) else f'<string name="{k}">{v}</string>')
    xml = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n" + "\n".join(row(k, v) for k, v in kv.items()) + "\n</map>\n"
    open("p.xml", "w").write(xml)
    d = f"/data/data/{PKG}/shared_prefs"
    adb("push", "p.xml", f"/data/local/tmp/{name}.xml")
    sh(f"mkdir -p {d}; cp /data/local/tmp/{name}.xml {d}/{name}.xml; u=$(stat -c %u /data/data/{PKG}); chown -R $u:$u {d}; chmod 771 {d}; chmod 660 {d}/{name}.xml; restorecon -R {d}")
def start(wait=12):
    sh(f"am start -n {PKG}/app.vela.MainActivity"); time.sleep(wait)
def stop(): sh(f"am force-stop {PKG}"); time.sleep(1)
def front():
    """Is the app on the screen? A picture of the phone's own home screen must never pass for one of the app."""
    return PKG in sh("dumpsys activity activities | grep -m1 -i resumedActivity")
def setup(**kv):
    """The first-start answers and the settings, written while no process of the app can hold the old ones."""
    # Android starts an allowed media listener again after every stop, and that process would keep the old settings.
    sh(f"cmd notification disallow_listener {PKG}/app.vela.media.MediaListener")
    stop(); prefs("vela_onboarding", **STEPS); prefs("vela_settings", **kv)
    pid = sh(f"pidof {PKG}; true")
    if pid: print("  the app came back while its settings were written, process", pid, flush=True)
    sh(f"cmd notification allow_listener {PKG}/app.vela.media.MediaListener")
    return bool(pid)

adb("root"); adb("wait-for-device"); time.sleep(3)
adb("reverse", "tcp:7777", "tcp:7777"); adb("reverse", "tcp:7778", "tcp:7778"); adb("reverse", "tcp:7790", "tcp:7790")
for apk in sys.argv[1:]: print(apk, adb("install", "-r", "-g", apk))
sh(f"settings put global hide_error_dialogs 1; settings put global sysui_demo_allowed 1; settings put system screen_off_timeout 1800000; cmd uimode night {"yes" if NIGHT else "no"}")
for c in ("enter", f"clock -e hhmm {'2121' if NIGHT else '0921'}", "network -e mobile hide", "battery -e level 86 -e plugged false", "notifications -e visible false"):
    sh(f"am broadcast -a com.android.systemui.demo -e command {c}")
# demoSends: a simulated drive sends no road report without it (the relay here is this machine's own).
sh(f"setprop debug.vela.tune.devCommands 1; setprop debug.vela.tune.demoSends 1; setprop debug.vela.tune.demoClock {1281 if NIGHT else 561}")

def words(loc):
    """The app's own words in English or French, by name: NavSTR's files win over Vela's."""
    w = {}
    for d in ("values", "values-fr") if loc.startswith("fr") else ("values",):
        for src in ("main", "navstr"):
            if src == "main" and d == "values-fr": w.update({k: v for k, v in raw(src, d).items() if k not in own})
            else:
                r = raw(src, d); w.update(r)
                if src == "navstr" and d == "values": own = set(r)
    return w
def raw(src, d):
    s = open(f"app/src/{src}/res/{d}/strings.xml", encoding="utf-8").read()
    if src == "main": s = re.sub(r"Vela(?=s?(?![A-Za-zÀ-ÿ]))", "NavSTR", s.replace("Vela Maps", "NavSTR")) # as the build does
    return {k: v.replace("\\'", "'").replace('\\"', '"').replace("&gt;", ">").replace("&amp;", "&") for k, v in re.findall(r'<string name="(\w+)"[^>]*>([^<]*)<', s)}
def esc(words):
    """Words as a pattern for the screen's own listing, which may write an apostrophe as a code."""
    return re.escape(words).replace("'", "(?:'|&apos;|&#39;)").replace('"', '(?:"|&quot;)') if "&" not in words else re.escape(words).replace("&", "&(?:amp;)?")
def seek(label, tries=9):
    """Scrolls down until the words are well on the screen."""
    for _ in range(tries):
        p = find(label)
        if p and p[1] < 2150: return p
        sh("input swipe 540 1700 540 1050 350"); time.sleep(1.2)
    return find(label)
def settings_page(w, section, fold=None):
    """From the map to a page of the settings, and to a line in it, opened."""
    if not tap(esc(w["settings_title"])): return False
    time.sleep(2.5); label = esc(w[section])
    if not seek(label): print("  no page", w[section]); return False
    tap(label); time.sleep(2.5)
    if fold:
        label = esc(w[fold])
        if not seek(label): print("  no line", w[fold]); return False
        tap(label); time.sleep(1.5)
    return True

STEPS = dict(welcome_done=True, location_prompt_done=True, notif_prompt_done=True, voice_prompt_done=True, donate_prompt_done=True, car_prompt_done=True, drive_extras_2_done=True)
SET = dict(road_reports_on=True, media_controls=True, demo_drive=True, self_update_check=False)

if part in ("all", "tor"):
    setup(**SET); start(15); shot("tor-question"); stop()
    # The first start, page by page.
    w = words("en-US"); STEPS["welcome_done"] = False; setup(self_update_check=False); STEPS["welcome_done"] = True; start(12); shot("first-1")
    tap(esc(w["welcome_get_started"])); time.sleep(2); shot("first-2")
    if seek(esc(w["welcome_google_customize"]), tries=4): tap(esc(w["welcome_google_customize"])); time.sleep(2); shot("first-3"); sh("input keyevent 4"); time.sleep(1.5)
    for i in (4, 5, 6):
        if not seek(esc(w["welcome_continue"]), tries=5): break
        tap(esc(w["welcome_continue"])); time.sleep(2.5); shot(f"first-{i}")
    stop()

SET.update(google_via_tor=False, road_zap_sats=1000 if part.startswith("amount") else 21, road_zap_wallet_label="relay.example", road_zap_payer=True)

if part.startswith(("slow", "flip", "kill")):
    # A Tor that opens its control socket late: it reads one more file at its start (patch.sh), here a pipe that the test fills after some seconds.
    # "Reconnect" is tapped before and after that. slow-old-13 is NavSTR 1.0.1, slow-new-0 a start that is not slow.
    # flip-... turns Tor off and on 12 times after that, and says when the app closed. A "t" at the end: with a tap on "Reconnect" first.
    # kill-new-0 ends Tor's process, crashes it and freezes it, twice each: the app must stay open and Tor must come back.
    flip = not part.startswith("slow"); most = 3 if not flip else 1 if part.endswith("-t") else 0
    secs = int(part.split("-")[2]); w = words("en-US"); d = f"/data/data/{PKG}/app_TorService"; pipe = f"{d}/slow"
    texts = lambda: [m for n, _ in nodes() for m in re.findall(r' (?:text|content-desc)="([^"]+)"', n)]
    def said():
        """What Tor's library and TorLink wrote since the last look, with the seconds since the start."""
        global SEEN
        for l in sh("logcat -d -v epoch -s VelaTor:* TorService:*").splitlines()[SEEN:]:
            SEEN += 1; m = re.match(r"\s*([\d.]+)\s+\d+\s+\d+ (\w) (\S+)\s*: (.*)", l)
            if m: print(f"     {float(m[1]) - BEGAN:6.1f}s {m[3]}: {m[4][:150]}", flush=True)
    setup(**{**SET, "google_via_tor": True}); sh(f"u=$(stat -c %u /data/data/{PKG}); mkdir -p {d}; rm -f {pipe}; " + (f"mkfifo {pipe}" if secs else f"echo '#' > {pipe}") + f"; chown -R $u:$u {d}; chmod 711 {d}; restorecon -R {d}; logcat -c")
    # Tor reads it twice: to check the settings, and to start.
    feed = subprocess.Popen(["adb", "shell", f"echo '#' > {pipe}; sleep {secs}; while true; do echo '#' > {pipe}; sleep 0.3; done"]) if secs else None
    SEEN, BEGAN = 0, float(sh("date +%s.%N")); at = lambda: float(sh("date +%s.%N")) - BEGAN
    start(4); dev("sim", "38.5449,-121.7405"); time.sleep(1); dev("route", "38.5766,-121.4932")
    taps, shots, back = 0, 0, None
    again = f"{esc(w['tor_card_again'])}|{esc(w.get('tor_card_again_now', 'Reconnecting'))}"
    while at() < (100 if secs else 45):
        p = find(again); t = [x for x in texts() if re.search("Tor|Reconnect|Google", x)]
        print(f"  [{at():5.1f}s] card {bool(p)} {t}", flush=True); said()
        if p and shots < 12: shots += 1; shot(f"{part}-{shots:02d}")
        if p and taps < most and at() > (secs + 4 if flip else 0, 25, 60)[taps]:
            taps += 1; sh(f"input tap {p[0]} {p[1]}"); time.sleep(0.4); shot(f"{part}-tap-{taps}"); print(f"  [{at():5.1f}s] tapped Reconnect", flush=True)
        if not p and secs and shots and back is None: back = at(); shot(f"{part}-back")
        if back and at() - back > 12 or flip and not p and at() > 30: break
        time.sleep(1.5)
    said(); print(f"  the card was gone after {back}", flush=True)
    pid = lambda: sh(f"pidof {PKG}; true"); tor = lambda: sh(f"pidof {PKG}:tor; true")
    print(f"  the app's process {pid()}, Tor's {tor()}", flush=True)
    if part.startswith("kill"):
        def connected(): return sum("connected after" in l for l in sh("logcat -d -s VelaTor:*").splitlines())
        was, failed = pid(), 0
        for how, most in (("9", 30), ("SEGV", 30), ("STOP", 110)) * 2:
            old, before, from_ = tor(), connected(), at(); print(f"  [{from_:5.1f}s] kill -{how} {old}: {sh(f'kill -{how} {old} 2>&1; true')}", flush=True)
            while connected() == before and at() - from_ < most: time.sleep(0.5)
            took, ok = at() - from_, connected() > before and tor() not in ("", old) and pid() == was and front()
            failed += not ok; said(); print(f"  [{at():5.1f}s] {'back' if ok else 'FAILED'} after {took:.1f} s: Tor's process {old} -> {tor()}, the app's {was} -> {pid()}", flush=True); was = pid()
            time.sleep(5)
        shot(f"{part}-end"); print(f"  {failed} of 6 failed", flush=True)
    elif flip:
        def page():
            for _ in range(4):
                clear()
                if find(esc(w["settings_title"])): break
                sh("input keyevent 4"); time.sleep(1.5)
            ok = settings_page(w, "set_google_gets"); return ok and find(esc(w["set_google_direct"])), find(esc(w["set_google_tor"]))
        off, on = page(); was, died = pid(), 0; print(f"  [{at():5.1f}s] the page: {off} {on}, process {was}", flush=True)
        for n in range(12):
            for name, spot, wait in (("off", off, 3 if n % 2 else 5), ("on", on, 6 if n % 3 else 9)):
                if not spot: continue
                sh(f"input tap {spot[0]} {spot[1]}"); time.sleep(wait); now = pid(); said(); print(f"  [{at():5.1f}s] {n} {name}: Tor's process {tor() or 'none'}", flush=True)
                if now != was or not front():
                    died += 1; print(f"  [{at():5.1f}s] CLOSED at round {n} {name}: process {was} is now {now}", flush=True); shot(f"{part}-closed-{died}")
                    stop(); start(8); off, on = page(); was = pid(); break
        shot(f"{part}-end"); print(f"  the app closed {died} times in 12 rounds", flush=True)
    if "-new-" in part and not flip:
        # The setting off ends Tor, and on starts it again: with our own connection too.
        for _ in range(3):
            if find(esc(w["settings_title"])): break
            sh("input keyevent 4"); time.sleep(1.5)
        print("  page", settings_page(w, "set_google_gets"))
        for name, way in (("off", "set_google_direct"), ("on", "set_google_tor")):
            tap(esc(w[way])); time.sleep(9); print(f"  [{at():5.1f}s] Tor {name}: {[x for x in texts() if 'Tor' in x][:4]}"); said(); shot(f"{part}-{name}")
    print("  the log:"); [print("    ", l) for l in sh(f"cat /data/data/{PKG}/files/net_times.txt").splitlines() if " tor" in l]
    if feed: feed.kill()
    stop()

if part == "works-tor":
    # Montreal's road works on a real drive there, with Google asked through Tor: the city's own address leads to Google's storage.
    fix = lambda m, v: adb("emu", "geo", "fix", "-73.5800", f"{45.5300 - m / 111320:.6f}", "20", "9", f"{v * 1.94384:.1f}")
    w = words("en-US"); setup(**{**SET, "demo_drive": False, "google_via_tor": True, "google_free": False}); fix(0, 0); start(15); fix(0, 0); time.sleep(3); dev("route", "45.5088,-73.5540")
    for _ in range(20):
        fix(0, 0); time.sleep(3)
        if find(esc(w["place_start"])): break
    clear(); shot(f"{part}-routes"); print("  start:", dev("start")); t0 = time.time(); seen = []
    while time.time() - t0 < 120 and not seen:
        fix((time.time() - t0) * 5, 5); time.sleep(1); seen = re.findall(r"VelaRoadEvents: .*", sh("logcat -d -s VelaRoadEvents:I"))
    shot(f"{part}-drive"); print(f"  RESULT {part} after {time.time()-t0:.0f} s:", seen, flush=True)
    must(seen, "the drive never asked for road works"); must(not re.search("montreal", seen[0].split("missed:")[-1]) and not seen[0].startswith("VelaRoadEvents: 0 on route from 0"), "Montreal's file was missed"); stop()

if part.startswith(("bc-", "us-", "ca-")):
    # British Columbia with today's own reports. winter: the route card from Vancouver to Kamloops, then a drive that starts 2.5 km before
    # the first icy stretch on that road. cams: two speed cameras in Kelowna that OpenStreetMap does not have.
    # us-georgia, us-arizona, ca-alberta, ca-nova-scotia-fr: a drive that starts 2.5 km before a work zone that the state or the province lists today.
    import json, math, urllib.request
    get = lambda u: json.load(urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": "NavSTR/1.0"}), timeout=60))
    loc = "fr-CA" if part.endswith("-fr") else "en-US"; w = words(loc); log = lambda tag: sh(f"logcat -d -s {tag}:I")
    def trip(a, b, **kv):
        # Google Play services restart once in the first minutes of a new test phone, and Android then closes the app with them
        # ("depends on provider ... FontsProvider"). That is a fault of its own, not the one tested here: say it, and go again.
        for k in (1, 2, 3):
            setup(**dict(SET, **kv)); prefs("vela_units", imperial=False); sh(f"cmd locale set-app-locales {PKG} --locales {loc}"); sh("logcat -c")
            start(15); dev("sim", a); time.sleep(6); dev("route", b); time.sleep(15)
            for _ in range(15):
                if find(esc(w["place_start"])) or not front(): break
                time.sleep(4)
            clear(); time.sleep(8)
            if front(): return
            print(f"  THE APP WAS CLOSED, try {k}:", sh(f"logcat -d -b events -s am_kill | grep {PKG} | tail -1; true").strip()[:260], flush=True)
    def await_log(tag, text, most=150):
        t0 = time.time()
        while time.time() - t0 < most:
            hit = [l for l in log(tag).splitlines() if re.search(text, l)]
            if hit: return hit[-1]
            time.sleep(0.7)
    KAMLOOPS = "50.6745,-120.3273"
    if part.startswith("bc-winter"):
        line = get("https://router.project-osrm.org/route/v1/driving/-123.1207,49.2827;-120.3273,50.6745?overview=full&geometries=geojson")["routes"][0]["geometry"]["coordinates"]
        far = lambda p, q: math.hypot((p[1] - q[1]) * 111320, (p[0] - q[0]) * 111320 * math.cos(math.radians(p[1])))
        cum = [0]
        for p, q in zip(line, line[1:]): cum.append(cum[-1] + far(p, q))
        icy = []
        for e in get("https://api.open511.gov.bc.ca/events?format=json&limit=500&event_type=ROAD_CONDITION")["events"]:
            if not re.search("lippery|ompact snow|lush|lack ice|inter driving", e["description"].split(" between ")[0]) or e["geography"]["type"] != "LineString": continue
            near = [min(range(len(line)), key=lambda i: far(line[i], c)) for c in e["geography"]["coordinates"][::max(1, len(e["geography"]["coordinates"]) // 12)]]
            on = [cum[i] for i, c in zip(near, e["geography"]["coordinates"][::max(1, len(e["geography"]["coordinates"]) // 12)]) if far(line[i], c) < 150]
            if len(on) > 0.8 * len(near) and max(on) - min(on) > 3000: icy.append((min(on), max(on), e["description"][:120]))
        icy.sort(); print("  icy on the way:", [(round(a / 1000), round(b / 1000), d) for a, b, d in icy]); must(icy, "no icy road on the way today: nothing to test")
        trip("49.2827,-123.1207", KAMLOOPS); shot(f"{part}-route"); said = [m for n, _ in nodes() for m in re.findall(r'text="([^"]*)"', n.replace("\u00a0", " ")) if re.search(esc(w["route_slippery"]).replace("%1$s", ".*").replace(r"%1\$s", ".*"), m)]
        print("  the card says:", said); must(said, "the route card says nothing about the ice")
        first = next((a for k, (a, b, _) in enumerate(icy) if all(a - y > 8000 for x, y, _ in icy[:k])), icy[0][0]) if icy else 0
        at = line[max(i for i in range(len(line)) if cum[i] <= first - 2500)] if icy else line[0]
        trip(f"{at[1]:.5f},{at[0]:.5f}", KAMLOOPS); print("  start:", dev("start"))
        hit = await_log("VelaRoadEvents", "alert SLIPPERY"); [(shot(f"{part}-drive{k}"), time.sleep(1)) for k in (1, 2, 3)]; print(f"  RESULT {part}:", hit, "|", [l.split("VelaRoadEvents: ")[-1] for l in log("VelaRoadEvents").splitlines()]); must(hit, "the drive never warned of the ice")
        fog = await_log("VelaRoadEvents", "alert POOR_VISIBILITY", 25)
        if fog: shot(f"{part}-fog")
    elif part.startswith(("us-", "ca-")):
        name, url, a, b, road, way = {
            "us-georgia": ("Savannah", "https://cnghockey.github.io/road-data/georgia.json", (-84.3880, 33.7490), (-81.0998, 32.0809), "I-16", "eastbound"),
            "us-arizona": ("Tucson", "https://wzdxapi.aztech.org/construction", (-112.0740, 33.4484), (-110.9747, 32.2226), "I-10", "eastbound"),
            "ca-alberta": ("Calgary", "https://511.alberta.ca/api/wzdx", (-113.4938, 53.5461), (-114.0719, 51.0447), "HWY-2", "southbound"),
            "ca-nova-scotia-fr": ("Bridgewater", "https://511.novascotia.ca/api/wzdx", (-63.5752, 44.6488), (-64.5188, 44.3786), "HWY-103", "westbound"),
        }[part]
        says = (lambda x, t: re.search("lane closure|one lane|reduced speed|speed re", t, re.I)) if part.startswith("ca-") else (lambda x, t: x["vehicle_impact"] != "all-lanes-open" and not re.search("closed|ramp", t, re.I))
        line = get(f"https://router.project-osrm.org/route/v1/driving/{a[0]},{a[1]};{b[0]},{b[1]}?overview=full&geometries=geojson")["routes"][0]["geometry"]["coordinates"]
        far = lambda p, q: math.hypot((p[1] - q[1]) * 111320, (p[0] - q[0]) * 111320 * math.cos(math.radians(p[1])))
        cum = [0]
        for p, q in zip(line, line[1:]): cum.append(cum[-1] + far(p, q))
        now = time.strftime("%Y-%m-%dT%H:%M", time.gmtime(time.time())); works = []
        for e in get(url)["features"]:
            c, x = e["properties"]["core_details"], e["properties"]; text = c.get("description") or ""
            if road not in (c["road_names"] or []) or c["direction"] != way or not says(x, text): continue
            if not x["start_date"][:16] < now < x["end_date"][:16]: continue
            at = [min(range(len(line)), key=lambda i: far(line[i], q)) for q in e["geometry"]["coordinates"]]
            if all(far(line[i], q) < 450 for i, q in zip(at, e["geometry"]["coordinates"])) and min(cum[i] for i in at) > 5000: works.append((min(cum[i] for i in at), max(cum[i] for i in at), text[:140]))
        works.sort(); print("  works on the way:", [(round(m / 1000), round(n / 1000), t) for m, n, t in works]); must(works, "no work zone on the way today: nothing to test")
        first = next((m for k, (m, n, _) in enumerate(works) if all(m - y > 4000 for _, y, _ in works[:k])), 0) if works else 0
        # Between two corners of the line: on a straight road they are kilometers apart.
        goal = max(0, first - 2500); i = max(i for i in range(len(line) - 1) if cum[i] <= goal); t = (goal - cum[i]) / max(1, cum[i + 1] - cum[i])
        at = [line[i][k] + t * (line[i + 1][k] - line[i][k]) for k in (0, 1)]
        trip(f"{at[1]:.5f},{at[0]:.5f}", f"{b[1]},{b[0]}"); print("  start:", dev("start"))
        hit = await_log("VelaRoadEvents", "alert WORK", 240); [(shot(f"{part}-drive{k}"), time.sleep(1)) for k in (1, 2, 3)]; print(f"  RESULT {part}:", hit, "|", [l.split("VelaRoadEvents: ")[-1] for l in log("VelaRoadEvents").splitlines()]); must(hit, f"the drive to {name} never told of the works")
    else:
        trip("49.8819,-119.4563", "49.8935,-119.3930", speed_cameras_on=True, speed_cam_warn=True); shot(f"{part}-route"); print("  start:", dev("start"))
        hit = await_log("VelaSpeedCam", "warning 1 of"); [(shot(f"{part}-drive{k}"), time.sleep(1)) for k in (1, 2, 3)]; print(f"  RESULT {part}:", hit, "|", [l.split("VelaSpeedCam: ")[-1] for l in log("VelaSpeedCam").splitlines()]); must(hit, "no camera warning in Kelowna")
    dev("end"); stop(); sh(f"cmd locale set-app-locales {PKG} --locales en-US")

if part in ("area", "area-fr", "area-list"):
    # area-list: only the drive in Spain, on a phone that has Spain from the list of the day and added nothing itself.
    # Settings > Navigation > Add my area, with the real links: Saskatchewan from its page for drivers, a page that says no, a page with no data, a file that cannot be
    # read yet, and Spain, with a drive there that starts 2.5 km before works of the hour. The suggestion goes to the relay here.
    import json, math, urllib.request
    fr = part == "area-fr"; loc = "fr-CA" if fr else "en-US"; w = words(loc); t_ = "-fr" if fr else ""; D = f"/data/data/{PKG}"
    get = lambda u: json.load(urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": "NavSTR/1.0"}), timeout=60))
    texts = lambda: [m.replace("&#10;", " ").replace("\u00a0", " ").replace("&apos;", "'") for n, _ in nodes() for m in re.findall(r' (?:text|content-desc)="([^"]+)"', n)][:60]
    def look(name): shot(name + t_); r = texts(); print("   ", r, flush=True); return " | ".join(r)
    def top(): [sh("input swipe 540 900 540 1900 200") for _ in range(6)]; time.sleep(1)
    def write(label, text):
        # Android drops a key that is over 10 s old, and every key of one "input text" has the time of the first: in pieces, then.
        if not tap(esc(w[label])): return
        for _ in range(12):
            held = next((m[1] for n, _ in nodes() if "EditText" in n and 'focused="true"' in n for m in [re.search(r' text="([^"]*)"', n)] if m), "")
            if held in ("", "https://", w[label], w.get("area_name_example", "")): break
            sh("input keyevent 123; input keyevent" + " 67" * 12); time.sleep(1)
        for i in range(0, len(text), 10):
            sh("input text '" + text[i:i + 10].replace(" ", "%s") + "'"); t0 = time.time()
            while time.time() - t0 < 12 and not any(text[:i + 10].strip() in m for m in texts()): time.sleep(0.5)
        print("  typed in full:", text in texts(), text, flush=True); sh("input keyevent 4"); time.sleep(1)
    def test(name, link, most=90):
        """Writes the two fields and waits for the answer: the time it took, or None."""
        top(); write("area_name", name); write("area_link", link); t0 = time.time(); tap(esc(w["area_test"]))
        done = "|".join(esc(w[k]) for k in ("area_works", "area_not_link", "area_no_answer", "area_refused", "area_too_big", "area_page", "area_other_format", "area_empty"))
        while time.time() - t0 < most:
            if find(done): return round(time.time() - t0)
            time.sleep(1)
    def page(): return settings_page(w, "settings_navigation", "settings_add_area")
    setup(**SET); sh(f"cmd locale set-app-locales {PKG} --locales {loc}"); start(20); clear()
    if part == "area-list":
        for _ in range(30):
            listed = sh(f"cat {D}/files/road_places.json; true")
            if "nap.dgt.es" in listed: break
            time.sleep(2)
        print("  the list of the day:", listed[:30], "Spain:", "nap.dgt.es" in listed, "| added by hand:", sh(f"ls {D}/no_backup/; true").split()); must("nap.dgt.es" in listed, "the list of the day has no Spain"); stop()
    else:
        print("  page:", page()); time.sleep(3); r = look("area-1-page"); must(w["area_intro"][:40] in r, "the page did not open")
        print("  the list of the day:", sh(f"ls -l {D}/files/road_places.json; head -c 200 {D}/files/road_places.json"))
        # Nevada's page turns away the computers of a data center, and this is one. Saskatchewan's does not.
        print("  Nevada, s:", test("Nevada, USA", "www.nvroads.com")); r = look("area-6-refused"); must(w["area_refused"][:25] in r or w["area_works"] in r, "a page that says no is not told as one")
        print("  Saskatchewan, s:", test("Saskatchewan, Canada", "hotline.gov.sk.ca")); r = look("area-2-found"); must(w["area_works"] in r, "Saskatchewan's page gave no file")
        p = seek(esc(w["area_use"])); tap(esc(w["area_use"])); time.sleep(2); top(); r = look("area-3-mine"); kept = sh(f"cat {D}/no_backup/my_areas.json"); print("  kept:", kept); must("hotline.gov.sk.ca/api/wzdx" in kept, "Saskatchewan was not kept")
        seek(esc(w["area_suggest"])); tap(esc(w["area_suggest"])); time.sleep(2); look("area-4-ask"); tap(esc(w["wrong_send"])); time.sleep(1.5); shot("area-5-sent" + t_); time.sleep(5); r = look("area-5-after"); must(w["area_suggested"] in r, "the page does not say that it was suggested")
        notes = [json.loads(l) for l in open("/tmp/trip.jsonl")] if os.path.exists("/tmp/trip.jsonl") else []
        notes = [e for e in notes if ["t", "navstr-place"] in e["tags"]]; print("  the note:", notes[:1], len(notes)); must(notes and json.loads(notes[0]["content"])["link"] == "https://hotline.gov.sk.ca/api/wzdx", "no note reached the relay")
        print("  a page, s:", test("Test", "example.com")); r = look("area-6-page"); must(w["area_page"][:30] in r, "a page with no data is not told as one")
        print("  a grid, s:", test("Flanders, Belgium", "https://www.verkeerscentrum.be/uitwisseling/datex2v3")); r = look("area-6-grid"); must(w["area_form"] in r, "a file that cannot be read has no way to GitHub")
        for i in (1, 2, 3): sh("input swipe 540 1900 540 700 400"); time.sleep(1.2); look(f"area-7-more{i}")
    if fr: stop()
    else:
        if part == "area": print("  Spain, s:", test("Spain", "https://nap.dgt.es/datex2/v3/dgt/SituationPublication/datex2_v37.xml")); r = look("area-8-big"); must(w["area_works"] in r, "Spain's file was not read")
        if part == "area": seek(esc(w["area_use"])); tap(esc(w["area_use"])); time.sleep(2); top(); look("area-9-two"); stop()
        # Spain takes works out of its file within the hour: they are picked from the file of this moment, with a reader that is not the app's.
        import spain
        raw = urllib.request.urlopen(urllib.request.Request("https://nap.dgt.es/datex2/v3/dgt/SituationPublication/datex2_v37.xml", headers={"User-Agent": "NavSTR/1.0"}), timeout=60).read()
        there = spain.spain(get, raw); must(there, "no works on these roads in Spain now: nothing to test"); to, line, cum, works = there
        print("  the drive has to tell of:", works[0], flush=True)
        goal = works[0][0] - 2500; i = max(i for i in range(len(line) - 1) if cum[i] <= goal); t = (goal - cum[i]) / max(1, cum[i + 1] - cum[i])
        at = [line[i][k] + t * (line[i + 1][k] - line[i][k]) for k in (0, 1)]
        for k in (1, 2, 3):
            start(15); sh("logcat -c"); dev("sim", f"{at[1]:.5f},{at[0]:.5f}"); time.sleep(6); dev("route", f"{to[1]},{to[0]}"); time.sleep(30); clear(); shot(f"{part}-drive-route")
            if front(): break
            print(f"  THE APP WAS CLOSED, try {k}:", sh(f"logcat -d -b events -s am_kill | grep {PKG} | tail -1; true").strip()[:260], flush=True)
        print("  start:", dev("start")); t0, hit = time.time(), []
        while time.time() - t0 < 200 and not hit: hit = [l for l in sh("logcat -d -s VelaRoadEvents:I").splitlines() if re.search("alert (WORK|CLOSURE|INCIDENT)", l)]; time.sleep(0.7)
        for k in (1, 2, 3): shot(f"{part}-drive{k}"); time.sleep(1)
        print(f"  RESULT {part}:", hit, "|", [l.split("VelaRoadEvents: ")[-1] for l in sh("logcat -d -s VelaRoadEvents:I").splitlines()]); must(hit, "the drive in Spain never told of the works"); dev("end"); stop()
    sh(f"cmd locale set-app-locales {PKG} --locales en-US")

if part.startswith(("data", "leave")):
    # Leaves Wi-Fi in the middle of a download and counts what comes over mobile data after that. data-old-... is NavSTR 1.0.2, the
    # control: it has to show the hole. region: one region, left in its third file. all: every state, left in the first file. ask: the
    # question. update: a new version of the app. area: a saved area. auto: the updates that nobody asked for. voice: a voice, the model
    # for voice search, and the voice of the first start.
    what, w = part.split("-")[2], words("en-US")
    D = f"/data/data/{PKG}"
    texts = lambda: [m.replace("&#10;", " ") for n, _ in nodes() for m in re.findall(r' (?:text|content-desc)="([^"]+)"', n)][:45]
    host = lambda c: (lambda r: (r.stdout + r.stderr).strip())(subprocess.run(c, shell=True, capture_output=True, text=True))
    def net():
        """Bytes received so far over Wi-Fi, and over mobile data."""
        rx = {m[1]: int(m[2]) for m in re.finditer(r"^\s*(\w+):\s*(\d+)", sh("cat /proc/net/dev"), re.M)}
        return rx.get("wlan0", 0), sum(v for k, v in rx.items() if re.match(r"eth\d|radio\d|rmnet", k))
    APPS = dict((m[2], m[1]) for m in re.finditer(r"package:(\S+) uid:(\d+)", sh("cmd package list packages -U")))
    def uids(name=""):
        """MB received by each app so far, over mobile data and over Wi-Fi: Android's own count, which knows who asked."""
        sh("dumpsys netstats --poll"); t, got, key = sh("dumpsys netstats detail"), {}, None
        if name: open(f"{OUT}/netstats-{name}.txt", "w").write(t[:3_000_000])
        for l in t.splitlines():
            m = re.search(r"ident=\[\{type=(\d+).*\buid=(-?\d+) set=\w+ tag=(\w+)", l)
            if m: key = (APPS.get(m[2], m[2]), "mobile" if m[1] == "0" else "Wi-Fi") if m[3] == "0x0" else None
            elif "ident=" in l or "stats:" in l: key = None
            elif key and (m := re.search(r"\brb=(\d+)", l)): got[key] = got.get(key, 0) + int(m[1]) / 1e6
        return got
    def who(before, tag):
        now = uids(); d = sorted(((round(v - before.get(k, 0), 1), *k) for k, v in now.items()), reverse=True)
        own = {n: next((v for v, a, w in d if a == PKG and w == n), 0) for n in ("mobile", "Wi-Fi")}
        print(f"  WHO {part} {tag}: NavSTR", own, "| others", [x for x in d if x[1] != PKG and x[0] >= 0.3][:6], flush=True); return own
    def files():
        """The map files on the phone in MB. One that is still coming ends in .tmp."""
        t = sh(f"cd {D}; for d in files files/obf files/poipacks files/places files/basemap files/overlays cache; do [ -d $d ] && find $d -maxdepth 1 -type f -size +100k -exec stat -c '%s %n' {{}} +; done; true")
        f = {l.split(" ", 1)[1].replace("files/", ""): round(int(l.split(" ", 1)[0]) / 1e6, 1) for l in t.splitlines() if re.match(r"\d+ ", l)}
        return {k: v for k, v in f.items() if not k.startswith("cache/") or "map-fonts" in k}
    def default():
        """The network in use, and whether Android calls it metered."""
        t = sh("dumpsys connectivity | grep -E 'Active default network|NetworkAgentInfo'"); m = re.search(r"Active default network: (\d+)", t)
        l = next((l for l in t.splitlines() if m and f"network{{{m[1]}}}" in l), "")
        return ("Wi-Fi" if "WIFI" in l else "mobile data" if "CELLULAR" in l or "MOBILE" in l else "none") + ("" if not l or "NOT_METERED" in l else ", metered")
    def wifi(on, wait=30):
        sh(f"svc wifi {'enable' if on else 'disable'}"); t = time.time()
        for again in (False, True):
            if again and on and not default().startswith("Wi-Fi"): sh("svc wifi disable"); time.sleep(3); sh("svc wifi enable")
            while time.time() - t < wait * (1 + again) and not default().startswith("Wi-Fi" if on else "mobile"): time.sleep(1)
        print(f"  [{time.time()-T0:5.0f}s] Wi-Fi {'on' if on else 'off'}: the phone uses {default()} after {time.time()-t:.0f} s", flush=True)
    def limit(mbit):
        """Slows this machine's downloads, so that a file takes some seconds."""
        i = host("ip route show default | awk '{print $5; exit}'"); host(f"sudo tc qdisc del dev {i} ingress; sudo iptables -D INPUT -j SLOW; sudo iptables -F SLOW; sudo iptables -X SLOW")
        speed = lambda: float(host("curl -sSL -o /dev/null -m 6 -w '%{speed_download}' https://github.com/PimpinPumpkin/Vela/releases/download/basemap-tiles/wyoming.pmtiles 2>/dev/null") or 0) / 1e6
        if mbit:
            said = host(f"sudo tc qdisc add dev {i} handle ffff: ingress && sudo tc filter add dev {i} parent ffff: protocol ip prio 1 u32 match u32 0 0 police rate {mbit}mbit burst 1m drop flowid :1"); now = speed()
            if now > mbit / 4:
                print("  tc did not slow it:", now, said[:200]); kb = mbit * 125
                said = host(f"sudo iptables -N SLOW; sudo iptables -A SLOW -p tcp --sport 443 -m hashlimit --hashlimit-above {kb}kb/s --hashlimit-burst {kb}kb --hashlimit-name slow -j DROP; sudo iptables -A INPUT -j SLOW"); now = speed()
            print(f"  downloads at {now:.1f} MB/s, asked for {mbit / 8} {said[:200]}", flush=True)
    def page(state="Wyoming", loc="en-US"):
        """From the map to the list of regions, with one name typed in its search."""
        w = words(loc)
        for _ in range(4):
            clear()
            if find(esc(w["settings_title"])): break
            sh("input keyevent 4"); time.sleep(1.5)
        if not settings_page(w, "settings_offline"): return False
        time.sleep(6); p = seek(esc(w["settings_routing_filter_placeholder"]), tries=16)
        if not p: print("  no search field:", texts()); return False
        sh(f"input tap {p[0]} {p[1]}"); time.sleep(2); sh(f"input text {state}"); time.sleep(4)
        return bool(find(esc(w["settings_download"])) or find(esc(w["settings_update_region"])))
    asked = lambda: bool("mobile_data_title" in w and find(esc(w["mobile_data_title"])))
    def leave(when, secs=45, looks=(3, 9), tag=""):
        """Waits until when(files) is true, turns Wi-Fi off, and counts the mobile data of the seconds after that."""
        t = time.time(); f = {}
        while time.time() - t < 150 and not when(f):
            f = files(); print(f"  [{time.time()-T0:5.0f}s] {default()}, {f}", flush=True); time.sleep(0.4)
        if not when(f): print("  it never came so far"); return None
        sh("svc wifi disable"); t, before, i = time.time(), net()[1], 0; print(f"  [{t-T0:5.0f}s] WI-FI OFF", flush=True)
        while time.time() - t < secs:
            at = time.time() - t; print(f"  [{time.time()-T0:5.0f}s] +{at:4.1f} s {default()}, {(net()[1]-before)/1e6:6.1f} MB over mobile data, {files()}", flush=True)
            if i < len(looks) and at >= looks[i]: i += 1; shot(f"{part}{tag}-after-{i}"); print("   ", texts(), flush=True)
            time.sleep(1)
        mb = (net()[1] - before) / 1e6
        print(f"  RESULT {part}{tag}: {mb:.1f} MB over mobile data in the {secs} s after Wi-Fi went", flush=True); return mb
    print("  interfaces:", sh("cat /proc/net/dev | awk 'NR>2{print $1,$2}'").replace("\n", " | ")); print("  phone:", default(), "|", sh("dumpsys connectivity | grep NetworkAgentInfo")[:900], flush=True)
    sh("svc wifi enable; svc data enable; logcat -c"); wifi(True)
    if what in ("region", "all"):
        setup(**SET); start(15); print("  page:", page()); shot(f"{part}-page"); limit(24)
        print("  tapped:", tap(esc(w["settings_download" if what == "region" else "settings_region_group_download"]))); time.sleep(0.5); shot(f"{part}-tapped")
        # To the map, where the app says what happened. Reading the screen here would take longer than the first file.
        for _ in range((3 if "mInputShown=true" in sh("dumpsys input_method") else 2) if what == "all" else 0): sh("input keyevent 4"); time.sleep(0.8)
        leave((lambda f: any(k.startswith("places/") and v > 3 for k, v in f.items())) if what == "region" else (lambda f: any(k.startswith("obf/") and v > 4 for k, v in f.items())))
        limit(0); shot(f"{part}-end")
        if what == "region":
            # What was left can be finished on Wi-Fi, from the row.
            wifi(True); time.sleep(3); print("  the row:", texts()); shot(f"{part}-row"); print("  update:", tap(esc(w["settings_update_region"]), tries=2)); t = time.time()
            while time.time() - t < 150 and not ("basemap/wyoming.pmtiles" in files() and not any("tmp" in k for k in files())): time.sleep(3)
            time.sleep(4); print(f"  finished on Wi-Fi after {time.time()-t:.0f} s:", files(), texts()); shot(f"{part}-finished")
        stop()
    if what == "ask":
        for loc, tag in (("en-US", ""), ("fr-CA", "-fr")):
            w = words(loc); limit(0); wifi(True); setup(**SET); sh(f"cmd locale set-app-locales {PKG} --locales {loc}"); start(15); print("  page:", page(loc=loc)); wifi(False); before = net()[1]
            tap(esc(w["settings_download"])); time.sleep(2); shot(f"{part}-question{tag}"); print("  asked:", asked(), texts(), flush=True); time.sleep(8)
            print(f"  while it asked: {(net()[1]-before)/1e6:.1f} MB, {files()}"); tap(esc(w["root_not_now"])); time.sleep(6); print("  after no:", asked(), files(), f"{(net()[1]-before)/1e6:.1f} MB", flush=True)
            tap(esc(w["settings_region_group_download"])); time.sleep(2); shot(f"{part}-all{tag}"); print("  all:", asked(), texts(), flush=True); tap(esc(w["root_not_now"])); time.sleep(2)
            if not tag:
                limit(24); tap(esc(w["settings_download"])); time.sleep(2); print("  asked:", asked()); tap(esc(w["routing_offer_download"])); before = net()[1]
                for _ in range(3): print(f"  after yes: {(net()[1]-before)/1e6:.1f} MB, {files()}", flush=True)
                shot(f"{part}-yes"); tap(esc(w["settings_cancel"])); time.sleep(3); before = net()[1]; time.sleep(8); print(f"  after Cancel: {(net()[1]-before)/1e6:.1f} MB, {files()}", flush=True)
            stop()
        sh(f"cmd locale set-app-locales {PKG} --locales en-US")
    if what == "update":
        got = lambda: sum("/file/" in l for l in open("github.txt")); install = esc(w["update_install"])
        open("/tmp/slow", "w").write("1"); setup(**{**SET, "self_update_check": True}); start(25); clear(); shot(f"{part}-card"); print("  the card on Wi-Fi:", texts(), flush=True)
        wifi(False); tap(install); time.sleep(3); shot(f"{part}-tapped"); print("  tapped on mobile data. Asked:", asked(), "| downloads started:", got(), texts(), flush=True)
        if asked():
            tap(esc(w["root_not_now"])); time.sleep(3); print("  after no, downloads started:", got())
            wifi(True); time.sleep(2); tap(install); time.sleep(5); print("  on Wi-Fi. Asked:", asked(), "| started:", got(), texts()); shot(f"{part}-wifi"); wifi(False); time.sleep(2); shot(f"{part}-stopped"); print("  after Wi-Fi went:", texts(), flush=True)
            time.sleep(14); tap(install); time.sleep(3); print("  again. Asked:", asked()); tap(esc(w["routing_offer_download"])); time.sleep(8); shot(f"{part}-yes"); print("  after yes:", got(), texts(), flush=True)
        os.remove("/tmp/slow"); stop()
    if what == "area":
        setup(**SET); start(8); dev("sim", "38.5449,-121.7405"); time.sleep(8); clear(); settings_page(w, "settings_offline"); time.sleep(3)
        tap(esc(w["settings_offline_download_viewport"])); time.sleep(10); shot(f"{part}-frame"); print("  the card:", texts()); limit(2)
        tap(esc(w["settings_download"])); time.sleep(4); shot(f"{part}-on-wifi"); print("  on Wi-Fi:", texts(), flush=True)
        leave(lambda f: True, secs=30, looks=(2, 6, 12)); limit(0); stop()
    if what == "auto":
        # A whole region first, on Wi-Fi. Then its files are called old, and the pass that nobody asked for gets them again.
        setup(**SET, diag_enabled=True); start(15); print("  page:", page()); tap(esc(w["settings_download"])); t = time.time()
        while time.time() - t < 200 and not ("basemap/wyoming.pmtiles" in files() and "true" in sh(f"[ -f '{D}/files/glyphs/Noto Sans Regular/0-255.pbf' ] && echo true; true")): time.sleep(3)
        time.sleep(10); print(f"  installed after {time.time()-t:.0f} s:", files(), texts()); shot(f"{part}-installed"); must("basemap/wyoming.pmtiles" in files(), "the region never came"); stop()
        for d in ("obf", "poipacks", "places", "basemap"): print("  ", d, sh(f"sed -i -E 's/\"wyoming\": *[0-9]+/\"wyoming\":1/' {D}/files/{d}/revs.json; chown $(stat -c %u:%u {D}) {D}/files/{d}/revs.json; restorecon {D}/files/{d}/revs.json; cat {D}/files/{d}/revs.json"))
        setup(**SET, diag_enabled=True); limit(24); start(5)
        leave(lambda f: any("tmp" in k and v > 3 for k, v in f.items()), looks=(2, 6, 12)); limit(0); shot(f"{part}-end")
        u = uids(); wifi(True); time.sleep(60); print("  60 s later, on Wi-Fi again:", files(), flush=True); own = who(u, "the rest, when Wi-Fi comes back"); must(own["Wi-Fi"] > 20 and own["mobile"] < 1, f"back on Wi-Fi it took {own}"); stop()
    if what == "voice":
        loc = "fr-CA" if part.endswith("-fr") else "en-US"; w = words(loc); num = lambda k: esc(w[k]).replace(re.escape("%1$d"), r"\d+")
        coming = lambda f: any(k.startswith("voice.download") and v > 6 for k, v in f.items()); had = lambda: sh(f"cd {D}/files; ls -d piper/* asr/* 2>/dev/null; true").split()
        def home():
            for _ in range(6):
                if find(esc(w["where_field"])): return # "Settings" is also the title of its first page
                sh("input keyevent 4"); time.sleep(1)
        def say(tag, now): print(f"  {tag}. Asked: {asked()} | {(net()[1]-now)/1e6:.1f} MB over mobile data, {files()}, on the phone: {had()}", flush=True)
        setup(**SET); sh(f"cmd locale set-app-locales {PKG} --locales {loc}"); start(15)
        for tag, page, fold, button in (("-voice", "settings_voice", None, "settings_voice_install_vela"), ("-speech", "settings_search", "set_speak", "settings_voice_search_download")):
            there = lambda: (home(), settings_page(w, page, fold), seek(num(button), tries=6))
            wifi(True); print("  page:", there()); wifi(False); now = net()[1]
            u = uids(); tap(num(button)); time.sleep(2); shot(f"{part}{tag}-question"); print("   ", texts()); time.sleep(6); say("tapped on mobile data", now); own = who(u, "while it asked")
            if "-new-" in part: must(asked(), f"no question{tag}"); must(own["mobile"] < 1 and not any(h.startswith("piper" if tag == "-voice" else "asr") for h in had()), f"mobile data while it asked{tag}")
            if not asked(): shot(f"{part}{tag}-no-question"); tap(esc(w["settings_cancel"]), tries=1); time.sleep(5); continue
            tap(esc(w["root_not_now"])); time.sleep(6); say("after no", now)
            wifi(True); u = uids(); tap(num(button)); leave(coming, secs=22, looks=(2,), tag=tag); say("on Wi-Fi, then without it", net()[1]); own = who(u, "on Wi-Fi, then without it")
            if "-new-" in part: must(own["Wi-Fi"] > 3 and own["mobile"] < 1, f"on Wi-Fi it took {own}{tag}")
            # The page says it with its button, the map with a message, for someone who comes back to it 20 seconds later.
            home(); time.sleep(1.5); shot(f"{part}{tag}-map"); print("  on the map:", texts(), flush=True)
            there(); now = net()[1]; tap(num(button)); time.sleep(2); print("  again. Asked:", asked()); tap(esc(w["routing_offer_download"])); t = time.time()
            while time.time() - t < 90 and not any(h.startswith("piper" if tag == "-voice" else "asr") for h in had()): time.sleep(3)
            time.sleep(4); say(f"after yes, {time.time()-t:.0f} s", now); shot(f"{part}{tag}-yes"); must(any(h.startswith("piper" if tag == "-voice" else "asr") for h in had()), f"not installed after a yes{tag}")
        stop()
        if "-new-" in part:
            # The first start, on mobile data: its own voice page says a size, and the question comes over it.
            sh(f"rm -rf {D}/files/piper"); STEPS["voice_prompt_done"] = False; setup(**SET); STEPS["voice_prompt_done"] = True; wifi(False); start(15); clear(); shot(f"{part}-first"); print("  first start:", texts()); now = net()[1]
            tap(esc(w["root_voice_download"])); time.sleep(3); shot(f"{part}-first-question"); print("   ", texts()); say("first start, tapped", now)
            tap(esc(w["root_not_now"])); time.sleep(6); say("after no", now); shot(f"{part}-first-no"); stop()
        sh(f"cmd locale set-app-locales {PKG} --locales en-US")
    if part.startswith("leave"):
        # A car leaves the Wi-Fi of its house on a road its route does not take, by the phone's own GPS, so that new routes are asked for all the
        # time. The signal is weak after 10 s, Wi-Fi carries nothing from 16 s on, and the phone holds on to it until 56 s, as a real one does.
        # leave-old-...: NavSTR 1.0.6, the control, which has to show the gap. -tor and -direct: how Google is asked. -open: no Google at all.
        # -stay: the Wi-Fi gets weak but works, and is never left. -none: a phone with mobile data off.
        new, AT = "-new-" in part, lambda: float(sh("date +%s.%N"))
        rule = lambda on: sh("; ".join(f"{x} -{'I' if on else 'D'} {c} {d} wlan0 -j DROP" for x in ("iptables", "ip6tables") for c, d in (("INPUT", "-i"), ("OUTPUT", "-o"))))
        fix = lambda m, v: adb("emu", "geo", "fix", "-121.7405", f"{38.5449 + m / 111320:.6f}", "20", "9", f"{v * 1.94384:.1f}")
        sh("setprop debug.vela.tune.weakWifi 50")
        setup(**{**SET, "demo_drive": False, "google_via_tor": what not in ("direct", "open"), "google_free": what == "open", "trip_recording_on": True})
        fix(0, 0); start(15); fix(0, 0); time.sleep(3); dev("route", "38.5766,-121.4932")
        for _ in range(12):
            fix(0, 0); time.sleep(3)
            if find(esc(w["place_start"])): break
        clear(); shot(f"{part}-routes")
        if what == "none": sh("svc data disable"); time.sleep(3)
        print("  start:", dev("start")); time.sleep(4); B, mark, used = AT(), {}, uids()
        todo = [(10, "weak", lambda: sh("setprop debug.vela.tune.weakWifi 80"))]
        if what != "stay": todo += [(16, "silent", lambda: rule(True)), (56, "gone", lambda: (sh("svc wifi disable"), rule(False)) if what != "none" else rule(False))]
        end = 165 if what == "stay" else 90; t0 = time.time(); shots = [13, 30, 50, 75]
        while time.time() - t0 < end:
            s = time.time() - t0; fix(s * 14, 14)
            if todo and s >= todo[0][0]: _, name, do = todo.pop(0); do(); mark[name] = AT() - B; print(f"  [{mark[name]:5.1f}s] {name}: the phone uses {default()}", flush=True)
            if shots and s >= shots[0]: shot(f"{part}-{shots.pop(0)}")
            time.sleep(0.5)
        print("  the phone uses", default()); own = who(used, "the drive"); print("  ", dev("state"))
        print("  trip:", dev("trip")); trip = sh(f"cat $(ls -t /sdcard/Android/data/{PKG}/files/dev/*.csv | head -1)"); net_log = sh(f"cat /data/data/{PKG}/files/net_times.txt")
        rows = [(float(m[2]) / 1000 - B, "drive", m[3]) for m in re.finditer(r"^(K),(\d+),(.*)$", trip, re.M)] + [(float(m[1]) / 1000 - B, "net", m[2]) for m in re.finditer(r"^(\d{13}) (.*)$", net_log, re.M)]
        for s, k, l in sorted(rows):
            if s > -25: print(f"     {s:6.1f}s {k}: {l[:170]}", flush=True)
        a, b = mark.get("silent", mark["weak"]), mark.get("gone", 1e9)
        routes = [s for s, k, l in rows if "reroute adopted" in l and a + 2 < s < b]; google = [s for s, k, l in rows if k == "net" and a + 2 < s < b and re.search(r"(cronet|okhttp) \S+ 200", l)]
        after = [s for s, k, l in rows if "reroute adopted" in l and s > b]; took = [s for s, k, l in rows if "go over mobile data" in l]
        first = lambda x: f"{min(x) - a:.1f} s" if x else "none"
        print(f"  RESULT {part}: while the phone held a dead Wi-Fi: first new route after {first(routes)} ({len(routes)}), first answer of Google after {first(google)} ({len(google)}). Mobile data taken at {took}. After it left: first new route {min(after) - b if after else -1:.1f} s later. NavSTR over mobile data: {own['mobile']} MB", flush=True)
        must(front(), "the app is not on the screen")
        if what == "stay":
            must(took and any("stays on Wi-Fi" in l for _, _, l in rows), "it did not come back to Wi-Fi after 2 minutes"); must([s for s in routes if s > took[0] + 123], "no new route after it came back")
        elif what == "none": must(not took, "it says it took mobile data that is off"); must(after, "no new route after Wi-Fi came back")
        elif new: must(took, "mobile data was not taken"); must(routes, "no new route while Wi-Fi was dead"); must(google or what == "open", "no answer of Google while Wi-Fi was dead"); must(own["mobile"] < 6, "more mobile data than the limit"); must(after, "no new route after the phone left Wi-Fi")
        else: must(not routes, "the control has no gap, so this measures nothing")
        open(f"{OUT}/{part}.txt", "w").write(net_log); sh("setprop debug.vela.tune.weakWifi 50; svc data enable"); dev("end"); stop()
        if what == "stay":
            wifi(True)
            for loc, tag in (("en-US", ""), ("fr-CA", "-fr")):
                w = words(loc); setup(**SET); sh(f"cmd locale set-app-locales {PKG} --locales {loc}"); start(14); ok = settings_page(w, "settings_navigation", "set_routes") and seek(esc(w["settings_leave_wifi"])); time.sleep(1); shot(f"leave-setting{tag}"); must(ok, "no switch in the settings " + loc); stop()
            sh(f"cmd locale set-app-locales {PKG} --locales en-US")
    if what == "home":
        # Someone comes home: a voice over mobile data with a yes, then Wi-Fi, then a second download. Not one MB of that one may be mobile data.
        num = lambda k: esc(w[k]).replace(re.escape("%1$d"), r"\d+"); had = lambda: sh(f"cd {D}/files; ls -d piper/* asr/* 2>/dev/null; true").split()
        def home():
            for _ in range(6):
                if find(esc(w["where_field"])): return
                sh("input keyevent 4"); time.sleep(1)
        def until(what, secs=90):
            t = time.time()
            while time.time() - t < secs and not any(h.startswith(what) for h in had()): time.sleep(2)
            print(f"  {what} on the phone after {time.time()-t:.0f} s: {had()}", flush=True)
        setup(**SET); start(15); clear(); wifi(False); u = uids(part); print("  page:", settings_page(w, "settings_voice")); tap(num("settings_voice_install_vela")); time.sleep(2)
        if asked(): tap(esc(w["routing_offer_download"]))
        until("piper"); who(u, "a voice, away from home")
        # The page first, then Wi-Fi, then the tap at once: Android leaves mobile data up for some 30 seconds after Wi-Fi comes.
        home(); print("  page:", settings_page(w, "settings_search", "set_speak"), seek(num("settings_voice_search_download"), tries=6)); u = uids(); wifi(True)
        tap(num("settings_voice_search_download")); time.sleep(1); print("  asked:", asked(), default()); until("asr"); own = who(u, "a speech model, at home on Wi-Fi"); shot(f"{part}-end"); must(len(had()) == 2, "a download did not come"); must("-old-" in part or own["mobile"] < 1, f"at home it took {own}"); stop()
    print("  the app's log:"); [print("    ", l[:230]) for l in sh("logcat -d -s VelaDelta:* VelaRegion:* VelaUpdate:* VelaBasemap:*").splitlines()[-60:]]

if part == "update":
    # A whole update, to a release whose tag is its version (github.py): the card, the download, Android's own question, the notes, the page.
    w = words("en-US"); texts = lambda: [re.search(r'text="([^"]+)"', n)[1] for n, _ in nodes() if re.search(r'text="[^"]+"', n)][:40]
    version = lambda: " ".join(sh(f"dumpsys package {PKG} | grep -E 'versionCode|versionName'").split())
    asked = lambda: print("  asked so far:", [l.split()[1] for l in open("github.txt") if l.startswith("asked")], flush=True)
    def page(name):
        ok = settings_page(w, "set_update"); time.sleep(1); shot(name); print(f"  {name}:", ok, texts(), flush=True)
    def ask(name):
        tap(esc(w["settings_update_check_now"])); time.sleep(6); shot(name); print(f"  {name}:", texts(), flush=True)
    sh(f"appops set {PKG} REQUEST_INSTALL_PACKAGES allow; settings put global package_verifier_enable 0; settings put global verifier_verify_adb_installs 0")
    # A release without its build line first: the app has to say that it could not check.
    open("/tmp/noline", "w").write("1"); setup(**SET); start(15); clear(); page("up-1-page"); ask("up-2-no-line"); os.remove("/tmp/noline")
    ask("up-3-offered"); stop()
    setup(**{**SET, "self_update_check": True}); print("  before:", version()); start(25); clear(); shot("up-4-card"); print("  card:", texts()); asked()
    if tap(esc(w["update_notes_show"])): time.sleep(2); shot("up-5-notes"); print("  notes:", texts(), flush=True)
    tap(esc(w["update_install"])); time.sleep(2); shot("up-6-download"); time.sleep(12); shot("up-7-android"); print("  android asks:", texts(), flush=True)
    tap("Update|Install"); time.sleep(25); shot("up-8-done"); print("  after:", version(), texts(), flush=True)
    stop(); start(20); clear(); shot("up-9-whats-new"); print("  what's new:", texts(), flush=True); asked()
    tap(esc(w["whatsnew_got_it"])); time.sleep(2); page("up-10-page"); ask("up-11-newest"); asked()
    stop()

if part in ("all", "badges"):
    # Two badges earned, the third halfway: the count the app keeps, written as the app writes it.
    setup(**SET); open("b.txt", "w").write("12;3;8;" + ",".join("%064x" % i for i in range(8)))
    d = f"/data/data/{PKG}/no_backup"; adb("push", "b.txt", "/data/local/tmp/b.txt")
    sh(f"mkdir -p {d}; cp /data/local/tmp/b.txt {d}/road_badges; u=$(stat -c %u /data/data/{PKG}); chown -R $u:$u {d}; restorecon -R {d}")
    start(15)
    if tap("Settings"):
        time.sleep(3)
        if tap("Road reports"):
            time.sleep(12); shot("badges")
            sh("input swipe 540 1700 540 900 400"); time.sleep(2); shot("badges-2")
            sh("input swipe 540 1700 540 900 400"); time.sleep(2); shot("badges-3")
            for name in ("Genesis Block", "Pizza Day"):
                if tap(name, tries=2):
                    time.sleep(5); shot("share-" + name.split()[0].lower())
                    adb("pull", f"/data/data/{PKG}/cache/export/navstr-badge.png", f"{OUT}/badge-{name.split()[0].lower()}.png", ok=False)
                    sh("input keyevent 4"); time.sleep(2)
    # The week with enough reports to show: the relay serves more once this file exists.
    open("/tmp/busy", "w").write("1"); stop(); start(15)
    if tap("Settings"):
        time.sleep(3)
        if tap("Road reports"): time.sleep(12); shot("week")
    stop()

if part in ("all", "bitcoin"):
    # The list comes from BTC Map once, as on a new phone. Then the phone answers by itself.
    texts = lambda: [re.search(r'text="([^"]+)"', n)[1] for n, _ in nodes() if re.search(r'text="[^"]+"', n)][:60]
    setup(**SET); start(15); dev("sim", "38.5785,-121.4900"); time.sleep(12); clear(); shot("btc-map")
    if tap("Bitcoin"):
        time.sleep(1); shot("btc-get"); time.sleep(25); clear(); shot("btc-list"); print("  list:", texts())
        sh("input swipe 540 1700 540 900 400"); time.sleep(2); shot("btc-list-2")
        sh("input swipe 540 1000 540 2200 300"); time.sleep(3); shot("btc-pins")
        sh("input swipe 540 1000 540 2200 300"); time.sleep(3); shot("btc-pins-2")
        sh("svc wifi disable; svc data disable"); time.sleep(5)
        if tap("Search this area", tries=2): time.sleep(4); shot("btc-no-signal")
        sh("svc wifi enable; svc data enable"); time.sleep(12)
    stop(); start(15); dev("sim", "38.5449,-121.7405"); time.sleep(5); dev("route", "38.5766,-121.4932"); time.sleep(20); clear()
    sh("input swipe 540 1700 540 700 400"); time.sleep(3); shot("btc-route"); print("  route:", texts())
    if tap("Bitcoin", tries=2): time.sleep(20); clear(); shot("btc-along"); print("  along:", texts())
    stop()

if part in ("all", "bitcoin-place"):
    texts = lambda: [re.search(r'text="([^"]+)"', n)[1] for n, _ in nodes() if re.search(r'text="[^"]+"', n)][:60]
    setup(**SET); start(15); dev("sim", "38.5785,-121.4900"); time.sleep(12); clear()
    if tap("Bitcoin"):
        t = time.time()
        while time.time() - t < 120 and not find("Goodside Coffee"): time.sleep(2)
        print(f"  the list came after {time.time() - t:.0f} s"); clear()
        if tap("Goodside Coffee"): time.sleep(20); clear(); shot("btc-place"); print("  place:", texts())
    # A plain search for the same shop: Google's own listing says it too, since the list is on the phone.
    stop(); start(15); dev("sim", "38.5785,-121.4900"); time.sleep(12); clear()
    tap("A place or an address"); time.sleep(3); sh("input text 'goodside%scoffee'"); time.sleep(12); shot("btc-typed"); sh("input keyevent 66"); time.sleep(25); clear(); shot("btc-google"); print("  google:", texts())
    stop()

PAGES = [  # each page of the settings, with the lines that open in it
    ("set_google_gets", ["set_asks", "set_asked", "settings_google_session", "settings_maps_links", "settings_clear_history"]),
    ("set_zaps", ["set_zaps_amount", "set_zaps_payer", "set_zaps_wallet_title", "set_zaps_receive", "zap_self"]),
    ("set_reports", []),
    ("settings_navigation", ["set_speed", "set_cameras", "set_ahead", "set_tolls", "set_routes", "set_turn_card", "set_drive_map", "set_phone", "set_music", "settings_link_action"]),
    ("settings_voice", ["set_voice_says", "set_voice_which", "settings_voice_library", "settings_voice_advanced"]),
    ("settings_android_auto", []),
    ("settings_map", ["set_layers", "set_buildings", "set_colors", "settings_map_names", "set_moves", "settings_start_view", "set_parking", "set_buttons"]),
    ("settings_search", ["set_place_pages", "settings_map_places", "set_results", "set_speak"]),
    ("settings_saved_places", []),
    ("settings_offline", []),
    ("settings_appearance", ["set_light", "set_letters", "settings_language", "set_units_clock"]),
    ("set_update", []),
    ("set_more", []),
]
if part == "map":
    # The shops on the map with "Open data": how long they take, on a new phone and after a restart, and that Google is not asked.
    setup(**SET)
    for turn, places in (("new", (("davis", "38.5449,-121.7405"), ("sacramento", "38.5785,-121.4900"))), ("again", (("davis", "38.5449,-121.7405"), ("lyon", "45.7600,4.8400")))):
        start(12); clear()
        for name, spot in places:
            dev("sim", spot); t = time.time()
            for wait in (4, 8, 15, 30):
                time.sleep(max(0, wait - (time.time() - t))); shot(f"map-{turn}-{name}-{wait:02d}")
        stop()
if part in ("all", "look", "look-fr", "look-night"):
    # Every page of the settings, and every line of it opened. At night the pages only.
    loc = "fr-CA" if part == "look-fr" else "en-US"; w = words(loc); tag = part[4:]
    # Not faster: on a busy test phone a swipe of 150 ms arrives as a tap, which opened the row under it.
    top = lambda: [sh("input swipe 540 700 540 2100 400") for _ in range(4)] and time.sleep(1)
    def hub():
        """The settings, from a fresh start of the app: where the walk begins, and where it goes on after it was lost."""
        stop(); start(12); clear(); dev("sim", "38.5449,-121.7405"); time.sleep(4)
        ok = tap(esc(w["settings_title"])); time.sleep(3); return ok
    setup(**SET); sh(f"cmd locale set-app-locales {PKG} --locales {loc}")
    lost = 0
    if HALF == "a":
        start(15); clear(); dev("sim", "38.5449,-121.7405"); time.sleep(8); shot("look-map" + tag)
    hub()
    if HALF == "a":
        shot("look-00-hub" + tag)
        if tap(esc(w["set_find"])):
            time.sleep(2); sh("input text " + ("zap" if tag == "-fr" else "traffic")); time.sleep(3); shot("look-00-find" + tag); sh("input keyevent 4"); time.sleep(1); sh("input keyevent 4"); time.sleep(1.5)
        sh("input swipe 540 1900 540 500 300"); time.sleep(1.5); shot("look-00-hub-2" + tag)
    for n, (page, lines) in enumerate(PAGES, 1):
        if (n <= 5) != (HALF == "a"): continue
        top(); label = esc(w[page])
        if not seek(label, tries=5):
            lost += 1; print("  LOST before", w[page], "| there is:", [re.search(r'(?:text|content-desc)="([^"]+)"', x)[1] for x, _ in nodes() if re.search(r'(?:text|content-desc)="[^"]+"', x)][:14]); shot(f"lost-{n:02d}{tag}")
            hub()
            if not seek(label): print("  NO PAGE", w[page]); continue
        tap(label); time.sleep(2.5); name = f"look-{n:02d}-{page.split('_')[1]}{tag}"; shot(name)
        if not lines or part == "look-night":
            for k in (2, 3): sh("input swipe 540 1900 540 600 350"); time.sleep(1.3); shot(f"{name}-{k}")
        for m, line in enumerate(() if part == "look-night" else lines, 1):
            label = esc(w[line])
            if not seek(label, tries=3): top()
            if not seek(label, tries=6): print("  NO LINE", w[line]); continue
            tap(label); time.sleep(1.6); shot(f"{name}-{m:02d}-{line.split('_', 1)[1]}")
            tap(label, tries=1); time.sleep(0.8)
        if page == "set_more":
            top()
            for sub in ("settings_backup_title", "settings_performance", "settings_diagnostics", "settings_about"):
                if tap(esc(w[sub]), tries=2): time.sleep(2.5); shot(f"{name}-{sub.split('_')[1]}"); sh("input keyevent 4"); time.sleep(1.5)
        sh("input keyevent 4"); time.sleep(1.5)
    print("  lost", lost, "times")
    stop(); sh(f"cmd locale set-app-locales {PKG} --locales en-US")

if part in ("v2", "v2-fr", "v2-night"):
    # The map with its panel, a place, the routes. Home and Work are two streets in Davis and Sacramento.
    loc = "fr-CA" if part == "v2-fr" else "en-US"; w = words(loc); tag = part[2:]
    texts = lambda: [re.search(r'(?:text|content-desc)="([^"]+)"', n)[1] for n, _ in nodes() if re.search(r'(?:text|content-desc)="[^"]+"', n)][:70]
    say = lambda name: esc(w[name])
    later = "Not now|Pas maintenant"
    def there(name, wait=0):
        time.sleep(wait); clear()
        if find(later): shot(name + "-asked" + tag); tap(later); time.sleep(2)
        shot(name + tag); print("   ", name, texts(), flush=True)
    def field(): return tap(say("where_field"))
    at = lambda i, n, la, ln, a: '{"id":"pin:%s","name":"%s","lat":%s,"lng":%s,"address":"%s","bare":true}' % (i, n, la, ln, a)
    def saved():
        # As in setup(): the listener's process must not hold the old, empty ones.
        sh(f"cmd notification disallow_listener {PKG}/app.vela.media.MediaListener")
        stop(); prefs("vela_shortcuts", HOME=at("h", "Home", 38.5561, -121.7302, "Pole Line Road, Davis"), WORK=at("w", "Work", 38.5803, -121.4990, "J Street, Sacramento"))
        sh(f"cmd notification allow_listener {PKG}/app.vela.media.MediaListener")
    sh(f"cmd locale set-app-locales {PKG} --locales {loc}")
    if part != "v2-fr":
        # As a phone with Tor and the wallet on starts. Home and Work are not set yet.
        setup(**dict(SET, google_via_tor=True, kit_wallet=True)); start(15); dev("sim", "38.5449,-121.7405"); there("v2-map-tor", 25)
    setup(**dict(SET, kit_wallet=True, flock_route_alert_on=True)); saved(); start(15); dev("sim", "38.5449,-121.7405"); there("v2-map", 18)
    p = find(say("where_less"))
    if p: sh(f"input swipe {p[0]} {p[1]} {p[0]} {p[1] + 700} 400"); there("v2-map-folded", 3); tap(say("where_more")); there("v2-map-again", 2)
    else: print("  NO HANDLE", texts())
    sh("input swipe 540 1000 700 700 500"); there("v2-map-panned", 3)
    if field(): there("v2-search", 3); sh("input text 'goodside%scoffee'"); there("v2-typed", 10); sh("input keyevent 4"); time.sleep(1); sh("input keyevent 4"); there("v2-back", 2)
    # The bitcoin list first, so that the place can say it.
    stop(); start(15); dev("sim", "38.5785,-121.4900"); time.sleep(12); clear()
    if tap("Bitcoin"):
        t = time.time()
        while time.time() - t < 120 and not find("Goodside Coffee"): time.sleep(2)
        there("v2-bitcoin", 2)
    stop(); start(15); dev("sim", "38.5785,-121.4900"); time.sleep(12); clear()
    if field(): time.sleep(2); sh("input text 'goodside%scoffee'"); time.sleep(8); sh("input keyevent 66"); there("v2-place", 25)
    if not find(say("place_reviews_photos")) and tap("Goodside Coffee", tries=2): there("v2-place", 15)
    sh("input swipe 540 1900 540 700 400"); there("v2-place-open", 3)
    if tap(say("place_reviews_photos"), tries=2): there("v2-place-reviews", 25)
    sh("input swipe 540 700 540 2100 400"); time.sleep(2); sh("input keyevent 4"); time.sleep(2); sh("input keyevent 4"); time.sleep(2)
    # A list of results.
    stop(); start(15); dev("sim", "38.5785,-121.4900"); time.sleep(12); clear()
    if tap(say("cat_restaurants") + "|Restaurants"): there("v2-list", 25)
    # The routes: from Davis to Sacramento, three ways.
    stop(); start(15); dev("sim", "38.5449,-121.7405"); time.sleep(8); clear()
    if tap(say("shortcut_work")): there("v2-routes-work", 25)
    stop(); start(15); dev("sim", "38.5449,-121.7405"); time.sleep(5); dev("route", "38.5766,-121.4932"); there("v2-routes", 30)
    cards = [b for n, b in nodes() if 'clickable="true"' in n and b[2] - b[0] > 900 and 110 < b[3] - b[1] < 330 and b[1] > 1100]
    print("  cards:", cards)
    if len(cards) > 2: sh(f"input tap 500 {(cards[-1][1] + cards[-1][3]) // 2}"); there("v2-routes-second", 6) # the first is the bar of modes
    if tap(say("exp_chooser_options"), tries=2): there("v2-routes-options", 3); sh("input swipe 540 1900 540 1200 400"); there("v2-routes-steps", 2)
    # Down until only the time and Start are left, by the bar of modes: a swipe above it would move the map.
    modes = say("place_mode_drive") + ".*"
    for _ in range(3):
        p = find(modes)
        if not p: break
        sh(f"input swipe {p[0]} {p[1]} {p[0]} 2250 400"); time.sleep(2)
    there("v2-routes-after", 1)
    p = find(say("place_start"))
    if p: sh(f"input swipe 300 {p[1]} 300 {p[1] - 700} 400"); time.sleep(2)
    if tap(say("place_mode_transit") + ".*", tries=2): there("v2-transit", 25)
    if tap(say("place_mode_walk") + ".*", tries=2): there("v2-walk", 15)
    if part == "v2":
        print("  turned:", sh("wm user-rotation lock 1").strip(), sh("dumpsys window displays | grep -m1 -o 'mCurrentRotation=[A-Z_0-9]*'").strip()); time.sleep(4)
        if tap(say("place_mode_drive") + ".*", tries=2): there("v2-land-routes", 10)
        sh("input keyevent 4"); time.sleep(2); sh("input keyevent 4"); there("v2-land-map", 6)
        sh("wm user-rotation lock 0")
    stop(); sh(f"cmd locale set-app-locales {PKG} --locales en-US")

def drive(wait=8):
    start(15); dev("sim", "38.5449,-121.7405"); time.sleep(5)
    dev("route", "38.5766,-121.4932"); time.sleep(20); clear(); dev("start"); time.sleep(wait); clear()
def pull_up(): sh("input swipe 540 2230 540 900 350"); time.sleep(3)
if part == "ties":
    # What ties the app to Play services: Android closes the app when they restart while it holds something of theirs.
    def tied():
        t = sh("dumpsys activity providers com.google.android.gms/.fonts.provider.FontsProvider"); t += sh("dumpsys activity providers | grep -A40 -i FontsProvider | head -80")
        return sorted(set(l.strip() for l in t.splitlines() if PKG in l and "->" in l or "app.vela" in l))
    print(sh("dumpsys webviewupdate | head -8"))
    for name, more in (("google", {}), ("no-google", {"google_free": True})):
        setup(**dict(SET, **more)); sh("logcat -c"); start(0); pid = ""
        for i in range(14):
            time.sleep(4); print(f"[{time.time()-T0:5.0f}s] {name} {i}", sh(f"pidof {PKG}; true"), tied()[:4], flush=True)
        if name == "google":
            dev("sim", "38.5449,-121.7405"); time.sleep(6); dev("route", "38.5766,-121.4932"); time.sleep(20); dev("start"); time.sleep(10)
            print("  in the drive:", tied()[:4]); shot("ties-drive")
        before = sh(f"pidof {PKG}; true"); print("  Play services restart:", sh("pidof com.google.android.gms.persistent; kill -9 $(pidof com.google.android.gms.persistent)")); time.sleep(8)
        print("  the app before and after:", before, "->", sh(f"pidof {PKG}; true"), "in front:", front()); shot(f"ties-after-{name}")
        open(f"{OUT}/fonts-{name}.txt", "w").write("\n".join(l for l in sh("logcat -d").splitlines() if re.search(r"[Ff]ont|[Ee]moji|cr_|chromium|VelaWeb", l) and "Mbgl-Http" not in l)[-200000:])
        open(f"{OUT}/providers-{name}.txt", "w").write(sh("dumpsys activity providers")[-300000:])
    stop()
if part in ("avoid", "avoid-fr", "avoid-night"):
    # The line over the routes while tolls or highways are avoided. Albany to Newark: the Thruway has tolls, and the app knows their price.
    loc = "fr-CA" if part == "avoid-fr" else "en-US"; w = words(loc); tag = part[5:]
    say = lambda name: esc(w[name])
    def there(name, wait=0): time.sleep(wait); shot(name + tag)
    def ready():
        # The sheet grows when the routes come in: a tap before that lands on another button.
        for _ in range(12):
            if find(say("place_start")): break
            time.sleep(4)
        time.sleep(4)
    def trip(**kv):
        setup(**dict(SET, toll_ezpass="none", **kv)); sh(f"cmd locale set-app-locales {PKG} --locales {loc}")
        start(15); dev("sim", "42.6526,-73.7562"); time.sleep(6); dev("route", "40.7347,-74.1644"); time.sleep(20); ready(); clear()
    trip(avoid_tolls=True); there("avoid-tolls")
    if tap(say("route_show_toll_roads")): there("avoid-tolls-tapped", 1.2); there("avoid-tolls-off", 25); print("  the line is gone:", not find(say("route_avoid_tolls_on")))
    stop(); start(15); dev("sim", "42.6526,-73.7562"); time.sleep(6); dev("route", "40.7347,-74.1644"); time.sleep(20); ready(); there("avoid-tolls-next-trip")
    print("  still off on the next trip:", not find(say("route_avoid_tolls_on")))
    # Inside Manhattan's charged area: no road there may read "No tolls", not even for a moment.
    said = lambda: [m for n, _ in nodes() for m in re.findall(r'text="([^"]*\d (?:mi|km) [^"]*)"', n)]
    setup(**dict(SET, toll_ezpass="none", avoid_tolls=True)); start(15); dev("sim", "42.6526,-73.7562"); time.sleep(6); dev("route", "40.7536,-73.9832")
    for i in range(14): time.sleep(1); print("  Manhattan:", said())
    ready(); print("  Manhattan, at rest:", said()); there("avoid-manhattan")
    trip(avoid_tolls=True, avoid_highways=True); there("avoid-two")
    if tap(say("mapscreen_menu_change")): there("avoid-two-change", 3)
    if part == "avoid":
        trip(avoid_highways=True); there("avoid-highways")
        trip(avoid_ferries=True); there("avoid-ferries")
        sh("wm user-rotation lock 1"); there("avoid-land", 6); sh("wm user-rotation lock 0"); time.sleep(3)
        sh("settings put system font_scale 1.3"); trip(avoid_tolls=True); there("avoid-big-letters"); sh("settings put system font_scale 1.0")
    stop(); sh(f"cmd locale set-app-locales {PKG} --locales en-US")
if part in ("d3", "d3-fr", "d3-night"):
    # The drive's own screen, piece by piece: the sheet, the list behind it, the report picker, a break, a step looked at, the phone on its side, the end.
    loc = "fr-CA" if part == "d3-fr" else "en-US"; w = words(loc); tag = part[2:]
    say = lambda name: esc(w[name])
    def there(name, wait=0): time.sleep(wait); shot(name + tag)
    # The phone's listing of the screen often fails while the map moves, so the two buttons of the sheet have their place too.
    def press(name, at, tries=2):
        p = find(say(name)) or find(say(name)) if tries else None
        if not p: print("  by its place:", name); p = at
        sh(f"input tap {p[0]} {p[1]}"); return p
    LIST, GO, LAND_LIST, LAND_GO = (959, 2220), (784, 2220), (1103, 897), (930, 897)
    setup(**SET); sh(f"cmd locale set-app-locales {PKG} --locales {loc}"); drive(4); shot("d3-turn" + tag)
    if tap(say("nav_voice_button")): time.sleep(1.5); shot("d3-voice" + tag); time.sleep(6)
    if tap(say("road_report_button")): there("d3-report", 2); sh("input keyevent 4"); time.sleep(1.5)
    press("nav_steps_handle_cd", LIST); there("d3-list", 3); sh("input swipe 540 1900 540 1000 400"); there("d3-list-2", 2)
    sh("input keyevent 4"); time.sleep(2)
    press("nav_steps_handle_cd", LIST); time.sleep(2)
    if tap(say("drive_find_stop")):
        there("d3-find", 3)
        if tap(say("cat_gas"), tries=2): there("d3-find-gas", 20)
        for _ in range(3):
            if find(say("nav_steps_handle_cd")): break
            sh("input keyevent 4"); time.sleep(2)
        shot("d3-after-find" + tag)
    press("nav_steps_handle_cd", LIST); time.sleep(2)
    if tap(say("nav_pause")):
        there("d3-paused-list", 2); sh("input keyevent 4"); there("d3-paused", 5); press("nav_resume", GO); there("d3-resumed", 4)
    sh("input swipe 850 330 200 330 250"); there("d3-ahead", 5); sh("input tap 540 330"); time.sleep(5)
    for i in range(14): time.sleep(5); shot(f"d3-on-{i:02d}{tag}")
    sh("wm user-rotation lock 1"); there("d3-land", 8)
    for i in range(8): time.sleep(4); shot(f"d3-land-{i}{tag}")
    press("nav_steps_handle_cd", LAND_LIST, tries=0); there("d3-land-list", 4); sh("input keyevent 4"); time.sleep(2)
    for i in range(8, 14): time.sleep(4); shot(f"d3-land-{i:02d}{tag}")
    sh("wm user-rotation lock 0"); time.sleep(5)
    dev("end"); stop()
    # A few blocks, to the end of the drive.
    start(12); dev("sim", "38.5449,-121.7405"); time.sleep(5); dev("route", "38.5462,-121.7395"); time.sleep(15); clear(); dev("start")
    for i in range(24): time.sleep(5); shot(f"d3-end-{i:02d}{tag}")
    dev("state"); dev("end"); stop(); sh(f"cmd locale set-app-locales {PKG} --locales en-US")
def friend(link, who):
    """Opens the link in Chrome on this machine, until it is ended: the real page (web/trip, told to ask this machine's relay). Each [who] is another
    browser. With --screenshot Chrome ends as soon as the page is drawn, which is before the page has told the phone."""
    url = "http://127.0.0.1:8099/trip/#" + link.split("#")[1]
    cmd = ["google-chrome", "--headless=new", f"--user-data-dir=/tmp/friend-{who}", "--no-first-run", "--window-size=412,892", "--use-angle=swiftshader", "--enable-unsafe-swiftshader",
           url]
    return subprocess.Popen(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

if part in ("all", "trip"):
    # Where the emulator says it is: the paused drive must never show this place.
    setup(**SET); start(15); time.sleep(20); shot("trip-own-place"); stop()
    drive(); shot("trip-before"); pull_up(); shot("trip-row")
    if tap("Share my trip"):
        link = None
        for _ in range(4):
            time.sleep(8); link = link or re.search(r"https://[^\s\"]+#[A-Za-z0-9_-]{22}", sh("uiautomator dump /sdcard/u.xml; cat /sdcard/u.xml"))
            if link: break
        shot("trip-who")
        print("  link:", link and link[0]); open(f"{OUT}/link.txt", "w").write(link[0] if link else "")
        sh("input keyevent 4"); time.sleep(15); shot("trip-list-shared"); sh("input keyevent 4"); time.sleep(2)
        for i in range(3): shot(f"trip-{i:02d}"); time.sleep(3)
        if link:
            for who in ("a", "a", "b"):
                p = friend(link[0], who)
                for i in range(6): time.sleep(1.5); shot(f"opened-{who}-{int(time.time() - T0)}")
                p.terminate(); p.wait(timeout=60)
            # A tap on the figures, where the eye is, opens the list.
            print("  the eye:", tap(".*opened in 2 browsers.*")); time.sleep(3); shot("opened-list"); sh("input keyevent 4"); time.sleep(2)
        if tap("Route overview", tries=2): time.sleep(12); shot("trip-overview"); tap("Re-center", tries=2); time.sleep(15); shot("trip-recentered")
        pull_up()
        if tap("Pause the drive", tries=2): sh("input keyevent 4"); time.sleep(8); shot("trip-paused"); tap("Resume the drive", tries=2); time.sleep(3)
        pull_up()
        if tap("Stop"): time.sleep(4); shot("trip-stopped")
        pull_up(); tap("Share my trip"); time.sleep(4); sh("input keyevent 4"); time.sleep(22)
    dev("end"); time.sleep(6); shot("trip-over"); stop()
    sh(f"cmd locale set-app-locales {PKG} --locales fr-CA"); drive(); pull_up(); shot("trip-row-fr")
    if tap("Partager mon trajet"):
        time.sleep(12); shot("trip-who-fr")
        link = re.search(r"https://[^\s\"]+#[A-Za-z0-9_-]{22}", sh("uiautomator dump /sdcard/u.xml; cat /sdcard/u.xml"))
        sh("input keyevent 4"); time.sleep(15); sh("input keyevent 4"); time.sleep(2); shot("trip-fr")
        for who in ("c", "d") if link else ():
            p = friend(link[0], who)
            for i in range(6): time.sleep(1.5); shot(f"opened-fr-{who}-{i}")
            p.terminate(); p.wait(timeout=60)
        pull_up(); shot("trip-list-fr"); sh("input keyevent 4"); time.sleep(2)
    dev("end"); stop(); sh(f"cmd locale set-app-locales {PKG} --locales en-US")

if part in ("all", "zapself"):
    # The test at the end of the zap settings, with no address set yet, in both languages.
    for loc, button, tag in (("en-US", "Zap yourself 21 sats", ""), ("fr-CA", "Vous envoyer 21 sats", "-fr")):
        setup(**SET); sh(f"cmd locale set-app-locales {PKG} --locales {loc}"); start(15); clear()
        if settings_page(words(loc), "set_zaps", "zap_self"):
            shot("zapself" + tag); print("  zap yourself:", tap(button)); time.sleep(5); shot("zapself-asked" + tag)
        stop()
    sh(f"cmd locale set-app-locales {PKG} --locales en-US")
    # A simulated drive as a driver has it: a report stays on the phone, and the app says so.
    sh("setprop debug.vela.tune.demoSends ''"); setup(**SET); drive()
    if tap("Report", tries=3): time.sleep(2); print("  police:", tap("Police", tries=2)); time.sleep(2); shot("simulated-sends-nothing")
    dev("end"); stop(); sh("setprop debug.vela.tune.demoSends 1")

if part.startswith("language"):
    # The language changes outside the app while its process runs: for this app alone, or ("-phone") for the whole phone. The next
    # turns and distances must follow, not only the screen. A part with "-old-" runs the version before, to see the fault itself.
    def change(loc):
        if "-phone" not in part: sh(f"cmd locale set-app-locales {PKG} --locales {loc}"); return
        print("  ", sh(f"CLASSPATH=/data/local/tmp/locale.jar app_process / PhoneLocale {loc}")); time.sleep(4)
        now = sh("getprop persist.sys.locale"); must(now == loc, f"the phone did not take the language: {now}")
    if "-phone" in part:
        subprocess.run("""set -e; j=$(ls $ANDROID_HOME/platforms/android-3*/android.jar | tail -1); mkdir -p loc; javac -source 11 -target 11 -cp $j -d loc scripts/screens/PhoneLocale.java
            $(ls $ANDROID_HOME/build-tools/*/d8 | tail -1) --lib $j --output locale.jar loc/PhoneLocale.class""", shell=True, check=True)
        adb("push", "locale.jar", "/data/local/tmp/locale.jar")
    pid = lambda: sh(f"pidof {PKG}; true")
    def turns(name, yes, no):
        shot(name); t = [x for n, _ in nodes() for x in re.findall(r'(?:text|content-desc)="([^"]+)"', n)]
        print("   ", t[:40], flush=True)
        must(any(re.match(yes[0], x) for x in t), f"{name}: no turn in the language"); must(any(re.fullmatch(yes[1], x) for x in t), f"{name}: no distance in its units")
        must(not any(re.match(no, x) for x in t), f"{name}: a turn in the other language")
    EN, FR = (r"(Turn|Merge) ", r"[\d.,]+ (ft|mi)"), (r"(Tournez|Insérez-vous) ", r"[\d.,]+ (m|km)")
    setup(**SET); drive(4); turns("language-1-before", EN, FR[0]); was = pid(); print("  process:", was)
    change("fr-CA"); time.sleep(12); clear(); shot("language-2-in-the-drive"); dev("end"); time.sleep(3)
    def again():
        if not front(): sh(f"am start -n {PKG}/app.vela.MainActivity"); time.sleep(6)
        dev("sim", "38.5449,-121.7405"); time.sleep(5); dev("route", "38.5766,-121.4932"); time.sleep(20); clear(); dev("start"); time.sleep(4); clear()
    again(); turns("language-3-after", FR, EN[0]); dev("end"); time.sleep(3)
    change("en-US"); time.sleep(12); again(); turns("language-4-back", EN, FR[0]); dev("end")
    must(pid() == was, f"not the same process, so nothing was measured: {was} -> {pid()}"); stop()

if part in ("sats", "sats-fr"):
    # Amounts of sats: a zap's own amount, the dollars beside them, Add sats, and a donation up to its code. Nothing is paid.
    loc = "fr-CA" if part == "sats-fr" else "en-US"; w = words(loc); t_ = "-fr" if loc == "fr-CA" else ""
    texts = lambda: [re.search(r'text="([^"]+)"', n)[1] for n, _ in nodes() if re.search(r'text="[^"]+"', n)]
    def typed(n): tap(esc(w["sats_field"]), tries=1); sh("input keyevent 123; " + "input keyevent 67; " * 8 + f"input text {n}"); time.sleep(1.5)
    kept = lambda: int((re.search(r'road_zap_sats" value="(\d+)"', sh(f"cat /data/data/{PKG}/shared_prefs/vela_settings.xml")) or [0, -1])[1])
    def go(**kv): setup(**dict(SET, **kv)); sh(f"cmd locale set-app-locales {PKG} --locales {loc}"); start(15); clear()
    go(); print("  page:", settings_page(w, "set_zaps", "set_zaps_amount")); seek(esc(w["sats_custom"]), tries=3); shot("sats-1-zap" + t_); print("   ", texts())
    tap(esc(w["sats_custom"])); time.sleep(2); typed(5000); shot("sats-2-too-much" + t_); print("   ", texts()); tap(esc(w["list_save"])); time.sleep(1.5)
    must(kept() == 21, f"5000 was kept: {kept()}"); must(find(esc(w["list_save"])), "the field closed on a wrong amount")
    typed(300); shot("sats-3-typed" + t_); print("   ", texts()); tap(esc(w["list_save"])); time.sleep(2); must(kept() == 300, f"300 was not kept: {kept()}"); shot("sats-4-kept" + t_); print("   ", texts())
    stop(); start(12); clear(); settings_page(w, "set_zaps", "set_zaps_amount"); must(any("300 sats" in x and "(" in x for x in texts()), "300 is gone after a restart"); stop()
    go(kit_wallet=True, road_zap_payer=False); settings_page(w, "set_zaps", "set_zaps_wallet_title"); seek(esc(w["zap_wallet_add"]), tries=5); shot("sats-5-wallet" + t_); print("   ", texts()); must(any("187 sats" in x and "(" in x for x in texts()), "no dollars beside the balance")
    tap(esc(w["zap_wallet_add"])); time.sleep(2); shot("sats-6-add" + t_); print("   ", texts()); stop()
    # The question of the first week, then the same donation from About.
    STEPS.update(donate_prompt_done=False, first_ms=Long(1)); go(); STEPS.update(donate_prompt_done=True); shot("sats-7-asked" + t_); print("   ", texts())
    tap(esc(w["welcome_donate_confirm"])); time.sleep(2); shot("sats-8-donation" + t_); print("   ", texts()); must(find(esc(w["donate_body"])), "no donation dialog")
    tap(esc(w["sats_custom"])); time.sleep(1); typed(5000); shot("sats-9-donation-typed" + t_); print("   ", texts()); tap(esc(w["zap_wallet_close"])); time.sleep(1); stop()
    go(); settings_page(w, "set_more"); tap(esc(w["settings_about"])); time.sleep(2); seek(esc(w["settings_support_button"]), tries=3); shot("sats-10-about" + t_); tap(esc(w["settings_support_button"])); time.sleep(2)
    tap(esc(w["zap_wallet_add_open"])); time.sleep(12); shot("sats-11-code" + t_); print("   ", texts()); must(find(esc(w["zap_wallet_add_copy"])), "no invoice"); stop()
    sh(f"cmd locale set-app-locales {PKG} --locales en-US")

if part.startswith("news"):
    import html
    # After an update: "What's new" in short, "Read more", "Full notes"; the same on the update card; and a France file that renews itself.
    fr = part.endswith("-fr"); loc = "fr-FR" if fr else "en-US"; w = words(loc); t_ = "-fr" if fr else ""; say = lambda name: esc(w[name])
    # A text with a quote in it stands between single ones in the phone's listing.
    texts = lambda: [html.unescape(m[0] or m[1]) for n, _ in nodes() for m in re.findall(r""" (?:text|content-desc)=(?:"([^"]+)"|'([^']+)')""", n)]
    def look(name, wait=0): time.sleep(wait); clear(); shot(name + t_); r = texts(); print("   ", r, flush=True); return " | ".join(r).replace("\u00a0", " ")
    def go(seen=None, **kv):
        setup(**dict(SET, **kv)); sh(f"cmd locale set-app-locales {PKG} --locales {loc}"); stop()
        if seen: prefs("vela_onboarding", **dict(STEPS, last_seen_version=seen))
    go(seen="1.0.5"); start(18); r = look("news-1-short")
    must(w["whatsnew_read_more"] in r and '"What\'s new" is a short list' in r and "Tap " not in r, "the short list is not there")
    tap(say("whatsnew_read_more")); r = look("news-2-more", 2); must(w["whatsnew_full_notes"] in r and "nobody learns where you drive" in r and "Vela Test" not in r, "the whole list is not there")
    tap(say("whatsnew_got_it")); r = look("news-3-closed", 2); must("short list" not in r, "it did not close"); stop()
    start(15); r = look("news-4-once"); must("short list" not in r, "it came twice"); stop()
    go(self_update_check=True); start(25); clear()
    if tap(say("update_notes_show")):
        r = look("news-5-card", 2); must(w["whatsnew_read_more"] in r and "easy to read" not in r, "the card's short list is not there")
        tap(say("whatsnew_read_more")); r = look("news-6-card-more", 2); must("easy to read" in r and w["whatsnew_read_more"] not in r, "the card's whole list is not there")
    else: must(False, "no update card")
    stop()
    d = f"/data/data/{PKG}/files/france"; sh(f"rm -rf {d}"); mine = lambda: [l.split()[1] for l in open("github.txt") if "france-1" in l]
    def route(): start(15); dev("sim", "48.8950,2.2200"); time.sleep(6); dev("route", "49.4431,1.0993"); time.sleep(28); clear()
    go(vehicle_critair="V1"); route(); r = look("news-7-toll"); must("72" in r, "no toll with the file of the app"); time.sleep(5); print("  files:", sh(f"ls -l {d}"), mine())
    must(mine() == ["/road-data/france-1-manifest.json", "/road-data/france-1.json"], "the newer file was not fetched once"); stop()
    route(); r = look("news-8-free"); must("72" not in r and re.search(r"\d+ (min|h)", r), "the newer file is not used"); must(len(mine()) == 2, "it asked again in the same week"); stop()
    # The bridge of the A-30, with the price of the newer toll file.
    go(toll_transponder_a30=False); start(20); dev("sim", "45.2560,-73.9000"); time.sleep(6); dev("route", "45.3900,-74.0500"); time.sleep(28); r = look("news-9-a30")
    must("7.77" in r or "7,77" in r, "the A-30 does not have the newer price"); stop()
    print("  tolls asked:", [l.split()[1] for l in open("github.txt") if "tolls" in l], sh(f"ls /data/data/{PKG}/files | grep tolls"))
    sh(f"cmd locale set-app-locales {PKG} --locales en-US")

if part.startswith("button"):
    # The Report grid on a French motorway: one tile for police and radar, what it sends, and which reports of other drivers count.
    # button-old-en is 1.0.6, the control: two tiles' worth of difference, and a camera report of five hours ago that still counts.
    new, fr = "-old-" not in part, part.endswith("-fr"); loc = "fr-FR" if fr else "en-US"; w = words(loc)
    texts = lambda: [m.replace("&#10;", " ") for n, _ in nodes() for m in re.findall(r' (?:text|content-desc)="([^"]+)"', n)]
    log = lambda: [l for l in sh(f"grep roadreports /data/data/{PKG}/files/diag_log.jsonl; true").splitlines()]
    setup(**SET, diag_enabled=True, vehicle_critair="V1"); sh(f"rm -f /data/data/{PKG}/files/diag_log.jsonl; cmd locale set-app-locales {PKG} --locales {loc}")
    start(15); dev("sim", "46.090004,4.744061"); time.sleep(6); dev("route", "46.243613,4.798586"); time.sleep(20); clear(); dev("start"); time.sleep(10); clear()
    must(tap(esc(w["road_report_button"]), tries=6), "no Report button")
    for _ in range(10):
        r = texts()
        if w["road_report_title"] in r: break
        time.sleep(1)
    shot(f"{part}-grid"); print("  grid:", r)
    both, radar, police = w["road_report_police_radar"], w["road_report_speed_camera"], w["road_report_police"]
    must((both in r and radar not in r if new else radar in r and both not in r) and police not in r, "the tiles are not the right ones")
    tap(esc(both if new else radar)); [(time.sleep(0.7), shot(f"{part}-sent-{i}")) for i in range(4)]; time.sleep(5)
    sent = [l for l in open("relay.txt") if " sent 1315 " in l]; print("  the relay got:", sent); must(sent and all("speed_camera" in l and ("ends after 14400 s" in l) == new for l in sent), "the report does not end when it has to")
    for i in range(70):
        if any("ahead" in l for l in log()): break
        time.sleep(3)
    must(any("ahead" in l for l in log()), "no zone for the report ahead")
    shot(f"{part}-zone"); print("  on the screen:", texts()[:14]); [print("    ", l[:220]) for l in log()]
    must(any(f"{1 if new else 2} road report(s) on route" in l for l in log()), "not the reports that count"); dev("end"); stop(); sh(f"cmd locale set-app-locales {PKG} --locales en-US")
if part.startswith("france"):
    # Driving in France: the sticker question, a zone, a toll with no barrier from the gantry to its reminder, the Report grid without
    # police, "Something wrong?" up to the relay, and the gas prices of France and Quebec. "-b" is the second half.
    fr = "-fr" in part; loc = "fr-FR" if fr else "en-US"; w = words(loc); t_ = "-fr" if fr else ""; say = lambda name: esc(w[name])
    texts = lambda: [m for n, _ in nodes() for m in re.findall(r' (?:text|content-desc)="([^"]+)"', n)]
    def look(name, wait=0): time.sleep(wait); clear(); shot(name + t_); r = texts(); print("   ", r, flush=True); return " | ".join(r).replace("&apos;", "'").replace("&#39;", "'").replace("\u00a0", " ")
    def go(**kv): setup(**dict(SET, **kv)); sh(f"cmd locale set-app-locales {PKG} --locales {loc}")
    def kept(f, key): return (re.search(rf'name="{key}"[^>]*>([^<]*)<', sh(f"cat /data/data/{PKG}/shared_prefs/{f}.xml 2>/dev/null; true")) or [0, ""])[1]
    def route(a, b, wait=25): start(15); dev("sim", a); time.sleep(6); dev("route", b); time.sleep(wait); clear()
    if not part.endswith("-b"):
        # Into Lyon, whose rule never sleeps: the question, an answer that is turned away, the same trip after that.
        go(); route("45.6350,4.8700", "45.7605,4.8590"); r = look("fr-1-question"); must(w["critair_ask"] in r, "the sticker was not asked for")
        tap(say("critair_ask_number").replace(re.escape("%1$s"), "3")); r = look("fr-2-zone", 3); must(kept("vela_settings", "vehicle_critair") == "V3", "the answer was not kept"); must("Lyon" in r, "no word about Lyon")
        sh("input keyevent 4"); time.sleep(1); stop()
        go(vehicle_critair="V1"); route("45.6350,4.8700", "45.7605,4.8590"); r = look("fr-2b-allowed"); must("Lyon:" not in r and "ZFE Lyon" not in r, "a sticker that is allowed was warned about"); stop()
        # A toll with a known price, for a camper: Albany to Newark.
        go(vehicle_kind="camper", toll_ezpass="none"); route("42.6526,-73.7562", "40.7347,-74.1644", 30); r = look("fr-2c-car-price"); must("(car price)" in r or "(prix d'une voiture)" in r, "the price does not say that it is a car's"); stop()
        # Paris to Rouen: the A14 and the A13 have no barrier.
        go(vehicle_critair="V1", vehicle_kind="camper"); route("48.8950,2.2200", "49.4431,1.0993", 30); r = look("fr-3-toll"); must(re.search(r"A13|A14", r) and "72" in r, "no word about the toll"); stop()
        # A real drive past the gantry of the A13 near Bourneville, by the phone's own GPS, with no route.
        go(); prefs("vela_tolls_due"); start(12); print("  geo:", adb("emu", "geo", "fix", "0.8100", "49.3692"))
        a, b = (49.36920, 0.80990), (49.36310, 0.82690)
        for i in range(41): adb("emu", "geo", "fix", f"{a[1] + (b[1] - a[1]) * i / 40:.6f}", f"{a[0] + (b[0] - a[0]) * i / 40:.6f}", "50", "8", "60"); time.sleep(0.6)
        time.sleep(3); d = kept("vela_tolls_due", "dues"); print("  dues after the drive:", repr(d)); must(d.startswith("A13"), "the A13 was not noticed"); look("fr-4-drive"); stop()
        # The same toll two days later: the notification, the question, and "Paid".
        then = int(time.time() * 1000) - 49 * 3600000; site = "https://www.sanef.com/"
        # Whatever the hour here, the reminder is due: by day it came an hour ago, by night it is set for the morning, so the drive is made older.
        prefs("vela_tolls_due", dues=f"A13\t{site}\t{then - 12 * 3600000}\nA14\t{site}\t{then - 12 * 3600000}"); start(14); r = look("fr-5-pay"); must("sanef.com" in r and "A13, A14" in r, "the toll was not asked about")
        n = sh("dumpsys notification --noredact | grep -A80 'channel=toll_reminders' | grep -E 'android.(title|text)=' | head -4; true"); print("  notification:", n); must("A13, A14" in n, "no notification")
        sh("cmd statusbar expand-notifications"); r = look("fr-6-notification", 3)
        ok = tap(say("open_toll_paid"), tries=2); time.sleep(2); must(ok and kept("vela_tolls_due", "dues") == "", "Paid did not clear it"); sh("cmd statusbar collapse"); time.sleep(1); look("fr-7-after"); stop()
        # The settings.
        go(vehicle_critair="V2", vehicle_fuel="diesel"); prefs("vela_tolls_due", dues=f"A79\thttps://paiement.aliae.com/fr/\t{int(time.time() * 1000) - 3600000}"); start(14)
        if find(say("open_toll_later")): look("fr-8-pay-new"); tap(say("open_toll_later")); time.sleep(2)
        settings_page(w, "settings_navigation", "set_vehicle"); r = look("fr-9-vehicle", 1); must(w["settings_critair"] in r, "no vehicle page")
        stop(); start(14); settings_page(w, "settings_navigation", "set_tolls"); r = look("fr-10-tolls", 1); must(w["settings_open_toll_badge"] in r, "no toll page"); stop()
    else:
        # A few blocks in Lyon: the Report grid has no police, one tap says that the app is wrong, and the arrival asks what.
        go(vehicle_critair="V1"); prefs("vela_wrong"); route("45.7500,4.8500", "45.7530,4.8505", 18); dev("start"); time.sleep(6); clear()
        ok = tap(say("road_report_button"), tries=6); r = look("fr-11-report", 1.5); must(ok and w["wrong_here"] in r, "no button for an error"); police = w.get("road_report_police", "Police"); must(police not in r.split(" | "), "police in France")
        tap(say("wrong_here")); time.sleep(1); shot("fr-12-noted" + t_); must(kept("vela_wrong", "notes") != "", "nothing was noted")
        for i in range(40):
            if find(say("nav_done")): break
            time.sleep(4)
        r = look("fr-13-arrived"); one = w.get("wrong_arrival") or ("Dire ce qui n'allait pas" if fr else "Say what was wrong"); must(tap(esc(one)), "the arrival does not ask"); r = look("fr-14-what", 2)
        tap(say("wrong_speed_limit")); time.sleep(1); r = look("fr-15-kind"); must("speed_limit" in r and "place:" in r, "it does not show what is sent")
        tap(say("wrong_send")); time.sleep(8); look("fr-16-sent"); must(kept("vela_wrong", "notes") == "", "the note was not sent"); stop()
        # About, with nothing noted.
        go(); start(14); clear(); settings_page(w, "set_more"); tap(esc(w["settings_about"])); time.sleep(2); tap(say("wrong_button")); r = look("fr-17-about", 2); must(w["wrong_title"] in r, "About does not ask"); stop()
        # Gas: Lyon in the driver's own fuel, then Montreal.
        for name, at, fuel in (("lyon", "45.7605,4.8590", "diesel"), ("montreal", "45.5300,-73.5800", "gasoline")):
            go(vehicle_critair="V1", vehicle_fuel=fuel); start(15); dev("sim", at); time.sleep(12); clear()
            if tap(say("cat_gas"), tries=3):
                r = look(f"fr-18-gas-{name}", 30); must(re.search(r"\d[.,]\d{3}|€|¢", r), f"no price in {name}")
                m = next((x for x in texts() if re.search(r"/(Gazole|E10|Regular|Ordinaire)", x)), None); print("  first price:", m)
                p = m and find(re.escape(m))
                if p: sh(f"input tap {p[0]} {p[1]}"); look(f"fr-19-station-{name}", 8)
            stop()
    sh(f"cmd locale set-app-locales {PKG} --locales en-US")

if part in ("all", "receive"):
    # Where zaps arrive, with a zap wallet that only the screens see (screens.yml): the question, both answers, and the page after it.
    mine = "npub1" + "q" * 58 + "@npub.cash"
    W = dict(SET, kit_wallet=True, road_zap_payer=False)
    def zap_page(loc, **kv):
        setup(**W, **kv); sh(f"cmd locale set-app-locales {PKG} --locales {loc}"); start(15); clear()
        print("  address in the settings:", sh(f"grep -o 'road_zap_receive_address.>[^<]*' /data/data/{PKG}/shared_prefs/vela_settings.xml"), flush=True)
        settings_page(words(loc), "set_zaps"); time.sleep(3)
    def down(label):
        for _ in range(14):
            if find(label): break
            sh("input swipe 540 1800 540 900 400"); time.sleep(1.5)
        sh("input swipe 540 1700 540 1300 400"); time.sleep(1.5)
    for loc, tag, yes, keep, last in (("en-US", "", "Yes, in my zap wallet", "Keep my address", "Zap yourself.*"), ("fr-CA", "-fr", "Oui, dans mon portefeuille", "Garder mon adresse", "Vous envoyer.*")):
        zap_page(loc, road_zap_receive_address="me@example.com"); shot("ask" + tag)
        print("  yes:", tap(yes)); time.sleep(4); shot("ask-yes" + tag)   # there is no wallet to publish it: the question says so and stays
        print("  keep:", tap(keep)); time.sleep(2); down(last); shot("kept" + tag)
        stop(); start(15); clear(); settings_page(words(loc), "set_zaps"); time.sleep(3)
        print("  asked again after a restart:", bool(find(keep)))
        zap_page(loc, road_zap_receive_address=mine); print("  asked when it is there already:", bool(find(keep))); down(last); shot("here" + tag)
        stop()
    sh(f"cmd locale set-app-locales {PKG} --locales en-US")
    n = 0
    for i in range(10): start(4); n += setup(**W, road_zap_receive_address=mine)
    print(f"  the app came back during the write: {n} of 10 times"); stop()

if part in ("all", "card", "card-fr"):
    # One card for a report: the warning, the question it turns into, and "Gone" on the driver's own report, which one of the two relays misses.
    # The app's own log says when to look: reading the screen takes longer than the question is up.
    import hashlib
    CLOSE, GONE = (923, 1954), (838, 1954)
    def flag(name, there): (open("/tmp/" + name, "w").write("1") if there else os.path.exists("/tmp/" + name) and os.remove("/tmp/" + name))
    def relays():
        for l in open("relay.txt"):
            if " sent 1316" in l or " sent 5 " in l: print("   relay", l.strip())
    def log(): return [l.split("\t")[2] for l in sh(f"grep roadreports /data/data/{PKG}/files/diag_log.jsonl; true").splitlines() if l.count("\t") > 1]
    def press(at): sh(f"input tap {at[0]} {at[1]}")
    for loc, tag in (("en-US", ""), ("fr-CA", "-fr")):
        if part == ("card" if tag else "card-fr"): continue
        flag("own1", not tag); flag("own2", bool(tag)); flag("busy2", False)
        setup(**SET, diag_enabled=True, road_reports_clean_before_at=Long(0), road_reports_last_at=Long(int(time.time()) - 5 * 86400)); sh(f"rm -f /data/data/{PKG}/files/diag_log.jsonl")
        d = f"/data/data/{PKG}/no_backup"; open("k.txt", "w").write(hashlib.sha256(b"navstr me").hexdigest()); adb("push", "k.txt", "/data/local/tmp/k.txt")
        sh(f"mkdir -p {d}; cp /data/local/tmp/k.txt {d}/road_report_key; u=$(stat -c %u /data/data/{PKG}); chown -R $u:$u {d}; restorecon -R {d}")
        sh(f"cmd locale set-app-locales {PKG} --locales {loc}"); drive(wait=2); flag("busy2", True)
        seen, answered, t0 = 0, None, time.time()
        while time.time() - t0 < 420 and not (answered and time.time() - answered > (4 if tag else 150)):
            lines = log()
            for l in lines[seen:]:
                print(f"  [{time.time() - t0:4.0f}s] {l}", flush=True)
                m = re.match(r"(ahead|asked): (\w+)", l)
                if not m: continue
                time.sleep(1.2); shot(f"card-{m[1]}-{m[2]}{tag}")
                if l.startswith("ahead: construction"):
                    press(CLOSE); time.sleep(1); shot("card-closed" + tag)
                if l.startswith("asked: construction"):
                    press(GONE); answered = time.time(); time.sleep(2); shot("card-gone" + tag)
            seen = len(lines)
            if answered and time.time() - answered > 10 and not tag: flag("busy2", False)
            time.sleep(0.5)
        relays()
        if tag:
            # The app is closed before it could try again: the next start does.
            stop(); flag("busy2", False); time.sleep(65); print("  started again"); start(25); print("  log", log()[seen:]); relays()
        stop()
    sh(f"cmd locale set-app-locales {PKG} --locales en-US")

if part in ("all", "helped"):
    setup(**SET); drive()
    for kind in ("Police", "Pothole") if tap("Report", tries=3) else ():
        time.sleep(2); tap(kind, tries=2); time.sleep(3); shot("helped-sent-" + kind.lower()); time.sleep(9)
        if kind == "Police": tap("Report", tries=3)
    dev("end")
    for i in range(12): time.sleep(2); shot(f"helped-{i:02d}")
    stop()

if part in ("all", "drive", "night", "amount", "amount-fr", "amount-big"):
    setup(**SET)
    if part == "amount-big": sh("settings put system font_scale 1.3")
    if part in ("amount-fr", "amount-big"): sh(f"cmd locale set-app-locales {PKG} --locales fr-CA")
    sh("am start -n com.sats4ai.podcast/.Main"); time.sleep(3)
    for again in range(3):
        start(15); dev("sim", "38.5449,-121.7405"); time.sleep(5)
        dev("route", "38.5766,-121.4932"); time.sleep(20); clear(); shot("route")
        dev("start"); time.sleep(8); clear()
        if front(): break
        print("  the app is not on the screen, once more", flush=True); stop()
    else: sys.exit("the app never stayed on the screen")
    shot("drive-000")
    print("  labels:", [re.search(r'(?:text|content-desc)="([^"]+)"', n)[1] for n, _ in nodes() if re.search(r'(?:text|content-desc)="[^"]+"', n)][:60])
    grid = False
    for i in range(1, int(os.environ.get("SHOTS", "90"))):
        time.sleep(2); shot(f"drive-{i:03d}")
        if i % 10 == 0: clear()
        if i == 6 and tap("Report", tries=2):
            time.sleep(2); shot("report-grid"); sh("input keyevent 4"); grid = True
        if i == 8 and tap("Route overview", tries=2):
            time.sleep(25); shot("overview")
            print("  overview: back", tap("Re-center", tries=2)); time.sleep(3)
    GONE = not front()
    dev("state"); dev("end")
open(f"{OUT}/logcat.txt", "w").write("\n".join(l for l in sh("logcat -d").splitlines() if re.search(r"Vela|AndroidRuntime|FATAL", l))[-400000:])
open(f"{OUT}/starts.txt", "w").write("\n".join(l for l in sh("logcat -b events -d").splitlines() if re.search(r"am_(proc_start|proc_died|kill|anr).*app\.vela", l)))
open(f"{OUT}/crash.txt", "w").write(sh("logcat -b crash -d") + "\n=====\n" + sh(f"dumpsys activity exit-info {PKG}")[:20000])
for i, f in enumerate(sh("ls -t /data/tombstones 2>/dev/null | grep -v pb; true").split()[:3]): open(f"{OUT}/tomb-{i}.txt", "w").write(sh(f"head -c 60000 /data/tombstones/{f}"))
# Why Android found the app silent, when it did.
for i, f in enumerate(sh("ls /data/anr 2>/dev/null; true").split()[:3]): adb("pull", f"/data/anr/{f}", f"{OUT}/anr-{i}.txt")
if FAILS: sys.exit("failed: " + "; ".join(FAILS))
if globals().get("GONE"): sys.exit("the app left the screen during the drive")

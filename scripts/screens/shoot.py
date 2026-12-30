"""Takes the pictures of the README on an emulator: the real app, a simulated drive, sample reports (relay.py), a sample podcast."""
import os, re, subprocess, sys, time
PKG, OUT = "app.vela.dev", "screens-out"
os.makedirs(OUT, exist_ok=True)
T0 = time.time()
part = os.environ.get("PART", "all")
NIGHT = part == "night"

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
    sh("uiautomator dump /sdcard/u.xml")
    x = sh("cat /sdcard/u.xml")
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
        time.sleep(2)
    print("  not on the screen:", label, "| there is:", [re.search(r'text="([^"]*)"', n)[1] for n, _ in nodes() if 'text=""' not in n][:25])
def clear():
    """The test phone's own launcher can stop answering, and its pop-up would cover the pictures."""
    for _ in range(5):
        if not find(".*isn.t responding"): return
        p = find("Close app") or find("Wait")
        if p: sh(f"input tap {p[0]} {p[1]}")
        time.sleep(2)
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
adb("reverse", "tcp:7777", "tcp:7777"); adb("reverse", "tcp:7778", "tcp:7778")
for apk in sys.argv[1:]: print(apk, adb("install", "-r", "-g", apk))
sh(f"settings put global hide_error_dialogs 1; settings put global sysui_demo_allowed 1; settings put system screen_off_timeout 1800000; cmd uimode night {"yes" if NIGHT else "no"}")
for c in ("enter", f"clock -e hhmm {'2121' if NIGHT else '0921'}", "network -e mobile hide", "battery -e level 86 -e plugged false", "notifications -e visible false"):
    sh(f"am broadcast -a com.android.systemui.demo -e command {c}")
# demoSends: a simulated drive sends no road report without it (the relay here is this machine's own).
sh(f"setprop debug.vela.tune.devCommands 1; setprop debug.vela.tune.demoSends 1; setprop debug.vela.tune.demoClock {1281 if NIGHT else 561}")

STEPS = dict(welcome_done=True, location_prompt_done=True, notif_prompt_done=True, voice_prompt_done=True, donate_prompt_done=True, car_prompt_done=True, drive_extras_2_done=True)
SET = dict(road_reports_on=True, media_controls=True, demo_drive=True, self_update_check=False)

if part in ("all", "tor"):
    setup(**SET); start(15); shot("tor-question")

SET.update(google_via_tor=False, road_zap_sats=210 if part == "amount" else 21, road_zap_wallet_label="relay.example", road_zap_payer=True)

if part in ("all", "badges"):
    # Two badges earned, the third halfway: the count the app keeps, written as the app writes it.
    setup(**SET); open("b.txt", "w").write("12;3;8;" + ",".join("%064x" % i for i in range(8)))
    d = f"/data/data/{PKG}/no_backup"; adb("push", "b.txt", "/data/local/tmp/b.txt")
    sh(f"mkdir -p {d}; cp /data/local/tmp/b.txt {d}/road_badges; u=$(stat -c %u /data/data/{PKG}); chown -R $u:$u {d}; restorecon -R {d}")
    start(15)
    if tap("Settings"):
        time.sleep(3)
        if tap("Road reports and zaps"):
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
        if tap("Road reports and zaps"): time.sleep(12); shot("week")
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
    sh("input tap 400 298"); time.sleep(3); sh("input text 'goodside%scoffee'"); time.sleep(12); shot("btc-typed"); sh("input keyevent 66"); time.sleep(25); clear(); shot("btc-google"); print("  google:", texts())
    stop()

if part in ("all", "settings"):
    setup(**SET); start(15); shot("map")
    dev("sim", "38.5449,-121.7405"); time.sleep(8); shot("map-davis")
    if tap("Settings"):
        time.sleep(3); shot("settings")
        if tap("Road reports and zaps"): time.sleep(2); shot("settings-reports"); sh("input keyevent 4"); time.sleep(2)
        for _ in range(6):
            if find("About"): break
            sh("input swipe 540 1800 540 700 400"); time.sleep(2)
        shot("settings-end")
        if tap("About"): time.sleep(3); shot("settings-about"); sh("input swipe 540 1900 540 600 400"); time.sleep(2); shot("settings-about-2")
    stop()

def drive(wait=8):
    start(15); dev("sim", "38.5449,-121.7405"); time.sleep(5)
    dev("route", "38.5766,-121.4932"); time.sleep(20); clear(); dev("start"); time.sleep(wait); clear()
def pull_up(): sh("input swipe 540 2230 540 900 350"); time.sleep(3)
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
        if tap("Pause the drive", tries=1): time.sleep(8); shot("trip-paused"); tap("Resume the drive", tries=2); time.sleep(3)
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
    for loc, page, button, tag in (("en-US", "Road reports and zaps", "Zap yourself 21 sats", ""), ("fr-CA", "Signalements.*", "Vous envoyer 21 sats", "-fr")):
        setup(**SET); sh(f"cmd locale set-app-locales {PKG} --locales {loc}"); start(15); clear()
        if tap("Settings|Param.tres"):
            time.sleep(3)
            if tap(page):
                time.sleep(4)
                for _ in range(12):
                    if find(button): break
                    sh("input swipe 540 1800 540 900 400"); time.sleep(1.5)
                sh("input swipe 540 1800 540 1200 400"); time.sleep(1.5); shot("zapself" + tag)
                print("  zap yourself:", tap(button)); time.sleep(5); shot("zapself-asked" + tag)
        stop()
    sh(f"cmd locale set-app-locales {PKG} --locales en-US")
    # A simulated drive as a driver has it: a report stays on the phone, and the app says so.
    sh("setprop debug.vela.tune.demoSends ''"); setup(**SET); drive()
    if tap("Report", tries=3): time.sleep(2); print("  police:", tap("Police", tries=2)); time.sleep(2); shot("simulated-sends-nothing")
    dev("end"); stop(); sh("setprop debug.vela.tune.demoSends 1")

if part in ("all", "receive"):
    # Where zaps arrive, with a zap wallet that only the screens see (screens.yml): the question, both answers, and the page after it.
    mine = "npub1" + "q" * 58 + "@npub.cash"
    W = dict(SET, kit_wallet=True, road_zap_payer=False)
    def zap_page(loc, **kv):
        setup(**W, **kv); sh(f"cmd locale set-app-locales {PKG} --locales {loc}"); start(15); clear()
        print("  address in the settings:", sh(f"grep -o 'road_zap_receive_address.>[^<]*' /data/data/{PKG}/shared_prefs/vela_settings.xml"), flush=True)
        if tap("Settings|Param.tres"): time.sleep(3); tap("Road reports and zaps|Signalements et zaps"); time.sleep(5)
    def down(label):
        for _ in range(14):
            if find(label): break
            sh("input swipe 540 1800 540 900 400"); time.sleep(1.5)
        sh("input swipe 540 1700 540 1300 400"); time.sleep(1.5)
    for loc, tag, yes, keep, last in (("en-US", "", "Yes, in my zap wallet", "Keep my address", "Zap yourself.*"), ("fr-CA", "-fr", "Oui, dans mon portefeuille", "Garder mon adresse", "Vous envoyer.*")):
        zap_page(loc, road_zap_receive_address="me@example.com"); shot("ask" + tag)
        print("  yes:", tap(yes)); time.sleep(4); shot("ask-yes" + tag)   # there is no wallet to publish it: the question says so and stays
        print("  keep:", tap(keep)); time.sleep(2); down(last); shot("kept" + tag)
        stop(); start(15); clear(); tap("Settings|Param.tres"); time.sleep(3); tap("Road reports and zaps|Signalements et zaps"); time.sleep(5)
        print("  asked again after a restart:", bool(find(keep)))
        zap_page(loc, road_zap_receive_address=mine); print("  asked when it is there already:", bool(find(keep))); down(last); shot("here" + tag)
        stop()
    sh(f"cmd locale set-app-locales {PKG} --locales en-US")
    n = 0
    for i in range(10): start(4); n += setup(**W, road_zap_receive_address=mine)
    print(f"  the app came back during the write: {n} of 10 times"); stop()

if part in ("all", "card"):
    # One card for a report: the warning, the question it turns into, and "Gone" on the driver's own report, which one of the two relays misses.
    import hashlib
    def flag(name, there): (open("/tmp/" + name, "w").write("1") if there else os.path.exists("/tmp/" + name) and os.remove("/tmp/" + name))
    def relays():
        for l in open("relay.txt"):
            if " sent 1316" in l or " sent 5 " in l: print("   relay", l.strip())
    def said():
        for l in sh(f"cat /data/data/{PKG}/files/diag_log.jsonl | grep roadreports").splitlines(): print("   log", l[:230])
    for loc, tag, ahead, asks, work, gone in (("en-US", "", " ahead", "Still there?", "Road work", "Gone"), ("fr-CA", "-fr", "Devant vous", "Toujours là", "Travaux", "Plus là")):
        flag("own1", not tag); flag("own2", bool(tag)); flag("busy2", False)
        setup(**SET, diag_enabled=True, road_reports_clean_before_at=Long(0), road_reports_last_at=Long(int(time.time()) - 5 * 86400)); sh(f"rm -f /data/data/{PKG}/files/diag_log.jsonl")
        d = f"/data/data/{PKG}/no_backup"; open("k.txt", "w").write(hashlib.sha256(b"navstr me").hexdigest()); adb("push", "k.txt", "/data/local/tmp/k.txt")
        sh(f"mkdir -p {d}; cp /data/local/tmp/k.txt {d}/road_report_key; u=$(stat -c %u /data/data/{PKG}); chown -R $u:$u {d}; restorecon -R {d}")
        sh(f"cmd locale set-app-locales {PKG} --locales {loc}"); drive(wait=2); flag("busy2", True)
        was, closed, answered, t0 = None, False, None, time.time()
        while time.time() - t0 < 300 and not (answered and time.time() - answered > 75):
            labels = [m[1] for n, _ in nodes() for m in [re.search(r'(?:text|content-desc)="([^"]+)"', n)] if m]
            now = next((l for l in labels if ahead in l or asks in l), None)
            if now != was:
                print(f"  [{time.time() - t0:4.0f}s] card: {now}", flush=True); was = now
                if now: shot(f"card-{'ask' if asks in now else 'ahead'}-{re.sub('[^a-z]+', '-', now.lower().replace(ahead.lower(), '').replace(asks.lower(), '')).strip('-')[:14]}{tag}")
            if now and ahead in now and "Pothole" in now and not closed:
                closed = True; print("  closed:", tap("Dismiss", tries=1)); time.sleep(1); shot("card-closed")
            if now and asks in now and work in now and answered is None:
                print("  gone:", tap(gone, tries=1)); answered = time.time(); time.sleep(2); shot("card-gone" + tag)
                if tag: break
                time.sleep(8); flag("busy2", False)
        if tag:
            # The app is closed before it could try again: the next start does.
            time.sleep(6); said(); relays(); stop(); flag("busy2", False); time.sleep(65); print("  started again"); start(25)
        else: time.sleep(60)
        said(); relays(); stop()
    sh(f"cmd locale set-app-locales {PKG} --locales en-US")

if part in ("all", "helped"):
    setup(**SET); drive()
    for kind in ("Police", "Pothole") if tap("Report", tries=3) else ():
        time.sleep(2); tap(kind, tries=2); time.sleep(3); shot("helped-sent-" + kind.lower()); time.sleep(9)
        if kind == "Police": tap("Report", tries=3)
    dev("end")
    for i in range(12): time.sleep(2); shot(f"helped-{i:02d}")
    stop()

if part in ("all", "drive", "night", "amount"):
    setup(**SET)
    sh("am start -n com.sats4ai.podcast/.Main"); time.sleep(3)
    start(15); dev("sim", "38.5449,-121.7405"); time.sleep(5)
    dev("route", "38.5766,-121.4932"); time.sleep(20); clear(); shot("route")
    dev("start"); time.sleep(8); clear(); shot("drive-000")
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
    dev("state"); dev("end")
open(f"{OUT}/logcat.txt", "w").write("\n".join(l for l in sh("logcat -d").splitlines() if re.search(r"Vela|AndroidRuntime|FATAL", l))[-400000:])
open(f"{OUT}/starts.txt", "w").write("\n".join(l for l in sh("logcat -b events -d").splitlines() if re.search(r"am_(proc_start|proc_died|kill).*app\.vela", l)))

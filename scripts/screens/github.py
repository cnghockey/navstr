"""Stands in for GitHub's release API on this machine: the real list of tags (tags.json) and the real newest release (latest.json), and
on top of them a release whose tag is its version, v1.2, with the app in new.apk. While /tmp/noline exists its notes lack the build line."""
import hashlib, http.server, json, os, sys, time
REPO, AT = "/repos/cnghockey/navstr", "http://127.0.0.1:7790"
tags, old = json.load(open("tags.json")), json.load(open("latest.json"))
apk = open("new.apk", "rb").read()

france = json.load(open("app/src/main/assets/france.json", encoding="utf-8"))
france.update(made="2099-01-01", gantries=[g for g in france["gantries"] if g[0] not in ("A13", "A14")])
FRANCE = json.dumps(france).encode()

# A release above the app that runs, which is 1.0.6 in the part "news".
V, B = ("1.0.7", 49) if os.environ.get("PART", "").startswith("news") else ("1.2", 44)
tolls = json.load(open("app/src/main/assets/tolls.json", encoding="utf-8"))
for road in tolls["roads"]:
    if road["id"] == "a30":
        for p in road["periods"]: p["bands"] = {"any": {"weekday": [[0, 777, 777]], "weekend": [[0, 777, 777]]}}
tolls["version"] = 20990101

def new():
    notes = f"NavSTR {V} for the test\n\n- **The address of this page says the version.** So it is easy to read.\n- **Two forms are read.** The old one too.\n\n"
    if not os.path.exists("/tmp/noline"): notes += f"build: {B}\n"
    # Named as a real release's: no file for this machine's chip, so the app has to take the one for every phone.
    file = lambda n: dict(name=n, size=len(apk), digest="sha256:" + hashlib.sha256(apk).hexdigest(), browser_download_url=f"{AT}/file/{n}")
    return dict(tag_name=f"v{V}", name=f"NavSTR {V} (a clean address)", draft=False, prerelease=False, body=notes, target_commitish="navstr",
                html_url=f"https://github.com/cnghockey/navstr/releases/tag/v{V}", assets=[file("navstr-all.apk"), file("navstr-arm64.apk")])

class H(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        p = self.path; body = None
        if p == f"{REPO}/releases/latest" or p == f"{REPO}/releases/tags/v{V}": body = new()
        elif p == f"{REPO}/releases/tags/{old['tag_name']}": body = old
        elif p == f"{REPO}/releases/tags/v1.0.6": body = dict(old, tag_name="v1.0.6", body=open("scripts/screens/notes-1.0.6.md", encoding="utf-8").read())
        # A newer France file than the app's, in which the A13 and the A14 are free.
        elif p == "/road-data/france-1.json": body = FRANCE
        elif p == "/road-data/france-1-manifest.json": body = dict(fileSha256=hashlib.sha256(FRANCE).hexdigest())
        # A newer toll file than the app's, in which the A-30 costs $7.77.
        elif p == "/road-data/tolls-manifest.json": body = dict(version=tolls["version"], url=f"{AT}/road-data/tolls.json")
        elif p == "/road-data/tolls.json": body = tolls
        elif p == f"{REPO}/git/matching-refs/tags/v": body = tags + [dict(ref=f"refs/tags/v{V}")]
        # The gas prices of France and Quebec, as the road-data job makes them (fuel/).
        f = "scripts/screens/fuel/" + os.path.basename(p)
        if p.startswith("/road-data/") and os.path.isfile(f): body = open(f, "rb").read()
        out = body if isinstance(body, bytes) else apk if p.startswith("/file/") else json.dumps(body).encode() if body else b'{"message":"Not Found"}'
        self.send_response(200 if body or p.startswith("/file/") else 404); self.send_header("Content-Length", str(len(out))); self.end_headers()
        print("asked", p, "->", len(out), flush=True)
        # While /tmp/slow exists the app comes at about 2 MB a second.
        for i in range(0, len(out), 1 << 18):
            self.wfile.write(out[i:i + (1 << 18)])
            if p.startswith("/file/") and os.path.exists("/tmp/slow"): time.sleep(0.12)
    def log_message(self, *a): pass

http.server.ThreadingHTTPServer(("127.0.0.1", 7790), H).serve_forever()

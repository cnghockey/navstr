"""Stands in for GitHub's release API on this machine: the real list of tags (tags.json) and the real newest release (latest.json), and
on top of them a release whose tag is its version, v1.2, with the app in new.apk. While /tmp/noline exists its notes lack the build line."""
import hashlib, http.server, json, os, sys, time
REPO, AT = "/repos/cnghockey/navstr", "http://127.0.0.1:7790"
tags, old = json.load(open("tags.json")), json.load(open("latest.json"))
apk = open("new.apk", "rb").read()

france = json.load(open("app/src/main/assets/france.json", encoding="utf-8"))
france.update(made="2099-01-01", gantries=[g for g in france["gantries"] if g[0] not in ("A13", "A14")])
FRANCE = json.dumps(france).encode()

def new():
    notes = "NavSTR 1.2 for the test\n\n- **The address of this page says the version.** So it reads v1.2.\n- **Two forms are read.** The old one too.\n\n"
    if not os.path.exists("/tmp/noline"): notes += "build: 44\n"
    # Named as a real release's: no file for this machine's chip, so the app has to take the one for every phone.
    file = lambda n: dict(name=n, size=len(apk), digest="sha256:" + hashlib.sha256(apk).hexdigest(), browser_download_url=f"{AT}/file/{n}")
    return dict(tag_name="v1.2", name="NavSTR 1.2 (a clean address)", draft=False, prerelease=False, body=notes, target_commitish="navstr",
                html_url="https://github.com/cnghockey/navstr/releases/tag/v1.2", assets=[file("navstr-all.apk"), file("navstr-arm64.apk")])

class H(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        p = self.path; body = None
        if p == f"{REPO}/releases/latest" or p == f"{REPO}/releases/tags/v1.2": body = new()
        elif p == f"{REPO}/releases/tags/{old['tag_name']}": body = old
        elif p == f"{REPO}/releases/tags/v1.0.6": body = dict(old, tag_name="v1.0.6", body=open("scripts/screens/notes-1.0.6.md", encoding="utf-8").read())
        # A newer France file than the app's, in which the A13 and the A14 are free.
        elif p == "/road-data/france-1.json": body = FRANCE
        elif p == "/road-data/france-1-manifest.json": body = dict(fileSha256=hashlib.sha256(FRANCE).hexdigest())
        elif p == f"{REPO}/git/matching-refs/tags/v": body = tags + [dict(ref="refs/tags/v1.2")]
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

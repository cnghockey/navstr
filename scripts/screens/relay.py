"""A Nostr relay for the pictures, on this machine only. It serves sample road reports along the road the app will take, and keeps
what it receives for as long as it runs. The app under test is built to ask this relay and no other (screens.yml), so no public relay sees any of it."""
import asyncio, hashlib, json, os, sys, time, urllib.request

A, B = (38.5449, -121.7405), (38.5766, -121.4932)  # Davis to the State Capitol in Sacramento, California
B32 = "0123456789bcdefghjkmnpqrstuvwxyz"

def geohash(lat, lng, n):
    la, lo, out, bits, ch, even = [-90.0, 90.0], [-180.0, 180.0], "", 0, 0, True
    while len(out) < n:
        r, v = (lo, lng) if even else (la, lat)
        mid = (r[0] + r[1]) / 2
        ch = ch * 2 + (v >= mid)
        r[0 if v >= mid else 1] = mid
        even, bits = not even, bits + 1
        if bits == 5: out, bits, ch = out + B32[ch], 0, 0
    return out

# Schnorr signatures as BIP-340 writes them, for keys that are worth nothing.
P = 2**256 - 2**32 - 977
N = 0xFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEBAAEDCE6AF48A03BBFD25E8CD0364141
G = (0x79BE667EF9DCBBAC55A06295CE870B07029BFCDB2DCE28D959F2815B16F81798, 0x483ADA7726A3C4655DA4FBFC0E1108A8FD17B448A68554199C47D08FFB10D4B8)

def add(a, b):
    if a is None or b is None: return a or b
    if a[0] == b[0] and a[1] != b[1]: return None
    m = (3 * a[0] * a[0] * pow(2 * a[1], -1, P) if a == b else (b[1] - a[1]) * pow(b[0] - a[0], -1, P)) % P
    x = (m * m - a[0] - b[0]) % P
    return x, (m * (a[0] - x) - a[1]) % P

def mul(k, p=G):
    out = None
    while k:
        if k & 1: out = add(out, p)
        p, k = add(p, p), k >> 1
    return out

def tagged(tag, data):
    t = hashlib.sha256(tag).digest()
    return hashlib.sha256(t + t + data).digest()

def sign(secret, msg, aux=bytes(32)):
    q = mul(secret)
    d = secret if q[1] % 2 == 0 else N - secret
    x = q[0].to_bytes(32, "big")
    k = int.from_bytes(tagged(b"BIP0340/nonce", bytes(a ^ b for a, b in zip(d.to_bytes(32, "big"), tagged(b"BIP0340/aux", aux))) + x + msg), "big") % N
    r = mul(k)
    if r[1] % 2: k = N - k
    rx = r[0].to_bytes(32, "big")
    e = int.from_bytes(tagged(b"BIP0340/challenge", rx + x + msg), "big") % N
    return rx + ((k + e * d) % N).to_bytes(32, "big")

# The first test vector of BIP-340.
assert sign(3, bytes(32)).hex().upper().startswith("E907831F80848D1069A5371B402410364BDF1C5F8307B0084C55F1CE2DCA8215")

def event(key, kind, tags, content, at):
    pub = mul(key)[0].to_bytes(32, "big").hex()
    raw = json.dumps([0, pub, at, kind, tags, content], separators=(",", ":"), ensure_ascii=False).encode()
    eid = hashlib.sha256(raw).digest()
    return dict(id=eid.hex(), pubkey=pub, created_at=at, kind=kind, tags=tags, content=content, sig=sign(key, eid).hex())

def road(A=A, B=B):
    u = f"https://routing.openstreetmap.de/routed-car/route/v1/driving/{A[1]},{A[0]};{B[1]},{B[0]}?overview=full&geometries=geojson"
    req = urllib.request.Request(u, headers={"User-Agent": "navstr-screens"})
    r = json.load(urllib.request.urlopen(req, timeout=30))["routes"][0]
    return [(y, x) for x, y in r["geometry"]["coordinates"]]

def along(line, meters):
    from math import cos, radians, hypot
    done = 0.0
    for p, q in zip(line, line[1:]):
        d = hypot((q[0] - p[0]) * 111320, (q[1] - p[1]) * 111320 * cos(radians(p[0])))
        if d and done + d >= meters:
            f = (meters - done) / d
            return p[0] + (q[0] - p[0]) * f, p[1] + (q[1] - p[1]) * f
        done += d
    return line[-1]

# How far along the road, what, and how many minutes ago.
REPORTS = [(1100, "police", 4), (2600, "pothole", 50), (4600, "accident", 12), (6600, "police", 9), (8600, "hazard", 4), (10600, "construction", 70)]
line, now = road(), int(time.time())
EVENTS = []
for i, (m, kind, ago) in enumerate(REPORTS):
    key, at = int.from_bytes(hashlib.sha256(b"navstr sample %d" % i).digest(), "big"), now - ago * 60
    lat, lng = (f"{v:.6f}" for v in along(line, m))
    la, lo = float(lat), float(lng)
    EVENTS.append(event(key, 1315, [["lat", lat], ["lon", lng], *[["g", geohash(la, lo, n)] for n in (4, 5, 6)], ["t", kind], ["expiration", str(at + 1209600)]], "", at))
# A busy week for "Satoshi, last 7 days": sent only while the file "busy" exists, far from the drive, each from a key of its own.
BUSY = []
for i in range(34):
    key, at = int.from_bytes(hashlib.sha256(b"navstr busy %d" % i).digest(), "big"), now - (i + 1) * 9000
    BUSY.append(event(key, 1315, [["lat", "36.100000"], ["lon", f"-120.{i:02d}0000"], *[["g", geohash(36.1, float(f"-120.{i:02d}"), n)] for n in (4, 5, 6)], ["t", "pothole"], ["expiration", str(at + 1209600)]], "", at))
# Two reports of the phone's own (its key is the hash below, which shoot.py writes on the phone), each only while its file exists.
MINE = int.from_bytes(hashlib.sha256(b"navstr me").digest(), "big")
OWN = {}
for name in ("own1", "own2"):
    at = now - 5 * 86400 - len(OWN) * 3600
    lat, lng = (f"{v:.6f}" for v in along(line, 1900))
    OWN[name] = event(MINE, 1315, [["lat", lat], ["lon", lng], *[["g", geohash(float(lat), float(lng), n)] for n in (4, 5, 6)], ["t", "construction"], ["expiration", str(at + 15 * 86400)]], "", at)
# On the A6 in France: a camera report of an hour ago, and one of five hours ago, as another app sends them.
FRANCE = road((46.090004, 4.744061), (46.243613, 4.798586))
for i, (m, ago) in enumerate([(6000, 60), (10000, 300)]):
    at = now - ago * 60; lat, lng = (f"{v:.6f}" for v in along(FRANCE, m))
    EVENTS.append(event(int.from_bytes(hashlib.sha256(b"navstr france %d" % i).digest(), "big"), 1315, [["lat", lat], ["lon", lng], *[["g", geohash(float(lat), float(lng), n)] for n in (4, 5, 6)], ["t", "speed_camera"], ["expiration", str(at + 30 * 86400)]], "", at))
print(len(line), "points of road,", len(EVENTS), "sample reports", flush=True)

# What the app sent: the newest of each `d` tag, as relays keep them, and every report. Each report gets a "still there" from another
# driver a moment later. The shared trip is written down as well, so that its page can be shown what the real app said.
class Relay:
    """Two of them, so that one can miss what the other gets. The second refuses every connection while the file "busy2" exists."""
    def __init__(self, port): self.port, self.sent, self.deleted = port, {}, set()
def keep(e, relay):
    SENT = relay.sent
    if e["kind"] == 5: relay.deleted |= {t[1] for t in e["tags"] if t[0] == "e"}
    d = next((t[1] for t in e["tags"] if t[0] == "d"), None)
    SENT[(e["pubkey"], d) if d else e["id"]] = e
    if e["kind"] == 30078: open("/tmp/trip.jsonl", "a").write(json.dumps(e) + "\n")
    if e["kind"] == 1315:
        key = int.from_bytes(hashlib.sha256(b"navstr witness").digest(), "big")
        v = event(key, 1316, [["e", e["id"]], ["status", "still_there"]], "", int(time.time()) + 1)
        SENT[v["id"]] = v

def wanted(e, f):
    if "kinds" in f and e["kind"] not in f["kinds"]: return False
    if "authors" in f and e["pubkey"] not in f["authors"]: return False
    if e["created_at"] < f.get("since", 0): return False
    return all(any(t[0] == k[1:] and t[1] in v for t in e["tags"]) for k, v in f.items() if k.startswith("#"))

# Who asked for what, so that a new event goes to them at once, as a relay does. The page that opens a shared trip is heard this way.
OPEN = {}
async def talk(ws, relay):
    try: await serve(ws, relay)
    finally: [OPEN.pop(k) for k in list(OPEN) if k[0] is ws]

async def serve(ws, relay):
    async for text in ws:
        m = json.loads(text)
        if m[0] == "CLOSE": OPEN.pop((ws, m[1]), None)
        if m[0] == "REQ":
            OPEN[(ws, m[1])] = m[2:]
            own = [e for name, e in OWN.items() if os.path.exists("/tmp/" + name)]
            hits = [e for e in EVENTS + own + list(relay.sent.values()) + (BUSY if os.path.exists("/tmp/busy") else []) if e["id"] not in relay.deleted and any(wanted(e, f) for f in m[2:])]
            print(relay.port, "asked", [f.get("kinds") for f in m[2:]], "->", len(hits), flush=True)
            for e in hits: await ws.send(json.dumps(["EVENT", m[1], e]))
            await ws.send(json.dumps(["EOSE", m[1]]))
        elif m[0] == "EVENT":
            keep(m[1], relay); print(time.strftime("%H:%M:%S"), relay.port, "sent", m[1]["kind"], len(m[1]["content"]), [t[1][:16] for t in m[1]["tags"] if t[0] in ("e", "status")], *[t[1] for t in m[1]["tags"] if t[0] == "t"], *["ends after %d s" % (int(t[1]) - m[1]["created_at"]) for t in m[1]["tags"] if t[0] == "expiration"], flush=True)
            await ws.send(json.dumps(["OK", m[1]["id"], True, ""]))
            for (to, sub), asked in list(OPEN.items()):
                if any(wanted(m[1], f) for f in asked):
                    try: await to.send(json.dumps(["EVENT", sub, m[1]]))
                    except Exception: pass

async def main():
    import websockets
    one, two = Relay(7777), Relay(7778)
    def busy(ws, request):
        if os.path.exists("/tmp/busy2"): return ws.respond(503, "busy")
    async with websockets.serve(lambda ws: talk(ws, one), "127.0.0.1", 7777), websockets.serve(lambda ws: talk(ws, two), "127.0.0.1", 7778, process_request=busy): await asyncio.Future()
if "--check" not in sys.argv: asyncio.run(main())

"""A Nostr relay for the pictures, on this machine only. It serves sample road reports along the road the app will take, and keeps
nothing it receives. The app under test is built to ask this relay and no other (screens.yml), so no public relay sees any of it."""
import asyncio, hashlib, json, sys, time, urllib.request
from coincurve import PrivateKey
import websockets

A, B = (38.5449, -121.7405), (38.5816, -121.4944)  # Davis to Sacramento, California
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

def event(key, kind, tags, content, at):
    pub = key.public_key_xonly.format().hex() if hasattr(key, "public_key_xonly") else key.public_key.format()[1:].hex()
    raw = json.dumps([0, pub, at, kind, tags, content], separators=(",", ":"), ensure_ascii=False).encode()
    eid = hashlib.sha256(raw).digest()
    return dict(id=eid.hex(), pubkey=pub, created_at=at, kind=kind, tags=tags, content=content, sig=key.sign_schnorr(eid).hex())

def road():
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
REPORTS = [(1100, "pothole", 50), (2600, "police", 6), (4600, "accident", 12), (6600, "police", 9), (8600, "hazard", 4), (10600, "construction", 70)]
line, now = road(), int(time.time())
EVENTS = []
for i, (m, kind, ago) in enumerate(REPORTS):
    key, at = PrivateKey(hashlib.sha256(b"navstr sample %d" % i).digest()), now - ago * 60
    lat, lng = (f"{v:.6f}" for v in along(line, m))
    la, lo = float(lat), float(lng)
    EVENTS.append(event(key, 1315, [["lat", lat], ["lon", lng], *[["g", geohash(la, lo, n)] for n in (4, 5, 6)], ["t", kind], ["expiration", str(at + 1209600)]], "", at))
print(len(line), "points of road,", len(EVENTS), "sample reports", flush=True)

def wanted(e, f):
    if "kinds" in f and e["kind"] not in f["kinds"]: return False
    if "authors" in f and e["pubkey"] not in f["authors"]: return False
    if e["created_at"] < f.get("since", 0): return False
    return all(any(t[0] == k[1:] and t[1] in v for t in e["tags"]) for k, v in f.items() if k.startswith("#"))

async def talk(ws, *_):
    async for text in ws:
        m = json.loads(text)
        if m[0] == "REQ":
            hits = [e for e in EVENTS if any(wanted(e, f) for f in m[2:])]
            print("asked", [f.get("kinds") for f in m[2:]], "->", len(hits), flush=True)
            for e in hits: await ws.send(json.dumps(["EVENT", m[1], e]))
            await ws.send(json.dumps(["EOSE", m[1]]))
        elif m[0] == "EVENT":
            await ws.send(json.dumps(["OK", m[1]["id"], True, ""]))

async def main():
    async with websockets.serve(talk, "127.0.0.1", 7777): await asyncio.Future()
if "--check" not in sys.argv: asyncio.run(main())

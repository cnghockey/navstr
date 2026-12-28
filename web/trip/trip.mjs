// A shared trip of NavSTR. The key is in the link, behind the #, which the browser sends to nobody. The relays give this page a
// locked text, and it is unlocked here.
import * as maplibregl from './lib/maplibre-gl.mjs'
import { lineOf, open, tripOf } from './seal.mjs'
import { clock, far, lang, time, words } from './words.mjs'

const RELAYS = ['wss://relay.damus.io', 'wss://nos.lol', 'wss://relay.primal.net', 'wss://offchain.pub']
const KIND = 30078
const LATE_S = 90 // The phone speaks every 20 s.
const KEEP_S = 3600 // Relays may drop a trip that was silent for this long, and this page does too.

const $ = (id) => document.getElementById(id)
// Only what changed is written: a screen reader reads aloud what is.
const say = (at) => { for (const id of ['to', 'head', 'rest', 'note']) if ($(id).textContent !== (at[id] ?? '')) $(id).textContent = at[id] ?? '' }
const now = () => Date.now() / 1000

document.documentElement.lang = lang
document.title = words.title
$('who').textContent = words.who
$('fit').textContent = words.fit

let trip, car, line, ends
let heardAt = 0 // by this device's clock, which may differ from the phone's
let given = 0 // relays that sent all they hold
const made = {} // the time of the newest event of each name
const sockets = new Set()
let telling = false, opened // the note to the phone that this page was opened: whether it is being made, and the note

// The map
let map, carMark, endMark, ready = false, free = false

function drawMap() {
  const dark = matchMedia('(prefers-color-scheme: dark)').matches
  try {
    map = new maplibregl.Map({ container: 'map', style: `https://tiles.openfreemap.org/styles/${dark ? 'fiord' : 'liberty'}`, center: [0, 25], zoom: 1, attributionControl: { compact: true } })
  } catch { return } // No WebGL: the words say it all.
  const mark = (name) => new maplibregl.Marker({ element: Object.assign(document.createElement('div'), { className: name }) })
  carMark = mark('car'); endMark = mark('end')
  map.on('load', () => {
    map.addSource('line', { type: 'geojson', data: { type: 'FeatureCollection', features: [] } })
    map.addLayer({ id: 'line', type: 'line', source: 'line', layout: { 'line-cap': 'round', 'line-join': 'round' }, paint: { 'line-color': dark ? '#35c07a' : '#0b8f4d', 'line-width': 6 } })
    ready = true
    show()
  })
  for (const e of ['dragstart', 'zoomstart']) map.on(e, (ev) => { if (ev.originalEvent) { free = true; $('fit').hidden = !car?.at } })
  $('fit').onclick = () => { free = false; $('fit').hidden = true; frame() }
}

/** The line from the car on: what is behind it was driven already. All of it while the car's place is not told. */
function ahead() {
  if (!line || !car?.at) return line ?? []
  const [y, x] = car.at, k = Math.cos(y * Math.PI / 180)
  let best = Infinity, next = 0
  for (let i = 1; i < line.length; i++) {
    const [ax, ay] = line[i - 1], [bx, by] = line[i]
    const dx = (bx - ax) * k, dy = by - ay, px = (x - ax) * k, py = y - ay
    const f = Math.max(0, Math.min(1, (px * dx + py * dy) / (dx * dx + dy * dy || 1)))
    const off = Math.hypot(px - f * dx, py - f * dy)
    if (off < best) { best = off; next = i }
  }
  return [[x, y], ...line.slice(next)]
}

function frame() {
  const box = new maplibregl.LngLatBounds()
  for (const p of ahead()) box.extend(p)
  if (car?.at) box.extend([car.at[1], car.at[0]])
  if (!box.isEmpty()) map.fitBounds(box, { padding: 60, maxZoom: 15, duration: 600 })
}

function show() {
  if (!map) return
  if (ready) map.getSource('line').setData({ type: 'FeatureCollection', features: line ? [{ type: 'Feature', properties: {}, geometry: { type: 'LineString', coordinates: ahead() } }] : [] })
  if (car?.at) carMark.setLngLat([car.at[1], car.at[0]]).addTo(map); else carMark.remove()
  if (ends) endMark.setLngLat([ends[1], ends[0]]).addTo(map); else endMark.remove()
  if (!free) frame()
}

// The words
function tell() {
  if (car && !over() && now() - heardAt > KEEP_S) { car = line = ends = undefined; show() }
  if (!car) {
    if (!navigator.onLine) return say({ head: words.offline })
    return say(given ? { head: words.nothing, note: words.nothingWhy } : { head: words.looking })
  }
  const to = car.to ? words.to(car.to) : words.on
  if (car.s === 'arrived') return say({ to: car.to, head: words.arrived, note: words.over })
  if (car.s === 'ended') return say({ to: car.to, head: words.ended, note: words.over })
  const age = now() - heardAt
  say({
    to: car.s === 'paused' ? `${to}. ${words.paused}.` : to,
    head: words.arrives(clock(car.eta)),
    rest: words.left(time(Math.max(60, car.eta - now())), car.m === undefined ? '' : far(car.m)),
    note: [age > LATE_S ? words.late(time(age)) : words.heard(time(age)), car.held && words.held, car.sim && words.sim].filter(Boolean).join(' '),
  })
}

async function take(event, live) {
  const name = event.tags?.find((t) => t[0] === 'd')?.[1]
  if (event.kind !== KIND || (name !== trip.id && name !== trip.lineId) || event.created_at <= (made[name] ?? 0)) return
  const said = await open(trip, event.content)
  if (!said || event.created_at <= (made[name] ?? 0)) return
  made[name] = event.created_at
  if (name === trip.id) {
    car = said
    // One that a relay had kept was heard when it was made, by the phone's clock.
    heardAt = live ? now() : Math.min(now(), event.created_at)
  } else {
    line = said.line ? lineOf(said.line) : undefined
    ends = said.end
  }
  if (car?.s === 'arrived' || car?.s === 'ended') { line = ends = undefined; sockets.forEach((ws) => ws.close()) }
  show(); tell()
  if (car?.seen && !over()) tellOpened()
}

/** Tells the phone, once, that somebody looks. A page that an app loads for a preview is not looked at, and says nothing. */
async function tellOpened() {
  if (telling || document.visibilityState !== 'visible') return
  telling = true
  try {
    const { browserKey, note } = await import('./seen.mjs')
    opened = JSON.stringify(['EVENT', await note(trip, browserKey(trip), Math.floor(now()))])
  } catch { return }
  for (const ws of sockets) if (ws.readyState === WebSocket.OPEN) ws.send(opened)
  $('who').textContent = `${words.who} ${words.seen}`
}

const over = () => car?.s === 'arrived' || car?.s === 'ended'

function listen(url, wait = 2) {
  if (over()) return
  const ws = new WebSocket(url)
  let live = false // past what the relay had kept
  sockets.add(ws)
  ws.onopen = () => {
    wait = 2
    ws.send(JSON.stringify(['REQ', 'trip', { kinds: [KIND], '#d': [trip.id, trip.lineId] }]))
    if (opened) ws.send(opened)
  }
  ws.onmessage = (m) => {
    let said
    try { said = JSON.parse(m.data) } catch { return }
    if (said[0] === 'EVENT') take(said[2], live)
    else if (said[0] === 'EOSE') { live = true; given++; tell() }
  }
  ws.onclose = () => { sockets.delete(ws); setTimeout(() => listen(url, Math.min(60, wait * 2)), wait * 1000) }
}

async function start() {
  trip = await tripOf(location.hash)
  if (!trip) return say({ head: words.cut, note: words.cutWhy })
  drawMap()
  tell()
  setInterval(tell, 5000)
  RELAYS.forEach((url) => listen(url))
}

addEventListener('visibilitychange', () => { if (car?.seen && !over()) tellOpened() })
addEventListener('hashchange', () => location.reload())
start()

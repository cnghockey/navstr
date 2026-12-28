// node --test web/test/seal.test.mjs
// The same trip as in TripShareTest.kt: what the phone locks, this page reads.
import assert from 'node:assert/strict'
import test from 'node:test'
import { schnorr } from '../trip/lib/noble-secp256k1.mjs'
import { lineOf, open, seal, tripOf } from '../trip/seal.mjs'
import { browserKey, note } from '../trip/seen.mjs'

const LINK = '#AxIhMD9OXWx7ipmot8bV5A'
const SEALED = 'AQIDBAUGBwgJCgsMY0zK6F4K/iPkvk27RTYzap2cS48NmDNl4OhjykAtEZUdbmEqGFtrx2HgncB+TJwzYGqbGLdCp8R8giJPpuQgYSwuNUQVhyDN3LoC'

test('a trip sealed on the phone opens with the key in the link', async () => {
  const trip = await tripOf(LINK)
  assert.equal(trip.id, '92f7f38a6312c0e6b0b3b06af4435421')
  assert.equal(trip.lineId, '92f7f38a6312c0e6b0b3b06af4435421-line')
  assert.deepEqual(await open(trip, SEALED), { s: 'on', to: 'Café des Arts', at: [38.54491, -121.74052] })
})

test('another key, or a changed text, opens nothing', async () => {
  assert.equal(await open(await tripOf('#AxIhMD9OXWx7ipmot8bV5Q'), SEALED), null)
  assert.equal(await open(await tripOf(LINK), SEALED.replace('Y0zK', 'Y0zL')), null)
  assert.equal(await open(await tripOf(LINK), 'not base64!'), null)
})

test('the page locks as the phone does', async () => {
  const trip = await tripOf(LINK)
  assert.equal(await seal(trip, { s: 'on', to: 'Café des Arts', at: [38.54491, -121.74052] }, Uint8Array.from({ length: 12 }, (_, i) => i + 1)), SEALED)
})

// TripShareTest.kt reads this very note.
const NOTE = {
  id: 'df3ff1a21446b692a046383aa1a5d200963ab11f96fb38d8a0ee26cb0b02a4e1', pubkey: '62c0a046dacce86ddd0343c6d3c7c79c2208ba0d9c9cf24a6d046d21d21f90f7',
  created_at: 1800000000, kind: 30078, tags: [['d', '92f7f38a6312c0e6b0b3b06af4435421-seen'], ['expiration', '1800003600']],
  content: 'BgYGBgYGBgYGBgYGy5iH5PyNrJB2wQMidEd1ibmYZCBEXquKYP+FagBvamwXp4bKQdg2Ee39GFSJwpDayNqWeLrfw9JUM2NcCSuFqt2kFLkFfYw+UE80Mh9pH+s736cbOyctp09O',
  sig: 'f3174df4a20c1091f5effc1b8658b6f95cb5ffce4bf6e3c329a814fb83a4c5e3b0f37f43b5b457077628fcd79449b59e83d7524a36d6b6bded5c70af06456769',
}
const KEY = new Uint8Array(32).fill(5)

test('the note that the page was opened is the one the phone reads', async () => {
  const trip = await tripOf(LINK)
  const made = await note(trip, KEY, 1800000000, new Uint8Array(12).fill(6), new Uint8Array(32))
  assert.deepEqual(made, NOTE)
  assert.deepEqual(await open(trip, made.content), { who: made.pubkey })
  const bytes = (s) => Uint8Array.from(Buffer.from(s, 'hex'))
  assert.ok(await schnorr.verifyAsync(bytes(made.sig), bytes(made.id), bytes(made.pubkey)))
})

test('a browser that opens the page again is the same one, and another trip gets another key', async () => {
  const kept = new Map(), store = () => ({ getItem: (k) => kept.get(k) ?? null, setItem: (k, v) => kept.set(k, v) })
  const trip = await tripOf(LINK), other = await tripOf('#AxIhMD9OXWx7ipmot8bV5Q')
  const key = browserKey(trip, store)
  assert.deepEqual(browserKey(trip, store), key)
  assert.notDeepEqual(browserKey(other, store), key)
  assert.equal(kept.size, 1)
  assert.equal(browserKey(trip, () => { throw new Error('blocked') }).length, 32)
})

test('a link that was cut is not a trip', async () => {
  for (const hash of ['', '#', '#AxIhMD9OXWx7ipmot8bV', '#AxIhMD9OXWx7ipmot8bV5A?x', '#AxIhMD9OXWx7 pmot8bV5A']) assert.equal(await tripOf(hash), null)
})

test('the line is read as the app writes it', () => {
  assert.deepEqual(lineOf('_p~iF~ps|U_ulLnnqC_mqNvxq`@'), [[-120.2, 38.5], [-120.95, 40.7], [-126.453, 43.252]])
})

// node --test web/test/seal.test.mjs
// The same trip as in TripShareTest.kt: what the phone locks, this page reads.
import assert from 'node:assert/strict'
import test from 'node:test'
import { lineOf, open, tripOf } from '../trip/seal.mjs'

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

test('a link that was cut is not a trip', async () => {
  for (const hash of ['', '#', '#AxIhMD9OXWx7ipmot8bV', '#AxIhMD9OXWx7ipmot8bV5A?x', '#AxIhMD9OXWx7 pmot8bV5A']) assert.equal(await tripOf(hash), null)
})

test('the line is read as the app writes it', () => {
  assert.deepEqual(lineOf('_p~iF~ps|U_ulLnnqC_mqNvxq`@'), [[-120.2, 38.5], [-120.95, 40.7], [-126.453, 43.252]])
})

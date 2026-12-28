// The note to the phone that this page was opened. It is loaded only when the phone asks for it (`seen` in what the phone says).
import { schnorr, utils } from './lib/noble-secp256k1.mjs'
import { seal } from './seal.mjs'

const KIND = 30078
const KEEP_S = 3600
const hex = (b) => [...b].map((x) => x.toString(16).padStart(2, '0')).join('')
const unhex = (s) => Uint8Array.from(s.match(/../g), (x) => parseInt(x, 16))

/**
 * This browser's key for the trip. It is random, it signs nothing else, and only the last trip's is kept: the page counts once
 * when it is opened again. A browser that keeps nothing counts each time; one that blocks the store throws at the mention of it.
 */
export function browserKey(trip, store = () => localStorage) {
  try {
    const kept = JSON.parse(store().getItem('trip'))
    if (kept?.id === trip.id) return unhex(kept.key)
  } catch {}
  const key = utils.randomSecretKey()
  try { store().setItem('trip', JSON.stringify({ id: trip.id, key: hex(key) })) } catch {}
  return key
}

/** The note as an event. The name in it is sealed: a relay cannot make one, and one that is copied counts for the same browser. */
export async function note(trip, key, at, iv, aux) {
  const pubkey = hex(schnorr.getPublicKey(key))
  const tags = [['d', trip.seenId], ['expiration', String(at + KEEP_S)]]
  const content = await seal(trip, { who: pubkey }, iv)
  const id = new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(JSON.stringify([0, pubkey, at, KIND, tags, content]))))
  return { id: hex(id), pubkey, created_at: at, kind: KIND, tags, content, sig: hex(await schnorr.signAsync(id, key, aux)) }
}

// How the phone locks a trip (core/.../data/TripShare.kt), read back. No page in here, so that it can be tested alone.

const utf8 = new TextEncoder()
const bytes = (base64) => Uint8Array.from(atob(base64), (c) => c.charCodeAt(0))
const digest = async (use, key) => new Uint8Array(await crypto.subtle.digest('SHA-256', new Uint8Array([...utf8.encode(use), ...key])))

/** What the link holds behind its #: the key, and from it the names of the trip's events. Null for a link that was cut. */
export async function tripOf(hash) {
  const text = hash.replace(/^#/, '')
  if (!/^[A-Za-z0-9_-]{22}$/.test(text)) return null
  const key = bytes(text.replaceAll('-', '+').replaceAll('_', '/') + '==')
  const id = [...await digest('navstr trip id', key)].map((b) => b.toString(16).padStart(2, '0')).join('').slice(0, 32)
  const lock = await crypto.subtle.importKey('raw', await digest('navstr trip key', key), 'AES-GCM', false, ['encrypt', 'decrypt'])
  return { id, lineId: id + '-line', seenId: id + '-seen', lock }
}

/** What this page says to the phone, locked as the phone locks. */
export async function seal(trip, said, iv = crypto.getRandomValues(new Uint8Array(12))) {
  const text = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, trip.lock, utf8.encode(JSON.stringify(said))))
  return btoa(String.fromCharCode(...iv, ...text))
}

/** What an event says, or null when it was not locked with this trip's key. */
export async function open(trip, content) {
  try {
    const b = bytes(content)
    return JSON.parse(new TextDecoder().decode(await crypto.subtle.decrypt({ name: 'AES-GCM', iv: b.slice(0, 12) }, trip.lock, b.slice(12))))
  } catch { return null }
}

/** An encoded polyline as [longitude, latitude] pairs. */
export function lineOf(text) {
  const out = []
  let i = 0, lat = 0, lng = 0
  const next = () => {
    let shift = 0, v = 0, b
    do { b = text.charCodeAt(i++) - 63; v |= (b & 31) << shift; shift += 5 } while (b >= 32)
    return v & 1 ? ~(v >> 1) : v >> 1
  }
  while (i < text.length) { lat += next(); lng += next(); out.push([lng / 1e5, lat / 1e5]) }
  return out
}

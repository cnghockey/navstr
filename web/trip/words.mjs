const EN = {
  to: (p) => `On the way to ${p}`, on: 'On the way', arrives: (t) => `Arrives ${t}`, left: (a, b) => b ? `${a} left, ${b}` : `${a} left`,
  paused: 'Stopped for a while', arrived: 'Arrived', ended: 'The driver stopped sharing',
  over: 'This trip is over. Its place is off the map.',
  held: 'Near the driver\'s home or work, NavSTR does not show the place.',
  sim: 'This is a simulated drive. Nobody is on the road.',
  heard: (a) => `Updated ${a} ago.`, late: (a) => `Last heard ${a} ago. The phone may have no network.`,
  looking: 'Looking for the trip…', nothing: 'Nothing here yet', nothingWhy: 'The trip is over, or the phone has no network. This page keeps looking.',
  cut: 'This link is not complete', cutWhy: 'Ask for it again, and open all of it.',
  offline: 'No connection', fit: 'Show the car', who: 'Only somebody with this link can read this trip.', seen: 'The driver sees that it was opened, not by whom.', title: 'Follow my trip',
}
const FR = {
  to: (p) => `En route vers ${p}`, on: 'En route', arrives: (t) => `Arrivée ${t}`, left: (a, b) => b ? `Encore ${a}, ${b}` : `Encore ${a}`,
  paused: 'Arrêt en cours', arrived: 'Arrivé à destination', ended: 'Le partage est terminé',
  over: 'Ce trajet est terminé. Sa position n\'est plus affichée.',
  held: 'Près du domicile ou du travail du conducteur, NavSTR n\'affiche pas la position.',
  sim: 'Ceci est un trajet simulé. Personne n\'est sur la route.',
  heard: (a) => `Mis à jour il y a ${a}.`, late: (a) => `Dernière nouvelle il y a ${a}. Le téléphone n\'a peut-être pas de réseau.`,
  looking: 'Recherche du trajet…', nothing: 'Rien à afficher pour l\'instant', nothingWhy: 'Le trajet est terminé, ou le téléphone n\'a pas de réseau. Cette page continue de chercher.',
  cut: 'Ce lien est incomplet', cutWhy: 'Demandez-le de nouveau, et ouvrez-le en entier.',
  offline: 'Pas de connexion', fit: 'Voir la voiture', who: 'Seules les personnes qui ont ce lien peuvent lire ce trajet.', seen: 'Le conducteur voit qu\'il a été ouvert, mais pas par qui.', title: 'Suivre mon trajet',
}

export const lang = navigator.language.toLowerCase().startsWith('fr') ? 'fr' : 'en'
export const words = lang === 'fr' ? FR : EN

const MILES = ['US', 'GB', 'LR', 'MM']
const miles = MILES.includes(new Intl.Locale(navigator.language).maximize().region)
const unit = (n, u, digits = 0) => new Intl.NumberFormat(navigator.language, { style: 'unit', unit: u, unitDisplay: 'short', maximumFractionDigits: digits }).format(n)

export const clock = (s) => new Date(s * 1000).toLocaleTimeString(navigator.language, { hour: 'numeric', minute: '2-digit' })
export const far = (m) => miles ? unit(m / 1609.344, 'mile', m < 16093 ? 1 : 0) : m < 1000 ? unit(Math.round(m / 50) * 50, 'meter') : unit(m / 1000, 'kilometer', m < 10000 ? 1 : 0)
export function time(s) {
  if (s < 60) return unit(Math.max(0, Math.round(s)), 'second')
  const min = Math.round(s / 60)
  return min < 60 ? unit(min, 'minute') : unit(Math.floor(min / 60), 'hour') + (min % 60 ? ' ' + unit(min % 60, 'minute') : '')
}

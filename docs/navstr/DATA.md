# The data in NavSTR, and how it stays fresh

NavSTR knows things that change: prices, tolls, radars, zones. This page says who renews each one, and what a person still has to do.

**You don't have to remember any of it.** A job looks at everything on this page, and opens an [issue](https://github.com/cnghockey/road-data/issues) when something needs a person. GitHub sends an email for it. The issue closes by itself when it is over.

## Renewed by NavSTR's own job

The job is in [road-data](https://github.com/cnghockey/road-data). It runs about every 10 minutes and publishes small files, which the phones read.

| What | Looked at | The phone asks for it | If it fails |
|---|---|---|---|
| Road works in Ontario | every 10 minutes | on a drive there | An issue after 6 hours. An old incident is not shown |
| Road works in Montreal | every hour | on a drive there | An issue after 12 hours, or when the city stops renewing its file |
| Road works in Georgia, Omaha and Austin (Texas) | every 20 minutes for Georgia, every hour for the two cities | on a drive there | An issue after 12 hours, or when the agency stops renewing its file |
| Gas prices in France | every 30 minutes | at most every 3 hours, for a gas station there | An issue after a day |
| Gas prices in Quebec | every 3 hours | the same | An issue after 3 days |
| Toll prices of the 407 ETR, the A-25 and the A-30 | once a day: the 407's from its page, the others from our own list (see below) | at each start | An issue after 2 weeks, or the same day if the 407's page changed in a way the job can't read |
| Places and brands of the gas stations in France | once a week | never: the job uses it | An issue after 2 weeks |
| **Tolls with no barrier, low-emission zones and radars in France** | once a week | once a week, if you or a route are in or near France. Without a network, the phone keeps the file it has | An issue after 2 weeks, or the same day if the source changed in a way the job doesn't understand |

The road works of all other places come straight from the road agencies, on a drive there. Which agencies, and where their files are, is a list: [one small text file for each place](https://github.com/cnghockey/road-data/tree/main/places). The phones ask for the list about once a day.

A new file that looks wrong is not published: too few radars, a toll road with no gantry, hours that can't be read. The phones keep the last good one.

## Renewed by the Vela project

NavSTR is made from [Vela](https://github.com/PimpinPumpkin/Vela) and reads the files its jobs make: maps, offline routes and places, speed limits, house numbers, buildings, stop signs, speed cameras, license plate cameras and gas prices in the UK. NavSTR's job looks once a day at the age of each one, and opens an issue if one stops.

## Renewed by a person

| What | Where | Good until |
|---|---|---|
| Toll prices of the MTA's bridges and tunnels (New York) | `tools/tolls/us-roads.json` | February 28, 2027 |
| Toll price of the A-25 (Quebec) | `tools/tolls/roads.json` | May 31, 2027 |
| Toll price of the A-30 (Quebec) | `tools/tolls/roads.json` | January 31, 2028 |
| Toll prices of the New York State Thruway and the Port Authority | `tools/tolls/us-roads.json` | December 31, 2027 |
| The price of bitcoin, for the dollars beside sats | `SatsUsd.kt` | 92 days after each release |
| The four speed cameras of British Columbia that the map does not have | `NOT_MAPPED` in `RoadFeatures.kt`, from the province's [list of tickets by camera](https://catalogue.data.gov.bc.ca/dataset/intersection-safety-camera-violation-tickets-by-location) | No end. A new list comes out once a year |
| The law on radars and police reports in each country | `RadarLaw.kt` | Read it again before December 31, 2027. Then change the day in road-data's `watch.py` |

The issue opens 45 days before the day in the last column. If nobody does anything, NavSTR shows no price after that day. It never shows an old one.

## When somebody suggests a place

Anyone can do that, [on GitHub](https://github.com/cnghockey/road-data/issues/new?template=add_place.yml) or in the app (Settings > Navigation > Add my area). Both end as an issue with the label `place`. A robot tests the link and answers in it within a minute or two. What comes from the app is read once an hour, and only a link that works gets an issue.

1. Look at the issues with the label [`works`](https://github.com/cnghockey/road-data/issues?q=is%3Aopen+label%3Aworks). The robot's answer has the file it would add.
2. Ask yourself: is this the road agency's own file, and do they let others use it?
3. Yes: put the label **`yes`** on the issue. The robot tests the link again, adds the file and closes the issue. The phones have the place within a day, with no new version of NavSTR. Does its license ask for credit, as Spain's does? Then name the agency in `settings_road_works_hint` too, for the next version.
4. No: write why, and close the issue.

The label `by hand` means that the agency turned the robot away, as some do with every computer in a data center. Test the link from a home connection: `python3 places.py look https://...` in road-data. If it works, write the file yourself.

The label `needs help` means that the robot could not read the link. Often the person only has to find the data file. Sometimes it is a format that needs a reader: that is code, in `RoadEventFeeds.kt`.

**To take a place out**, delete its file in `places/`. The phones forget it within a day.

## What to do when an issue opens

**A toll price ends.** Find the new price on the page the issue links. Add a period to the road in the file it names.

- `roads.json` (Canada): push it to the `navstr` branch. The phones have the price a day later, with no new version of NavSTR.
- `us-roads.json` (New York): run `scripts/build-us-tolls.py`, and put it in the next release.

**A gantry on a road the job doesn't know.** Look at it on the map the issue links.

- It is a new toll with no barrier: add the road, its box and the site where it is paid to `ROADS` in road-data's `france.py`. The next run publishes it, and the phones have it within a week, with no new version of NavSTR. Expected in 2027: the A40 between Passy and Annemasse.
- It is something else, such as an entry with no ticket: add its place to `ORDINARY`.

**A new low-emission zone.** Add its city to `CITIES`, in the same file.

**A city has no zone any more.** Check that on the city's site. If it is true, close the issue. If not, the source lost it, and a word to them is the way to get it back.

**A file of the Vela project is old.** Look at the [runs of its jobs](https://github.com/PimpinPumpkin/Vela/actions). NavSTR keeps working with the last file.

## The copy inside the app

The app carries one copy of the France file, the list of places and the toll prices, for a phone that never had a network. Before a release, make all three new:

```
curl -fo app/src/main/assets/france.json https://cnghockey.github.io/road-data/france-1.json
curl -fo app/src/main/assets/places.json https://cnghockey.github.io/road-data/places.json
python scripts/build-tolls.py --previous app/src/main/assets/tolls.json
```

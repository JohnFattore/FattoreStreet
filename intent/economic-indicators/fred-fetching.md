# FRED Fetching

## Why

Carries out *Any FRED series can be requested, not only the ones the page shows* in
[economic indicators](README.md), and shows why *The page survives a FRED outage* isn't met yet.
The series are not stored today; they pass through a cache, and a reader planning the scheduled
refresh the branch calls for needs to know what that cache does and doesn't protect against.

## How

### The request path
The web app asks the market-data service for every series the page needs in one request, listing
each series ID and whether it wants the year-over-year form. The service needs no sign-in for this.
It checks each ID's shape (capital letters and digits, short) but not that it is one of the page's
series, so any FRED series can be asked for. For each one it calls FRED's observations API with the
platform's FRED key, asking FRED itself for percent change from a year earlier when the
year-over-year form is wanted, and returns each series as dated readings, oldest first. Every FRED
call has a connect and read timeout, so a hung FRED fails the request rather than holding a server
thread. (inferred)

### Missing observations
FRED marks a missing observation, such as a market holiday, with a placeholder instead of a number.
Those observations are dropped as the response is read, so they never reach the chart as zero.
(inferred)

### The cache
Each series, in each form, is cached in Redis, the same instance the main API uses, for about a
day, so a page view costs FRED calls only when an entry has expired, and readings are never more
than a day behind FRED. An empty result is never cached, so one bad payload doesn't hide a series
for a day. Redis is optional: if it can't be reached, the service logs it and calls FRED directly.
(inferred)

### Why it doesn't survive an outage yet
The cache is the only copy. Once an entry expires, the next view asks FRED again, and if FRED is
down that series fails. Because the page asks for all its series in one request, one failed series
fails the whole response, and the page shows an error instead of any indicators. The scheduled
refresh into PostgreSQL that the branch calls for would replace the cache as the page's source and
let it show the last stored readings through an outage. (inferred)

## Open questions

- **One failed series fails all.** Until readings are stored, should a single series' failure be
  returned as missing for that series alone, so the rest of the page still shows?

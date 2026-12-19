# Browser List

## Why

Carries out *A user can add and remove securities to follow*, *The watch list shows each
security's recent performance and key fundamentals at a glance*, *Each entry links to its security
page*, *A new watch list starts with broad market funds* and *The watch list lives in the browser and
needs no sign-in* in [watch list](README.md). Because nothing is stored on a server, a reader looking for the watch list in the
main API's data won't find it, and a change that moves it there changes who owns it.

## How

### Where the list lives
The list is just an ordered set of tickers, kept in the browser's local storage and mirrored into
the web app's state when the page opens. No backend sees it, so it needs no account and survives a
reload, but not a change of browser or device. The first time a browser opens the page with nothing
stored, the list is seeded with a total US market fund and an S&P 500 fund and saved, so a visitor
who empties the list on purpose keeps an empty list. (inferred)

### Adding and removing
Adding a ticker first refuses one already on the list, then asks the main API for a live quote for
it. Only a ticker that comes back with a price is added; anything else shows an error on the page
and leaves the list alone, which keeps misspelt or unknown tickers out. Removing is immediate and
local. A search box beside the form opens a security's page by name or ticker (see
[security search](../security-search/README.md)). (inferred)

### What each row shows
The table has two views the user can switch between:

- **Performance**, built from the same per-security snapshot as the benchmark table (see
  [benchmark snapshot](../performance/benchmark-snapshot.md)): name, current price and returns over
  standard periods. It comes from yfinance and Finnhub today. (inferred)
- **Fundamentals**, fetched from the market-data service (Spring Boot) only when the user switches
  to it, one fact sheet per ticker, built from SEC filings. Fetching it only on demand avoids a burst
  of requests for a view the user may never open. (inferred)

Each row has a button that opens the security's page and one that removes it from the list. The
common benchmarks table sits above the list on the same page. (inferred)

## Open questions

- **Should adding check the security universe instead of a live quote?** A ticker is accepted today
  only if Finnhub can quote it, which ties adding to the source that's due to be removed last.
  Options: look the ticker up in the platform's own security universe, or require it to be picked
  from the site's search.

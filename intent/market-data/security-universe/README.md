# Security Universe

## Why

Every other part of market data, and every branch built on it, needs to know which securities
exist, which company stands behind each ticker, and which are funds. Prices that can't be tied to a
company can't be checked against its filings, and a fund mistaken for a company gets searched for
earnings and splits it doesn't report. The universe is the list everything else joins on.

How it's done:

- [Monthly universe load](monthly-load.md): merging the SEC's company and fund ticker lists into
  filers and tickers, and when the load counts as failed.
- [Fund identity](fund-identity.md): keeping each fund's series and share-class identity without
  letting one bad fetch wipe it.

## Requirements

### Every SEC-registered company and fund ticker is known
Users look up arbitrary tickers, and a ticker missing from the universe has no fundamentals and no
corporate actions. The universe covers every ticker the SEC publishes for operating companies and
for funds.

### Each ticker is tied to the company that files for it
Fundamentals and corporate actions come from a company's filings, so a ticker is only useful once
it points at the right filer. Several tickers may share one filer, such as two share classes of the
same company, and they are kept as separate tickers of one company.

### Funds are marked as funds
Funds don't report the earnings, share counts and dividends that companies do, so treating one as a
company produces empty or wrong results and wastes requests against the SEC's rate limit. A ticker
listed as a fund by the SEC is marked as one even when it also appears among operating companies.

### A fund carries its own SEC identity where one exists
A fund's distributions are found in filings made at the fund series and share-class level, not the
company level. Each fund ticker records that identity when the SEC publishes it, and a fund whose
identity can't be resolved is marked as unresolved rather than guessed.

### The universe refreshes on its own and only grows
New listings appear and filers change over time, and a stale universe hides new companies. The
universe reloads on a schedule, at least monthly, and a reload adds and updates entries but never
removes a ticker because it is missing from one fetch. Applies *Missing evidence is not evidence of
absence* from [principles](../../principles.md).

### A reload that loads nothing is a failure
A rejected or misconfigured request to the SEC can return nothing while appearing to succeed, and a
"successful" run that stored nothing would leave the problem unnoticed. Applies *The data stays
current without a human* from [principles](../../principles.md).

## Non-goals

- **Tracking ticker changes over time, for now.** When a company changes ticker or a ticker is
  reused by another company, past prices can join to the wrong company. Keeping dated ticker-to-
  company links is a known gap, deferred rather than ruled out.

## Open questions

- **Price symbols with no filer.** Most symbols in the price feed have no SEC filer. Should they be
  part of the universe users can search, or kept only as price history?
- **Fund names.** The SEC's fund ticker list carries identifiers but no names, so most fund tickers
  have no name to search by or display. The SEC's investment company series and class data names
  each registrant, series and share class and is free to use. Should the universe load names from it
  on the same monthly refresh, or is a ticker enough for funds?

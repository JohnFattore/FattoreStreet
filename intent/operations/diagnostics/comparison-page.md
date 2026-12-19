# Comparison Page

## Why

Carries out *Author-only diagnostic comparisons are gated to staff accounts* and *Diagnostic
comparisons are computed on the fly and never persisted* in [diagnostics](README.md). The comparison
mixes the platform's own figures with a third party's, so where that mixing happens, and what
survives it, decides whether non-free data ever ends up stored or shown to the public.

## How

### The page
The comparison is an author-only page in the web app, behind the same staff route guard as the
monitoring dashboard (see [staff gate](../staff-gate.md)), so it renders only after the main API has
confirmed the visitor is staff. The author types in tickers to inspect, and each becomes a row.
The list of tickers is remembered in the browser between visits, so a set under investigation
doesn't have to be retyped. Nothing else about the comparison is remembered. (inferred)

### Where the figures come from
For each ticker the browser fetches two pairs of series side by side: the platform's adjusted
daily closes and SEC-derived dividends from the market-data service (Spring Boot), and the matching
yfinance closes and dividends from the main API (Django). Only data from a fixed start date onward
is compared, so both sides cover the same span. (inferred)

### The scores
The comparison runs entirely in the browser. For prices, it lines the two series up by date and
reports how many overlapping trading days agree within a tight tolerance, with wider bands beside
it for context; the score is the share inside the tightest band. For dividends, each platform
dividend is paired with the nearest unclaimed yfinance dividend within a few days, then checked for
matching amounts; the score blends how many events were matched with how many of those agree on the
amount. Each row is coloured by its score and links to the ticker's full price view for a closer
look. (inferred)

### Nothing persisted
No score is sent back to either backend, and no route accepts one. Closing the page discards every
figure; reopening it fetches and computes them again. That keeps third-party-derived numbers out of
the database and out of anything a public visitor could request. (inferred)

### Why in the browser
Computing in the page needs no new server route and no new table, and makes it structurally
impossible for a comparison to be stored by accident. The cost is recomputing on every visit, which
is trivial for the handful of tickers the author inspects at a time. (inferred)

## Open questions

- **The third-party series themselves are public.** The page is staff-only, but the yfinance prices
  and dividends it reads come from main API routes that anyone can call, and the main API keeps them
  in Redis for a while. Should those routes be staff-only too while yfinance is still in use, or is
  it enough that they go when yfinance is removed (see [portfolio](../../portfolio/README.md))?

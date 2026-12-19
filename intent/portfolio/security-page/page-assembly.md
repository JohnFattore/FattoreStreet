# Page Assembly

## Why

Carries out *Anyone can open a page for any listed US security*, *The page shows price history,
splits and dividends*, *Companies and funds are each described in their own terms* and *The page
links to the security's fundamentals* in [security page](README.md), and shows where *Comparisons
with third-party data are never shown on public pages* is not yet met. The page is stitched together
from both backends and two outside sources, so this is the map of which part comes from where.

## How

### Opening a page
The page is addressed by ticker in the web app, and every request for the security's own data goes
to public routes that need no sign-in; only the user's own positions need one. It first asks the main API (Django) for the security's snapshot (see
[benchmark snapshot](../performance/benchmark-snapshot.md)). If that fails the page shows the error
in place of the content; until it arrives it shows a loading notice. (inferred)

### What it shows
- **A header** with the security's type, ticker, long name, current price and the day's change,
  plus a company logo loaded from Finnhub for stocks. (inferred)
- **A summary in the security's own terms.** The snapshot says whether the ticker is a stock, an ETF
  or a mutual fund. Stocks get their returns over standard periods with market cap, dividend yield
  and earnings multiple, and below that a fact sheet from the market-data service (Spring Boot)
  built from SEC filings: an overview, trailing income, the latest balance sheet and financial
  ratios. Funds get their returns with expense ratio and dividend yield, and no SEC fact sheet.
  (inferred)
- **The signed-in user's own positions in it,** open and sold, with a form to add one. A signed-out
  visitor sees the rest of the page. (inferred)
- **A price-history chart,** from the main API's yfinance price history. (inferred)
- **Links onward:** to the security's SEC fundamentals page, to its price history from the
  platform's own IEX data, and back to the portfolio and watch list. (inferred)

### Splits, dividends and the diagnostic
Splits and dividends are not on the page itself. The link to the platform's IEX price history opens
a page that sets the platform's adjusted prices, dividends and splits beside yfinance's and marks
the differences. That side-by-side view is the diagnostic the parent says must not be public, and
today it's reachable by anyone from every security page. (inferred)

## Open questions

- **Where should splits and dividends appear?** The parent puts them on the security page, but today
  they are shown only inside the comparison with yfinance. Options: add the platform's own splits
  and dividends to the security page and move the comparison behind the author-only diagnostics, or
  keep them on a separate public page of the platform's data alone.

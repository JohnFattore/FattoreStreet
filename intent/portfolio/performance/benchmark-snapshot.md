# Benchmark Snapshot

## Why

Carries out *A user can see how common benchmark funds have performed* in
[performance](README.md). The same snapshot of a security (name, type, current price and returns
over standard periods) also feeds the [watch list](../watch-list/README.md), the
[security page](../security-page/README.md) and the current values in
[position returns](position-returns.md), so how it's built decides what all of them show.

## How

### The fixed set
The web app holds a short, fixed list of broad funds, each with a plain description of what it
stands for: total global stocks, total US stocks, global stocks outside the US, US small caps,
developed Europe, total US bonds, and the dollar against other currencies. It asks the main API
(Django) for a snapshot of all of them at once and shows one row per fund. The list lives in the
web app because it is a presentation choice, not data. (inferred)

### Building a snapshot
For each ticker in a request, the main API gathers three things, each cached in Redis so repeat
views don't re-ask the source:

- **Who it is**, from yfinance: short and long name, whether it's a stock, ETF or mutual fund, its
  exchange, dividend yield, and for stocks market cap and the last four quarters of revenue and net
  income, for funds the expense ratio. (inferred)
- **A long price history**, from yfinance, the same one used for holdings. (inferred)
- **A current price**, from a Finnhub live quote with that day's percent change, except for mutual
  funds, which have no intraday price and use the last close instead. (inferred)

It then works out the standard reference dates (yesterday, a week, a month, the start of the year,
and one, three and five years back), moves each one back to the nearest earlier day the New York
Stock Exchange was open, and reports the change from each of those closes to the current price.
(inferred)

### Partial failure
A ticker that can't be priced is left out of the answer and listed separately as unavailable, so
one bad ticker doesn't blank the whole table. The request is limited to a small number of tickers,
and because it calls Finnhub on one shared key and needs no sign-in, every caller is limited per IP address.
(inferred)

### Licensing
Every value here comes from yfinance or Finnhub, neither of which is free to show. Only some of
the pages that use the snapshot credit the sources: the portfolio's account list names both, the
watch list names Finnhub, and the security page and the portfolio overview name neither. This is the main thing standing between the
branch and *Every number comes from the platform's own free data* in the
[portfolio README](../README.md). (inferred)

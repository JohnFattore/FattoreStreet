# Position Returns

## Why

Carries out *Each position shows its return from purchase to sale or to today*, *Each position is
compared with a benchmark over the same dates* and *The portfolio can be seen as a whole* in
[performance](README.md). Returns are assembled from pieces fetched in different places, so knowing
which piece comes from where is what lets the move to the platform's own prices (*Returns account
for splits and dividends*) be done without breaking the comparison.

## How

### Values on the buy and sell dates
When the main API (Django) returns a user's holdings, it adds four values to each one: the
position's value on its buy date, its value on its sell date if it has one, and the benchmark fund's
closing price on each of those dates. A position's value on a date is that day's close times the
share count. The closes come from a price history fetched from yfinance and kept in Redis, so a
user's whole list doesn't re-ask yfinance for every holding. Nothing is stored with the holding; if
a close can't be found, that value is left empty and the page shows it as unavailable rather than
failing the whole list. (inferred)

### Values today
For an open position, the web app asks the main API for each ticker's current price (a live quote
from Finnhub for stocks and funds that trade during the day, the last close for mutual funds) and
multiplies it by the share count. The benchmark's value today is its own live quote. (inferred)

### Return and comparison
The web app, not the API, divides these into returns: (value at sale or today minus value at
purchase) over value at purchase, and the benchmark's change over the same two dates beside it. The
benchmark is the S&P 500 fund for every position today; there is no choice yet. (inferred)

### The whole portfolio
The overview adds up every position's purchase value and current or sale value to give a portfolio
total and change, and adds up the benchmark the same way, one benchmark share per position, to give
a market change beside it. Beside the overview, a pie chart splits the current value of every open
position across all accounts by ticker. Each account page shows its open positions' cost, current
value and change, with no market comparison, and combines positions in the same ticker into one row
with an average buy price. (inferred)

### Why it's built this way
Computing in the browser keeps the API's responses plain and lets each page combine the same pieces
differently. The cost is that the same arithmetic is written in several places, and that the
benchmark comparison weights every position equally rather than by the money in it. (inferred)

## Open questions

- **Are today's returns raw or adjusted?** The parent says returns compare raw share prices, but the
  historical closes yfinance returns by default are already adjusted for splits and dividends, while
  the live quote they're compared against is not. Options: treat today's numbers as roughly total
  returns, or treat them as a mix to be replaced wholesale by [adjusted prices](../../market-data/adjusted-prices/README.md).
- **Should the portfolio's market change be weighted by money?** Adding one benchmark share per
  position means a small position counts as much as a large one. Options: value the benchmark as if
  each position's purchase money had bought it instead, or keep the simple sum.

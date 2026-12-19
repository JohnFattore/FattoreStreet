# Dividend Detection

## Why

Carries out *Splits and dividends come from SEC filings*, *Every action records how well its date
is supported*, *Fresh actions take effect quickly* and *A failed fetch never removes actions* for
company dividends, in [corporate actions](README.md). The SEC's structured data gives a reliable
amount per quarter but no ex-dividend date, and the ex-date is what adjustment keys on. Most of the
mechanism is about finding that date, and about never letting a weaker guess overwrite a better one.

## How

### Amounts from structured facts
For each company being checked, the market-data service reads the per-share dividend facts in the
SEC's structured company facts. Filers report a mix of quarterly, year-to-date and annual figures,
so these are reduced to one amount per fiscal quarter: a quarter-length figure where there is one,
otherwise the best shorter figure, and a fourth quarter worked out as the annual total less the
other three when it is plausible next to them. An amount far above the regular one, or a large
extra figure in an 8-K, becomes a special dividend alongside it. Amounts in other currencies are
dropped, since prices are in dollars. (inferred)

### Finding the ex-date
Filing text is then searched for the dates around each dividend. Each quarter's amount takes the
best-grounded date it can find, in this order (inferred):

- **A declaration that matches it.** An 8-K or press release stating this per-share amount with its
  record, payable or ex-dividend date close by, matched on amount, allowing for later splits.
- **An ex-dividend date stated outright** in filing text near the quarter.
- **A record date,** turned into an ex-date by the settlement rule in force at the time: two
  business days before the record date in the three-day settlement era, one day before in the
  two-day era, and the record date itself since next-day settlement.
- **A cadence guess** from the period end and the last matched record date.

For a regular payer whose record dates never appear on EDGAR, the cadence guesses are re-placed by
fitting one record-date lag to the company's own raw price drops across many dividends. The fit is
trusted only when it clearly explains the drops; one event is noise, a pattern across many is not.
It uses only stored IEX prices and SEC amounts, so the result is free to store. (inferred)

Each stored dividend records which of these dated it, ranked declaration, stated ex-date, record
date, price fit, cadence guess, and a confidence that follows the rank. (inferred)

### Fresh declarations
Structured per-share facts only arrive with the next quarterly or annual report, so a declared
dividend would otherwise be invisible for up to a quarter. A recent, confident declaration that no
quarterly fact has claimed yet is stored as a provisional dividend, as long as its amount sits in a
plausible band around the company's latest regular amount. When the quarterly fact lands, the next check matches it
to the provisional row and updates it in place. (inferred)

### Splits and stored amounts
Each dividend keeps two amounts: the raw cash per share on the day it went ex, which is what the
adjustment divides by the raw price, and the same amount restated onto today's share basis. Filers
sometimes restate old amounts after a split, so detection undoes that restatement to get back to
the raw figure. (inferred)

### Writing to the store
New findings are matched to stored dividends by date and amount, or by year when the date moved. A
match is updated, but its date moves only if the new date is grounded at least as well as the
stored one. Within the years a run covers, a stored dividend that this detection created and the
run no longer finds is removed, unless its date was anchored to a declaration or stated ex-date,
which needs a person to look at. Dividends from any other source are never removed. (inferred)

When enough of a run's filing fetches fail that the scan is likely incomplete, the run is marked
degraded: it adds no dividend dated only by a cadence guess and removes nothing, so an SEC outage
can't erode good dates. If the structured facts can't be fetched at all, nothing changes and the
company is retried the next night. (inferred)

## Open questions

- **Removing dividends.** The run deletes filing-detected dividends it no longer finds, when its
  scan wasn't degraded. Is that the intended reading of *A failed fetch never removes actions*, or
  should removal need stronger evidence, such as two clean runs in a row?

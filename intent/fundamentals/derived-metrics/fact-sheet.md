# Fact Sheet

## Why

Carries out *Trailing-twelve-month totals sum the latest four quarters*, *Growth compares with the
same twelve months a year earlier*, *Ratios are shown only when they can be computed honestly* and
*Every derived number traces back to filed figures* in [derived metrics](README.md), and shows
where the first and third are not yet met. Every page that shows a company's derived numbers reads
them from this one calculation, so a change here changes the security page and the company
comparison together.

## How

### Computed on request, never stored
The market-data service computes a company's fact sheet when it is asked for it, from the quarters
stored in PostgreSQL by the [frames load](../quarterly-financials/frames-load.md). Nothing derived
is stored, so a restated quarter shows up in every metric as soon as it lands, and there is no
second copy of a ratio to drift from its inputs. The only input beyond the stored quarters is the
company's market cap, read from the sizes the index job stores (see
[market cap](../../indexes/market-cap/README.md)). (inferred)

### Trailing totals and growth
The company's quarters are ordered by period end, newest first. Each trailing-twelve-month total is
the sum of the first four, and the year-earlier total is the sum of the next four. Growth is the
change between the two divided by the size of the earlier total, so a swing from a loss to a
smaller loss reads as improvement, and growth is blank when the earlier total is zero. (inferred)

### Point-in-time figures and ratios
Balance-sheet figures and earnings per share come from the newest quarter. Net and gross margin
divide trailing figures by trailing revenue; return on assets divides trailing net income by the
latest total assets; debt to assets and cash to liabilities use the latest balance sheet; operating
cash flow to net income uses the two trailing totals. A percentage ratio or growth figure whose
denominator is zero is left out and shown as not available. (inferred)

### Where it falls short today
A quarter missing a figure counts as zero in the trailing sum rather than blanking it, and the four
newest stored quarters are summed even if one of the calendar quarters between them was never
stored, so a gap silently shortens the year. A company with fewer than four quarters stored gets
zero totals rather than blanks. A missing balance-sheet figure also counts as zero in its ratio, and
is sent as zero rather than as not available. Operating cash flow to net income is a plain multiple
rather than a percentage, and when net income is zero it too is sent as zero rather than as not
available. A company the index job has never sized simply has no market cap in its fact sheet.
These are the
behaviors *Trailing-twelve-month totals sum the latest four quarters* and *Ratios are shown only when
they can be computed honestly* say have to change. (inferred)

### Formatting
The service returns each figure as text ready to show: amounts and the cash-flow multiple to two
decimals, and the other ratios and growth as percentages, with "not available" for a percentage it
couldn't compute. The company comparison checks
and passes on those same strings, so formatting changes ripple there too. (inferred)

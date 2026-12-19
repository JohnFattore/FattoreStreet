# Quarterly Financials

## Why

Every metric in [fundamentals](../README.md) is built from quarterly figures, so they are the evidence
the rest of the branch rests on. They have to cover the market, line up across companies, and stay
current as companies file.

How it's done:

- [Frames load](frames-load.md): the daily job that fetches the SEC's frames and stores quarters.
- [Quarter assembly](quarter-assembly.md): calendar placement, derived quarters and provenance.

## Requirements

### Each company's headline figures are kept per quarter
Revenue, net income, operating income, gross profit, earnings per share, total assets, liabilities,
equity, cash, receivables, inventory, operating cash flow, dividends paid and buybacks are kept for
every quarter a company reports them. These are enough to judge growth, profitability and balance
sheet health.

### Quarters line up by calendar, whatever a company's fiscal year
Companies end their fiscal years in different months, and comparing one company's fiscal Q1 with
another's misleads. Each quarter is placed on the calendar quarter it covers, and its period start
and end dates are kept.

### A missing fourth quarter is derived from the annual total
Many companies report only an annual figure for their final quarter, which would otherwise leave a
hole in every trailing-twelve-month total. Where a flow figure is missing for a quarter, it is
derived from the annual total minus the other quarters. Per-share figures are never derived this
way, because they don't add up across quarters.

### A quarter is derived only from figures that measure the same thing
Companies report one headline figure under different SEC concepts that are not equivalent (net
income with or without minority interests, revenue with or without non-contract income), and many
switched concepts partway through a year. Subtracting quarters reported under one concept from an
annual total reported under another yields a number that measures nothing. A missing quarter is
derived only when the annual total and every quarter subtracted from it were reported under the
same concept; otherwise the quarter stays missing.

### A quarter's flow figures cover that quarter alone
Many companies report year-to-date figures alongside or instead of the quarter's own, and storing a
six- or nine-month total as one quarter would inflate every trailing total built on it. A flow figure
is kept for a quarter only when the period it covers is about three months long, and an annual total
only when it covers about a year. (inferred)

### A missing balance-sheet total is derived from the other two
Some filers tag only two of total assets, total liabilities and equity, which would leave ratios
such as debt to assets blank for no reason. When exactly one of the three is missing for a quarter,
it is filled from the other two by assets equals liabilities plus equity, and marked as derived.
(inferred)

### Every stored figure says where it came from
Several SEC concepts can fill one headline figure, and some figures are derived rather than
reported, so a number alone can't be audited. See *Primary sources are the truth* in
[principles](../../principles.md). Each stored figure keeps the SEC concept it was reported under, the
filing it came from, and whether it was reported or derived and how. You'd know it holds when any
stored figure can be traced back to a specific filing, or to the reported figures it was derived
from, without re-running the load.

### Restatements and late filings overwrite in place
Companies amend filings and some file late. Each run revisits a recent window of periods, at least
the last two calendar years, and a restated quarter replaces the old figures rather than sitting
next to them.

### Fundamentals are current within a day of the SEC publishing them
A company page showing last quarter's numbers weeks after earnings is the kind of staleness users
notice. Newly published figures are loaded on the next daily run with no human action.

### A run where every request fails is a failure
The SEC routinely has nothing for some figure and period combinations, so individual misses are
normal. But a run where every request failed points at a blocked or misconfigured client, and must
raise an alert rather than report success.

### Users see full history, back to when structured data became usable
A long-term investor judges a company across cycles, not just recent years. The full history is
loaded once by a deliberate backfill, and the daily run then covers only recent years to stay within
the SEC's rate limit.

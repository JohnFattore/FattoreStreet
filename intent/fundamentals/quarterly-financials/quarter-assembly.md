# Quarter Assembly

## Why

Carries out *Quarters line up by calendar, whatever a company's fiscal year*, *A missing fourth
quarter is derived from the annual total*, *A quarter is derived only from figures that measure the
same thing*, *A quarter's flow figures cover that quarter alone*, *A missing balance-sheet total is
derived from the other two* and *Every stored figure says where it came from* in
[quarterly financials](README.md). Between the raw frames and the stored quarter sit several
derivations, and each one can manufacture a number that measures nothing if its conditions are
loosened.

## How

### Calendar placement
The SEC already aligns each filer's periods to the nearest calendar quarter when it builds a frame,
so a quarter fetched from a calendar-quarter frame is stored under that calendar year and quarter
whatever the company's fiscal year. The actual period start and end dates from the filing are kept
with it, widened if different figures report slightly different dates. Balance-sheet figures come
from the point-in-time version of each frame, flow figures from the period version. (inferred)

### Quarter-length filter
Flow figures (revenue, income, cash flow, dividends, buybacks) are kept only when the reported
period is roughly three months long, and annual totals only when it is roughly twelve. This keeps
year-to-date figures, which many companies report alongside or instead of the quarter, from being
stored as a quarter. (inferred)

### Deriving the missing quarter
After all quarterly frames are collected, the load fetches the annual frame for each year. Each
company's annual period is split into four calendar-quarter slots from its own start date, which
handles fiscal years that end in June or September. When exactly one slot is missing a flow figure,
it is filled with the annual total minus the other three, creating the quarter if it didn't exist.
Per-share figures are never derived, because they don't add up across quarters. (inferred)

### Same concept or nothing
Before subtracting, the load checks that the annual total and all three known quarters were filled
by the same SEC concept. Concepts are chosen per period, so a company that switched revenue
concepts mid-year, or whose net income came from a concept with minority interests in one quarter
and without in another, fails the check and the quarter stays missing. The run counts these skips
in its log. (inferred)

Both derivations work only on the figures fetched in the same run, never on quarters already
stored. A fiscal year whose early quarters fall before the start of the nightly window therefore
has more than one slot missing in that run and is left alone, keeping whatever an earlier, wider
run such as the backfill stored for it. (inferred)

### Balance-sheet identity
When exactly one of total assets, total liabilities and equity is missing for a quarter, it is
filled from the other two by assets equals liabilities plus equity. (inferred)

### Provenance
Every figure carries a small record of where it came from: the SEC concept it was reported under,
the accession number of the filing, and how it was obtained (reported, annual total minus quarters,
or the balance-sheet identity). A quarter derived from the annual total records the annual total's concept and filing; a figure
filled by the balance-sheet identity records only that method, since it was reported in no filing
and traces back to the other two figures of the same quarter.
The record travels with the figure when a later run overwrites it, so a figure never keeps a stale
source. (inferred)

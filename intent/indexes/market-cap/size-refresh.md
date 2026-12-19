# Size Refresh

## Why

Carries out *Each company's security type and domicile are recorded* and *A source outage keeps
yesterday's sizes* in [market cap](README.md), and is where *Candidates come from the platform's own
security universe* in [indexes](../README.md) is not yet met. It describes the nightly pass that
sizes companies, which is the half of the index job that talks to the SEC and so the half that can
fail.

## How

### When and where
Sizing is the first phase of the daily index job, a one-shot run of the market-data service on
AWS Fargate started by EventBridge Scheduler each morning, a few hours after the nightly price load
so the latest closes are in PostgreSQL. The second phase, the rebuild, is in
[construction](../construction/README.md). (inferred)

### Which companies
Today the pass walks the tickers in the bundled fund holdings file for the large-cap benchmark, not
the platform's own universe, matched to the platform's listings on the separator-free ticker form.
A broader mode that walks every listing exists but isn't scheduled, because it would ask the SEC
about tens of thousands of securities each night. (inferred)

### Per company
Each listing is checked before any network call: it must belong to a known company, not be a fund,
have an SEC identifier and have a stored IEX close. Then the service fetches the company's bulk
facts and its filing history from EDGAR, works out the share count (see
[share counts](share-counts.md)) and the float (see [free float](free-float.md)), and writes the
size, free-float size, trading volume and price date in one short database transaction, with all
network calls kept outside it. Sizes are kept per listing per calendar year, so each run updates
this year's row in place, and the first run of a new year starts fresh rows. (inferred)

### Security type and domicile
The filing history also gives the company's business address and state or country of incorporation,
which are normalized to country names and recorded with the size. A new row starts as common stock;
funds are already flagged in the security universe, and a short hand-kept list marks the few
partnerships and preferred-stock listings whose filings would otherwise pass as common stock. The
list is reapplied on every run, so adding a ticker to it corrects an existing row. (inferred)

### Failure handling
Any one company's failure (a fetch error, an unmatched class, a stale count) skips that company and
leaves its earlier row untouched, so it keeps yesterday's size. Many failures in a row, rather than
scattered ones, point at an SEC outage, so after a run of consecutive fetch failures the pass stops
early instead of hammering the source. Every SEC request goes through the service's shared throttle
and retry, which keeps one process within the SEC's published rate; the job schedule keeps
processes from overlapping. If too few companies were sized, the rebuild doesn't run and the job
exits as failed. (inferred)

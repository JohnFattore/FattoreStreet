# Monthly Universe Load

## Why

Carries out *Every SEC-registered company and fund ticker is known*, *Each ticker is tied to the
company that files for it*, *Funds are marked as funds*, *The universe refreshes on its own and only
grows* and *A reload that loads nothing is a failure* in [security universe](README.md). The load
merges two SEC lists that overlap and disagree, and without knowing how it settles that, a reader
can't tell why a ticker is or isn't a fund, or why a vanished ticker is still there.

## How

### Two SEC lists, merged
The SEC publishes two free ticker lists: one of operating companies, each ticker with its filer's
central index key and a company name, and one of mutual funds and ETFs, each ticker with its filer
key and its fund series and share class. The load fetches both and merges them by ticker. A ticker
on both lists keeps the company list's name, which is the better one, but is marked as a fund,
since the fund list is the only one that says so. Rows with no ticker or no usable filer key are
dropped, because they can't be tied to anyone. A fund row with no name is named from its series
and class where the list gives them, and otherwise by the ticker itself. (inferred)

### Filers and tickers
Each filer is stored once, keyed by its central index key, and each ticker points at one filer, so
two share classes of one company become two tickers of one filer. The load is an upsert on those
two natural keys: a new filer or ticker is added, an existing ticker gets its current name and
filer, and nothing is deleted. A ticker that drops off the SEC's lists stays as it was. Once a
filer has been marked as a fund it stays one, so a later fetch that happens to miss the fund list
can't turn a fund back into a company. (inferred)

### When it runs
A scheduled one-shot job on AWS Fargate runs the market-data service in its universe-load mode at
22:00 Eastern on the first of each month, clear of the nightly jobs so the SEC rate limit isn't
shared. The SEC's lists change slowly, so monthly is enough, and because the load only upserts, an
extra run is harmless. Right after the ticker load the same job refreshes each fund's SEC identity;
see [fund identity](fund-identity.md). (inferred)

### Failure handling
Every SEC request carries a contact address in its user agent, as the SEC requires, and goes
through the service's shared pacing and retry. The SEC answers a request without that address with
a refusal that can look like an empty result, so the job counts what it stored and exits with a
failure, which emails an alert, when it stored no tickers at all. A failed fetch of either list,
after retries, fails the job too. A fund list that arrives but can't be parsed adds no funds on its
own, but the identity refresh that follows refuses an empty fund list and fails the job, so the gap
still raises an alert. (inferred)


# Fund Identity

## Why

Carries out *A fund carries its own SEC identity where one exists* in
[security universe](README.md), and the *only grows* half of *The universe refreshes on its own and
only grows* for fund identities. Fund distributions are found by matching filings to a fund's
series and share class, so an identity that is wrong, or wiped by one bad fetch, silently stops
that fund's distributions from being found.

## How

### Reconciling with the SEC's fund list
After each monthly ticker load, the same scheduled job reads the SEC's mutual fund and ETF ticker
list again and walks every ticker marked as a fund. A ticker found on the list takes that list's
series identifier, share-class identifier, class ticker and series and class names, and is marked
resolved. A ticker not on the list is marked unresolved, but keeps whatever identity it had: one
missing row isn't evidence that the fund's identity is gone. Only tickers whose identity actually
changed are written. Dropping off the list never clears a stored identity, so a liquidated fund
keeps its last identity with an unresolved status. The ordinary ticker load never sends an
identity, and an update without one leaves the stored identity alone. (inferred)

### Failure handling
If the fund list comes back empty or unreadable while fund tickers exist, the refresh changes
nothing and fails the job, which emails an alert. Without that guard an SEC outage would mark every
fund unresolved in one night. The tickers from the load before it are already stored by then, and
the next month's run retries the refresh. (inferred)

### How detection uses it
Fund distribution detection skips a fund that has neither a series nor a share-class identifier,
rather than guessing which filings are its own. For a fund that has one, each candidate filing is
scored on how many of the fund's identifiers appear in it: the series and class identifiers count
most, then the class ticker, then the ticker and the series and class names, with small hints from
the document name and the form type. A filing below the minimum score is treated as some other
fund's. See [fund distributions](../corporate-actions/fund-distributions.md). (inferred)

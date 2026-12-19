# Reference Check

## Why

Carries out *The comparison shows overlap and weight differences* in
[benchmark comparison](README.md), and shows where *The comparison exists only in development* and
*The reference holdings never feed the indexes* are not yet met. A reader changing either the
fund file or the index refresh needs to know the file is used in two places today.

## How

### The file
The reference is a holdings export from the fund provider for the large-cap benchmark, saved by
hand into the market-data service's source and shipped inside its image. The service reads it once
at start-up, keeping only the equity rows (ticker and the fund's reported weight) and the holdings
date from the file's preamble. A missing file leaves an empty set rather than stopping the service.
Replacing the snapshot means committing a new file, so it changes only through a merge. (inferred)

### The comparison
The market-data service serves the file's rows and date publicly. On the indexes page, a choice
next to the real indexes loads the Fattore 1000's members and the reference rows, and the web app
does the comparison in the browser: it matches tickers on their separator-free form, since the fund
file writes share classes without a separator, then lists each member's Fattore weight beside the
fund's weight and the difference in percentage points. Above the table it shows how many members
also appear in the fund and what share of the index's members that is, and the mean absolute weight
difference over the matched names, with the holdings date so a stale snapshot is visible.
(inferred)

### Why the browser does it
Nothing about the comparison is stored, and it changes only when either input changes, so working
it out on the page keeps the market-data service free of a feature that is meant to leave public
view. (inferred)

### Where it leaks today
The same file is also the candidate list for the nightly size refresh (see
[size refresh](../market-cap/size-refresh.md)), and both the endpoint and the page option are
public. Making the comparison development-only and sourcing candidates from the security universe
are the two changes the parent requires. (inferred)

# Matching and Ranking

## Why

Carries out *Securities can be found by name or by ticker*, *An exact ticker comes first*, *Small
misspellings still find the company*, *Each match shows its name and its ticker together* and
*Search needs no sign-in* in [security search](README.md). The ranking order is what makes a known
ticker and a half-remembered company name both land at the top, and it's easy to break by adding a
match rule in the wrong place.

## How

### Where it runs
Search is a public read on the market-data service (Spring Boot), answered straight from the
security universe in PostgreSQL. It needs no sign-in and touches no user data, in keeping with *The
market-data service never serves user-owned data* in the [design](../../design.md). (inferred)

### Normalising the query
The typed text is trimmed, its runs of spaces collapsed and lower-cased for name matching. For
ticker matching it is upper-cased and dots become hyphens, because people type share classes the
exchange way ("BRK.B") while the SEC lists them with a hyphen ("BRK-B"). Wildcard characters typed by
the user are escaped so they match literally. (inferred)

### Finding candidates
A listing is a candidate if its ticker equals the query or starts with it, or if the query
word-matches its company name or its fund series name. Word matching uses PostgreSQL's trigram
similarity, which compares overlapping three-letter pieces, so case, punctuation and a one-letter
typo still match. The similarity cutoff is set lower than the database default for each search,
because the default drops one-letter typos in short names, and setting it per search lets the
trigram indexes serve the query instead of comparing every row. (inferred)

### Ranking
Candidates are ordered in tiers, best first: an exact ticker, then names that start with the query,
then tickers that start with it, then names that contain it, then everything else by similarity.
Within a tier the more similar name wins, then the shorter name, then the shorter ticker. A page that can only show
companies asks for funds to be left out, and the filter runs before ranking. Only a short list is
returned. (inferred)

### Names shown
Each match carries its ticker, a display name and whether it's a fund. The name is the fund series
name when the universe has one, else the filer's name. When the only stored name is the ticker
itself, as it is for most funds today, no name is returned and the web app shows the ticker alone.
(inferred)

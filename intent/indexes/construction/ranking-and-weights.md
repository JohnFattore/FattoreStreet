# Ranking and Weights

## Why

Carries out *Only US operating companies' common stock is eligible*, *Members are the largest
eligible companies by total market cap*, *Weights are proportional to free-float market cap and
sum to exactly 100%*, *Only currently priced companies are ranked* and *An index with fewer
eligible companies than its target is marked partial* in [construction](README.md). The subtle part
is that ranking happens per company while membership and weights are per listing, and that
"current" is measured against the data rather than the calendar.

## How

### Freshness first
The rebuild starts from this year's sizes for every listing that has one (see
[size refresh](../market-cap/size-refresh.md)). It finds the newest price date among them and drops
any listing whose size was computed from a close more than a few trading days older, a window wide
enough to ride out a long holiday weekend plus a failed nightly refresh. Because the cutoff is
relative to the newest price, a night with no new prices ages nothing out. The same cutoff is used wherever the
platform shows a company's size, so a retired class or an old ticker never inflates it. (inferred)

### Eligibility
A listing is eligible when its company is not a fund, its recorded security type is common stock,
its company is US by the headquarters rule (US headquarters, or US incorporation when no
headquarters is known) and it has a positive free-float size. (inferred)

### Ranking companies
Eligible listings are grouped by company using the SEC identifier, and companies are ordered by
the sum of their listings' total market caps, largest first. Ties fall back to ticker order so the
same inputs always give the same index. The Fattore 50, 100 and 1000 each take their top companies
from that one ordering, and every eligible listing of a chosen company becomes a member. An index
that found fewer companies than its size reports itself as partial. (inferred)

### Weights
Each member's weight is its own free-float market cap over the total free-float market cap of all
members, as a percentage rounded to a fixed precision. The last member's weight is set to whatever
brings the total to exactly 100, so rounding never leaves the sum a hair off. (inferred)

### Writing it
Each index is rebuilt in a single database transaction that replaces its whole membership. Nothing
is deleted until the new members have been computed, and a failure rolls the transaction back, so
readers see either yesterday's index or today's, never a half-written one. (inferred)

## Open questions

- **Where the partial flag goes.** The rebuild knows when an index is partial, but today it only
  writes that to the job log; it isn't stored with the index or shown on the indexes page. Should it
  be stored and shown, as the requirement implies?

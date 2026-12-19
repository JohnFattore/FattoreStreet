# Free Float

## Why

Carries out *Free-float market cap counts only shares the public can trade*, *Free float never
exceeds the whole company* and *Float and share count are on the same share basis* in
[market cap](README.md). The float is reported in dollars on a date months before the share count,
so turning it into a ratio takes care: done naively it is wrong by the size of any split in between, or by the other classes' share of a multi-class company.

## How

### Single-class companies
Companies report their public float once a year as a dollar value as of a stated date. The
market-data service turns that into a number of shares by dividing it by the stock's close on or
just before the float date, then divides by the current share count to get the fraction of the
company the public holds. Free-float market cap is market cap times that fraction. (inferred)

### Why the adjusted close
The current share count is on today's share basis, already reflecting any split since the float
date. The float-date close is taken from adjusted prices, which restate old closes on today's
basis, so both sides of the division agree. Using the raw close after a 10-for-1 split would make
the float a tenth of its true size. Market cap itself uses the latest raw close, since that close
and the current share count are already on the same basis. (inferred)

### Multi-class companies
The reported float covers the whole company, so dividing it by one class's value would overstate
that class's ratio by the other classes' share. Instead the float is divided by the combined value
of every listed class on the float date, each class's own share count times its own float-date
close, and every class of the company gets that same fraction. Unlisted classes have no price and
are left out, which suits a float measure: they are mostly the insider and affiliate holdings that
the public float already excludes. (inferred)

### When the float can't be worked out
No reported float, no close on or before the float date for any listed class, or a nonsensical
value all fall back to treating the whole company as free-floating, the rule the parent states for
an unreported float. Dropping just the unpriced class instead would shrink the denominator and
inflate the ratio. A ratio above one is capped at one. (inferred)

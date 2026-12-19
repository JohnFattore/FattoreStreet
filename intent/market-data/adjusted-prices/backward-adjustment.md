# Backward Adjustment

## Why

Carries out *Adjusted prices reflect every stored action* and *Nothing is shown as adjusted until
it has been adjusted* in [adjusted prices](README.md). The arithmetic is standard, but the choices
around it (which day an action lands on, which dividend amount divides which price, and what
happens when one security fails) decide whether the series is right, and a reader who skips them
would likely break one.

## How

### When it runs
Adjustment runs inside the nightly price-load job on AWS Fargate, straight after the night's raw
prices are stored and after [detection](../corporate-actions/detection-runs.md) has had its turn.
Newly loaded rows arrive with empty adjusted fields, which is how the run finds the securities that
need work: every security with an empty adjusted value, plus every security detection checked
tonight. The scheduled job runs this pass for companies only, so fund tickers are skipped outright,
adjustment included, and their newly loaded rows stay empty; see
[fund distributions](../corporate-actions/fund-distributions.md). (inferred)

### Factors
For each security, the market-data service reads its raw daily rows and its stored splits and
dividends from PostgreSQL, then walks the rows from newest to oldest carrying one cumulative
factor, starting at one. Each row's adjusted open, high, low and close are its raw values times the
factor in force. On passing an action's day the factor is folded in, so it applies to every earlier
row (inferred):

- **A split** multiplies the factor by its ratio of old shares to new, so a 4-for-1 split quarters
  every earlier price.
- **A dividend** multiplies it by one minus the cash amount over the raw close of the trading day
  before. The cash amount is the raw per-share figure as of the ex-date, on the same scale as that
  raw close. A dividend at or above the prior close is ignored as a misparse.

The newest row always has a factor of one, so the latest adjusted price equals the raw price. The
factor is carried at high precision and only the stored values are rounded. (inferred)

### Landing on a trading day
An action dated on a weekend, a holiday or a day with no price row would match nothing, so it's
moved forward to the next day that has a price. An action dated after the newest price waits until
that day's price arrives. When a split and a dividend land on the same day the split is applied
first, and the run logs a warning, since the dividend's scale may then be off by the split
ratio. (inferred)

### No actions, no filer
A security with no stored actions gets adjusted values equal to its raw values. So does a price
symbol with no SEC filer behind it, which can never have actions. Only rows whose adjusted values
actually change are written, so a night writes the new rows and any history a new action shifted,
not every security's whole history. (inferred)

### Failure handling
Each security is adjusted on its own. If one fails, the error is logged, its adjusted fields are
left as they were, so new rows stay empty, and the run moves on. Because empty adjusted values are
what selects work, that security is picked up again the next night with no separate retry list.
Individual failures don't fail the job; only the adjustment step as a whole throwing does, which
emails an alert. (inferred)

### Serving
The market-data service serves each security's raw and adjusted series side by side on its public
read-only API, along with the stored splits and dividends, so anything shown can be traced back to
the actions that produced it. (inferred)

## Open questions

- **Funds left unadjusted.** The nightly pass skips funds for adjustment as well as detection, so a
  fund's prices loaded since detection was frozen have no adjusted values at all, even though
  adjusting from its stored distributions costs no SEC requests. Should adjustment be split from
  detection so funds are still adjusted nightly?

# Daily Rebuild

## Why

Carries out *Indexes are rebuilt daily after prices load*, *A bad refresh never shrinks or wipes an
index* and *Membership is public* in [construction](README.md). The rebuild throws away the whole
membership each day, so the guards that decide when not to rebuild matter as much as the rebuild
itself.

## How

### The job
One scheduled one-shot job on AWS Fargate, started by EventBridge Scheduler each morning, runs the
market-data service in its index mode. It runs a few hours after the nightly IEX price load, so the
previous session's closes are in PostgreSQL, and clear of the other SEC-facing jobs, so their
requests never add up past the SEC's rate limit. It sizes companies first (see
[size refresh](../market-cap/size-refresh.md)), then rebuilds each Fattore index from those sizes
(see [ranking and weights](ranking-and-weights.md)), then exits. (inferred)

### Two guards against shrinking
The first guard sits between the phases: if the sizing pass processed fewer companies than a floor
set well below the normal count, the job skips every rebuild and exits as failed, leaving all three
indexes as they were. This catches an SEC outage or a pass that stopped early. (inferred)

The second guard sits inside each rebuild. Before anything is deleted, it checks how many of the
index's current members still have a fresh size. Daily turnover moves a few names at the tail;
losing more than half of them means the freshness cutoff is reacting to a partial refresh, not to
the market. In that case the rebuild throws, its transaction rolls back, and the job exits as
failed. The check is against current members rather than all stored sizes, because sizes left over
from wider, older refreshes are stale by design and would trip a row-based check every night.
(inferred)

### Alerts
A job that exits with a failure code, or never starts, raises an email alert through AWS's task
state events, the same path every scheduled job uses. Individual companies skipped for the night
don't fail the job, since they keep yesterday's size and are retried the next morning. (inferred)

### Reading the indexes
The market-data service serves the list of indexes and each index's members from PostgreSQL, with
no sign-in. Each member row carries its weight together with the inputs behind it: market cap,
free-float ratio and size, volume, security type and headquarters and incorporation. The indexes
page in the web app shows them in a sortable table. (inferred)

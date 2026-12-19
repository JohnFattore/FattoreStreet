# Nightly Price Load

## Why

Carries out *Daily prices exist for every listed US security*, *Raw prices are never modified after
they're stored*, *Prices are current by the next market open*, *Loading prices is safe to repeat*
and *A load that keeps finding no new prices is a failure* in [raw prices](README.md). The load is
the one place raw prices enter the platform, so its choices about what counts as a day, a gap and a
failure decide whether everything downstream can be trusted.

## How

### Where the prices come from
IEX publishes, for each trading day, a packet capture of its own market-data feed, free to use.
The load downloads that day's capture, reads every trade report in it, and folds them per symbol
into one daily bar: the first trade's price is the open, the last trade's is the close, the
extremes are the high and low, and the summed trade sizes are the volume. Every symbol that traded
on IEX that day gets a bar, whether or not it has an SEC filer, which is why the price universe is
far larger than the security universe. (inferred)

Because the bar is built from trades on IEX alone, the open is IEX's first print rather than the
opening auction, and volume is IEX's share of the day rather than the consolidated tape. The
dividend-dating work that reads these prices compares close to close for that reason. (inferred)

### When it runs
A scheduled one-shot job on AWS Fargate, started by EventBridge Scheduler at 02:00 Eastern every
day, runs the market-data service in its price-load mode and exits when done. It walks back over
the recent few weeks of weekdays not on its built-in holiday calendar, so a missed night is caught up
by the next one without anyone starting it. A day that was never published, such as a holiday the
calendar doesn't know about (Good Friday is one), simply finds no file and is counted as not
available rather than as an error. (inferred)

### Safe to repeat
Before fetching a day, the load checks whether any prices for that date are already stored and
skips it if so. A day's bars are written together, so a day is either fully stored or not at all,
and a re-run never duplicates or rewrites one. The downloads are pipelined, the next day fetching
while the current one is parsed, and each capture is deleted from the task's scratch disk once
read. (inferred)

### Never modified
The load only inserts. Adjusted values live in separate fields on the same daily row and are
written by the [adjustment step](../adjusted-prices/backward-adjustment.md) that runs after it in
the same job, which never touches the raw fields. Every change to a stored price row is also kept
in an audit history in PostgreSQL, so an accidental rewrite would be visible. (inferred)

### Failure handling
One day's failure, a timeout or a server error, is logged and counted, and the other days carry on;
the failed day is simply missing and is retried the next night. The job exits with a failure, which
emails an alert, only when every attempted day failed, when the adjustment step throws, or when the
newest stored price is older than a short staleness window after the run. That last check exists
because IEX's storage answers a missing file and a withheld one the same way, so a revoked feed or
a renamed file would otherwise finish every night as a quiet success with nothing loaded. (inferred)

## Open questions

- **Current by the next open.** IEX posts a day's capture several hours after the 02:00 run, so
  each night loads the day before yesterday, and a trading day's prices are first available about
  a day and a half after its close, not before the next open. Should the job move to mid-morning,
  run twice, or should the requirement relax to "within two trading days"?
- **IEX-only bars.** Volume and the open reflect IEX's own trades, not the whole market. Is that
  acceptable for the price history users see, or should the requirement say whose volume it is?

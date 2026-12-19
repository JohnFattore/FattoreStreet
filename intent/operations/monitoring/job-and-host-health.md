# Job and Host Health

## Why

Carries out *Every scheduled job's latest run, exit status and staleness are visible* and the host
half of *Host capacity and web traffic errors are visible alongside application logs* in
[monitoring](README.md). Staleness is the part an alert can't catch, because a schedule that stops
firing produces no failure at all, so how a run counts as successful and when a job counts as stale
is worth spelling out.

## How

### Reading the run history
The main API (Django) reads the job-runs history that the EventBridge rule writes for every stopped
task (see [log shipping](log-shipping.md)), looking back a little over a month so even the monthly
job has a previous run in view. Each event is matched to its job by the task's family. For each
scheduled job it reports the latest run's stop time, duration, exit code and stop reason, and the
time of the latest successful run. (inferred)

### What counts as success
A run succeeded when its container exited with code zero and the task actually started. A task
that failed to start, was stopped without a clean exit, or exited with any other code is a failure,
and a job whose latest run failed shows as failed even if an earlier run succeeded. (inferred)

### Staleness
Each job carries its schedule and a staleness threshold slightly longer than its cadence: a little
more than a day for the daily jobs, a little more than a week for the weekly one, a little more
than a month for the monthly one. A job is stale when its last *successful* run is older than that
threshold, or when it has never succeeded in the window. So a job that keeps failing, and a job that
has stopped being scheduled, both show as stale, though only the first would ever send an alert.
The grace beyond the cadence absorbs a run that finishes later than usual without crying wolf.
(inferred)

### When there is no run history
If no run events exist for a job, for instance just after the job-runs rule was first applied, the
dashboard falls back to the time of the job's latest log output, marks the result as inferred from
the logs, and judges staleness from that. A job with neither shows as unknown and stale. (inferred)

### Host capacity
Host CPU, memory and disk usage (the root disk and the separate data volume) come from CloudWatch
Metrics in one request for the chosen window, at a finer resolution for short windows than long
ones. The dashboard shows the latest value of each beside the series. Which instance to read is a
deployment setting; when it isn't set, the panel says monitoring is unconfigured instead of
failing. (inferred)

### Failure and cost
Like the log views, these answers are cached briefly in Redis and report monitoring as unavailable
when CloudWatch can't be reached, rather than showing a job as healthy or stale on no evidence.
(inferred)

## Open questions

- **Staleness lives in two places.** The schedules are defined in the scheduled jobs' Terraform,
  while the dashboard keeps its own copy of each job's cadence and threshold. A changed schedule
  that isn't mirrored would be flagged wrongly. Should the dashboard read the schedules from AWS
  instead, or is a copy checked in review enough?

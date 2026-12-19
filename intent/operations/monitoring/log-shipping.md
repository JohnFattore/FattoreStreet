# Log Shipping

## Why

Carries out *Every service and scheduled job ships its logs to a central store with bounded
retention* and *Log shipping never stalls a running service* in [monitoring](README.md), and
supplies the raw material for every other view there. Nothing in the dashboard works unless the
logs, job-run events and host metrics have already been delivered to CloudWatch, by machinery that
lives in the deploy configuration rather than in any service's code.

## How

### Services on the host
The main API (Django), the market-data service (Spring Boot) and Nginx run as containers on the
EC2 host, and the container runtime's CloudWatch log driver forwards everything each one writes to
its output into that service's own log group. The services themselves know nothing about
CloudWatch: they log as usual, and delivery is the runtime's job. Local development stacks keep the
default file logging instead. (inferred)

### Never blocking a request
The log driver runs in non-blocking mode with a bounded in-memory buffer. If CloudWatch is slow or
unreachable, new lines queue in the buffer, and once it is full further lines are dropped rather
than making the service wait to write. Losing a few log lines during an outage is the accepted cost
of the site staying up. (inferred)

### Scheduled jobs
Each Fargate one-shot job writes its output through the same kind of log driver into a log group
of its own, so a run's logs outlive the task that produced it. (inferred)

### Every run, not only failures
Separately from what a job logs, an EventBridge rule watches the job cluster and records every task
that reaches the stopped state, success or failure, as one event in a dedicated job-runs log group.
The event carries the task's family, start and stop times, exit code and stop reason. Recording
successes too is what lets the dashboard tell a job that ran fine from one that stopped being
scheduled at all (see [job and host health](job-and-host-health.md)). (inferred)

### Host metrics
CPU comes from the instance's standard EC2 metrics. Memory and disk usage, which EC2 doesn't
report, are published by the CloudWatch agent, which the deploy script installs on the host and
reloads with its configuration on every deploy, so a change to what it collects ships like any
other change. (inferred)

### Per-request activity lines
The main API adds one structured line to its log for each request it handles, naming the verified
user (or none), the method, the feature area, the path without its query string, the status and
the time taken. It skips the monitoring routes themselves, so the dashboard polling doesn't count as
activity, and strips control characters so a crafted path can't forge extra lines. It is only a log
line: no database state is added. The dashboard's per-user view is built from these lines. The user
is the one the sign-in check verified for that request, never a name taken from a header. (inferred)

### Retention and rollout
The log groups are created by the scheduled jobs' Terraform with a retention period, so storage
can't grow without bound: service and job logs keep 30 days, and the job-runs history keeps longer,
so a monthly job always has several past runs on record. Because the log driver refuses to start a
container whose log group doesn't exist, the groups and the job-runs rule are applied before the
compose change that points containers at them, an order the deploy notes spell out. (inferred)

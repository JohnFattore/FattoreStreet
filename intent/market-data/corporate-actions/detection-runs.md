# Detection Runs

## Why

Carries out *Heavy detection is limited to securities users care about*, *Fresh actions take effect
quickly*, *Each filing is read once*, *A failed fetch never removes actions* and *An empty scope
skips detection rather than widening it* in [corporate actions](README.md), and the SEC side of *Be
a good citizen of free sources* in [principles](../../principles.md). Detection is the most
expensive work the platform does against the SEC, and how it chooses what to check each night is
what keeps it both fresh and inside the rate limit.

## How

### Where it runs
Detection has no job of its own. It runs inside the nightly price-load job on AWS Fargate, after
the night's prices are stored and before adjustment, so a split found tonight is in tonight's
adjusted prices. The scheduled job runs it for companies only; funds are left out, see
[fund distributions](fund-distributions.md). (inferred)

### Choosing what to check
The scope is the current members of the broadest Fattore index that have prices. If that index
has no members, the run skips detection for the night and logs an error instead of falling back to
the whole price universe, since a missed night is recoverable and a multi-day scan against the SEC
is not. Within the scope (inferred):

- **Rolling refresh.** Each ticker records when it was last checked. Every night the tickers never
  checked or checked longest ago are taken first, up to a seventh of the scope, so the whole scope
  is re-checked about once a week and a new member drains in from the front of the queue.
- **Jump trigger.** A ticker whose last few raw closes include an overnight move far beyond a
  normal day's is checked tonight regardless of the queue, because that is what a split that just
  took effect looks like. Looking at several days, not just the newest pair, catches a split that
  lands in a multi-day catch-up load.

A ticker's last-checked time is stamped only when its SEC fetch succeeded, so a failed check stays
at the front of the queue and is retried the next night rather than a week later. Tickers outside
the scope are never checked automatically, but still get adjusted from the actions already
stored. (inferred)

### Pacing
Every SEC request from the market-data service goes through one client that spaces requests out
and retries rate-limit and server errors with a growing back-off. That pacing is per process,
which is why the scheduled jobs are spaced so no two run at once. Within one company's check,
fetched filing indexes and documents are kept in memory so split and dividend detection don't fetch
the same document twice. (inferred)

### Reading each filing once
What dividend and split detection extract from a filing's text (record dates, stated ex-dates,
declarations, split dates) is stored in PostgreSQL per filing, tagged with the version of the
extraction logic that produced it. A later run reuses the stored result at no SEC cost and fetches
only filings it has no current result for. Changing the extraction logic bumps its version, which
makes old results stale and gets them read again. Each run also has a budget of fresh filings per
company, newest first, so a company with a long unread history is worked through over several
nights instead of stalling one. A failed write of a stored result only costs a re-read next
time. (inferred)

## Open questions

- **Dividend freshness.** A declared dividend is picked up when its company is next checked, which
  on the rolling refresh can be up to a week after the declaration is filed, since a dividend
  causes no price jump to trigger an earlier check. Does *Fresh actions take effect quickly* need a
  trigger on new 8-K filings, or is within a week acceptable?

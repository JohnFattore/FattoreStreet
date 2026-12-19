# Weekly Accuracy Check

## Why

Carries out *Accuracy is measured, not assumed* in [adjusted prices](README.md). Detection works
from heuristics over filing text, so it can drift quietly. The check has to find that drift while
staying inside the development exception to the data-licensing principle, and how it does both is
easy to break with an innocent-looking change.

## How

### When and what
A scheduled one-shot job on AWS Fargate runs the market-data service in its validation mode every
Sunday at 20:00 Eastern, when no other job runs. It takes the members of the broadest Fattore
index, heaviest first, and checks each one's stored adjusted closes from a fixed start date to
today. It writes nothing: it reads stored prices and actions, compares them, and sends a report.
It doesn't run detection or adjustment either. (inferred)

### The reference
For each member the job asks the main API (Django) for the yfinance adjusted close history, which
Django fetches from yfinance on request and caches in Redis. Nothing from yfinance is written to
PostgreSQL by either service, and only derived statistics, never reference prices, leave the
comparison. (inferred)

### The comparison
For every date both series cover, the job takes the ratio of the platform's adjusted close to the
reference's, scaled so the ratio is one on the latest common date. A constant offset then reads as
no error, and what remains is a step function: each step sits on the date of a missing, extra or
misdated action, and its size is the size of the action. A date counts as out of tolerance when the
ratio is more than 0.5% from one. A day-over-day jump in the ratio is reported as a break, with any
stored action close to it named as the likely cause. (inferred)

### The report
The report gives how many members were checked, skipped and out of tolerance, then the worst
members by largest deviation and the breaks with their dates, each list capped to a sample
with the count of what it leaves out. It goes by email through Amazon SNS, as plain text kept
under the message size limit, and any truncation is stated in the body so a cut report never reads
as a complete one. (inferred)

### Failure handling
A member whose reference can't be fetched is counted as skipped and the run goes on, because a
partial report beats none. The job fails, and emails the failure alert, when the index has no
members, so a "nothing checked, all healthy" report can't happen, and when the report can't be
delivered, since a report nobody receives can't be told apart from a run that never happened.
(inferred)

## Open questions

- **A public comparison page.** Besides this check, the web app has a page per ticker that shows
  the platform's adjusted prices, dividends and splits next to yfinance's, and the main API serves
  that yfinance data to anyone without sign-in. That sits outside the development exception, which
  allows only temporary use on an author-only view. Should the page move behind the staff gate, or
  go?
- **Every discrepancy, or a sample.** The requirement asks for every security out of tolerance with
  the date of each discrepancy, but the report shows only the worst few and a sample of breaks, to
  fit an email. Should the full list go somewhere the author can read it, such as the job's logs or
  the operations view, or is a sample with counts enough?

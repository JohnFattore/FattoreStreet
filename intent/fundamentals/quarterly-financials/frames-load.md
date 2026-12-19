# Frames Load

## Why

Carries out *Fundamentals are current within a day of the SEC publishing them*, *Restatements and
late filings overwrite in place*, *A run where every request fails is a failure* and *Users see
full history, back to when structured data became usable* in [quarterly financials](README.md), and
*Fundamentals cover operating companies, not funds* in [fundamentals](../README.md). The load's
shape, one request per figure per period for every company at once, is what lets it cover the whole
market inside the SEC's rate limit, and it explains why the nightly window is short.

## How

### Frames, not companies
The SEC publishes its structured XBRL data two ways: per company, with every figure that company
ever reported, and per figure and calendar period ("frames"), with that figure for every filer at
once. The load uses frames. One request returns, say, revenue for every filer for one calendar
quarter, so the number of requests grows with the number of figures and periods, not with the
thousands of companies. Rows for filers the platform doesn't hold, or that are flagged as funds in
the security universe, are dropped as they are read. (inferred)

### Concept fallbacks
Each headline figure has an ordered list of SEC concepts that can fill it, such as several
revenue concepts from before and after the 2018 revenue standard, or net income with and without
minority interests. Every concept in the list is fetched, and for each company the first concept in
the list that it reported wins. That is how retired concepts still fill older periods. (inferred)

### The window
Each night the job fetches every quarterly frame from a recent window up to the last calendar
quarter that has ended, since the SEC has no frame for a quarter still in progress, plus the annual
frames for the same years. The window is the current and previous calendar year: wide enough to pick
up amendments and late filers, narrow enough that the run isn't thousands of multi-megabyte requests
re-reading settled filings. The full history from the first usable year onward is loaded once by
running the same job with an explicit start year. (inferred)

### When it runs
It is a scheduled one-shot run of the market-data service on AWS Fargate, started by EventBridge
Scheduler every day in the early afternoon, clear of the nightly price load and the morning index
job, because the SEC rate limit is enforced per process and overlapping jobs would double the
combined rate. Each SEC request is throttled and retried within the process. (inferred)

### Failure handling
A missing frame is routine: nobody tagged that concept for that period, which is normal for retired
fallback concepts. Missing frames and failed requests are counted separately and the run carries
on, since the next night retries anything it missed. Only when every request came back missing or
failed does the job exit as failed, which raises the same email alert as any failed scheduled job.
That case means the SEC is refusing the client (most often an undeclared contact address in the
request header) or is down, and without the check the run would store nothing and report success.
(inferred)

### Storing
Assembled quarters (see [quarter assembly](quarter-assembly.md)) are written to PostgreSQL keyed by
company, calendar year and quarter. A quarter already stored is updated in place: each figure the
run found replaces the stored one along with its source, and figures the run didn't find are left
as they were. (inferred)

## Open questions

- **Figures that disappear on restatement.** Because only the figures a run found are overwritten, a
  figure a company stops reporting in an amendment keeps its old value. Is that the intended reading
  of *Restatements and late filings overwrite in place*, or should a restated quarter be replaced
  whole?

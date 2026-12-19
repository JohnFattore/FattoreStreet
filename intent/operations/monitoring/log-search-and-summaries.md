# Log Search and Summaries

## Why

Carries out *The author can search and filter logs by service, time window, severity and text*,
*Log queries are restricted to an explicit allowlist of platform sources*, *Error and warning counts
are summarized per service over recent hours*, the traffic half of *Host capacity and web traffic
errors are visible alongside application logs*, *Client errors on the platform's own API are
separated from background probe traffic* and *Authenticated API activity is visible per user* in
[monitoring](README.md). All of these are queries the main API runs against CloudWatch on demand,
and the platform's logs share no common format, so how severity and errors are recognised is not
obvious from the page.

## How

### Sources
The main API (Django) holds a fixed list of log sources: each of the three services, each scheduled
job, and the job-runs history, each with a label, a kind (service, job or system) and the log group
behind it. The browser only ever names a source by its key, and a key that isn't on the list is
refused before any query is sent. Deployment configuration may rename the log group behind a known
key, but can't add a key. Independently, the host's cloud role can read only the platform's own log
groups, so even a request that slipped past the list couldn't reach anything else. (inferred)

### Searching
A log search names a source, a time window (the last hour by default, never more than the 30 days
logs are kept), optional search text and an optional severity, and pages through results with the
continuation token CloudWatch returns. Text is matched by CloudWatch's own log filtering, so only
matching lines leave AWS. (inferred)

### Recognising severity
Services write different formats, so each line's severity is detected from its text: error words,
exception traces and server-error status codes in an Nginx access line count as errors; warning
words and client-error status codes as warnings; and so on down to debug. Where CloudWatch's filter
syntax can express the severity it is applied there, and otherwise, such as text search combined
with a severity, or any search of Nginx's access log, the main API filters the returned lines
itself, reading a few extra pages so a filtered page isn't left near-empty. (inferred)

### Summaries
The error and warning summary, the traffic view and the per-user view use CloudWatch Logs Insights,
which aggregates in AWS and returns only counts. The summary counts error and warning lines per
source in hourly buckets over the chosen recent window. The traffic view parses Nginx's access log
for request totals and client and server errors per hour, and the paths producing the most server
errors. (inferred)

### Client errors on the API
A second pass over the same access log keeps only client errors on paths under the two backends'
public prefixes, which is where the web app's own calls go, and splits them into unauthenticated,
forbidden, not found and other, with the paths producing the most. Everything else, mostly bots
probing paths the site never served, is reported as a single separate count. The two figures come
from separate queries over a moving window, so the remainder is never shown as negative. (inferred)

### Per-user activity
The per-user view queries the main API's own per-request lines (see
[log shipping](log-shipping.md)) and groups them by user and feature area: request counts, client
and server errors, and when each user was last seen. Requests with no verified user are counted
together as anonymous. Staff accounts are marked so the author can hide their own traffic, and each
user row links to a log search for that user's lines. (inferred)

### Cost and failure
Insights queries are started and then polled for a bounded time. A query that runs too long is
stopped and the page is told to try a narrower window, rather than tying up a request worker.
Results are cached briefly in Redis, so several open tabs or the dashboard's optional auto-refresh
don't each pay for a fresh query. If CloudWatch can't be reached the view answers that monitoring is
unavailable for now; a log group that doesn't exist yet simply returns nothing. (inferred)

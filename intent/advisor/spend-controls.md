# Spend Controls

## Why

Carries out *Only signed-in users can use the advisor* and *Spend has a hard ceiling* in the
[advisor README](README.md). Every answer is a paid call, so these controls are what stand between a
looping script or a leaked credential and a bill the hobby budget can't absorb.

## How

### Signed in to ask
Every advisor route on the main API (Django) requires a signed-in user, and the web app shows a
sign-in prompt in place of the chat to anyone signed out. The company comparison's written analysis
is the same kind of model call, so it sits behind the same sign-in and the same limits below.
(inferred)

### A per-user question limit
Each user may ask a set number of questions per day, counted per account in Redis. Only asking
counts: listing, opening, renaming and deleting conversations are never limited. Past the limit the
answer is "too many requests" with a plain message in the chat box, and the wait is sent
alongside for any client that reads it.
Because the count lives in Redis, the limit applies only where Redis is the cache, which is
production; in development it does nothing, and the monthly ceiling still applies. (inferred)

### A monthly token ledger
After every model call, the tokens it used (input and output) are added to a running total for the
current calendar month in UTC, kept in PostgreSQL. The ledger is separate from the stored
conversations, so deleting a conversation can't reset it, and a call is counted before anything can
discard its reply, since the model bills it either way. If the ledger write itself fails, the reply
is still returned and the miss is logged, so a user doesn't lose an answer that's already been paid
for. (inferred)

### Checking before each call
Before asking the model, the main API compares this month's total with the cap. At or past it, the
model isn't called and the user is told the advisor is back next month. Two questions arriving
together can both pass the check, so a month can run a reply or two over the cap, which is accepted
for a cost guard. Setting the cap to zero switches the advisor off; the author can lift it early by
raising the cap or lowering the month's total through Django's admin. A new month starts a new total,
so the advisor comes back on its own. (inferred)

### A backstop outside the app
An AWS Budgets alert on Bedrock spend, set up by hand, catches spend the app never sees, such as
leaked host credentials. When the month's Bedrock bill crosses its line it automatically attaches a
policy to the host's role that denies every model call, and the advisor then answers as unavailable
until the author removes it. Billing data lags by hours, so this limits damage rather than stopping
it as it happens. (inferred)

# Written Analysis

## Why

Carries out *A written analysis sums up the comparison from the figures shown*, *The analysis is
written only when the reader asks for it*, *The analysis explains; it never recommends or
forecasts*, *Only signed-in users can generate an analysis*, *Every analysis request is recorded
with who asked*, *The analysis shares the advisor's spend ceiling* and *A missing analysis never
hides the comparison* in [company comparison](README.md). The analysis crosses from the public
market-data side to the private main API, so it matters which service holds which piece.

## How

### Who does what
The figures come from the market-data service, which holds no accounts and so can't limit or
record anyone. The analysis is therefore written by the main API (Django), which already holds
sign-in, the advisor's limits and its connection to the model on AWS Bedrock. The browser carries
the figures across: when the reader asks, it sends the two companies' figures exactly as the table
shows them. (inferred)

### Only the figures on the page
The main API accepts only a fixed list of figures, the same rows the table shows. Each value is
checked against the shape its kind allows (an amount, a percentage or "not available", a date), and
anything else, including unknown keys, is rejected or dropped, so no free text from the request
reaches the model. The API lays the figures out as a two-column table and sends it with a system
prompt that limits the model to those figures, asks it to compare scale, growth, profitability,
cash generation and balance-sheet strength in plain language, and forbids saying which to buy,
price targets or predictions. (inferred)

### Asking, recording and limits
Nothing is sent until a signed-in reader presses the button under the table; a signed-out reader
sees a sign-in prompt in its place. The request needs a valid sign-in token, counts against the
same per-user question limit as the advisor, and is recorded in PostgreSQL with the account, the two
tickers and the time before the model is called, so attempts refused by the monthly cap or failed at
the model are on record too. A request turned away by the question limit, or one whose figures
don't pass the checks, is refused before it gets that far and isn't recorded.
The model call goes through the advisor's shared path, which refuses once the month's token cap is
reached and adds every call's token usage to the same monthly ledger. (inferred)

### Not stored, cached briefly
The analysis text is returned and never written down. The web app keeps the answer in memory for a
while after the reader leaves it, keyed by the figures sent, so asking again for the same pair
reuses it instead of paying for another call. Each pair opens with the button unpressed, and a
reload starts afresh. (inferred)

### Failure
The analysis sits in its own panel below the table and never replaces it. A model error, a spent
monthly cap or a reached question limit comes back as an error message in that panel with a retry
button, while the figures stay in view. (inferred)

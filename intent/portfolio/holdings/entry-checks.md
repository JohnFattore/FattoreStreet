# Entry Checks

## Why

Carries out *Impossible holdings are rejected when they're entered* and part of *A holding records
a security, a share count, a buy date and an optional sell date* in [holdings](README.md). The
checks decide what can ever reach the stored record, so a reader who assumes the web app's form is
the guard would miss that the main API has to refuse a bad holding on its own.

## How

### Where the checks run
The web app's forms only check that the fields are filled in, that the share count is positive and
that an account is picked, and they upper-case the ticker. Every rule that makes a holding
impossible is enforced by the main API (Django) when the holding is created or edited, so a request
that skips the form gets the same answer. A refused holding comes back with a message per field,
which the form shows together in one notice above its fields. (inferred)

### What is checked
- **The ticker** must look like a ticker: a capital letter followed by a short run of capitals,
  digits, dots or hyphens. It is not checked against the security universe at entry; a ticker that
  later can't be priced simply shows no value. (inferred)
- **The share count** must be greater than zero. Fractional shares are allowed. (inferred)
- **The buy and sell dates** must not be in the future, and each must be a day the New York Stock
  Exchange was open, judged by a market-calendar library inside the main API rather than by asking
  a price source. Weekends and exchange holidays are refused with the date named in the message.
  (inferred)
- **The order of the dates.** A sell date before the buy date is refused. On an edit that changes
  only one of the two, the other is taken from the stored holding, so a sale can't be moved before
  a purchase one field at a time. (inferred)

### Selling
Selling a position is an edit that adds a sell date to the existing holding, run through the same
checks. Nothing about the sale price is entered or stored: the value on that date is looked up when
the holding is shown (see [position returns](../performance/position-returns.md)). (inferred)

### Why at entry, not at display
Checking when the holding is written means every later calculation can assume a positive share
count and trading-day dates, instead of each page handling nonsense in its own way. A date the
market was closed has no closing price, so letting one in would show a blank return that's hard to
trace back to the typo that caused it. (inferred)

## Open questions

- **Should the ticker be checked against the security universe?** Today any well-formed ticker is
  accepted, so a typo is only noticed when its value shows as unavailable. Options: check it against
  the universe at entry, or keep accepting it and flag unpriced holdings.

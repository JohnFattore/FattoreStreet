# Ownership Checks

## Why

Carries out *A user sees only their own private data*, *A user changes only their own data*,
*Signed-out visitors can't reach private data at all* and *Public content stays readable without
signing in* in [data ownership](README.md), and is where *Every area uses one shared ownership rule*
in the [accounts README](../README.md) would land. Each area applies the checks below on its own
today, so a new area that copies the wrong neighbour copies its gaps too.

## How

### Signed in by default
The main API (Django) is set up so that every route requires a signed-in user unless the route
says otherwise. A request without a valid access token is refused before any data is looked up.
Public routes (security prices and quotes, the blog, recommendations, registration, sign-in) opt out
explicitly, and most of them also skip reading the token at all, so an expired token can't make a
public page fail. The market-data service (Spring Boot) holds no user data and has no sign-in, so
none of this applies there. (inferred)

### Narrowing every query to the owner
For private records the pattern is to start every list, read, edit and delete from the signed-in
user's own records only. Someone else's record is then not found, which gives the same answer as a
record that never existed, so identifiers can't be probed by guessing. Holdings, accounts, advisor
conversations and the advisor's per-conversation messages all work this way. (inferred)

### Stamping the owner on create
A new record's owner is set from the sign-in when it's saved, and the owner field is either
read-only or not exposed at all, so a request that names another user is ignored rather than obeyed. Where a new
record points at another private record, such as a holding placed in an account, the target is
looked up among the user's own records first. (inferred)

### The weaker pattern
Some older routes look the record up among everyone's and then check that its owner matches. That
still stops the change, but it answers "forbidden" rather than "not found", which tells the caller
the record exists. The restaurant review detail, edit and delete routes work this way. A route that only checks
sign-in and stamps the owner, with no read at all, is fine for create-only records such as feedback
tickets. (inferred)

### Why per-query, not per-object
Narrowing the query means a forgotten check returns nothing rather than everything: a list that
forgets to filter by owner leaks every user's records, while one that starts from the user's own
records can't. That's the failure *Every area uses one shared ownership rule* is guarding against.
(inferred)

## Open questions

- **What should the shared rule be?** The parent wants one rule every area uses. Options: a shared
  base for private routes that always narrows to the owner and stamps it on create, or a shared
  model-level manager that every private record uses, with a test that fails when a private route
  doesn't narrow.

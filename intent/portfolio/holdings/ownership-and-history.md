# Ownership and History

## Why

Carries out *A user can group holdings into named accounts with a type*, *Holdings and accounts are
private to their owner*, *Deleting an account deletes its holdings* and *Changes to holdings keep
their history* in [holdings](README.md). These rules are easy to break by accident when an endpoint
is added or a field is made editable, so it helps to know which layer keeps each one.

## How

### Storage
Accounts and holdings are rows in PostgreSQL owned by the main API (Django). Each account carries
its owner, a name and a type from a fixed list (Roth and traditional IRA, Roth and traditional 401k,
taxable, other). Each holding carries its owner, ticker, share count, buy date, optional sell date
and optional account. A holding stores no prices: its buy and sell values are worked out from price
history each time it is read. (inferred)

### Keeping them private
Every read and write of accounts or holdings first narrows the query to rows owned by the signed-in
user, so another user's account or holding is simply not found, the same as one that never existed.
The owner of a new record is always taken from the sign-in, never from the request body. When a new
holding names an account, the API looks that account up among the user's own and answers "not
found" if it isn't there, so account numbers can't be probed. See
[ownership checks](../../accounts/data-ownership/ownership-checks.md) for the pattern every area
shares. (inferred)

Editing a holding doesn't yet repeat that account check: the account field on an edit accepts any
existing account. That falls short of *Holdings and accounts are private to their owner* and is a
bug to fix, not an allowed state. (inferred)

### Deleting an account
The database deletes an account's holdings with it, in the same operation, so no holding is ever
left pointing at an account that's gone. (inferred)

### History
Both accounts and holdings are tracked by a change-history library in the main API, which writes a
snapshot row on every create, edit and delete, including the holdings removed when their account is
deleted. Each snapshot records who made the change and when. The history is readable by the author
through Django's admin; users don't see it in the web app today. Tracking at the model layer, rather
than in each endpoint, means a new way of editing holdings is recorded without anyone remembering
to add it. (inferred)

## Open questions

- **Should users see their own history?** The history exists so mistakes can be traced or undone,
  but only the author can read it today. Options: an undo for the user's last change, a per-holding
  history view, or leave it author-only.

# Filing and Triage

## Why

Carries out *A signed-in user can file a ticket with a title and description*, *Every ticket has a
status the author moves it through*, *A ticket belongs to the user who filed it* and *Changes to a
ticket are kept, not overwritten* in [tickets](README.md). A ticket crosses from the web app into
the main API and then into the admin screens, and which of the three enforces ownership and status
is easy to get wrong.

## How

### Filing
The ticket form sits on the signed-in user's own page in the web app, so a signed-out visitor never
sees it. It sends a title and a description to the main API (Django), which accepts tickets only
from a request carrying a valid sign-in and answers anything else as unauthenticated. The route can
only create: there is no way through the API to list, read, edit or delete a ticket, which is what
keeps one user's tickets out of another's sight and is also why a filer can't look theirs up again.
(inferred)

### Who filed it
The main API takes the filer from the verified sign-in and ignores any filer named in the request,
so a ticket can't be filed in someone else's name. The ticket is tied to that account, and deleting
the account deletes its tickets. (inferred)

### Status and triage
A new ticket is stored as open. The author works through tickets in the main API's built-in admin
screens, which list them newest first, filter by status and search title, description and the
filer's username, and moves each from open to in review to closed there. Nothing outside the admin
changes a ticket's status. (inferred)

### History
Every save of a ticket, whether the filing itself or an admin edit, also writes a full snapshot of
the ticket as it was, with who made the change and when, to a history kept beside it in PostgreSQL.
The admin screens show that history per ticket, so a reworded description or a reopened ticket can
be traced. Snapshots are written by the framework on every save, so no screen or route can change a
ticket without leaving one. (inferred)

### Why the admin rather than a triage page
One person triages, and the built-in admin already gives list, filter, search, edit and history
screens to staff accounts with no code to maintain. A triage page in the web app would need its own
staff-only routes that change data, which *Least privilege, no secrets in the repo* in
[principles](../../principles.md) would rather not add. (inferred)

## Open questions

- **Status on filing.** The main API stores whatever status the request sends with a new ticket, so
  a hand-crafted request could file a ticket as already closed. The web app never sends one. Should
  the main API ignore a status on filing, so every ticket starts open as the parent requires?

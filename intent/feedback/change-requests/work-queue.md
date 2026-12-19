# Work Queue

## Why

Carries out *Only the author can read or write change requests*, *Each request records what it is,
how urgent, how it was resolved and its status*, *The author can focus on what's still open* and
*Changes to a request are kept, not overwritten* in [change requests](README.md). The queue has no
page in the web app at all, so a reader looking for it there would find nothing.

## How

### Where it lives
Change requests are rows in PostgreSQL owned by the main API (Django), and the only way to see or
change them is the main API's built-in admin screens, which admit staff accounts only. No API route
exposes them, so the web app, the market-data service and every signed-in user have no path to the
queue. (inferred)

### What an entry holds
Each entry has a title, a description of the problem, the solution that was applied, a priority
(low, medium, high or critical), a status (pending, in progress, completed or failed) and a free-form
structured notes field for whatever else the author wants to keep with it. New entries start
pending at medium priority. The queue is listed newest first. (inferred)

### Focusing on what's open
The admin list filters by status and by priority, and has one extra view that hides completed
entries while keeping failed ones, since a failed change still needs attention. Text search covers
the title, description and solution. (inferred)

### History
Every save writes a full snapshot of the entry as it was, with who made the change and when, to a
history kept beside it in PostgreSQL, and the admin shows that history per entry. This is the same
mechanism tickets use (see [filing and triage](../tickets/filing-and-triage.md)), so an edit can
never quietly replace the reasoning behind an earlier decision. (inferred)

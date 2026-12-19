# Staff Gate

## Why

Carries out *Operational views are accessible only to staff verified on the server* and
*Operational tools are strictly read-only* in [operations](README.md). The web app hides the
operational pages from everyone else, but that is a convenience: a reader who took the page guard
for the protection would miss that the main API and the cloud permissions are what actually keep
logs and diagnostics private and read-only.

## How

### On the server
Every monitoring route in the main API (Django) requires a signed-in user whose account is marked
staff, checked on each request from the verified sign-in, not from anything the browser claims. A
signed-out caller gets an unauthenticated answer and a signed-in non-staff caller a forbidden one,
before any query reaches CloudWatch. (inferred)

### In the web app
The operational pages sit behind one shared route guard. A visitor who isn't signed in is asked to
sign in. A signed-in visitor's page waits while the guard asks the main API who the current user is,
and renders only if the answer says staff; any other answer, including an error, shows the same
generic error page as a missing route. The staff link in the top bar appears only for a staff
account, and even that is driven by the same server answer. (inferred)

### Read-only by construction
Every monitoring route is a read: each one runs a query against CloudWatch Logs or CloudWatch
Metrics and returns the result, and none accepts a write. Below the code, the monitoring
grant on the host's cloud role covers only what reading needs, on only the platform's own log
groups: searching and querying logs, reading metrics, and the write rights the log shipper and host
agent need to deliver their own data. It gives no right to start or stop a task, change a schedule
or delete a log, so even a flaw in the main API couldn't turn the dashboard into a control panel. (inferred)

### Why not a separate admin tool
The checks reuse the main API's existing sign-in and staff flag, so there's no second account
system or console to secure, and the dashboard is just another set of pages in the web app.
(inferred)

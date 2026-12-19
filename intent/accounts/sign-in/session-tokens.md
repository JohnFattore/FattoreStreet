# Session Tokens

## Why

Carries out *A signed-in user stays signed in without re-entering their password* in
[sign-in](README.md), and the stateless sign-in described in the [accounts README](../README.md).
Renewal happens in the browser with no server session behind it, so getting the order of checks
wrong either logs people out mid-task or leaves a dead session looking alive.

## How

### Signing in
The web app sends the username and password to the main API (Django), which checks them against the
stored hash and, if they match an active account, returns two signed tokens: a short-lived access
token that proves who is asking, and a longer-lived refresh token that can only be traded for a new
access token. The server keeps no record of either; each request is checked by verifying the
token's signature and expiry, and that the account is still active. (inferred)

### Where the tokens live
The web app keeps both tokens, with the username, in its state store, which is saved to the
browser's local storage so a reload doesn't sign the user out. When the app starts, before anything
is shown, it reads the saved tokens' expiry times and wipes the session if the refresh token has
expired, so a returning visitor never briefly sees a signed-in page that can't load. (inferred)

### Renewing before a request
Every request to a signed-in route goes through one shared request layer in the web app. Before
sending, it checks the stored tokens: if the session can't be renewed any more, it signs the user
out instead of sending; if the access token has expired or is about to, it renews it first. Renewing
ahead of time saves a round trip that would fail and avoids a burst of failed requests on a page
that loads several things at once. (inferred)

### Renewing after a refusal
If the API still refuses a request as unauthorised, the layer first checks whether another request
has already renewed the access token meanwhile and, if so, retries with that. Otherwise it renews
once and retries. Concurrent requests that need renewing share one renewal call instead of each
making its own. If the refresh token itself is refused, the user is signed out and every cached
answer from the main API is thrown away, so the next user of the browser doesn't see the last one's
data. A network error during renewal fails only that request and leaves the user signed in.
(inferred)

### Idle tabs
The app also watches the refresh token's expiry on a timer, and again whenever the window regains
focus or becomes visible, so a tab left open overnight shows the user as signed out without
waiting for a failed request. The market-data service is called without tokens at all, since it
authenticates nothing. (inferred)

### Why in the request layer
Renewal used to sit in a hook that attached to the HTTP library when the page mounted, which raced
with child components that fetched before it was attached. Keeping it inside the shared request
layer means every request goes through it from the first render. (inferred)

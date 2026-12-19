# Registration and Deactivation

## Why

Carries out *Anyone can register with a username, email and password*, *Weak passwords are refused
at registration*, *Passwords are never stored in readable form* and *The author can switch an
account off without deleting it* in [sign-in](README.md). These lean on Django's built-in user
model, so most of the mechanism is choosing which of its pieces to switch on and which to switch off.

## How

### Registering
Registration is a public request to the main API (Django) with a username, email and password; it
needs no sign-in and no approval. The password is run through Django's password checks before the
account is created, and a refusal comes back as a list of reasons under the password field. The
checks switched on today are a minimum length and Django's list of common passwords; the check
against similarity to the username is not switched on. Registering doesn't sign the user in: the web
app signs in with the same details as a second step. (inferred)

### Storing the password
The account is created through Django's own user-creation path, which stores only a salted one-way
hash of the password using Django's default hashing scheme. The password itself is accepted on the
way in and never returned in any answer. (inferred)

### Switching an account off
The author deactivates accounts from Django's admin, which has a "deactivate" action and a
"reactivate" action for selected users. Deleting users is switched off in the admin altogether, so
the only way to stop an account there is the reversible one, and its holdings, reviews,
conversations and tickets stay in place. A deactivated account can't get new tokens, and any
token it already holds stops working on its next request, because the main API checks that the
account is active each time it verifies a token. (inferred)

### Who is staff
The web app asks the main API who the signed-in user is, including whether they are staff, and uses
that only to decide whether to show the author's pages. Each author-only route on the main API checks
staff status itself, so hiding the pages is convenience, not protection. (inferred)

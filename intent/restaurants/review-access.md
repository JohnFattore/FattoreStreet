# Review Access

## Why

Carries out *Only signed-in users can add a restaurant*, *Reviews are private to their author*,
*A user reviews each restaurant at most once* and *Exception: Yelp data is kept for now* in
[restaurants](README.md). The app is frozen, so its rules are about safety, and the safety comes
from a few checks in the main API that are easy to loosen by accident when touching any of its
routes.

## How

### Restaurants are read-only
The restaurant list is a public read-only route in the main API (Django): it returns the stored
restaurants for the city and state the visitor has chosen in the web app, with their Yelp
identifier, star rating and review count, and needs no sign-in. No route creates, edits or deletes a
restaurant; the rows were loaded from Yelp data once and are changed, if ever, only in the main
API's staff-only admin screens. No new Yelp data is fetched. (inferred)

### Reviews need a sign-in and an owner
Every review route requires a valid sign-in. Listing returns only the caller's own reviews, each
with the restaurant it is about. Reading, editing or deleting a single review also checks that the
review belongs to the caller, and refuses it otherwise. When a review is created, its owner is taken
from the verified sign-in and the request can't name one, and an edit can't change it either, so a
review can't be filed for, or handed to, another account. (inferred)

### One review per restaurant
Before a review is saved, on creation or edit, the main API checks whether the same user already
has a review of the same restaurant, ignoring the review being edited, and refuses a second one
with a reason. The check runs in the request rather than as a database rule. (inferred)

### History
Restaurants and reviews keep a full snapshot of every change, with who made it, in history kept
beside them in PostgreSQL and visible in the admin, the same mechanism the platform uses for
holdings and tickets. (inferred)

### In the web app
A signed-out visitor sees the restaurant table and a prompt to sign in. A signed-in user also sees
their own reviews as a table and, on request, as pins on a street map drawn from OpenStreetMap
tiles, and opens a review form from any restaurant row. Every view of restaurant data carries the
Yelp credit. (inferred)

## Open questions

- **Is the "anyone can add one" note stale?** The parent says anyone can add a restaurant today,
  but the main API now has no route that creates one at all. Can that sentence be dropped, and the
  requirement read as already met?
- **The dead recommendation call.** The page no longer shows recommendations, but the web app still
  defines the call to the removed recommendation route and the map still reads its cached result.
  Is removing those the remaining step of the non-goal's "the dead call is removed"?
- **Another user's review.** Asking for someone else's review by number gets a forbidden answer,
  which confirms that the review exists. Should it get not found instead, as holdings do?

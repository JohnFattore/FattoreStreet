# Search Box

## Why

Carries out *Matches appear as the user types*, *An exact ticker comes first* (pressing enter) and
*Search is available from every page* in [security search](README.md). One shared box is used
everywhere a ticker is asked for, so its behaviour is the search experience across the site.

## How

### One component, several places
The web app has a single search box that the top navigation bar, the watch list page and both
pickers on the company comparison page all use. Each place decides what picking a match does: the
top bar and watch list open the security's page, the comparison loads that company. The comparison
asks for companies only, so a fund can't be picked there. (inferred)

### As the user types
The box waits for a short pause in typing before asking the market-data service (Spring Boot) for
matches, so each keystroke doesn't send a request. Matches are shown only once they belong to the
text currently in the box; while a newer query is loading, the old matches are hidden rather than
left on screen, so enter can't pick a match for something the user has already changed. Each match
shows its name with its ticker in brackets, and a badge if it's a fund. (inferred)

### Picking a match
Arrow keys move through the list, a click or enter picks, and escape closes it. Because the best
match is first, and an exact ticker always is, pressing enter without arrowing picks the top match.
If there are no matches, enter falls through to the surrounding form, so in the top bar a typed
ticker still opens its page even when the search finds nothing. The box follows the accessible
combobox pattern so screen readers announce the list and the highlighted match. (inferred)

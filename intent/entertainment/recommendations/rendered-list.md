# Rendered List

## Why

Carries out *Anyone can read the recommendations without signing in*, *Recommendations are grouped
by kind*, *Each entry names what it is and who made it*, *The same item can't be listed twice* and
*Only the author can change the list* in [recommendations](README.md). Unlike the rest of the site,
this page isn't part of the web app at all, so a reader looking for it among the web app's pages
would find only the older duplicate the parent branch is retiring.

## How

### One server-rendered page
The list is a single page that the main API (Django) renders itself from a template, reached
through Nginx under the main API's prefix like any other main API route. It needs no sign-in, no
token and no JavaScript. The template reuses the look of Django's built-in admin, so the page
matches the screens the author edits it in without any styling of its own, and it links back to the
site's home page. (inferred)

### Grouping
On each request the page reads every recommendation from PostgreSQL in title order and sorts them
into the fixed list of kinds, in a fixed order: books, films, shows, music, podcasts, games and
websites. Kinds left empty are dropped before rendering, so no empty heading appears. Each kind is a
table of title, creator, year (shown as a dash when unknown) and the author's note. (inferred)

### Duplicates
The database itself refuses a second entry with the same kind, title and creator, so a duplicate
can't be saved from the admin or any other path, not just from a form that remembers to check.
(inferred)

### Editing
The only way to add, change or remove an entry is the main API's built-in admin, which admits staff
accounts only and lists entries with a filter by kind and a search over title and creator. There is
no API route for recommendations, so there's nothing public that could write one. (inferred)

### Why server-rendered
A page this simple needs no client app, and rendering it in Django keeps the whole feature inside
one service that the author already edits through. It also doubles as the working example of
Django's own page templates that the author wrote about on the blog. (inferred)

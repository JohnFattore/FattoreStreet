# Serving Posts

## Why

Carries out *Anyone can read the blog without signing in*, *Only published posts are visible*,
*Each post has a stable, readable address* and *Posts can be searched and filtered* in
[reading](README.md). The draft rule and the search both live in the main API rather than the
page, and a reader who assumed the web app hides drafts would miss that anything the API returns is
public.

## How

### Public routes
The main API (Django) serves the post list, a single post by its address, and the category and tag
lists as public read-only routes. They don't just allow signed-out visitors, they skip sign-in
checks altogether, so a visitor carrying an expired session still reads the blog instead of being
bounced to sign in. The web app calls them without attaching a token. (inferred)

### Drafts
Both the list and the single-post route start from the same filter: a post is visible only when it
has a publish date and that date has passed. A draft or a post dated in the future is missing from
the list, and asking for it by address gets the same not-found answer as an address that never
existed, so a draft's existence isn't revealed either. A post dated tomorrow appears on its own once
the date passes, with no deploy. (inferred)

### Addresses
A post is reached by a short address made from its file name (see
[deploy import](../journal/deploy-import.md)), or from its title for a post created by hand. The
address is stored with the post and the import matches on it, so editing a post's text or title
never changes where it lives. (inferred)

### Listing, searching and filtering
The list comes back newest first, a page at a time. The main API can narrow it with a text search
over each post's title, excerpt and body, by a category or a tag, or by leaving one category out,
which is how the blog index hides the [LLM Notebook](../llm-notebook/README.md). Filtering happens
in the database query, so a page is always a full page of matching posts. (inferred)

### Rendering
The API returns the post's Markdown as written, and the web app turns it into the page in the
browser, with tables, task lists and single line breaks honoured, and links opening in a new tab.
Raw HTML inside a post isn't rendered as HTML, so a post can't inject script into the site.
(inferred)

## Open questions

- **Search and paging in the web app.** The main API supports search, tag filters and further
  pages, but the web app's blog pages offer no search box or tag filter and show only the first page
  of posts. Is *Posts can be searched and filtered* met once the web app exposes them, or is the API
  alone enough for now?

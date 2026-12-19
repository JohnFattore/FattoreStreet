# Deploy Import

## Why

Carries out *Merging a post publishes it*, *A post's date is the date it was written*, *Publishing
never deletes or unpublishes a post* and *Importing the same posts twice changes nothing* in
[journal](README.md), and the blog-wide *The file always wins* in [blog](../README.md). Every post
reaches readers through this one import, so a reader who pictures posts being typed into the
database would get wrong both where a post's date comes from and why an edit in the admin vanishes.

## How

### When it runs
The posts are Markdown files that ship inside the main API's (Django) image, so the text a deploy
runs is exactly the text that merged. The deploy script runs the import as a one-off command after
the new containers are up and the database migrations have run, on every deploy, whether or not a
post changed. There is no separate publish step and no schedule: a merge to the main branch builds
the image, the deploy rolls it out, and the import brings the database into line with the files.
(inferred)

### Reading a file
Each file may open with a small block of key-and-value lines naming a title, an address, an
excerpt, a cover image, a publish date, categories and tags. Every key is optional, and an
unknown key is an error rather than something silently ignored. What the block leaves out is
derived from the post itself: the title from its first heading (or the file name), the excerpt from
its first line of prose, skipping the title and the version stamp under it, and the address
from the file name. (inferred)

### Matching and writing
A post is matched to its stored row by address alone. A file whose address is already stored
updates that row in place, overwriting its title, excerpt and body with the file's, which is why an
admin edit to a file-backed post lasts only until the next deploy. A file with a new address
creates a row. Nothing is ever removed: a stored post with no file behind it, or one whose file was
deleted, is left exactly as it is. Categories and tags named in a file replace the post's own;
when a file names none, the post keeps what it had. (inferred)

Before anything is written, every file across both post directories is read and checked, and two
files that resolve to the same address stop the run with both names reported. Each post is then
written on its own, so one post's failure can't leave another half-written. (inferred)

### The date
The date a post shows comes from the version stamp the editing workflow writes under its title,
which records the commit and the day the post was written. It is taken only the first time a post
is imported; once a post has a publish date, a later import never clears or moves it. A date written
explicitly in the file's opening block is the one exception: it wins on every run, so the file stays
the source of truth for it. A file with neither a stamp nor an explicit date is imported unpublished,
as a draft. (inferred)

### Failure
A file that can't be parsed is named in the deploy output and skipped while the others are still
imported, and the run then fails, which fails the deploy. The blog is never left silently behind the
repo: either every file imported or the deploy says which one didn't. (inferred)

### Why a re-import rather than a migration or an admin screen
Importing everything on every deploy needs no record of which posts were already published and
recovers on its own from a database restored from an older backup. Matching by address and never
deleting is what makes that safe to repeat. (inferred)

## Open questions

- **Renaming a file.** The address comes from the file name, so renaming a file creates a second
  post and leaves the old one published under its old address. Should renames be refused, or should
  the old address keep working as a pointer to the new one?
- **A failed import after the rollout.** The import runs once the new containers are already
  serving, so a failing file fails the deploy without rolling it back. Is that the intended order,
  or should the import run before the new version goes live?

---
name: blog-editor
description: Write a blog post in the author's voice from a rough draft or notes, or polish an existing one. Posts are Markdown in django/blog/journal/ and carry a repo version stamp. This skill should be used when the user asks to write, draft, edit, polish, revise, clean up, or finalize a blog post.
---

# Blog Editor

## Overview

Produce a publish-ready Markdown post that sounds like the author. The author supplies the ideas, as a draft or as notes, and the skill supplies the structure and the finish. Tighten wording, fix grammar, and preserve the author's ideas, examples, and personality.

Posts live in the Django app at `django/blog/journal/<TITLE>.md`, with the title in `SCREAMING_SNAKE_CASE`. The files are the source of truth: `manage.py sync_blog_posts` runs on every deploy and publishes them, so merging to `main` publishes. Two consequences:

- **The filename becomes the public URL.** `ETFS_VS_MUTUAL_FUNDS.md` publishes at `etfs-vs-mutual-funds`. Renaming a published post's file orphans the live post and creates a second one. To rename a file safely, pin the existing slug with `slug:` in front matter.
- **The version stamp's date becomes the publication date.** It is set on first import and never moved by later edits.

Front matter is optional. The supported keys are listed under "Blog posts" in `django/README.md`.

## Workflow

### 1. Load the voice

Read `references/voice.md`. If more calibration is needed, read one or two published posts (best exemplars: `django/blog/journal/ETFS_VS_MUTUAL_FUNDS.md`, `django/blog/journal/JSON_WEB_TOKEN.md`).

### 2. Read the source

Read the full draft or notes. Before writing, note:

- Which ideas, examples, and jokes are load-bearing. These must survive
- Any factual claims, numbers, dates, or links. These must pass through unchanged
- Structural problems: sections out of order, terms used before they are defined, a weak or absent opening or closing

If the source is only a topic with no points to make, ask the author for their take, examples, and conclusion before writing. If notes leave a gap, ask about it rather than filling it.

### 3. Write the post

Edit an existing draft in place. For notes, or a draft from elsewhere, create the file in `django/blog/journal/`. Apply the voice guide:

- Use one `#` title with `##` sections. Keep a draft's structure unless a section is clearly misplaced; for notes, follow the arc in the voice guide
- Make each section a single focused paragraph; cut repetition and filler
- Define terms and expand acronyms at first use
- Keep colloquial flourishes and confident verdicts. They are the voice
- Fix typos, grammar, double spaces, and trailing whitespace
- Add nothing the author didn't say: no new claims, no invented examples, no padding

### 4. Stamp the repo version

Every post carries a stamp linking to the exact state of the repo it describes. Get the values from git:

```bash
git rev-parse HEAD                  # full SHA, for the link URL
git rev-parse --short HEAD          # short SHA, for the link text
git log -1 --format=%cs HEAD        # that commit's date, YYYY-MM-DD
```

Put it directly below the `#` title as a single italic line, with a blank line either side. Its em dash is part of the format and exempt from the voice guide's ban:

```markdown
# What is a JSON Web Token?

_FattoreStreet @ [`b7d12439`](https://github.com/JohnFattore/FattoreStreet/tree/b7d12439fe7d4824d80a74e5dd788d7e50c00750) — 2026-07-30_
```

Rules:

- One stamp per post. If the post already has one, overwrite it in place
- Use `HEAD` at write time; do not guess a SHA or carry one over from another post
- Only stamp a SHA that exists on `origin`, or the link 404s. If `git branch -r --contains HEAD` is empty, use `git merge-base HEAD origin/main` and say so in the report
- If the working tree is dirty, still stamp `HEAD` and mention it in the report
- When backfilling an old post, stamp the post's own last commit, not today's `HEAD`

### 5. Report

Leave the file uncommitted for the author to review. Summarize where it landed, what changed structurally, and notable wording changes. List separately anything flagged rather than fixed: suspect facts, missing links, and thin sections that need material only the author can supply.

## Boundaries

- Never alter factual claims, numbers, dates, or URLs; flag suspected errors instead
- Never invent the author's opinions or experiences
- Never move or rename an already-published post's file without pinning its slug
- Never hand-write or estimate the version stamp; its values come from `git`

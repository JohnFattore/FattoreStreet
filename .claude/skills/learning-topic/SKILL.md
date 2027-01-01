---
name: learning-topic
description: Capture a learning topic (a structured study assignment on one mechanism in this repo) as Markdown in django/blog/learning-topics/ and open a PR for it. This skill should be used when the user asks to write up, capture, or add a learning topic, or to turn a learning-topic GitHub issue into a file. For the author's own blog posts, use blog-editor instead.
---

# Learning Topic

## Overview

A learning topic is a structured study assignment on one mechanism in this repo: Overview, Files to read, Questions to answer, Primer, External docs, and an optional Exercise. The job is capture, not rewriting: get the study material into the repo in the house format. The tone is instructional and neutral, not the author's blog voice.

Topics live at `django/blog/learning-topics/<NUMBER>_<TITLE>.md`: the GitHub issue number, then the title in `SCREAMING_SNAKE_CASE`, truncated at a word boundary around 60 characters. Example: `django/blog/learning-topics/165_OIDC_AUTHENTICATED_DUAL_REGISTRY_DOCKER_PUBLISH_SSM_BASED.md`. Read one before writing if the format is unclear.

The files are the source of truth: `manage.py sync_blog_posts` runs on every deploy and publishes them. Consequences:

- **The filename becomes the public URL**, minus the issue number: `166_THE_SELF_HOSTED_GPU_INFERENCE_STACK.md` publishes at `the-self-hosted-gpu-inference-stack`. Renaming a published topic's file orphans the live post and creates a second one. To rename a file safely, pin the existing slug with `slug:` in front matter.
- **The version stamp's date becomes the publication date.**
- **The `LLM Notebook` category and the `claude` byline come from the directory.** Do not add them as front matter.

## Workflow

### 1. Read the source

Read the issue (`gh api repos/JohnFattore/FattoreStreet/issues/<n>`) or the author's notes, plus enough of the code it points at to confirm the file paths and line references still hold.

### 2. Write the file

Keep the issue body verbatim below the header block. Strip the `Learning topic:` prefix from the title. If a draft started somewhere else, `git mv` it into place so history follows.

### 3. Stamp the repo version

Get the values from git:

```bash
git rev-parse HEAD                  # full SHA, for the link URL
git rev-parse --short HEAD          # short SHA, for the link text
git log -1 --format=%cs HEAD        # that commit's date, YYYY-MM-DD
```

Put the stamp directly below the `#` title, then a source line linking the originating issue when there is one:

```markdown
# OIDC-authenticated dual-registry Docker publish + SSM-based EC2 deploy

_FattoreStreet @ [`b7d12439`](https://github.com/JohnFattore/FattoreStreet/tree/b7d12439fe7d4824d80a74e5dd788d7e50c00750) — 2026-07-30_

_Source: [#165](https://github.com/JohnFattore/FattoreStreet/issues/165)_
```

Rules:

- One stamp per topic. If it already has one, overwrite it in place
- Use `HEAD` at write time; do not guess a SHA or carry one over from another file
- Only stamp a SHA that exists on `origin`, or the link 404s. If `git branch -r --contains HEAD` is empty, use `git merge-base HEAD origin/main` and say so in the report
- If the working tree is dirty, still stamp `HEAD` and mention it in the report
- When backfilling an old topic, stamp the newest commit at or before the issue's `created_at`, not today's `HEAD`

### 4. Open a PR

Branch off `main`, commit, push, and open the PR with `gh pr create`. It should contain the topic file and nothing unrelated. Title it after the topic; in the body, say what it covers and link the source issue.

### 5. Report

Give the file path and PR link, and flag anything that needs the author: stale file paths, suspect facts, or missing links.

## Boundaries

- Never alter factual claims, numbers, dates, or URLs; flag suspected errors instead
- Never rewrite the issue body into blog voice
- Never move or rename an already-published topic's file without pinning its slug
- Never hand-write or estimate the version stamp; its values come from `git`
- Never merge the PR, and never push to `main`

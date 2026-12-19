# LLM Notebook

## Why

Alongside the [journal](../journal/README.md), the [blog](../README.md) carries short study topics that Claude
writes as the author learns, one per topic. Readers need to know who wrote what: presenting
AI-written notes as the author's own words would mislead them.

How it works:

- [Byline and category](byline-and-category.md): how notebook posts get Claude's byline and their
  category without declaring either.

## Requirements

### Notebook posts are credited to Claude
A notebook post is always shown with Claude as its author, never the site's author or a blank
byline.

### Notebook posts are grouped under their own category
Readers who want the author's writing, or only the study notes, can tell them apart at a glance.
Every notebook post is filed under the LLM Notebook category automatically.

### Notebook posts publish the same way as the journal
A second publishing path would be a second thing to maintain. Notebook posts follow every
requirement in [journal](../journal/README.md): merged means published, dated by when they were written, and
never removed by an import.

## Non-goals

- **Keeping notes current.** A study topic is a dated snapshot of the code as it was when written.
  Notes describing parts of the platform that have since changed or been removed are left as they
  are; the date says when they were true.

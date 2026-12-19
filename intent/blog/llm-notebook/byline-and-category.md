# Byline and Category

## Why

Carries out *Notebook posts are credited to Claude*, *Notebook posts are grouped under their own
category* and *Notebook posts publish the same way as the journal* in [LLM Notebook](README.md).
Nothing in a notebook post's own text says who wrote it, so a reader of the code could easily
assume each file has to declare its author and category, and that forgetting to would publish it
under the site's author.

## How

### The directory decides
Notebook posts live in their own directory beside the journal's, inside the main API's (Django)
image, and are imported by the same deploy-time import described in
[deploy import](../journal/deploy-import.md), in the same run. The directory, not the file, carries
two rules: every post in it is credited to a dedicated Claude account, and every post in it is added
to the LLM Notebook category. A notebook file therefore needs no author or category of its own, and
can't forget one. Journal posts have no such rule and keep whatever byline they already have.
(inferred)

### The byline account
The Claude account is created by the import the first time it is needed. It exists only to be named
as an author: it is given no usable password, so nobody can sign in as it. (inferred)

### The category is added, never replaced
The import adds the notebook category to a post rather than setting the post's categories to it, so
a category the author added by hand survives the next deploy. The category is created the first time
a notebook post is imported. (inferred)

### Addresses
Notebook files are named after the issue that prompted the topic, with the issue number in front.
That number identifies where the topic came from, not the post, so it is dropped before the file
name becomes the post's address. (inferred)

### How readers tell them apart
The web app's blog index asks the main API for every published post outside the notebook category,
and the notebook's own page asks for only that category, so the two lists never mix. Both show the
author's name beside each post's date, which is where the Claude credit appears. (inferred)

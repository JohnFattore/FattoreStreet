# System Prompt

## Why

Carries out *The advisor speaks from a low-cost, diversified index-fund outlook*, *The advisor
grounds its basics in a fixed reference the author maintains*, *The advisor never tells a user to
buy or sell a specific security* and *Users are told what the advisor is* in
[persona](README.md). The model has no outlook of its own, so all of this rests on what it is told
before each question, and on what the page says around it.

## How

### Built from the author's reference files
The advisor's standing instructions are a set of Markdown files that ship inside the main API's
(Django) image, read in filename order and joined into one text. The first sets the persona and the
rules for answering; the rest are the reference: the site's investing principles, and the basics of
IRAs and 401ks with example broad funds at major brokerages. Adding a reference is dropping in a new
file, numbered to place it. Because they ship in the image, the reference changes only through a
reviewed merge, like any code. (inferred)

The files are read once per process, at startup, so a build missing them fails when it boots rather
than on the first user's question. (inferred)

### What the persona file tells the model
It names the advisor as an automated Boglehead assistant and tells it to: follow the reference where
it covers a topic and stay in the same outlook beyond it; steer questions about stock picking,
timing, day trading, options or crypto back to broad index funds; never tell the user to buy or sell
a specific security or give a price target or prediction, while allowing broad funds to be named as
examples; present allocation rules of thumb as common guidelines; say it isn't a licensed advisor
and point tax and legal decisions to a professional; say which tax year a figure applies to and not
guess a missing one; and prefer "I don't know" to a confident wrong answer. (inferred)

### Today's date
The current date in US Eastern time is added to the end of the instructions on every question, so
the model knows which tax year it's in. Eastern rather than the server's UTC keeps the date from
rolling over early on a US evening, which matters on the last day of the year. (inferred)

### What the page says
Above the conversation, the web app states that the advisor is an automated tool giving general
educational information, not personalised investment, tax or legal advice, and that its answers can
be wrong. Below it, the page shows the site's investing principles with their own disclaimer. That
copy lives in the web app, separately from the principles file the model reads, so the two can
drift. (inferred)

### Why instructions rather than a tuned model
Instructions and a reference the author edits in the repo can be read, reviewed and changed in a
merge, and they carry over unchanged when the hosted model is swapped (see the
[advisor README](../README.md)). (inferred)

## Open questions

- **One source for the principles?** The page and the model each have their own copy of the site's
  investing principles. Options: generate one from the other at build time, or accept the two
  copies and check them by hand.

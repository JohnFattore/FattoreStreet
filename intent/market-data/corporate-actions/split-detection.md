# Split Detection

## Why

Carries out *Splits and dividends come from SEC filings*, *Every action records how well its date
is supported*, *A split is dated to the day the price actually changed* and *A failed fetch never
removes actions* for splits, in [corporate actions](README.md). No single SEC source states a split
reliably: some filers tag the ratio, some only show it as a jump in shares outstanding, and the date
is rarely structured at all. Detection combines several weak signals, and a reader who doesn't know
which one wins will misread why a split was stored, re-dated or rejected.

## How

### Three kinds of evidence
For each company being checked, the market-data service reads the SEC's structured company facts
once and pulls two things from them: the history of shares outstanding reported on filing cover
pages, and any split ratio the company tagged itself. It also loads the security's stored raw
closes from PostgreSQL. Three signals come out of that (inferred):

- **A share-count jump.** Consecutive share counts whose ratio snaps to a plausible split ratio.
  Filers with several share classes report no combined count, so for them this signal is simply
  missing and the price scan below carries the work.
- **A stated ratio.** The split ratio a company tagged in its own filings. Filers disagree on which
  way round to tag a reverse split, so a ratio may be read as its reciprocal, but only when nothing
  near it confirms it as stated.
- **A price break.** An overnight move in the raw closes that snaps to a split multiplier, compared
  in log terms so forward and reverse splits are treated alike, and confirmed by the median price
  level before and after, so a one-day glitch or a crash that recovers isn't mistaken for a split.

Only when a share jump or an unexplained break needs dating does detection fetch filing text and
search it for split dates, since that scan is the largest block of SEC requests for a typical
company and most companies have never split. (inferred)

### Dating
A share-count jump is then searched for a matching price break near its filings. When one exists,
the break's day is the split's date, even when filing text names another day. When the window has
full price coverage and no matching break, the jump isn't a split and is rejected. Without price
coverage the date falls back to one found in filing text, and failing that, to the share facts
themselves. Uncommon ratios such as 3-for-2 need a filing date before they're stored at all. Each
stored split records which of these dated it and a confidence that ranks price break above filing
text above share facts. (inferred)

A price break no stored split explains is stored when a stated ratio matches it: the filing says
how big, the price says when. Each stated ratio explains at most one break, so a real crash soon
after a 2-for-1 split isn't stored as a second split. A break with no stated ratio needs a filing
date nearby, unless the move is so large that only a split explains it. (inferred)

### Reconciling with what's stored
A new finding of the same ratio close to a stored split updates that split in place rather than
adding a second row, which would adjust the series twice. Its date moves only when the new evidence
ranks at least as well as the old. A stated ratio that disagrees with a stored split of the same
break corrects the ratio, which fixes a price-only guess such as a 5-for-1 split stored as 4-for-1
because the stock rose on the day. Splits entered by hand are never changed, and detection never
deletes a split. If the company facts can't be fetched at all, the run changes nothing for that
company and it's retried the next night. (inferred)

## Open questions

- **Price-only splits.** A very large persistent overnight move is stored as a split even when no
  filing confirms it, which makes price history, not a filing, the only source of that action. Is
  that an accepted exception to *Splits and dividends come from SEC filings*, or should such breaks
  wait for a filing?

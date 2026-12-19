# Share Counts

## Why

Carries out *Market cap is shares outstanding times the latest price*, *Each share class is sized
from its own share count*, *A stale share count is never used* and *A share class is the same
security whatever the source calls it* in [market cap](README.md). The share count is the input
most likely to be silently wrong: the SEC's bulk data looks complete for multi-class companies while
holding figures a decade old, so a reader who assumes "latest reported" means "current" would
reintroduce the oversized Berkshire the platform once showed.

## How

### Where a count comes from
For each company, the market-data service first reads the SEC's per-company bulk data (company
facts), which carries the share count companies tag on their filing cover pages along with a chain
of balance-sheet and weighted-average fallbacks. A single-class company with a cover-page figure
dated within a full annual reporting cycle of the latest price uses that figure directly. Everyone
else goes to the cover page of the company's most recent periodic report (annual or quarterly,
domestic or foreign form), fetched from EDGAR as the filing's structured XBRL document. (inferred)

### Why the cover page
The bulk data drops every figure that is broken out by share class, so a multi-class filer has no
current company-wide count in it at all, only an old undivided figure from before cover pages were
tagged per class. The cover page reports shares outstanding once per class and tags each listed
class's trading symbol with the same class, which is what ties a count to a ticker. A company with
more than one listing always takes this path, even when the bulk data has a current figure, because
a company-wide count would size every class as the whole company. Reading the cover page means no
hand-kept list of multi-class companies is needed. (inferred)

### Matching a class to its ticker
Some filers tag their only listed symbol without naming a class while still splitting shares by
class, as Meta does with its unlisted Class B. That symbol is taken to be Class A when the filing
reports one, otherwise the class with the most shares. A listing whose ticker the cover page doesn't
name is skipped for the night rather than given another class's count. A cover page is fetched once
per company per run and shared by its classes, and a failed fetch is remembered so sibling classes
don't retry it against a failing source. (inferred)

### Fallbacks and staleness
When the cover page has no per-class figures, its undivided count is used; failing that, the bulk
data's fallback chain, but only if its figure is current against the latest price. A count older
than that window is never used: the company is skipped and keeps the size it had. (inferred)

### Ticker spellings
The SEC writes share classes with a hyphen, the IEX feed with a dot and the fund holdings file with
no separator at all. The service converts between these forms wherever two sources meet, comparing
on the separator-free form, and only a ticker that carries a separator is matched that way, so an
unrelated plain ticker that happens to spell the same letters is never pulled in. (inferred)

## Open questions

- **Weighted-average fallbacks.** The last fallbacks in the chain are weighted-average share counts
  from the income statement, which approximate shares outstanding rather than state it. Should they
  stay as a last resort, or should a company with nothing better be skipped?

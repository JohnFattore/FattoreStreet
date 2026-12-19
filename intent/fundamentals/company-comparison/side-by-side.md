# Side by Side

## Why

Carries out *Any two operating companies can be compared on the same figures*, *The stronger
figure is marked only where better has one direction*, *A comparison can be shared as a link*,
*Each company's size is shown as its latest market cap* and *A company that can't be loaded fails
the comparison visibly* in [company comparison](README.md). The table is assembled entirely in the
browser from two copies of one fact sheet, which is what keeps both sides on the same figures.

## How

### Loading
The page's address holds the two tickers. Picking companies in the two search boxes, which offer
only operating companies, and pressing Compare writes them into the address, and opening an address with two tickers
loads them directly, so a shared link reopens the same comparison. The web app normalizes the
tickers and asks the market-data service for each company's fact sheet (see
[fact sheet](../derived-metrics/fact-sheet.md)), the same one the security page uses, so the two
sides can only differ in values, never in which figures they carry. (inferred)

### The table
The page walks a fixed list of rows grouped into market size, trailing income statement, latest
balance sheet and ratios, and fills each row from both fact sheets. Each row in the list says
whether higher is better, lower is better, or neither. For a row with a direction, the browser
compares the two values and highlights the stronger one; a row with no direction, a tie or a value
that isn't a number highlights nothing. (inferred)

### Market cap
Each side's size comes from the sizes the daily index job stores per listing (see
[size refresh](../../indexes/market-cap/size-refresh.md)). For each of the company's listings the
most recent size is taken, any listing priced well before the newest one is dropped as a retired
class, and the rest are summed. The date shown is the newest close behind the sum. A company the
index job has never sized gets no figure. (inferred)

### Failure
The page waits for both fact sheets. If either is missing, an unknown ticker or a failed request,
the page shows the error in place of the table rather than one populated column. (inferred)

## Open questions

- **Zeros that read as values.** A figure the fact sheet couldn't compute can arrive as zero rather
  than as not available (see [fact sheet](../derived-metrics/fact-sheet.md)), and a zero then wins
  or loses a highlighted row. Should the highlight wait until the fact sheet blanks those figures,
  or treat zero as blank?

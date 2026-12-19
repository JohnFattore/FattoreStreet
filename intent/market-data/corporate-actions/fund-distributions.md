# Fund Distributions

## Why

Carries out *Fund distributions are detected by their own slower job* in
[corporate actions](README.md), and records why that job doesn't exist yet. Funds have no
structured per-share dividend facts, so their distributions can only be read out of filing text,
which costs far more SEC requests per fund than a company's check does. That cost is the whole
reason funds are handled apart from companies.

## How

### Reading distributions from filings
Detection for a fund starts from its SEC series and share-class identity (see
[fund identity](../security-universe/fund-identity.md)); a fund without one is skipped rather than
guessed at. It lists the fund filer's recent filings and keeps the forms that carry distribution
notices (prospectus supplements, prospectus updates and shareholder reports), newest first, going
back a bounded number of years. For each filing it fetches the primary document, the other documents
in the filing whose names suggest a distribution notice, and the full submission text, scores each against the fund's identity, and keeps the
best match. A filing whose best match scores too low is taken to be about another fund from the
same filer. (inferred)

From the matched text it takes the most convincing dollar amount stated next to the words dividend
or distribution, or as an amount per share, then looks for an ex-dividend date. Failing that it
derives one from a record date by the settlement rule, then from the day before the pay date, and
last from the day before the filing date, each step worth less confidence, with a little added when
a pay date is present. Only a stated ex-date or a record date clears the confidence bar, so in
practice the pay-date and filing-date fallbacks never store anything. A filing that matches a
distribution already stored for that day and amount adds nothing. Fund distributions are only ever
added, never edited or removed. (inferred)

### Why it's frozen
Fund detection walks hundreds of filings per fund and keeps no record of the filings it has read,
so every check re-fetches them. When it ran inside the nightly price job it stretched the job past
half a day. The scheduled nightly job now restricts its whole detection-and-adjustment pass to
companies, and the separate, slower fund job the requirement calls for hasn't been built. Nothing
else runs fund detection or adjustment: the admin route that once did was retired. So funds are not
only undetected but unadjusted: price rows loaded for a fund since the freeze keep empty adjusted
values, and its older adjusted values don't pick up any change. See the open question in
[backward adjustment](../adjusted-prices/backward-adjustment.md). (inferred)

## Open questions

- **Fund filings read once.** Fund detection doesn't use the per-filing store that company
  detection does, so it breaks *Each filing is read once*. Should the fund job reuse that store
  before it's scheduled?
- **Fund scope.** Detection is scoped to members of the broadest Fattore index, which holds
  companies, not funds. Which funds should the fund job cover: every fund with an identity, funds
  users hold or watch, or a fund index?

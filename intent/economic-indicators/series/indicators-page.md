# Indicators Page

## Why

Carries out *The page covers the indicators that drive long-term returns*, *Fast-growing series are
shown as year-over-year change*, *The yield curve is shown as a curve* and *Each indicator shows
its latest reading and its date* in [series](README.md). Which series appear, and in which form, is
decided in one place in the web app, so the licensing exception and the choice of indicators both
come down to that list.

## How

### One list of series
The web app holds the page's list of FRED series, each marked as shown raw or as year-over-year
change. Rates, spreads, ratios, indexes of sentiment and volatility, counts such as jobless claims and
housing starts, and the S&P 500 level are shown raw; price levels, payrolls, output, retail sales, money supply, the
Federal Reserve's balance sheet, the dollar index and home prices are shown as year-over-year
change. The list is sent to the market-data service in one request (see
[FRED fetching](../fred-fetching.md)), and the year-over-year figures arrive already computed by
FRED. The four third-party series under the licensing exception are in this list like any other,
so adding a series means checking its license before it goes in. (inferred)

### Sections and charts
The page groups the series into sections for rates and the yield curve, inflation, the labor
market, growth and consumer activity, housing, financial market conditions, and monetary
policy. Each indicator is a chart with a short plain-language description of what it
measures and why it matters. Closely related series share one chart, overlaid by date: the two-,
ten- and thirty-year Treasury yields, headline and core inflation, and the two mortgage rates.
(inferred)

### Latest reading
Next to each chart, the page shows the most recent observation and its date, or one reading per
line for a shared chart, so a quarterly series reads as clearly older than a daily one. (inferred)

### The yield curve
Today the curve is shown as the three Treasury yields over time on one chart, alongside the ten-
minus two-year spread with an explanation of what an inversion means. An inversion is visible as
the lines crossing and as the spread going negative. (inferred)

## Open questions

- **A curve over maturities.** The three yields overlaid over time show inversions, but not the
  curve's shape on a given day. Is that enough for *The yield curve is shown as a curve*, or should
  the page also draw today's yields against maturity?
- **The S&P 500 as a level.** The S&P 500 is a price level that mostly goes up, yet it is shown raw,
  unlike the other price levels. Should it move to year-over-year change, as *Fast-growing series
  are shown as year-over-year change* reads, or is the level what readers expect for a market index?

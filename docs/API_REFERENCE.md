# API Reference

The backend is split across two services:
- **Django** (REST Framework) -- base URL for local development: `http://localhost:8000`
- **Spring Boot** (SEC EDGAR microservice) -- base URL for local development: `http://localhost:8080`

## 📚 API documentation

There is no machine-generated OpenAPI/Swagger in this repo right now. Use the endpoint tables below for Django and Spring Boot.

## ⚠️ Error responses

Both services return errors in Django REST Framework's shape, so the frontend parses them with one helper (`getErrorMessages` in `react-app/src/functions/helperFunctions.tsx`):

- `{"detail": "..."}` for everything that is not a field error: `401`/`403`, `404`, throttling (`429`), advisor outages (`503`) and every Spring Boot error.
- `{"<field>": ["...", ...]}` for Django validation errors (`400`); `non_field_errors` holds errors that belong to no single field.

Spring Boot errors come from `ApiExceptionHandler`. Validation failures (bad ticker format, missing or out-of-range parameters) are `400` with the constraint messages joined by `; `, an unknown ticker is `404`, and an unexpected failure is `500` with the generic `"Internal server error."` (the cause is logged, never returned).

## 🔐 Authentication (Users)

All protected endpoints require a valid JWT Access Token in the header:
`Authorization: Bearer <access_token>`

| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/users/api/users/` | Register a new user. The password must be at least 8 characters and not on Django's common-password list; otherwise `400` with messages under `password`. |
| `POST` | `/users/api/token/` | Login - Obtain Access and Refresh tokens. |
| `POST` | `/users/api/token/refresh/` | Refresh an expired Access token. |
| `GET` | `/users/api/me/` | Retrieve the authenticated user's profile (`{id, username, email, is_staff}`). |

## 📈 Portfolio (Assets)

Management of financial assets and retrieving market data.

| Method | Endpoint | Description |
|--------|----------|-------------|
| `GET` | `/portfolio/api/assets/` | List all assets for the authenticated user. |
| `POST` | `/portfolio/api/assets/` | Track a new asset. |
| `GET` | `/portfolio/api/assets/<id>/` | Retrieve details of a specific asset. |
| `DELETE` | `/portfolio/api/assets/<id>/` | Remove an asset from portfolio. |
| `GET` | `/portfolio/api/asset-info/` | Fetch live metadata for a comma-separated list of tickers (max 25 per request). Public; rate-limited per IP (`QUOTE_THROTTLE_RATE`, default `30/min`). |
| `GET` | `/portfolio/api/asset-prices/` | Get historical adjusted-close price data for charting (yfinance). |
| `GET` | `/portfolio/api/asset-dividends/` | Get historical dividend events per ticker from yfinance. |
| `GET` | `/portfolio/api/asset-splits/` | Get historical split events per ticker from yfinance. |
| `GET` | `/portfolio/api/quote/` | Get the latest price quote. Public; rate-limited per IP (`QUOTE_THROTTLE_RATE`, default `30/min`). |

## 🍽 Restaurants (Reviews)

Social feature for reviewing and sharing restaurant experiences.

| Method | Endpoint | Description |
|--------|----------|-------------|
| `GET` | `/restaurants/api/restaurant-list/` | List restaurants filtered by `state` and `city`. Public and read-only. |
| `GET` | `/restaurants/api/review-list/` | List the logged-in user's own reviews. |
| `POST` | `/restaurants/api/review-create/` | Submit a new review. Body: `restaurant`, `rating`, `comment`; the owner is the logged-in user (`user` is read-only). One review per restaurant per user. |
| `GET`, `DELETE` | `/restaurants/api/review/<id>/` | View or delete one of your own reviews. |
| `PUT`, `PATCH` | `/restaurants/api/review-update/<id>/` | Edit one of your own reviews. The owner can't be changed. |
| `GET` | `/restaurants/api/restaurant-recommend/` | Get recommendations based on user history. |

## 🤖 Chatbot

All chatbot endpoints require authentication and only ever touch the caller's own conversations; another user's conversation returns `404`. The advisor answers through AWS Bedrock; if the model call fails (throttling, model error, unreachable) the asking endpoints (the two below plus the company comparison analysis) return `503` with `{detail}` (code `advisor_unavailable`) and save nothing. They also return `503` with code `advisor_budget_exhausted`, without calling the model, once the month's token usage reaches `ADVISOR_MONTHLY_TOKEN_CAP`, and `429` once the user passes `ADVISOR_THROTTLE_RATE` questions (default 50 a day). Reading conversations is never throttled.

| Method | Endpoint | Description |
|--------|----------|-------------|
| `GET` | `/chatbot/api/conversations/` | List the user's conversations, most recently active first: `[{id, title, created_at, last_message_at}]`. |
| `POST` | `/chatbot/api/conversations/` | Start a conversation by asking its first question. Body `{message}` (max 500 chars). Returns `201` with the conversation detail; the title is taken from the start of the question. |
| `GET` | `/chatbot/api/conversations/<id>/` | One conversation with its exchanges oldest first: `{id, title, created_at, last_message_at, interactions: [{input_text, output_text, timestamp}]}`. |
| `PATCH` | `/chatbot/api/conversations/<id>/` | Rename a conversation. Body `{title}` (max 100 chars, not blank). Renaming doesn't change its place in the list. |
| `DELETE` | `/chatbot/api/conversations/<id>/` | Delete a conversation and all its messages. Returns `204`. |
| `POST` | `/chatbot/api/conversations/<id>/messages/` | Ask a follow-up. Body `{message}`. Only this conversation's recent exchanges are sent as context. Returns `{message}` with the advisor's reply. |
| `POST` | `/chatbot/api/company-comparison/` | A short Markdown analysis of two companies' fact-sheet figures, written by the advisor's model. Body `{companies: [{ticker, market_cap, market_cap_as_of, ttm_revenue, ttm_revenue_yoy, ttm_gross_profit, ttm_operating_income, ttm_net_income, ttm_net_income_yoy, ttm_operating_cash_flow, latest_assets, latest_liabilities, latest_equity, latest_cash, latest_inventory, latest_eps, latest_quarter_end, net_margin, gross_margin, ro_a, debt_to_assets, cash_to_liabilities, ocf_to_net_income}, {...}]}`, exactly two companies. Every figure is optional (`null`, blank or `N/A` means not available) and must match its kind: money, EPS and `ocf_to_net_income` are plain numbers, the other ratios and growth rates are percentages (`24.46%`), and `market_cap_as_of` / `latest_quarter_end` are ISO dates; anything else is `400` and unknown keys are dropped, so no free text reaches the model. Returns `{analysis}`. The analysis isn't stored, but each valid request is recorded with the user and the two tickers (Django admin, *Comparison analysis requests*); it shares the advisor's per-user throttle and monthly token cap. |

## 🧭 Changeflow (Tickets)

Feedback and issue intake for authenticated users.

| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/changeflow/api/tickets/` | Submit a new feedback ticket for the logged-in user. |

## 📝 Blog

Public blog posts (no authentication required).

| Method | Endpoint | Description |
|--------|----------|-------------|
| `GET` | `/blog/api/posts/` | List published blog posts (supports `search`, `category`, `exclude_category`, `tag`, `page`, `page_size`). |
| `GET` | `/blog/api/posts/<slug>/` | Retrieve a single published blog post by slug. |
| `GET` | `/blog/api/categories/` | List blog categories. |

## 📊 Monitoring (Staff Only)

All monitoring endpoints require an authenticated user with `is_staff=True` (`IsAdminUser`). Unauthenticated requests return `401`; signed-in non-staff users receive `403`. CloudWatch errors return `503` (`monitoring_unavailable`) and Logs Insights queries exceeding the 10-second poll budget return `504` (`monitoring_query_timeout`).

| Method | Endpoint | Description |
|--------|----------|-------------|
| `GET` | `/monitoring/api/sources/` | List allowlisted CloudWatch log sources (`{sources: [{key, label, log_group, category}]}`). |
| `GET` | `/monitoring/api/logs/` | Fetch and filter log events via CloudWatch `FilterLogEvents`. Query params: `source` (required allowlisted key), `start` (ISO datetime), `end` (ISO datetime), `q` (search text), `level` (`ERROR`, `WARN`, `INFO`, `DEBUG`), `next_token`, `limit` (1–500, default 200). Returns `{source, log_group, events: [{event_id, timestamp, timestamp_ms, log_stream, level, message}], next_token}`. |
| `GET` | `/monitoring/api/summary/` | Error and warning counts per allowlisted service/job over the last `hours` (1–168, default 24) via CloudWatch Logs Insights, cached 60s. Returns `{hours, totals: [{source, label, category, error_count, warn_count}], buckets: [{bucket, error_count, warn_count}]}`. |
| `GET` | `/monitoring/api/traffic/` | Nginx request volume, 4xx/5xx counts, hourly buckets, top 5xx paths, and a breakdown of 4xx responses on the platform's own API routes (`/django/` and `/springboot/` prefixes) over `hours` (1–168, default 24) via Logs Insights on `nginx-logs`, cached 60s. Returns `{hours, total_requests, total_4xx, total_5xx, api_4xx: {total, unauthorized, forbidden, not_found, other}, non_api_4xx, buckets, top_5xx_paths, top_api_4xx_paths}`; `non_api_4xx` is the remaining 4xx traffic, mostly bots probing paths the app never served. |
| `GET` | `/monitoring/api/jobs/` | Latest run status, exit code, duration, and staleness flag for each of the five scheduled Fargate tasks (`hist-load`, `index-load`, `fundamentals-load`, `validate-prices`, `asset-load`), cached 60s. Returns `{jobs: [{key, label, schedule, expected_interval_hours, stale_after_hours, last_run_at, last_success_at, duration_seconds, exit_code, status, is_stale, stopped_reason, task_arn}]}`. |
| `GET` | `/monitoring/api/metrics/` | EC2 host CPU (`AWS/EC2`), memory, and disk utilization (`CWAgent` for `/` and `/mnt/ebs`) over `hours` (1–168, default 24) for `MONITORING_INSTANCE_ID`, cached 60s. Returns `{hours, instance_id, configured, latest, series}`. |
| `GET` | `/monitoring/api/user-activity/` | Per-user Django API request counts, 4xx/5xx error counts, feature-area breakdowns, and last-seen timestamps over `hours` (1–168, default 24) via Logs Insights on `/fattorestreet/django`, cached 60s (monitoring routes excluded; unauthenticated requests and requests with expired or invalid JWTs are counted separately under `anonymous_requests`). Returns `{hours, active_users, total_requests, authenticated_requests, anonymous_requests, users: [{username, is_staff, request_count, status_4xx, status_5xx, last_seen, last_seen_ms, top_app, apps: [{app, request_count}]}]}`. |
| `GET` | `/blog/api/tags/` | List blog tags. |

---

# Spring Boot -- SEC EDGAR Microservice

## 📊 Market indexes

**All index traffic is handled by Spring Boot (`sec-api`)** — Django is not involved in these routes or tables. Data lives in the `springboot` PostgreSQL database. Metrics are refreshed from **IEX-derived** `DailyPrice` rows and **SEC** companyfacts (see `springboot/README.md`). Public routes use the same root-level style as other Spring endpoints (e.g. `/quarters`).

| Method | Endpoint | Auth | Description |
|--------|----------|------|-------------|
| `GET` | `/indexes` | None | List available market indexes (`code`, `displayName`). |
| `GET` | `/index-members` | None | List index members with nested `stock` payload (listing + metrics). Optional query param `code` filters to a single index (e.g. `?code=FAT50`, `?code=FAT100`, or `?code=FAT1000`). Each `stock` includes `countryIncorp`, `countryHQ`, `stateIncorp`, `stateHQ` (US state/territory codes or SEC opaque codes when country is unknown), plus float/mkt cap fields — see `IndexMemberApiService.StockRow` in Spring Boot. |
| `GET` | `/iwb-reference-holdings` | None | Bundled iShares **IWB** (Russell 1000 ETF) equity rows from `classpath:/data/IWB_holdings.csv` (`springboot/src/main/resources/data/IWB_holdings.csv`): JSON object `{ "asOf", "holdings" }`: `asOf` is the fund's holdings date from the file's `Fund Holdings as of` line (ISO `yyyy-MM-dd`, `null` if absent), `holdings` an array of `{ "ticker", "weightPercent" }` (fund-reported weight % of NAV). Used by the Indexes page to compare **FAT1000** vs the reference file. |

Index metrics refresh and cap-ranked rebuilds have no HTTP surface. They run as the nightly
`index-load` Fargate task (`APP_RUN_MODE=index-load`), which refreshes `ListingIndexMetrics` for
the current year and then rebuilds `FAT50`, `FAT100` and `FAT1000` together. See
`springboot/deploy/terraform/README.md` for the ad-hoc invocation.

## 🔎 Security search

Finds companies and funds in the SEC security universe by name or ticker; backs the site-wide search dropdown. Names are trigram-matched in Postgres (`pg_trgm`, migration V6), so partial names and one-letter typos still match.

| Method | Endpoint | Auth | Description |
|--------|----------|------|-------------|
| `GET` | `/listings/search` | None | Query params: `q` (required, max 100 chars), `limit` (1–25, default 10), `includeFunds` (default `true`; `false` returns operating companies only). Response: array of `{ "ticker": "AAPL", "name": "Apple Inc.", "isFund": false }`, best match first: exact ticker, then name prefix, ticker prefix, name substring, then similarity. `q` is matched case-insensitively and `.` is read as `-` for tickers (`brk.b` finds `BRK-B`). `name` is the fund series name when known, else the SEC title, and `null` when the only stored name is the ticker itself (most fund tickers, whose SEC source file carries no names). |

## 📈 FRED Economic Data

Economic observation series from the Federal Reserve Bank of St. Louis (FRED). Previously served by Django at `/portfolio/api/fred-data/`; now handled entirely by Spring Boot. Requires `FRED_API_KEY` on the Spring Boot service. Responses are cached in Redis for 24h per series/units combination (an unreachable Redis falls back to calling FRED); nothing is persisted in the database.

| Method | Endpoint | Auth | Description |
|--------|----------|------|-------------|
| `POST` | `/fred-data` | None | Fetch one or more FRED observation series. Request body: JSON array of `{ "seriesId": "UNRATE", "computeYoy": false }` (`computeYoy: true` requests year-over-year percent change, FRED `units=pc1`). Response: object keyed by series id, each value an ascending-date array of `{ "date": "YYYY-MM-DD", "value": number }` with FRED's `"."` missing markers dropped. |

## 📄 SEC Financial Data

Quarterly financial data sourced from SEC EDGAR XBRL filings.

### List Quarters

`GET /quarters?ticker={TICKER}`

Returns all stored quarters for a specific ticker.

**Parameters:**
- `ticker` (Required): Stock ticker symbol (e.g., `AAPL`). Max 10 chars, uppercase.

**Response:**
```json
{
  "ticker": "AAPL",
  "cik": "320193",
  "quarters": [
    {
      "year": 2024, "quarter": 4, "periodStart": "2024-10-01", "periodEnd": "2024-12-31",
      "revenues": 0, "netIncomeLoss": 0, "operatingIncomeLoss": 0, "grossProfit": 0,
      "epsBasic": 0.0, "epsDiluted": 0.0,
      "assets": 0, "liabilities": 0, "equity": 0, "cash": 0, "receivables": 0, "inventory": 0,
      "ocf": 0, "dividends": 0, "buybacks": 0
    }
  ]
}
```

### Company Fact Sheet

`GET /company-fact-sheet?ticker={TICKER}`

Provides a summary of trailing twelve months (TTM) performance and the latest balance sheet status.

**Parameters:**
- `ticker` (Required): Stock ticker symbol (e.g., `AAPL`). Max 10 chars, uppercase.

**Response:**
- `ticker`, `cik`
- **TTM metrics:** `ttmNetIncome`, `ttmRevenue`, `ttmOperatingCashFlow`, `ttmOperatingIncome`, `ttmGrossProfit`
- **YoY growth:** `ttmNetIncomeYoY`, `ttmRevenueYoY` (e.g., `"15.50%"`)
- **Latest balance sheet:** `latestAssets`, `latestLiabilities`, `latestEquity`, `latestInventory`, `latestCash`, `latestEps`
- **Ratios:** `netMargin`, `grossMargin`, `roA`, `debtToAssets`, `cashToLiabilities` (percentages), `ocfToNetIncome`
- `latestQuarterEnd`: Date of the most recent quarter (`YYYY-MM-DD`)
- `marketCap`, `marketCapAsOf`: Latest market cap (SEC shares outstanding × IEX close, summed across the company's listed share classes, from the index-load metrics) and the trade date of the close behind it. Omitted when the company has never been sized, i.e. it falls outside the index refresh scope

## 📈 IEX Daily Prices

Historical daily OHLCV price data sourced from IEX exchange HIST files.

### List Prices

`GET /prices?ticker={TICKER}&start={DATE}&end={DATE}`

Returns daily OHLCV prices for a specific ticker.

**Parameters:**
- `ticker` (Required): Stock ticker symbol (e.g., `AAPL`). Max 10 chars, uppercase.
- `start` (Optional): Start date in `YYYY-MM-DD` format.
- `end` (Optional): End date in `YYYY-MM-DD` format.

**Response:**
```json
{
  "ticker": "AAPL",
  "prices": [
    {
      "date": "2025-03-15",
      "open": 172.50,
      "high": 174.20,
      "low": 171.80,
      "close": 173.90,
      "adjustedOpen": 171.95,
      "adjustedHigh": 173.65,
      "adjustedLow": 171.25,
      "adjustedClose": 173.35,
      "volume": 45230
    }
  ]
}
```

Adjusted prices account for stock splits and dividends detected from SEC EDGAR filings. If no corporate actions have been detected for a ticker, adjusted values equal the raw values.

### List Dividends

`GET /dividends?ticker={TICKER}`

Returns stored internal dividend events (corporate actions) for a specific ticker.

**Parameters:**
- `ticker` (Required): Stock ticker symbol (e.g., `AAPL`). Max 10 chars, uppercase.

**Response:**
```json
{
  "ticker": "AAPL",
  "dividends": [
    {
      "date": "2025-02-10",
      "rawValue": 0.25,
      "adjustedValue": 0.25,
      "value": 0.25,
      "source": "SEC_EQUITY_XBRL",
      "formType": "8-K",
      "accessionNumber": "0000320193-25-000010",
      "recordDate": "2025-02-10",
      "payDate": "2025-02-13",
      "confidenceScore": 87.0
    }
  ]
}
```

`value` is a backward-compatible alias of `adjustedValue`. Internally, dividend ingestion keeps both SEC raw quarterly values and split-adjusted values. Metadata fields (`source`, `formType`, `accessionNumber`, `recordDate`, `payDate`, `confidenceScore`) are optional and may be `null` for older rows.

### List Splits

`GET /splits?ticker={TICKER}`

Returns stored internal split events (corporate actions) for a specific ticker.

**Parameters:**
- `ticker` (Required): Stock ticker symbol (e.g., `AAPL`). Max 10 chars, uppercase.

**Response:**
```json
{
  "ticker": "AAPL",
  "splits": [
    {
      "date": "2020-08-31",
      "ratio": 0.25,
      "value": 0.25,
      "source": "SEC_EQUITY_XBRL",
      "formType": "8-K",
      "accessionNumber": "0000320193-20-000096",
      "confidenceScore": 93.0
    }
  ]
}
```

`ratio` is the canonical split adjustment factor (`old_shares / new_shares`; e.g., `0.25` for a 4:1 forward split). `value` is provided as a compatibility alias.

## 🔧 Scheduled jobs (no HTTP surface)

**Spring Boot has no authenticated routes.** Every endpoint above is public, and the service
verifies no tokens: the `/admin/**` routes and the Django-JWT resource server that guarded them
were retired, and with them Spring Boot's dependency on Django's `SECRET_KEY`.

What those routes did now runs as one-shot Fargate tasks on the shared image, selected by
`APP_RUN_MODE` and triggered by EventBridge Scheduler. They report through CloudWatch logs, a
container exit code and an SNS failure alert rather than an HTTP response body. Ad-hoc runs go
through `aws ecs run-task` with a container environment override -- the runbook lives in
`springboot/deploy/terraform/README.md`.

| Retired route | Replacement |
|---------------|-------------|
| `GET /admin/asset-load` | `asset-load`, monthly. Loads the SEC ticker universe (`company_tickers.json` + `company_tickers_mf.json`) into `Asset`/`Listing`, then enriches ETF series/class identity. Every run re-checks each fund's identity against SEC and saves only the ones that changed. |
| `GET /admin/sync-frames` | `fundamentals-load`, daily. Syncs XBRL frames into `Quarter` rows over a recent year window (`FUNDAMENTALS_LOAD_YEARS_BACK`); set `FUNDAMENTALS_LOAD_START_YEAR=2009` for a full-history backfill. |
| `GET /admin/load-hist` | `hist-load`, daily. Downloads IEX HIST TOPS PCAPs and inserts raw OHLCV. `HIST_LOAD_DAYS` sets the window. |
| `GET /admin/adjust-prices` | `hist-load`'s adjustment phase, which runs after every price load (`HIST_LOAD_ADJUST_ENABLED`). No separate job: it already recomputes the full adjusted series for every ticker it touches. See "Corporate-action detection and price adjustment" below. |
| `GET /admin/validate-adjusted-prices` | `validate-prices`, weekly. Index-scoped and read-only; emails a report. See below. |
| `GET /admin/summarize-filings` | **No replacement.** The 10-K summarization generator is retired; stored summaries keep serving through `GET /filing-summaries`, and no new ones are written. |
| `GET /admin/test` | **No replacement.** A hardcoded AAPL smoke test with no caller. |
| `POST /admin/indexes/*` (all five) | `index-load`, daily. Rebuilds all three cap-ranked indexes together; `INDEX_LOAD_TICKER=X` refreshes a single ticker. |

**Known reductions in capability**, recorded deliberately: on-demand forced SEC re-detection for one
ticker (`force=true`), single-ticker adjusted-price validation, single-index rebuild, and ETF/fund
corporate actions and adjusted prices (deferred -- funds freeze at their current adjusted values).

### Corporate-action detection and price adjustment

Runs nightly inside `hist-load`, never from an HTTP request. Detects splits/dividends from SEC and
applies adjustment factors to OHLCV prices.

ETF actions are extracted from ETF filing forms (`497`, `485*`, `N-CSR/N-CSRS`): detection scans the
primary filing plus a capped set of likely exhibit/attachment documents, applies scored identity
matching (ticker + class/series signals), and ranks amount/date candidates from sentence and
table-like layouts. ETF date extraction normalizes HTML/text blocks, supports several formats
(`MM-DD-YYYY`, `MM/DD/YY`, `YYYY/MM/DD`, abbreviated month labels), and can fall back to
low-confidence pay-date/filing-date signals when explicit ex/record dates are missing. (ETF
adjustment is currently deferred -- the nightly job runs with `HIST_LOAD_EQUITY_ONLY=true`.)

Dividend facts are normalized to quarterly payouts (including guarded fiscal-Q4 derivation from
annual 10-K totals), and ex-dividend dates are mapped from SEC 8-K record dates (T+3 before
2017-09-05, T+2 through 2024-05-27, T+1 after) using filing metadata and exhibit fallback parsing.
When record dates cannot be reliably recovered, SEC-only fallback infers ex-dates from cadence/lag
(with diagnostics) instead of quarter-end placeholders.

Split factors are snapped to canonical ratios before dividend back-adjustment, and split effective
dates are resolved price-break-first: the raw IEX close series is searched for the overnight break
matching the split multiplier (price break > SEC filing text > shares-fact date), XBRL split
candidates with full price coverage but no matching break are rejected, same-ratio splits within
±90 days are re-dated in place, and unexplained persistent split-like price breaks are persisted as
`SEC_PRICE_CORROBORATED` when a filing split-date candidate confirms them (or on price evidence
alone for ≥5x moves).

Equity dividend ex-dates are anchored to amount-matched 8-K declaration tuples (record/payable/ex
dates stated next to the per-share amount) before falling back to direct ex-date extraction and DP
record-date assignment; each row records its `ex_date_source` provenance and a matching confidence
score, weaker-grounded re-detections never move dates set by stronger paths, and
declaration-anchored rows are excluded from orphan pruning. Recent high-confidence declaration
tuples that no XBRL event claims are promoted to provisional dividend events (closing the
8-K-to-10-Q blind window); per-accession extraction results are persisted in `filing_extractions`
so re-scans only fetch documents for new accessions; issuers with no record dates on EDGAR get their
otherwise-synthetic ex-dates re-placed by a per-ticker record-date offset fitted to raw IEX price drops
(`ex_date_source = PRICE_INFERRED`); and when too many filing fetches fail, the run
suppresses synthetic inserts and pruning instead of degrading stored data. Persisted dividend rows
keep both `rawValue` and `adjustedValue`; adjusted prices use `adjustedValue`.

**Detection scope.** Automatic SEC detection is scoped to members of one index (`FAT1000` by
default, property `app.price-adjustment.detection-index-code`, env
`PRICE_ADJUSTMENT_DETECTION_INDEX`); the price universe is the full IEX HIST symbol set (~24k
tickers, about two thirds with no SEC counterpart), which takes days to re-scan at the SEC rate
limit. Within that scope, detection refreshes on a rolling cadence: each run re-detects the stalest
~1/7 of in-scope tickers (tracked via `listings.last_sec_detection_at`, so every in-scope ticker is
re-scanned about weekly) plus any in-scope ticker with a >25% overnight move among its most recent
closes (split signature); a failed SEC fetch does not refresh the staleness stamp, so the ticker
retries next run. Price adjustment itself still covers every ticker with unadjusted rows:
out-of-scope tickers get adjusted columns filled from raw prices or already-stored actions, so they
drain out of the backlog. A configured index with no members skips automatic detection rather than
falling back to the full universe. Actions dated on non-trading days are snapped forward to the next
trade date; per-ticker failures leave adjusted columns NULL so the next run retries. SEC fetches use
bounded retries and configurable timeouts to avoid indefinite hangs during long scans.

Diagnostics are logged rather than returned: per-run ETF extraction counters (`filingsConsidered`,
`filingsFetched`, `candidateDocumentsScanned`, `identityMatched`, `amountExtracted`,
`dateExtracted`, `belowConfidence`, `duplicates`, `saved`, `identityScoreBuckets`,
`amountSourceCounts`, `dateResolutionPathCounts`, `dateSourceCounts`, `skipReasons`), equity
parser-path counters, `snappedActions`, `failedTickers`, `scheduledDetections` and
`jumpTriggeredDetections`. The nightly job never enables yfinance validation.

### Weekly adjusted-price validation (`validate-prices`)

Compares stored `adjustedClose` against the yfinance adjusted-close reference served by Django
(`/portfolio/api/asset-prices/`) for the members of `VALIDATE_PRICES_INDEX_CODE` (default
`FAT1000`), from `VALIDATE_PRICES_MIN_DATE` (default `2016-01-01`) onwards. Ratios are normalized at
the latest common date; the report carries `tickersChecked`, `tickersSkipped`,
`tickersOutOfTolerance` (0.5% level threshold), the ten worst tickers by deviation, and up to twenty
ratio breaks (dates where the ratio steps day-over-day by more than 1%, each annotated with the
nearest stored corporate action within ±7 days -- every break localizes one missing, extra or
misdated event).

The report is published as plain text to a dedicated SNS topic; a blank
`VALIDATE_PRICES_SNS_TOPIC_ARN` logs it instead. **The job writes nothing** -- yfinance reference
data is diagnostics-only and may never be persisted, returned from an API, or rendered in the UI, so
the runner has no database write path at all and its test asserts that.

## 📝 Filing Summaries

### List Filing Summaries

`GET /filing-summaries?ticker={TICKER}`

Returns LLM-generated summaries of 10-K filings for a specific ticker.

**Parameters:**
- `ticker` (Required): Stock ticker symbol (e.g., `AAPL`). Max 10 chars, uppercase.

**Response:**
```json
{
  "ticker": "AAPL",
  "summaries": [
    {
      "filingDate": "2024-10-31",
      "accessionNumber": "0000320193-24-000123",
      "summary": "Apple reported strong revenue growth..."
    }
  ]
}
```

Summaries are generated from the Management's Discussion and Analysis (Item 7) section of each 10-K filing using a local Qwen 2.5-7B model via llama.cpp.

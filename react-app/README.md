# React Front End

SPA built with [React 18](https://react.dev/) + [TypeScript](https://www.typescriptlang.org/) + [Vite](https://vitejs.dev/).

## Stack

| Concern            | Library                                                                       |
| ------------------ | ----------------------------------------------------------------------------- |
| Build & dev server | Vite                                                                          |
| Language           | TypeScript (strict mode)                                                      |
| Routing            | React Router v6                                                               |
| State management   | Redux Toolkit + RTK Query                                                     |
| State persistence  | redux-persist                                                                 |
| HTTP client        | Axios + RTK Query `axiosBaseQuery` (proactive & 401 JWT refresh)              |
| Styling            | React Bootstrap 5 + custom Sass theme (`custom.scss`)                         |
| Forms              | react-hook-form + yup validation                                              |
| Charts             | Recharts                                                                      |
| Maps               | Leaflet                                                                       |
| Testing            | Vitest + React Testing Library + MSW                                          |
| Linting            | ESLint 10 + typescript-eslint v8 (aligned with the TypeScript version in use) |
| Formatting         | Prettier 3 (all tracked files) + Stylelint 17 (css/scss, standard-scss)       |

## Navigation

`TopNavigation` has two rows. The top bar is the brand (links home), then Chatbot, Indexes, Economic Indicators, Portfolio, Blog and Profile. Portfolio opens a second row with Portfolio (`/portfolio`), Allocation (`/visualizer`) and Watchlist (`/watchlist`), shown on any of those pages and on `/account/:id`. Restaurants, Entertainment and the intent tree (`/intent`) are not linked from the bar; their routes still work directly. The right of the top bar holds `NavbarSearch`, a site-wide security search: picking a match (or pressing Enter on a typed ticker) opens `/asset/:ticker`.

## Pages & Routes

| Route                  | Page               | Description                                                                                                                                                                                                          |
| ---------------------- | ------------------ | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `/`                    | Home               | Landing page with feature cards and links to copy the Google Sheets portfolio tracker and its getting-started post                                                                                                   |
| `/portfolio`           | Portfolio          | Holdings overview, account balances, pie charts                                                                                                                                                                      |
| `/watchlist`           | WatchList          | Live price table with benchmarks                                                                                                                                                                                     |
| `/asset/:ticker`       | AssetView          | Individual asset detail with equity/ETF info                                                                                                                                                                         |
| `/account/:id`         | AccountView        | Account holdings breakdown                                                                                                                                                                                           |
| `/indexes`             | Indexes            | Browse computed indexes (e.g. Fattore 50, Fattore 100, Fattore 1000) and view constituents, weights, and key metrics                                                                                                 |
| `/sec-edgar/:ticker`   | SECData            | SEC EDGAR financials, quarterly comparison, 10-K filing summaries                                                                                                                                                    |
| `/compare?a=:t1&b=:t2` | CompanyComparison  | Side-by-side market cap and SEC EDGAR fundamentals for two tickers, stronger value highlighted, AI analysis for signed-in users                                                                                      |
| `/iex-prices/:ticker`  | IexPricesView      | IEX daily adjusted OHLCV prices plus side-by-side adjusted price, dividend, and split comparisons vs YFinance                                                                                                        |
| `/admin`               | AdminDashboard     | Staff-only (`AdminRoute`) CloudWatch monitoring dashboard: scheduled Fargate job health, error summary, Nginx traffic/5xx, API 401/403/404 breakdown, per-user Django API activity, EC2 host metrics, and log viewer |
| `/admin/success-bar`   | AdminSuccessBar    | Staff-only (`AdminRoute`) per-ticker corporate-action diagnostic comparing Spring Boot vs YFinance price/dividend alignment                                                                                          |
| `/visualizer`          | Visualizer         | Chart comparison tool                                                                                                                                                                                                |
| `/economic-indicators` | EconomicIndicators | FRED macroeconomic data charts (served by Spring Boot `POST /fred-data`) with chart-level latest readings (date + value)                                                                                             |
| `/chatbot`             | Chatbot            | Boglehead AI financial advisor: conversation list (new, rename, delete) beside the chat                                                                                                                              |
| `/restaurants`         | Restaurants        | Restaurant reviews and map                                                                                                                                                                                           |
| `/entertainment`       | Entertainment      | Music and media                                                                                                                                                                                                      |
| `/blog`                | Blog               | The author's own posts, with the `LLM Notebook` category excluded and a link out to it                                                                                                                               |
| `/blog/llm-notebook`   | LlmNotebook        | The `LLM Notebook` learning topics, written by (and credited to) Claude                                                                                                                                              |
| `/blog/:slug`          | BlogPost           | A single post, Markdown rendered via `react-markdown`                                                                                                                                                                |
| `/user`                | User               | User profile and settings                                                                                                                                                                                            |
| `/intent/*`            | Intent             | The repo's `intent/` tree, bundled at build time (`import.meta.glob`) and lazy-loaded as its own chunk; sidebar tree, breadcrumb, links rewritten to `/intent/...`. Unlinked                                         |

## Key Components

| Component                            | Used on                                                         | Purpose                                                                                                                                                                                                |
| ------------------------------------ | --------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| `FilingSummaries`                    | SECData                                                         | Expandable table of 10-K MD&A summaries from LLM                                                                                                                                                       |
| `QuarterlyComparison`                | SECData                                                         | Side-by-side SEC vs YFinance quarterly data                                                                                                                                                            |
| `YFinanceQuartersTable`              | SECData                                                         | YFinance quarterly financials table                                                                                                                                                                    |
| `PriceComparison`                    | IexPricesView                                                   | IEX vs YFinance daily adjusted-close comparison                                                                                                                                                        |
| `DividendComparison`                 | IexPricesView                                                   | Internal corporate-action dividends vs YFinance dividends (nearest-date matching)                                                                                                                      |
| `SplitComparison`                    | IexPricesView                                                   | Internal SEC split events vs YFinance split events (date-window matching with normalized split ratios)                                                                                                 |
| `AdminDashboard`                     | AdminDashboard                                                  | Staff-only CloudWatch monitoring overview (Fargate jobs, service errors, Nginx traffic, EC2 metrics) and filterable log viewer                                                                         |
| `AdminRoute`                         | App (`/admin`, `/admin/success-bar`)                            | Route guard that prompts anonymous visitors to sign in and verifies `isStaff` via `GET /users/api/me/`, rendering `ErrorPage` for non-staff users                                                      |
| `AdminSuccessBar`                    | AdminSuccessBar                                                 | Aggregated per-ticker success bars for Spring Boot vs YFinance price/dividend parity                                                                                                                   |
| `SortableTable`                      | Multiple                                                        | Reusable sortable table with column config                                                                                                                                                             |
| `SecuritySearch`                     | NavbarSearch, WatchList (`TickerSearchForm`), CompanyComparison | Combobox that suggests companies and funds as you type, shown as "Name (TICKER)" (`GET /listings/search`, debounced); arrows + Enter or click to pick. CompanyComparison passes `includeFunds={false}` |
| `IndexMembersTable`                  | Indexes                                                         | Constituent weights with `countryHQ` / `countryIncorp` and `stateHQ` / `stateIncorp` from Spring `ListingIndexMetrics`                                                                                 |
| `Fattore1000Russell1000CompareTable` | Indexes ("Fattore 1000 vs Russell 1000" dropdown entry)         | Ticker-level weights vs bundled IWB file (labelled with its holdings as-of date); overlap % and mean absolute weight gap (`GET /iwb-reference-holdings`)                                               |
| `AccountList`                        | Portfolio                                                       | Accounts with calculated balances                                                                                                                                                                      |
| `WatchListTable`                     | WatchList                                                       | Live-updating price grid                                                                                                                                                                               |
| `TicketForm`                         | User                                                            | Authenticated feedback ticket submission form                                                                                                                                                          |
| `BlogPostList`                       | Blog, LlmNotebook                                               | Post cards for one category filter (`category` / `excludeCategory`)                                                                                                                                    |
| `ComparisonAnalysis`                 | CompanyComparison                                               | AI analysis of the two fact sheets on a Generate Analysis click (`POST /chatbot/api/company-comparison/`); sign-in prompt when signed out                                                              |
| `ConversationList`                   | Chatbot                                                         | The user's advisor conversations: new chat, select, rename inline, delete with confirmation                                                                                                            |

## API Layer (RTK Query)

All API calls go through RTK Query API slices using a custom `axiosBaseQuery`. Endpoints are split across two backends:

- **Django** (`VITE_APP_DJANGO_URL`): React derives per-app API bases (`/users/api/`, `/portfolio/api/`, `/restaurants/api/`, `/chatbot/api/`, `/changeflow/api/`, `/blog/api/`) from this single base; endpoints include assets, accounts, quotes, asset-prices, asset-dividends, asset-splits, quarterly data, asset-info, tickets, and blog. `getAssetInfos` splits its tickers into batches of 25 (the server's per-request cap) and merges them, so a portfolio of any size loads
- **Spring Boot** (`VITE_APP_SPRINGBOOT_URL`): SEC EDGAR fact sheets, quarters, IEX prices, dividends, splits, filing summaries, indexes (`/indexes`, `/index-members` with nested `stock` including `stateHQ` / `stateIncorp`), IWB reference weights (`/iwb-reference-holdings`), FRED economic data (`POST /fred-data`), security search (`GET /listings/search`). All read-only and unauthenticated: the service verifies no tokens, and the admin-job mutations that used to live here were removed with the `/admin/**` routes -- those jobs now run as scheduled Fargate tasks.

The `transformResponse` functions handle snake_case → camelCase conversion.

## Styling

React Bootstrap with a custom Sass theme using CSS custom properties (`--primary`, `--secondary`, `--tertiary`, `--quaternary`) and dark-mode support.

```bash
# Compile once
sass src/styles/custom.scss src/styles/custom.css

# Watch mode (preferred)
sass --watch src/styles/custom.scss:src/styles/custom.css
```

## Development

```bash
npm run dev          # local dev server
npm run staging      # staging mode
npm run build        # production build (tsc + vite)
npm run lint         # ESLint (ts/tsx, max-warnings 0)
npm run lint:styles  # Stylelint (css/scss)
npm run format:check # Prettier, report only
npm run format       # Prettier, rewrite in place
```

Linting is not part of `npm run build`, and there are no local git hooks, so these
run either on demand or in CI. All four checks (`lint`, `lint:styles`,
`format:check`, `build`) must pass before merge.

`src/styles/custom.css` is the gitignored compiled output of `custom.scss` and is
excluded from both Prettier and Stylelint; edit the `.scss` source instead. Run
the Sass compile above before `npm run build` on a fresh clone: `index.html`
links `custom.css` directly, and if it is missing Vite only warns and still
exits 0, producing a bundle with no theme stylesheet. CI and `nginx/Dockerfile`
both compile it first for this reason.

## Testing

```bash
npx vitest --run   # single run
npx vitest         # watch mode
npm run test       # watch + UI + coverage
```

Tests use Vitest + React Testing Library + MSW. MSW handlers live in `__tests__/mocks/handlers.ts`. Test utilities (`renderWithProviders`, `createTestStore`) are in `__tests__/testutils.tsx`.

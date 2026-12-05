# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

FattoreStreet is a full-stack financial portfolio and social platform. It's a monorepo with three deployable services behind an Nginx reverse proxy:

| Component | Directory | Technology |
|-----------|-----------|------------|
| Frontend | `react-app/` | React 18, TypeScript, Vite, Redux Toolkit (RTK Query) |
| Backend API | `django/` | Django 6, DRF, Redis cache, SimpleJWT |
| SEC Microservice | `springboot/` | Spring Boot 4.1, Java 25, Spring Data JPA |
| Local AI | `llm/` | llama.cpp (Qwen2.5-7B), stable-diffusion.cpp, Kokoro TTS |

## Commands

### React (`react-app/`)
```bash
npm run dev          # Dev server (port 5173)
npm run staging      # Staging mode
npm run build        # TypeScript check + Vite build
npm run lint         # ESLint (max-warnings=0, strict)
npm run lint:styles  # Stylelint (css/scss, standard-scss config)
npm run format:check # Prettier check (CI); npm run format rewrites in place
npx vitest --run     # Run tests once
npm run test         # Watch mode with UI + coverage
npx vitest run --reporter=verbose  # Verbose test output
# Single test: npx vitest run --reporter=verbose -t "test name"
```

### Django (`django/`)
```bash
uv sync                                          # Install deps into .venv (from uv.lock)
uv run python manage.py runserver                # Dev server (port 8000)
uv run python manage.py migrate                  # Apply migrations
uv run python manage.py makemigrations           # Generate migrations
uv run python manage.py test                     # All tests
uv run python manage.py test tests.test_users    # Specific file
uv run python manage.py test tests.test_users.TestUserAPI.test_login  # Specific test
uv add <package>                                 # Add dependency (pyproject.toml + uv.lock)
```

### Spring Boot (`springboot/`)
```bash
mvn spring-boot:run                              # Run locally (port 8080)
mvn test                                         # All tests
mvn test -Dtest=MainControllerTest               # Specific class
mvn test -Dtest=MainControllerTest#testGetQuarters  # Specific method
mvn clean test                                   # Clean + test
```

### CI
GitHub Actions (`.github/workflows/ci.yml`) runs on pushes and PRs to `main`: React lint (ESLint) + style lint (Stylelint) + format check (Prettier) + Sass compile + build + tests, Django tests, Spring Boot format check (Spotless) + lint (Checkstyle) + `mvn verify` (tests + coverage floor + SpotBugs/FindSecBugs + PMD + Error Prone), and a detect-secrets scan (`pre-commit run detect-secrets --all-files`, config in `.pre-commit-config.yaml`). All four must pass before merge. `docker-build.yml` builds the nginx/django/springboot images (build-only on PRs; pushes to `main` publish to GHCR tagged `latest` + commit SHA). The springboot image also publishes to the ECR repo `fattorestreet-hist-load`, because the nightly Fargate loads run that image from ECR; both publishes happen in the same build step so the registries cannot drift.

`claude-code-review.yml` runs `anthropics/claude-code-action` on PR open/ready/push and posts its findings as one sticky comment, edited in place on every re-run. It is advisory: the job succeeds whatever the review finds and is not a merge gate. It needs the `CLAUDE_CODE_OAUTH_TOKEN` secret (generate with `claude setup-token`), which bills reviews to the Claude subscription rather than API credits. Unlike `ci.yml` and `docker-build.yml` it is not filtered to `branches: [main]`, so stacked PRs get reviewed too.

## Architecture

### Request Flow
```
Browser → Nginx (443 SSL)
  /             → React static files (SPA, try_files → index.html)
  /django/      → Django (port 8000)       [prefix stripped]
  /springboot/  → Spring Boot (port 8080)  [prefix stripped]
  /pgadmin4/    → pgAdmin                  [prefix stripped]
  /static/      → Django collected static files
```

Django mounts each app under its own prefix (`users/`, `portfolio/`, `restaurants/`, `chatbot/`, `changeflow/`, `blog/`, `entertainment/`, `monitoring/`, plus `admin/`), with API routes at `<app>/api/...` — e.g. `POST /django/users/api/token/` from the browser reaches Django as `POST /users/api/token/`. Set `DJANGO_FORCE_SCRIPT_NAME=/django` in production so redirects and `{% url %}` include the prefix.

### Authentication
- Django issues SimpleJWT Access + Refresh tokens via `POST /users/api/token/`
- React stores tokens in Redux (redux-persist); `sanitizePersistedState` in `src/store.ts` wipes expired sessions on boot before render
- RTK Query `axiosBaseQuery` (`src/functions/api/baseQuery.ts`) attaches `Authorization: Bearer <token>` on authenticated Django routes, proactively refreshes expired/expiring access tokens, and handles single-flight 401 refresh + retry or logout + cache reset
- `src/App.tsx` monitors refresh-token expiry on a timer and on window focus/visibility so idle tabs log out without waiting for a 401
- Spring Boot authenticates nothing. Every route is public and no token is verified: the `/admin/**` routes and the JWT resource server that guarded them were retired, so `SECRET_KEY` is now Django-only. Do not add an authenticated Spring Boot route — a new backend job gets a run mode and a schedule, not an endpoint

### Django Apps
- `portfolio/` — Asset & account CRUD, yfinance price data, quarterly financials
- `users/` — Registration, JWT tokens
- `chatbot/` — Boglehead AI advisor (open-weight model on AWS Bedrock, Converse API)
- `restaurants/` — Restaurant reviews/recommendations
- `changeflow/` — Changelog + feedback tickets
- `blog/` — Blog posts with categories and tags. Content is Markdown in `blog/journal/` (the author's posts) and `blog/learning-topics/` (daily study topics, filenames prefixed with their GitHub issue number, filed under the `LLM Notebook` category). The files ship in the image and are the source of truth; `deploy/deploy.sh` runs `manage.py sync_blog_posts` on every deploy, so merging to `main` publishes. Posts match on slug derived from the filename — see `django/README.md`, and the `blog-editor` skill for the file format
- `entertainment/` — Media recommendations (books, movies, shows, music, podcasts, games, websites)
- `monitoring/` — Staff-only (`IsAdminUser`) read-only operational API querying CloudWatch Logs (`FilterLogEvents` and Logs Insights) and CloudWatch Metrics (`GetMetricData`) for the `/admin` dashboard

**Scheduled jobs**: five Fargate one-shot tasks on EventBridge Scheduler crons (see `springboot/deploy/terraform/`), not inside Django, and the only trigger for this work. `hist-load` (02:00 ET daily) is the IEX HIST daily price ingest, which after a successful load also runs corporate-action price adjustment (`PriceAdjustmentService.adjustAllTickers`); `index-load` (09:30 daily); `fundamentals-load` (13:30 daily, `EdgarService.syncFrames`), which covers a recent year window (`FUNDAMENTALS_LOAD_YEARS_BACK`, default 1) rather than the full 2009→present history, because frames are fetched per (concept, period); `validate-prices` (Sun 20:00 weekly), a read-only adjusted-price accuracy report emailed via SNS that writes nothing; and `asset-load` (1st of the month, 22:00), the SEC ticker universe load plus ETF identity enrichment. They are scheduled clear of each other: the SEC rate limiter is per-process, so overlapping tasks double the effective request rate. Automatic SEC detection is scoped to members of one index (`FAT1000` by default, property `app.price-adjustment.detection-index-code`), because the price universe is the full IEX HIST symbol set (~24k tickers, most with no SEC counterpart) and re-scanning it takes days; within that scope it re-detects the stalest ~1/7 of tickers per night (rolling weekly refresh via `listings.last_sec_detection_at`) plus any in-scope ticker with a >25% overnight move. Price adjustment itself still covers every ticker with unadjusted rows. External-data helpers (`portfolio/helper.py`) cache lazily in Redis on first request.

### Spring Boot Packages
```
com.fattorestreet.sec_api/
  controller/        REST endpoints
  client/            SEC HTTP client (WebService)
  fundamentals/      EdgarService, quarterly financials, financial ratios
  corporateaction/   Dividends/splits detection, price adjustment
    support/         Parsers, extractors, persisters
  listing/           Assets, listings, ETF identity enrichment
  marketdata/        Daily prices, IEX HIST binary ingest
  economic/          FRED economic data client (Redis-cached via config/CacheConfig)
  index/             Index membership, metrics refresh
  repository/        Spring Data JPA repositories
  model/             JPA entities
  config/, util/     Shared helpers
```
Test classes mirror source under `src/test/java/.../sec_api/`.

### Spring Boot Key Entities
- `Asset` — SEC company (cik, isFund)
- `Listing` — Ticker → Asset mapping
- `Quarter` — Quarterly financials (revenues, netIncome, OCF, EPS, etc.)
- `DailyPrice` — IEX OHLCV with adjusted prices
- `CorporateAction` — Splits/dividends (SPLIT/DIVIDEND, effectiveDate, ratio, sourceType)
- `FilingSummary` — LLM-generated 10-K summaries
- `MarketIndex`, `IndexMember`, `ListingIndexMetrics` — Index infrastructure

### React State & API
- All API calls use **RTK Query** via `src/functions/api/` (`djangoApi.ts`, `springbootApi.ts`, shared `baseQuery.ts`), with no exceptions — the Admin page that used raw axios is gone
- Client-only state lives in `createSlice` reducers in `src/reducers/` (`user` for JWT tokens + dark mode, `location`, `watchList`, `adminSuccessBar`); the `user` slice captures tokens from the `login`/`refreshLogin` mutations via `extraReducers` matchers and `setAccessToken`/`logout` from `src/reducers/authActions.ts`
- Token refresh and 401 handling live in `axiosBaseQuery` (`src/functions/api/baseQuery.ts`) rather than an axios `useEffect` interceptor, avoiding child-before-parent mount races and deduplicating concurrent refreshes. Only Django uses auth (`springbootApi` passes `useAuth: false`)
- API responses use snake_case (Django convention); RTK Query transforms to camelCase for components
- All pages protected by `<StateHandler>` for loading/error display

## Conventions

Per-language conventions live in `.claude/rules/` (single source of truth), scoped to their service via `paths:` frontmatter and auto-loaded when matching files are touched. Repo-wide behavior rules (auto-update tests/docs, data licensing) live there too, without frontmatter, and load every session. Key rules are also listed in the code-review checklist at `.claude/skills/code-review/SKILL.md`.

Additional conventions:
- Every new change goes in its own git worktree off a fresh `origin/main`; the main checkout stays on `main` and is never edited directly. Steps in `.claude/rules/worktree-per-pr.md`
- No Hungarian notation
- Python follows PEP 8; TypeScript strict mode is enabled
- camelCase in frontend, snake_case in Django; RTK Query `transformResponse` converts between them
- Infra: Docker Compose stacks and deploy scripts in `deploy/` (images on GHCR, deployed via AWS SSM), Nginx in `nginx/`, Terraform for the one-shot Fargate price load in `springboot/deploy/terraform/`. Local AWS work runs under `AWS_PROFILE=fattorestreet`, a scoped non-admin role with no IAM write and no secret-value read; policy JSON in `deploy/iam/`

## Skills & Rules

- Skills (invocable workflows): `.claude/skills/<name>/SKILL.md` with `name`/`description` frontmatter
- Rules (always-on or path-scoped conventions): `.claude/rules/<topic>.md`; add a `paths:` frontmatter list of globs to scope a rule to matching files, omit frontmatter for rules that apply every session

## Environment Variables

### Django (`.env` in `django/mysite/`, read by `environ.Env.read_env()` next to `settings.py`)
- `SECRET_KEY` — required
- `DEBUG` — bool, default `True`
- `DATABASE` — required: `postgresLocal`, `postgresDocker`, or any other value (e.g. `sqlite`) for SQLite; unset raises at startup
- `POSTGRES_PASSWORD` — required when `DATABASE=postgresDocker`
- `REDIS_URL` — cache backend, required when `DEBUG=False`
- `ADVISOR_MODEL_ID` — Bedrock model or inference-profile ID for the chatbot, default `us.meta.llama3-3-70b-instruct-v1:0`; changing models is only this env var (plus the IAM grant)
- `ADVISOR_MONTHLY_TOKEN_CAP` — Bedrock tokens per UTC month across all users, default 20M; past it the chatbot answers 503 without calling Bedrock, `0` turns it off
- `ADVISOR_THROTTLE_RATE` — per-user chatbot question limit, default `50/day` (Redis-backed, so production only)
- `AWS_REGION` — Bedrock region, default `us-east-1`. No API key: production uses the EC2 instance role, dev uses `AWS_PROFILE`
- `FINNHUB_API_KEY` — portfolio quotes
- `QUOTE_THROTTLE_RATE` — per-IP limit on public Finnhub quote endpoints (`/portfolio/api/quote/` and `/portfolio/api/asset-info/`), default `30/min` (Redis-backed, so production only)
- `SEC_CONTACT_EMAIL` — email for SEC API User-Agent header (required by SEC)
- `DJANGO_FORCE_SCRIPT_NAME` — set to `/django` when served behind the nginx prefix
- `MONITORING_INSTANCE_ID` — EC2 instance ID for host CPU/memory/disk metrics on `/admin` (optional; when unset the metrics panel shows an unconfigured notice)
- `MONITORING_LOG_GROUPS` — optional JSON map overriding default CloudWatch log group names by source key

### Spring Boot (`.env` in `springboot/`, auto-imported)
- `DB_URL`, `DB_USERNAME`, `POSTGRES_PASSWORD` — PostgreSQL connection (`POSTGRES_PASSWORD` is the shared DB-password key used by Django and the postgres image too)
- No `SECRET_KEY`: nothing in this service reads it
- `APP_RUN_MODE` — `server` (default) or one of `hist-load`, `index-load`, `fundamentals-load`, `asset-load`, `validate-prices`
- `DJANGO_PORTFOLIO_BASE_URL` — Django base URL for validation calls
- `SEC_CONTACT_EMAIL` — email for SEC API User-Agent header (required by SEC)
- `FRED_API_KEY` — FRED key for the public `POST /fred-data` economic data endpoint
- `REDIS_URL` — Redis for the FRED response cache, the same key and instance as Django's, default `redis://localhost:6379`; when it's unreachable, responses are simply uncached
- `FRED_CACHE_TTL` — FRED cache entry lifetime, default `24h`
- `FRED_HTTP_CONNECT_TIMEOUT`, `FRED_HTTP_READ_TIMEOUT`: per-call FRED HTTP timeouts, default `5s` and `15s`

### React (`.env.*` per mode)
- `VITE_APP_DJANGO_URL` — Django base URL (`http://127.0.0.1:8000/` in dev, `https://fattorestreet.com/django/` in production)
- `VITE_APP_SPRINGBOOT_URL` — Spring Boot base URL
- `VITE_APP_FINNHUB_URL` — Finnhub API base URL

Committed modes: `development`, `production`, `test`, `compose` (for the local nginx compose stack).

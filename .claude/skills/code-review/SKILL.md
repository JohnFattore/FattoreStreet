---
name: code-review
description: Review code changes against FattoreStreet project conventions. Use when the user asks for a code review, PR review, or wants feedback on their changes.
---

# Code Review

Review code changes against the project's established conventions. Run `git diff` (or `git diff --staged`, or `git diff main...HEAD` on a branch) to see what changed, then evaluate each file against the checklist below. This checklist is where the project's conventions live; it replaced the old per-language files in `.claude/rules/`.

## Review Checklist

### Every change

- [ ] **Data licensing**: only commercially free data (SEC EDGAR, IEX raw prices, FRED, and values derived from them) is stored in any table or persistence-like cache, returned from an API, or rendered. If a source's licensing is unclear, treat it as not allowed. yfinance is for dev-gated, ephemeral verification only (comparisons, logs): never stored, never returned, never rendered
- [ ] No hardcoded secrets, keys, or connection strings. CI runs detect-secrets against an intentionally empty `.secrets.baseline`: a provable false positive gets an inline `pragma: allowlist secret` (or `pragma: allowlist nextline secret` on the line above, e.g. in `.properties` files); never add a baseline entry. A real credential gets removed and rotated
- [ ] Changed logic has matching tests (`django-tests`, `react-tests`, `springboot-tests` skills)
- [ ] User-facing changes have matching docs: endpoints → `docs/API_REFERENCE.md` + the app README; models, migrations, JPA entities → `docs/DATABASE_SCHEMA.md`; env vars or setup → `docs/GETTING_STARTED.md` + the app README; new dependency → the app README; architecture → `intent/design.md` + root `README.md`; `llm/` usage → `llm/README.md`. Internal-only changes need no doc edit

### React (`react-app/`)

- [ ] No custom `className` or `style` on components unless global styling in `src/styles/custom.scss` is impossible; Bootstrap props and utility classes (`mb-3`, `d-flex`) are fine
- [ ] Colors use theme tokens (`var(--primary)`, `--secondary`, `--tertiary`, `--quaternary`), never hardcoded values; the tokens flip under `.dark-mode` on `<body>`, so new UI is checked in both modes
- [ ] Functional components with hooks; prop types inline or as a `type` above the component
- [ ] API calls use RTK Query from `src/functions/api/`, not raw fetch/axios
- [ ] Data grids use `SortableTable` and the shared formatters in `helperFunctions.tsx` (`formatString(value, type)`, `formatLargeCurrency`, etc.), with `getApiErrorMessages` for errors; no parallel `<Table>` with its own sort state
- [ ] Data-dependent UI wrapped in `<StateHandler>`; RTK Query errors are shown, not swallowed
- [ ] Django responses converted from snake_case via `transformResponse`; interfaces in `interfaces.ts`
- [ ] No hardcoded API URLs -- use `VITE_APP_*` env vars
- [ ] No control that triggers a backend job (read-only staff monitoring and diagnostics pages are fine)

### Django (`django/`)

- [ ] PEP 8 naming; type hints on function signatures; descriptive exception classes (`QuoteFetchError`)
- [ ] Config and secrets come from `environ.Env`
- [ ] Expensive external calls are cached lazily (no task queue); batch lookups use the `_partition_cached` pattern in `portfolio/helper.py`
- [ ] DRF serializers validate request/response data; responses use snake_case keys

### Spring Boot (`springboot/`)

- [ ] No authenticated route and no new admin endpoint -- a new job gets an `APP_RUN_MODE` (an `ApplicationRunner` gated by `@ConditionalOnProperty(name = "app.run-mode", ...)` that calls `System.exit`) and a schedule
- [ ] Constructor injection; SLF4J logging as `private static final Logger log = LoggerFactory.getLogger(X.class);`; thin controllers with logic in `@Service` classes; external HTTP via `RestClient`
- [ ] Will pass the `mvn verify` gates:
  - Spotless formatting (`./mvnw spotless:apply`); no wildcard imports (static wildcards are fine)
  - `src/main` is `-Werror` clean: fix a warning or justify a narrow `@SuppressWarnings`
  - No dead code in `src/main`, including an unused constructor-injected field. In tests, a `@Mock` feeding `@InjectMocks` is load-bearing even if never read
  - Zoned `now()` via `MarketTime.MARKET` (trading day, filing year) or `MarketTime.STORAGE` (UTC audit timestamps), and tests use the same constant as the code they assert against
  - `JsonNode.asString()`, not `asText()`; `split` with an explicit limit (`PATTERN.split(s, -1)`); `skipNBytes`, not `skipBytes`
  - A SpotBugs suppression is `@SuppressFBWarnings(value, justification)` at the narrowest scope, or a category exclusion in `config/spotbugs/exclude.xml` with a written reason
- [ ] A new fundamentals figure is in `EdgarService.FRAME_CONCEPTS` and in both `setQuarterField` and `getQuarterField`; a name missing from either switch is silently dropped
- [ ] Lazy/bounded regex with a large alternation over filing text goes through `BoundedRegexInput`; don't "fix" it with possessive quantifiers, which change which date matches

### Infrastructure (`deploy/`, `nginx/`, `springboot/deploy/terraform/`, `.github/workflows/`)

- [ ] Scheduled Fargate jobs don't overlap: the SEC rate limiter is per-process, so two concurrent tasks double the request rate and both earn 403s
- [ ] A new run mode ships by merging to `main` (CI pushes the image to ECR) before `terraform apply`; a task definition that names a runner the image lacks silently runs `server` mode forever
- [ ] Images are ARM64 (Graviton); region is `us-east-1`; service URLs and credentials come from env vars or the `fattorestreet/env` secret

## Feedback Format

Rate each finding:

- **Critical** -- must fix: bugs, security issues, licensing violations, broken conventions
- **Suggestion** -- should fix: style drift, missing error handling, missing tests
- **Nit** -- optional: naming, minor readability

For each finding give the file and line, the issue, and a concrete fix. If there are no findings, say so -- don't invent issues.

## Workflow

1. Run `git diff` to see all changes
2. Group findings by file
3. For each file, run through the applicable checklist above
4. Present findings grouped by severity, with code references

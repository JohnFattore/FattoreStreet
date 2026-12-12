# Scheduled Fargate jobs (IEX HIST + index + fundamentals + assets + validation)

Runs five scheduled jobs as **ephemeral Fargate tasks** instead of keeping the RAM provisioned 24/7
on the EC2 box. The same Spring Boot jar runs the API on EC2 (default `APP_RUN_MODE=server`) and
the one-shot jobs on Fargate — run mode is selected purely by the `APP_RUN_MODE` env var.

These are the **only** trigger for this work. The Spring Boot `/admin/**` routes that used to run
it by hand were retired, and with them the service's JWT verification and its dependency on
Django's `SECRET_KEY`. An ad-hoc run is an `aws ecs run-task` with a container environment
override, never an HTTP call — see the runbook below.

- **`hist-load`** (`HistLoadRunner`) — the bulky IEX price load (`IexHistService.loadHistData`),
  which runs once and exits. After a successful load the task also runs corporate-action price
  adjustment (`adjustAllTickers`, rolling SEC re-detection included); set
  `HIST_LOAD_ADJUST_ENABLED=false` on the task to skip it. The adjustment is restricted to
  equities via `HIST_LOAD_EQUITY_ONLY=true` (variable `hist_load_equity_only`) because ETF
  detection is SEC-fetch bound and dominates the runtime.
- **`index-load`** (`IndexLoadRunner`) — index metrics refresh (SEC companyfacts/submissions for
  the Russell 1000 universe) followed by cap-ranked rebuilds of FAT100, FAT1000, FAT50. Scheduled
  a few hours **after** the hist load so fresh `DailyPrice` rows exist. Guard: if the refresh
  processes fewer than `INDEX_LOAD_MIN_PROCESSED` listings (default 800), the task skips the
  rebuild and exits `1` — the rebuild deletes members by index code, so rebuilding after a
  mostly-failed refresh (SEC outage, empty new calendar year) would shrink the live indexes.

  The offset is a fixed gap, **not a dependency**: if the hist load fails or overruns, the index
  load still fires and computes metrics from the previous day's prices (the min-processed guard
  only protects against a failed *refresh*, not stale prices). One day of staleness in cap ranks
  is acceptable; the failure alert below is what tells you the hist load needs attention.
- **`fundamentals-load`** (`FundamentalsLoadRunner`) — the SEC XBRL frames sync
  (`EdgarService.syncFrames`) that fills `Quarter` rows. Rather than the full 2009→present history,
  the nightly run syncs only `FUNDAMENTALS_LOAD_YEARS_BACK` (default 1) years back through the current year: frames are
  fetched per (concept, period), so a full-history sync is thousands of multi-megabyte SEC requests
  nearly all re-reading settled filings. Two calendar years absorbs amendments and late filers, and
  quarters upsert by (asset, year, quarter), so restating a year overwrites in place. Guard: if
  *every* frame request failed (the signature of a missing `SEC_CONTACT_EMAIL` — 403 on all of
  them) the task exits `1`; partial failures exit `0`, since SEC legitimately 404s concept/period
  combinations nobody tagged.

  Scheduled clear of the other two rather than alongside them. The SEC rate limiter
  (`sec.http.min-interval-ms`) is per-process, so overlapping tasks double the effective request
  rate toward SEC's ~10/s ceiling and earn 403s for both.

- **`validate-prices`** (`ValidatePricesRunner`) — weekly adjusted-price accuracy report. Compares
  stored `adjustedClose` for the members of `VALIDATE_PRICES_INDEX_CODE` (default `FAT1000`)
  against the yfinance reference series served by Django, and publishes a bounded plain-text report
  to its own SNS topic. **The only job here that writes nothing**: reference data is
  diagnostics-only and may never be persisted or served, so the runner has no database write path
  at all. Guard: a zero-member index or a failed publish exits `1`; per-ticker fetch failures just
  increment `tickersSkipped` and the run continues, because a partial report beats no report.

  Scheduled Sunday evening, clear of every observed load tail (hist-load has been measured running
  from 02:00 to 17:32). It makes no SEC calls, so it cannot contend for the rate limiter.
- **`asset-load`** (`AssetLoadRunner`) — monthly load of the SEC ticker universe
  (`company_tickers.json` + `company_tickers_mf.json`) into `Asset`/`Listing`, followed by ETF
  series/class identity enrichment. Monthly because the SEC indexes change slowly and both entities
  upsert by their natural keys, so re-running only costs SEC requests. Guard: zero tickers persisted
  exits `1` — the signature of a missing `SEC_CONTACT_EMAIL`. Placed at 22:00 so it stays clear of
  the validation slot in months whose 1st falls on a Sunday.

All five tasks share the ECR repo/image, ECS cluster, IAM roles, and task security group; each has
its own task definition, log group, and schedule.

**Schedule allocation** — slots must not overlap, because the SEC rate limiter is per-process:

| Mode | Cadence | Slot (ET) | SEC-bound? |
|------|---------|-----------|------------|
| `hist-load` | daily | 02:00 | yes (detection phase) |
| `index-load` | daily | 09:30 | yes |
| `fundamentals-load` | daily | 13:30 | yes, heavily |
| `validate-prices` | weekly | Sun 20:00 | no — Django/yfinance only |
| `asset-load` | monthly | 1st, 22:00 | yes, briefly |

## Architecture

```
EventBridge Scheduler (cron)         (cron, ~3h later)          (cron, ~4h later)
        │ RunTask                          │ RunTask                   │ RunTask
        ▼                                  ▼                           ▼
Fargate (ARM64, 1 vCPU / 4 GB)     (0.5 vCPU / 2 GB)           (0.5 vCPU / 4 GB)
   APP_RUN_MODE=hist-load            APP_RUN_MODE=index-load     APP_RUN_MODE=fundamentals-load
   → HistLoadRunner                  → IndexLoadRunner           → FundamentalsLoadRunner
     → loadHistData()                  → refresh metrics           → syncFrames(startYear)
     → adjustAllTickers(false)         → rebuild FAT100/1000/50    → upsert Quarter rows
     → System.exit                     → System.exit               → System.exit
        │ 5432 (public subnet + public IP, no NAT)  │ 5432             │ 5432
        ▼                                  ▼                           ▼
Postgres on the EC2 instance  (its SG gets one ingress rule from the shared task SG)
```

Cost shape: you pay for ~4 GB only for the minutes the task runs each night, not all month.
**No NAT gateway** — the task uses a public subnet with a public IP so it can reach ECR and
`iex.storage.googleapis.com` (the public bucket holding the IEX HIST files) directly (a NAT would cost ~$32/mo and defeat the purpose).

## One-time prerequisites

1. **Secret** — the task reads the single `fattorestreet/env` secret (the same JSON secret the EC2
   containers use), pulling `POSTGRES_PASSWORD` and `SEC_CONTACT_EMAIL` out of it by key. The
   secret also holds Django's `SECRET_KEY`, but no Spring Boot task reads it — nothing in the image
   consumes it any more. `SEC_CONTACT_EMAIL` is not sensitive, but it lives in the same JSON, and sourcing it there
   beats a variable that would put an email address in tfvars. It is **required**: SEC sends it as
   the User-Agent, and an empty one gets `403 Undeclared Automated Tool` on every ticker. It should
   already exist; if not, create it as a JSON object:
   ```bash
   aws secretsmanager create-secret --name fattorestreet/env --secret-string '{
     "SEC_CONTACT_EMAIL": "<your-email>",
     "POSTGRES_PASSWORD": "<postgres-password>",
     "SECRET_KEY": "<django-secret-key>"
   }'   # SECRET_KEY is Django's; these tasks do not read it. See deploy/run.sh for the rest.
   ```
   Put its ARN in `terraform.tfvars` as `env_secret_arn`. (If it uses a **customer-managed KMS key**,
   also grant the execution role `kms:Decrypt` on that key — the default `aws/secretsmanager` key
   needs nothing extra.)

2. **tfvars** — `cp terraform.tfvars.example terraform.tfvars` and fill in VPC, subnets, the EC2
   instance's security group id, and its private IP/DNS for `db_host`. The live copy is kept in
   the state bucket; on a fresh machine pull it instead (see Remote state).

## Credentials

Every command below runs under `AWS_PROFILE=fattorestreet`, which assumes the
scoped role `FattoreStreetDeveloper` rather than using an admin key. Claude Code
sets it automatically via `.claude/settings.json`; set it yourself in a plain
shell. Setup is [`deploy/iam/CONSOLE-SETUP.md`](../../../deploy/iam/CONSOLE-SETUP.md),
rationale is [`deploy/DEPLOY.md`](../../../deploy/DEPLOY.md) §5.

The role deliberately has **no IAM write**. It can read the `fattorestreet-*`
roles, so `plan` is accurate, but any change to the IAM resources in `main.tf`
(the execution, task, or scheduler role) fails on `apply` with `AccessDenied`.
That is not a bug to route around by switching credentials: apply those from
CloudShell as an admin, then resume here. It also cannot read secret *values*,
which the module never needs, since `env_secret_arn` is only ever passed through
as a string.

A separate case: the ECR lifecycle policy (see Image retention) is not an IAM resource,
but the role was missing the ECR actions Terraform needs to manage it. `deploy/iam/`
already grants `ecr:PutLifecyclePolicy`; `ecr:GetLifecyclePolicy` was added alongside
`ecr:StartLifecyclePolicyPreview` and `ecr:GetLifecyclePolicyPreview`, because Terraform
reads the policy back after writing it and would otherwise fail the apply *after*
mutating ECR. Push a new default version of `FattoreStreetDeveloper-infra` from
CloudShell as an admin before applying:

```sh
# The committed JSON carries <ACCOUNT_ID>/<VPC_ID> placeholders, so render first.
# terraform.tfvars is gitignored and absent in CloudShell, hence VPC_ID by hand.
OUT=$(VPC_ID=vpc-xxxxxxxx deploy/iam/render.sh | tail -1)

aws iam create-policy-version \
  --policy-arn "arn:aws:iam::$(aws sts get-caller-identity --query Account --output text):policy/FattoreStreetDeveloper-infra" \
  --policy-document "file://$OUT/fattorestreet-developer-infra.json" \
  --set-as-default
```

A managed policy holds at most five versions; delete an old one with
`aws iam delete-policy-version` if that limit is hit.

This is a permanent widening, not one of the revocable grants in
`deploy/iam/temporary/`. The guardrails policy does not deny `ecr:*`, so no carve-out is
needed — only the missing allow.

Editing a task definition does **not** count as an IAM change. The scheduler's
`ecs:RunTask` policy is scoped to `family:*` wildcards only, which already match
every revision, so bumping a task definition leaves the policy byte-identical and
the apply stays inside what this role can do. Adding a *new* task definition or
role still needs CloudShell.

That property starts one apply from now. The change that removed the pinned
revision ARNs rewrites `aws_iam_role_policy.scheduler_run_task` itself, and
`iam:Put*` is an explicit deny, so that one update cannot come from here.

State now lives in S3 (see Remote state), so a CloudShell apply no longer
round-trips the only copy of it. The console route below is still the smaller
blast radius: one IAM write by hand, everything else under the scoped role.

1. IAM → Roles → `fattorestreet-hist-load-sched-*` → inline policy `run-task` → edit.
2. Replace the document with the one `terraform console -plan` renders:
   ```
   terraform console -plan <<< 'data.aws_iam_policy_document.scheduler_run_task.json'
   ```
   Paste it verbatim. Anything else leaves a permanent diff.
3. `terraform apply` locally. The policy now matches, so Terraform plans no
   change to it and never calls `iam:PutRolePolicy`.

Step 3 only works because the document is static (see the comment in `main.tf`).
Were it still derived from the task definition resources, it would read as
unknown at plan time, Terraform would plan the update regardless of what is
already in AWS, and the apply would fail on the deny.

## Remote state

State is in S3, bucket `fattorestreet-tfstate-<ACCOUNT_ID>`, key `hist-load/terraform.tfstate`,
locked with an S3 lockfile (`use_lockfile`, Terraform >= 1.10, no DynamoDB table). Bucket
versioning is on, so a bad apply is recoverable by restoring the previous object version. The
bucket name carries the account ID, which stays out of committed files, so it goes in at init:

```bash
ACCOUNT_ID=$(aws sts get-caller-identity --query Account --output text)
terraform init -backend-config="bucket=fattorestreet-tfstate-$ACCOUNT_ID"
```

`terraform.tfvars` is gitignored and lives next to the state as a plain object:

```bash
aws s3 cp "s3://fattorestreet-tfstate-$ACCOUNT_ID/hist-load/terraform.tfvars" .   # pull
aws s3 cp terraform.tfvars "s3://fattorestreet-tfstate-$ACCOUNT_ID/hist-load/"     # push after editing
```

### One-time bootstrap (done once, by an admin)

The scoped role can read and write objects under `hist-load/` but cannot create buckets, so
the bucket comes from CloudShell as an admin:

```bash
ACCOUNT_ID=$(aws sts get-caller-identity --query Account --output text)
B=fattorestreet-tfstate-$ACCOUNT_ID
aws s3api create-bucket --bucket "$B" --region us-east-1
aws s3api put-bucket-versioning --bucket "$B" --versioning-configuration Status=Enabled
aws s3api put-public-access-block --bucket "$B" --public-access-block-configuration \
  BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true
```

Then push a new default version of `FattoreStreetDeveloper-infra` (the `TerraformState*`
statements in `deploy/iam/`), same render + `create-policy-version` steps as in Credentials.
Then, locally, migrate and confirm nothing moved:

```bash
terraform init -migrate-state -backend-config="bucket=fattorestreet-tfstate-$ACCOUNT_ID"
terraform plan          # expect: No changes
aws s3 cp terraform.tfvars "s3://fattorestreet-tfstate-$ACCOUNT_ID/hist-load/"
```

Only after a clean plan, retire the local `terraform.tfstate*` files.

## Deploy

```bash
cd springboot/deploy/terraform
ACCOUNT_ID=$(aws sts get-caller-identity --query Account --output text)
terraform init -backend-config="bucket=fattorestreet-tfstate-$ACCOUNT_ID"   # see Remote state
terraform apply        # creates ECR repo, cluster, task def, IAM, SG rule, schedule
```

The image comes from CI. `.github/workflows/docker-build.yml` builds the springboot image on
every merge to `main` and pushes it to **both** GHCR (for the EC2 compose stack) and this ECR
repo, tagged `latest` + commit SHA. The task definitions pin `:latest`, so a merge to `main` is
all it takes for the next nightly run to pick up new code.

> The Dockerfile needs no changes — run mode is selected purely by the `APP_RUN_MODE` env var that
> the task definition sets.

**`terraform apply` is not a deploy.** Terraform can add a task definition referencing a runner
that the ECR image does not yet contain; the container then falls through to `APP_RUN_MODE=server`,
boots Tomcat, and **never exits**, so the task runs (and bills) forever and the failure alert below
never fires, because it only triggers on a task that *stops*. This happened once: `IndexLoadRunner`
landed 2026-07-18 against an image built 2026-07-01, and six orphaned tasks accumulated at ~$17/mo
each before anyone looked. If you add a run mode, merge it to `main` (so CI publishes the image)
before or with the `terraform apply`, and check the cluster afterwards.

To build and push by hand (CI unavailable, or bootstrapping before the repo exists):

```bash
REPO=$(terraform output -raw ecr_repository_url)
REGION=us-east-1   # your var.aws_region
aws ecr get-login-password --region "$REGION" | docker login --username AWS --password-stdin "${REPO%/*}"

# Build for linux/arm64 to match runtime_platform = ARM64. Build context is springboot/.
cd ../..                       # -> springboot/
docker buildx build --platform linux/arm64 -t "$REPO:latest" --push .
```

## Test a run before trusting the schedule

```bash
CLUSTER=$(terraform output -raw ecs_cluster_name)
FAMILY=$(terraform output -raw task_definition_family)
SG=$(terraform output -raw task_security_group_id)

aws ecs run-task \
  --cluster "$CLUSTER" \
  --task-definition "$FAMILY" \
  --launch-type FARGATE \
  --network-configuration "awsvpcConfiguration={subnets=[subnet-xxxx],securityGroups=[$SG],assignPublicIp=ENABLED}"

# Watch output:
aws logs tail "$(terraform output -raw log_group_name)" --follow
```

Confirm it connects to Postgres, processes days, and exits `0`. **Profile peak memory** from the
task's CloudWatch metrics — if it sits well under 4 GB, set `task_memory = 2048` and re-apply.

Same shape for the index load (use the `index_load_*` outputs; it shares the cluster and SG):

```bash
aws ecs run-task \
  --cluster "$CLUSTER" \
  --task-definition "$(terraform output -raw index_load_task_definition_family)" \
  --launch-type FARGATE \
  --network-configuration "awsvpcConfiguration={subnets=[subnet-xxxx],securityGroups=[$SG],assignPublicIp=ENABLED}"

aws logs tail "$(terraform output -raw index_load_log_group_name)" --follow
```

Confirm the refresh progress lines reach 100%, three `Rebuilt FAT...` lines appear, and the exit
code is `0` (`aws ecs describe-tasks` → `containers[0].exitCode`). Then check
`GET /index-members?code=FAT50` (and `FAT100`/`FAT1000`) reflects the run. A cheap smoke test
before a full run: override `INDEX_LOAD_TICKER=AAPL` on the task
(`--overrides '{"containerOverrides":[{"name":"index-load","environment":[{"name":"INDEX_LOAD_TICKER","value":"AAPL"}]}]}'`)
to refresh one ticker and still rebuild.

Same shape again for the fundamentals load (use the `fundamentals_load_*` outputs):

```bash
aws ecs run-task \
  --cluster "$CLUSTER" \
  --task-definition "$(terraform output -raw fundamentals_load_task_definition_family)" \
  --launch-type FARGATE \
  --network-configuration "awsvpcConfiguration={subnets=[subnet-xxxx],securityGroups=[$SG],assignPublicIp=ENABLED}"

aws logs tail "$(terraform output -raw fundamentals_load_log_group_name)" --follow
```

Confirm the closing `Fundamentals load finished` line shows a non-zero `quartersPersisted` and a
`frameFailures` well below `frameRequests`, and that the exit code is `0`. A `frameFailures ==
frameRequests` run means the SEC User-Agent is missing or SEC is down; the task exits `1` on it.
Then check `GET /quarters?ticker=AAPL` reflects the run. For a cheap smoke test, override
`FUNDAMENTALS_LOAD_YEARS_BACK=0` (current year only) on the task.

To backfill history after a schema or mapping change, run the task once with
`--overrides '{"containerOverrides":[{"name":"fundamentals-load","environment":[{"name":"FUNDAMENTALS_LOAD_START_YEAR","value":"2009"}]}]}'`
rather than changing the variable — that run takes hours, and leaving it as the nightly default
re-fetches a decade of settled filings every night.

Same shape for the asset load (`asset_load_*` outputs):

```bash
aws ecs run-task \
  --cluster "$CLUSTER" \
  --task-definition "$(terraform output -raw asset_load_task_definition_family)" \
  --launch-type FARGATE \
  --network-configuration "awsvpcConfiguration={subnets=[subnet-xxxx],securityGroups=[$SG],assignPublicIp=ENABLED}"

aws logs tail "$(terraform output -raw asset_load_log_group_name)" --follow
```

Confirm the closing `Asset load finished` line shows a `tickersLoaded` in the tens of thousands and
the exit code is `0`. A zero-ticker run exits `1` and means the SEC User-Agent is missing.

And for the validation report (`validate_prices_*` outputs). **Run it with a small
`VALIDATE_PRICES_MAX_TICKERS` the first time** — the first publish to a new SNS topic sends a
subscription confirmation email that has to be clicked before any report arrives:

```bash
aws ecs run-task \
  --cluster "$CLUSTER" \
  --task-definition "$(terraform output -raw validate_prices_task_definition_family)" \
  --launch-type FARGATE \
  --network-configuration "awsvpcConfiguration={subnets=[subnet-xxxx],securityGroups=[$SG],assignPublicIp=ENABLED}" \
  --overrides '{"containerOverrides":[{"name":"validate-prices","environment":[{"name":"VALIDATE_PRICES_MAX_TICKERS","value":"5"}]}]}'

aws logs tail "$(terraform output -raw validate_prices_log_group_name)" --follow
```

Confirm the report email arrives and that nothing was written (`SELECT max(created_at) FROM
corporate_actions` unchanged). Leaving `VALIDATE_PRICES_SNS_TOPIC_ARN` empty in an override makes
the run log the report instead of publishing it.

### Ad-hoc invocation reference

Everything the retired `/admin/**` query parameters offered, and how to get it now:

| Former route + params | Replacement |
|-----------------------|-------------|
| `/admin/load-hist?days=30` | `hist-load` with `HIST_LOAD_DAYS=30` |
| `/admin/sync-frames` (full 2009→present) | `fundamentals-load` with `FUNDAMENTALS_LOAD_START_YEAR=2009` |
| `/admin/asset-load?overwriteExisting=true` | `asset-load` with `ASSET_LOAD_OVERWRITE_EXISTING=true` |
| `/admin/indexes/refresh-stocks?ticker=X` | `index-load` with `INDEX_LOAD_TICKER=X` |
| `/admin/indexes/rebuild?code=FAT50` | `index-load` rebuilds all three; no single-index override |
| `/admin/validate-adjusted-prices?ticker=AAPL` | `validate-prices` scoped by index, or run the service locally against a dev database |
| `/admin/adjust-prices?ticker=AAPL&force=true` | **No equivalent.** The nightly `hist-load` recomputes the full adjusted series for every active ticker anyway |
| `/admin/adjust-prices?etfOnly=true` | **No supported equivalent.** ETF corporate actions and adjusted prices are deferred — funds freeze at their current adjusted values until this is revisited |
| `/admin/summarize-filings` | **No equivalent.** The 10-K summarization generator is retired; stored summaries keep serving |
| `/admin/test` | **No equivalent.** A debug leftover |

### Parking a misbehaving job

Every job has a `*_schedule_enabled` variable, so a bad run is one apply away from stopped — no
destroy, no code change:

```bash
terraform apply -var='validate_prices_schedule_enabled=false'
```

The task definition stays registered, so an ad-hoc `run-task` still works while the cadence is off.

## Schedule cutover (done)

This schedule replaced the old django-celery-beat trigger for `portfolio.tasks.load_iex_hist`;
Celery has since been removed from the Django service entirely.

The index and fundamentals loads had no Celery/beat trigger to replace — both were manual-only via
Spring Boot admin endpoints. Those endpoints, and every other `/admin/**` route, have since been
deleted: these schedules plus `aws ecs run-task` are now the only way to run any of this work.

To pause any schedule without destroying anything, set its `*_schedule_enabled` variable to `false`
and apply — see "Parking a misbehaving job" above.

## Failure alerting

Set `notification_email` in `terraform.tfvars` and an EventBridge rule + SNS topic email you
whenever a task in the cluster stops with a non-zero exit code or fails to start. After the first
`terraform apply`, **confirm the subscription** from the email AWS sends (until then, no alerts
are delivered).

Both runners exit `1` only on total failure — the load throwing, every attempted day failing, the
newest stored price being more than 6 days old after a `hist-load` run, or the index refresh falling
below the rebuild guard. The staleness check catches IEX withholding or renaming its files: an
unpublished day and a withheld one both answer 403 and count as "not available", so without it a
dead feed would exit `0` every night. Partial errors (some days, some tickers) exit
`0` and self-heal on the next night's idempotent run, so an alert always means that night's run
did no useful work. There are no automatic retries (`maximum_retry_attempts = 0`); on an alert,
check the CloudWatch logs and, once fixed, either wait for the next scheduled run or re-run
manually with the `aws ecs run-task` commands above.

Leave `notification_email = ""` to skip creating the alerting resources entirely.

## Image retention

CI moves `:latest` on every merge to `main`, and the image it displaces keeps its layers
forever. An ECR lifecycle policy expires untagged images after
`ecr_untagged_retention_days` (default 14) to stop that piling up.

The rule looks more dangerous than it is. `docker buildx` pushes an **OCI image index**
and tags only the index, so the arm64 platform manifest and the buildx attestation
manifest both appear untagged in `describe-images` — that is, the thing `:latest`
actually resolves to is itself untagged. ECR will not expire it: per the [lifecycle
policy evaluation rules](https://docs.aws.amazon.com/AmazonECR/latest/userguide/LifecyclePolicies.html),
"if an image is referenced by a manifest list, it cannot be expired or archived without
the manifest list being deleted or archived first", and reference artifacts such as the
attestation are expired alongside their subject image rather than on their own. Only
genuinely orphaned manifests age out.

Keep the rule's `tagStatus` as `untagged`. Widening it to `any` would expire the tagged
index and take the live image with it. To check before trusting it:

```bash
aws ecr start-lifecycle-policy-preview --repository-name fattorestreet-hist-load
aws ecr get-lifecycle-policy-preview --repository-name fattorestreet-hist-load \
  --query 'previewResults[].{digest:imageDigest,tags:imageTags}' --output table
```

SHA-tagged images are never expired, so they still accumulate — about 220 MB per merge.
That is pennies a month for now; add a second `imageCountMoreThan` rule if it grows.

## Tuning knobs

| Variable | Default | Notes |
|----------|---------|-------|
| `task_memory` | `4096` | Lower to `2048` after profiling a real run. |
| `task_ephemeral_storage_gib` | `60` | Hist load disk. Each TOPS day (up to ~23 GB seen) is written to disk, and the next is prefetched during parsing, so two can coexist. The 20 GiB Fargate default ran out on 2026-11-05's file. |
| `hist_load_days` | `20` | Days walked back; already-loaded days are skipped (idempotent). |
| `hist_load_equity_only` | `true` | Restricts the post-load adjustment to non-fund tickers. Set `false` to include ETFs, accepting a much longer run. |
| `schedule_expression` / `schedule_timezone` | `cron(30 6 * * ? *)` / `Etc/UTC` | When the hist load runs (tfvars example: `cron(0 2 * * ? *)` / `America/New_York`). |
| `schedule_enabled` | `true` | Toggle the nightly hist-load trigger. |
| `index_load_task_cpu` / `index_load_task_memory` | `512` / `2048` | The index load is SEC-rate-limit bound (mostly idle); profile the first real run. |
| `index_load_scope` | `russell1000` | Metrics refresh scope (`russell1000` or `all`). |
| `index_load_min_processed` | `800` | Rebuild guard threshold; below it the task keeps yesterday's members and exits `1`. |
| `index_load_schedule_expression` | `cron(30 9 * * ? *)` | When the index load runs; shares `schedule_timezone`. Keep it well after the hist load. |
| `index_load_schedule_enabled` | `true` | Toggle the nightly index-load trigger. |
| `fundamentals_load_task_cpu` / `fundamentals_load_task_memory` | `512` / `4096` | SEC-rate-limit bound like the index load, but each frames response covers every filer for one concept/period; profile the first real run. |
| `fundamentals_load_years_back` | `1` | Calendar years synced back from the current year. Raising it multiplies SEC requests for data that rarely changes. |
| `fundamentals_load_start_year` | `0` | Explicit first year, overriding years-back. Use a one-off task override for a 2009 backfill instead of setting this. |
| `fundamentals_load_schedule_expression` | `cron(30 13 * * ? *)` | When the fundamentals load runs; shares `schedule_timezone`. Keep it clear of the other two — the SEC rate limiter is per-process. |
| `fundamentals_load_schedule_enabled` | `true` | Toggle the nightly fundamentals-load trigger. |
| `validate_prices_task_cpu` / `validate_prices_task_memory` | `512` / `2048` | Network-bound on the reference fetch; holds one ticker's series at a time. |
| `validate_prices_index_code` | `FAT1000` | Index whose members are validated. |
| `validate_prices_min_date` | `2016-01-01` | Start of the comparison window. |
| `validate_prices_max_tickers` | `0` | Safety cap per run, heaviest weight first; `0` means no cap. Set small in a run-task override for a smoke test. |
| `validate_prices_schedule_expression` | `cron(0 20 ? * SUN *)` | Sunday evening, clear of every observed load tail; shares `schedule_timezone`. |
| `validate_prices_schedule_enabled` | `true` | Toggle the weekly validation report. |
| `django_portfolio_base_url` | `https://fattorestreet.com/django/portfolio` | Where the validation job reads its reference price series. Diagnostics only; never persisted. |
| `asset_load_task_cpu` / `asset_load_task_memory` | `512` / `4096` | The whole ticker universe is held in one map while the two SEC indexes are merged. |
| `asset_load_overwrite_existing` | `false` | `true` re-resolves already-resolved ETF identities. |
| `asset_load_schedule_expression` | `cron(0 22 1 * ? *)` | 1st of each month at 22:00; shares `schedule_timezone`. |
| `asset_load_schedule_enabled` | `true` | Toggle the monthly asset load. |
| `notification_email` | `""` | Email alerted when a task exits non-zero or fails to start, **and** the destination for the weekly validation report (a separate topic). `""` disables both. |
| `ecr_untagged_retention_days` | `14` | Days an untagged ECR image is kept before the lifecycle policy expires it. See Image retention. | 
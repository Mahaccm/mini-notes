# Mini Notes App

A learning project for a future clinic SaaS: Java 21, Spring Boot 4.2, PostgreSQL, and a plain
HTML/CSS/JavaScript frontend served by Spring Boot.

> **Single-account learning app.** One demo login protects the app. Notes are **not** linked to users:
> there is no multi-user ownership and **no tenant isolation**. Do not store real patient or clinic data in it.

## What is in here

| Area | How it works |
|---|---|
| Profiles | `local` (default, your Mac) and `cloud` (Cloud Run + Cloud SQL). `application-*.properties` |
| Login | Spring Security, one account, BCrypt hash in PostgreSQL, sessions in PostgreSQL, CSRF on |
| Schema | Flyway migrations in `src/main/resources/db/migration`; Hibernate only *validates* |
| API | `/api/notes` (paginated), `/api/auth/*`; JSON errors `{status, error, message, fieldErrors}` |
| Health | `/actuator/health/liveness` and `/actuator/health/readiness` only |
| Tests | `./mvnw test` (backend, isolated PostgreSQL) and `frontend-tests/` (jsdom) |

## 1. Run locally

Prerequisites: Java 21, Postgres.app running (port 5432). Maven is downloaded by `./mvnw`.

The app **never changes your database schema by itself**. If migrations are pending it refuses to start and says so.

### A. Your existing `notes_app` database (has your notes)

Do these in order. Nothing here drops or recreates tables.

```bash
# 1. Back up (read-only). Writes backups/notes_app-<time>.dump
scripts/backup-local-db.sh

# 2. Optional but recommended: rehearse on a COPY (creates a new database notes_rehearsal_<time>)
scripts/rehearse-migration.sh backups/notes_app-<time>.dump
dropdb notes_rehearsal_<time>      # when you are happy

# 3. Check the real table matches what migration V1 expects (read-only)
psql notes_app -f scripts/verify-notes-schema.sql

# 4. Apply to the real database: baseline at 0 (= "before any migration"), then migrate
export FLYWAY_URL=jdbc:postgresql://localhost:5432/notes_app FLYWAY_USER="$USER"
./mvnw flyway:info
./mvnw flyway:baseline -Dflyway.baselineVersion=0     # only once, only for this existing database
./mvnw flyway:migrate
./mvnw flyway:validate
```

Why baseline at **0**: Flyway's default baseline is 1, which would wrongly mark `V1` (the notes table) as already
applied. V1 uses `CREATE TABLE IF NOT EXISTS`, so on your existing table it changes nothing; V2 (sessions) and V3
(users) then create the new tables. Your notes are left untouched (verified by `MigrationTest` and the rehearsal).

To go back: `pg_restore --clean --if-exists --no-owner -d notes_app backups/<file>.dump`
(or drop only the new tables `app_users`, `spring_session*`, `flyway_schema_history`).

### B. A brand-new empty database

```bash
createdb notes_app2
export FLYWAY_URL=jdbc:postgresql://localhost:5432/notes_app2 FLYWAY_USER="$USER"
./mvnw flyway:migrate          # no baseline needed on an empty database
export DB_URL=jdbc:postgresql://localhost:5432/notes_app2
```

(`APP_MIGRATE_ON_STARTUP=true` makes the app migrate itself on start. Use it only for throwaway databases.)

### Start the app

The first login account is created from environment variables, **only if no account exists yet**. There is no
default password. Type the password without it being echoed or saved in shell history:

```bash
export APP_BOOTSTRAP_USERNAME=demo
read -rs APP_BOOTSTRAP_PASSWORD && export APP_BOOTSTRAP_PASSWORD     # at least 12 characters
./mvnw spring-boot:run
```

Open <http://localhost:8080>. After the account exists you can start without those variables; restarting with
different values does **not** change the existing password.

Optional local variables: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `PORT`, `JPA_SHOW_SQL=true` (local only).

## 2. Tests

```bash
./mvnw test                                  # backend; needs an isolated PostgreSQL (see below)
cd frontend-tests && npm ci && npm test      # frontend failure handling (jsdom, dev-only tooling)
```

Backend tests **never use `notes_app`**. They need one of:

1. **Docker running** → Testcontainers starts a throwaway PostgreSQL automatically; or
2. an empty throwaway database you create, whose name contains `test`:
   ```bash
   createdb notes_test_db
   export TEST_DB_URL=jdbc:postgresql://localhost:5432/notes_test_db TEST_DB_USERNAME="$USER"
   ./mvnw test        # WARNING: the public schema of that database is wiped on each run
   ```

With neither, the database tests are reported as **skipped** (not passed). If `TEST_DB_URL` is set but cannot be
used, the build **fails**. The database must be empty on first use: one that already has other tables is refused.

## 3. API summary

- `POST /api/auth/login` (form fields `username`, `password`), `POST /api/auth/logout`, `GET /api/auth/me`
- `GET /api/notes?page=0&size=20` → `{items, page, size, totalItems, totalPages, hasPrevious, hasNext}`;
  newest first; `size` capped at 100.
- `POST /api/notes`, `PUT /api/notes/{id}` with `{"title": "...", "description": "..."}`;
  title required, ≤ 200 chars; description ≤ 10,000 chars; both trimmed. `DELETE /api/notes/{id}` → 204.
- Every change request needs the CSRF header `X-XSRF-TOKEN` (value of the `XSRF-TOKEN` cookie); the frontend does this.

## 4. Health checks

| Endpoint | Meaning | Use for |
|---|---|---|
| `/actuator/health/liveness` | Process is up. **Does not** depend on PostgreSQL. | Cloud Run liveness probe |
| `/actuator/health/readiness` | App can serve database-backed requests (checks PostgreSQL). | Cloud Run startup probe |

Both are public and return only `{"status":"UP"}`/`DOWN`, no details. Everything else under `/actuator` requires
login and is not exposed anyway.

## 5. Google Cloud preparation (code is prepared; **nothing here has been deployed or verified in GCP**)

Nothing below exists yet. Several steps create **paid resources** (Cloud SQL especially). Placeholders are in CAPS.

**1. Project and APIs**
```bash
gcloud config set project PROJECT_ID
gcloud services enable run.googleapis.com sqladmin.googleapis.com secretmanager.googleapis.com \
  cloudbuild.googleapis.com artifactregistry.googleapis.com
```

**2. Secrets (Secret Manager).** Values are never typed into commands or files:
```bash
openssl rand -base64 24 | tr -d '\n' | gcloud secrets create notes-db-password --data-file=-          # database user's password
read -rs P && printf %s "$P" | gcloud secrets create notes-bootstrap-password --data-file=- ; unset P  # first login, 12+ chars
```

**3. Cloud SQL for PostgreSQL** (billed while it exists)
```bash
gcloud sql instances create INSTANCE --database-version=POSTGRES_16 --region=REGION --tier=db-f1-micro
gcloud sql databases create notes --instance=INSTANCE
# The password is read from Secret Manager into this one command (briefly visible to local processes on your Mac):
gcloud sql users create notes_app --instance=INSTANCE --password="$(gcloud secrets versions access latest --secret=notes-db-password)"
```
Then make that user own the database so it can create tables: `ALTER DATABASE notes OWNER TO notes_app;`
(run as the `postgres` user, e.g. Cloud SQL Studio or the proxy + psql).

**4. Runtime identity and least-privilege IAM**
```bash
gcloud iam service-accounts create notes-run-sa
SA=notes-run-sa@PROJECT_ID.iam.gserviceaccount.com
gcloud projects add-iam-policy-binding PROJECT_ID --member=serviceAccount:$SA --role=roles/cloudsql.client
gcloud secrets add-iam-policy-binding notes-db-password        --member=serviceAccount:$SA --role=roles/secretmanager.secretAccessor
gcloud secrets add-iam-policy-binding notes-bootstrap-password --member=serviceAccount:$SA --role=roles/secretmanager.secretAccessor
```
The app authenticates to Cloud SQL with this service identity through Application Default Credentials. **No
service-account key file is used or needed.** The person deploying also needs permission to deploy to Cloud Run,
build from source (Cloud Build / Artifact Registry) and act as `notes-run-sa` (`roles/iam.serviceAccountUser`).

**5. Run the migrations against Cloud SQL (once, before the first deploy, and after each new `V__` file).**
The deployed app only validates the schema; it will not start until migrations are applied.
```bash
cloud-sql-proxy PROJECT_ID:REGION:INSTANCE --port 5433          # separate terminal; uses your gcloud login
export FLYWAY_URL=jdbc:postgresql://127.0.0.1:5433/notes FLYWAY_USER=notes_app
read -rs FLYWAY_PASSWORD && export FLYWAY_PASSWORD
./mvnw flyway:info && ./mvnw flyway:migrate
```
(Your Google account needs `roles/cloudsql.client` for the proxy. The Cloud SQL database is empty, so no baseline.)

**6. Test first, then deploy from source** (uses the `Dockerfile`; Java 21)
```bash
./mvnw test && (cd frontend-tests && npm test)
gcloud run deploy notes --source . --region REGION \
  --service-account $SA --min-instances 0 --max-instances 3 \
  --set-env-vars SPRING_PROFILES_ACTIVE=cloud,INSTANCE_CONNECTION_NAME=PROJECT_ID:REGION:INSTANCE,DB_NAME=notes,DB_USERNAME=notes_app,DB_POOL_MAX_SIZE=5,APP_BOOTSTRAP_USERNAME=demo \
  --set-secrets DB_PASSWORD=notes-db-password:latest,APP_BOOTSTRAP_PASSWORD=notes-bootstrap-password:latest
```
Then configure probes (console or service YAML): startup probe → `/actuator/health/readiness`,
liveness probe → `/actuator/health/liveness`.

Browsers can only reach the login page if the service allows unauthenticated invocation
(`--allow-unauthenticated`). That is your decision: the app login is then the **only** protection. There is
**no login rate-limiting** yet, so use a long password and do not leave it public longer than needed.

**First-account credentials:** `APP_BOOTSTRAP_PASSWORD` comes from Secret Manager; the account is created at the
first start only when `app_users` is empty, and only its hash is stored. Restarts/redeploys never reset it.
Once the account exists you may remove the bootstrap variables and secret.

**Instance limits vs. database pool.** Each Cloud Run instance has its own pool, so the worst-case number of
database connections is `max-instances × DB_POOL_MAX_SIZE` (here 3 × 5 = 15), plus a few for you/migrations. Keep that
safely below the instance's `max_connections` (`SHOW max_connections;` — small shared-core tiers allow few). If you
raise `--max-instances`, lower `DB_POOL_MAX_SIZE` or move to a bigger tier.

**Cloud variables.** Required: `SPRING_PROFILES_ACTIVE=cloud`, `INSTANCE_CONNECTION_NAME`, `DB_NAME`, `DB_USERNAME`,
`DB_PASSWORD` (secret). The app **refuses to start** if any is missing. Optional: `CLOUD_SQL_IP_TYPE` (default
`PUBLIC`; use `PRIVATE` with a VPC connector), `DB_POOL_MAX_SIZE` (5), `DB_POOL_MIN_IDLE` (0),
`DB_CONNECTION_TIMEOUT_MS` (10000), `DB_MAX_LIFETIME_MS`, `SESSION_TIMEOUT` (30m), `APP_BOOTSTRAP_USERNAME/PASSWORD`.

Logs go to stdout as JSON (`GcpLogFormatter`) and appear in Cloud Logging. SQL logging is off. Request lines contain
request id, method, route pattern, status, duration and note id — never titles, descriptions, passwords or cookies.

## Known limits

- If the session expires, a dialog lets you sign in again and your unsaved note stays in the page; nothing is
  re-sent automatically. Drafts are **not** kept across a page refresh or closing the tab.
- Single account, no signup, no password reset, no 2FA, no login rate-limiting, no per-user notes.
- Double-click protection is in the browser only; the server does not implement idempotency (a request replayed by
  something other than this UI can still create a duplicate note).
- Length limits count UTF-16 characters (the same as the browser's `maxlength`).

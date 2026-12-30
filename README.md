# Expense-Tracker

A personal finance platform built around **three deliberately independent financial systems**: Ideal (planning), Actual (real money movement), and Splits (interpersonal obligations). The systems can be viewed together on the dashboard and compared analytically, but no system silently overwrites, validates, or infers records in another.

## The Three-Domain Model

| System | Answers | Independence |
|---|---|---|
| 🎯 **Ideal** | What have I planned or assigned for myself? | User-defined values — never reconciled against Actual |
| 💳 **Actual** | What actually came in or went out? | Real movement only; transfers are neither income nor expense |
| 🤝 **Splits** | Who owes whom? | Private per-account ledger; settlements never auto-create Actual records |

**Golden rules** (enforced in code, not just documented):

- Budget Remaining = Total Ideal Incoming − Ideal Outgoing. A negative value is shown as *Over Budget*, never as a bank loss.
- Recording a split settlement does **not** create an Actual transaction unless explicitly linked.
- Settlements are recorded as stated — they may overpay and flip a pair's balance.
- Ideal-vs-Actual comparison uses neutral wording ("Actual outflow was ₹X higher than your Ideal entries") — the app never claims you "overspent".
- Recurring templates never auto-post; a real entry is created only on explicit confirmation.

## Tech Stack

**Backend**: Java 21 · Spring Boot 4.1.1 (Web MVC, Security, Data JPA/Hibernate 7, Validation, Flyway) · PostgreSQL 18 (`V1`–`V5`) · JJWT 0.12.6 (HS256) · Google OAuth + Brevo/SMTP password reset · Lombok · JUnit 5 + Mockito + Testcontainers (PostgreSQL)

**Frontend**: Next.js 16 (App Router) · React 19 · TypeScript 5 · Tailwind CSS 4 · Redux Toolkit + RTK Query · React Hook Form · Zod · Recharts · Decimal.js · Vitest + React Testing Library + Playwright

## Project Structure

```
├── .github/workflows/ci.yml                 # CI: backend unit+Testcontainers IT, Docker build, frontend checks, Playwright E2E
├── render.yaml                              # Render Docker web service Blueprint (/api/health/live)
├── Backend/expence-tracker/expence-tracker/
│   ├── Dockerfile                           # Multi-stage Java 21 build (runs ./mvnw clean package -B)
│   └── src/main/
│       ├── java/com/soham/expensetracker/
│       │   ├── config/                      # Security filter chain, CORS, IdempotencyFilter, keep-alive
│       │   ├── security/                    # JWT issue/verify (token_version checked), auth filter, principal
│       │   ├── controller/                  # auth, export, health, categories, ideal, actual, splits, reports, dashboard, comparison, recurring
│       │   ├── dto/                         # Request/response contracts (Jakarta Validation + optimistic @Version)
│       │   ├── entity/                      # JPA domain mapping (PG native enums via NAMED_ENUM, @Version)
│       │   ├── repository/                  # Spring Data JPA (@EntityGraph + grouped SQL aggregations)
│       │   ├── service/                     # Business rules, split algorithms, balance derivation, AccountLifecycleService, DataExportService
│       │   ├── report/                      # Domain-owned weekly/monthly report engines (§14–§20)
│       │   ├── util/                        # Shared PeriodParser helpers
│       │   └── exception/                   # Centralized REST error envelope (incl. 409 Conflict / OptimisticLock)
│       └── resources/
│           ├── application.properties         # Placeholders only — safe to commit
│           ├── application.properties.example # Template for local secrets
│           └── db/migration/                # Flyway V1–V5 migrations
└── frontend/                                # Next.js 16 App Router app (src/app, src/features, src/store, src/components, e2e/)
```

## Getting Started

**Prerequisites**: Java 21+ · Node.js 22+ · PostgreSQL 15+ (18 tested; `pg_trgm` unnecessary, composite FKs require PG 15+) · Maven wrapper included · Docker (optional locally for running Testcontainers directly; CI runs Testcontainers automatically)

1. **Configure secrets** (never commit them):

   ```powershell
   cd Backend/expence-tracker/expence-tracker/src/main/resources
   Copy-Item application.properties.example application-local.properties
   # then edit application-local.properties with real values
   ```

   `application-local.properties` is git-ignored. Values can also come from plain environment variables (`DB_URL`, `DB_USER`, `DB_PASSWORD`, `JWT_SECRET`, `CORS_ORIGINS`).

2. **Create the database (UTF-8 encoding)**:

   ```sql
   CREATE DATABASE expense_tracker
     WITH TEMPLATE template0 ENCODING 'UTF8' LC_COLLATE='C' LC_CTYPE='C';
   ```

   Flyway applies `V1`–`V5` automatically on first boot (16 tables, 8 PostgreSQL enums, composite ownership FKs, optimistic-locking `version` columns, and `idempotency_keys`).

3. **Run backend & frontend**:

   ```powershell
   # Backend
   .\mvnw.cmd spring-boot:run

   # Frontend (new terminal, from frontend/)
   npm ci
   npm run dev
   ```

4. **Test**:

   ```powershell
   # Backend unit tests
   .\mvnw.cmd test

   # Backend unit + PostgreSQL integration suite (*IT via Testcontainers, or pass -Dtest.db.url=...)
   .\mvnw.cmd verify

   # Frontend unit/component tests, typecheck, lint, & E2E (from frontend/)
   npm test
   npm run typecheck
   npm run lint
   npm run test:e2e
   ```

On first registration the app seeds default categories (Food/Travel/Shopping/Bills/Entertainment/Other), the user's self `Person` record, and is ready for all three systems immediately.

## Google Sign-In and Password Reset

Both are optional and stay off until configured. Templates: `application.properties.example` and `frontend/.env.example`.

**Google sign-in**

1. In [Google Cloud Console](https://console.cloud.google.com/apis/credentials), configure the consent screen and create an OAuth client ID of type *Web application*.
2. Under *Authorized JavaScript origins* add `http://localhost`, `http://localhost:3000` and your Vercel URL. No redirect URI or client secret is needed.
3. Set the same client ID as `GOOGLE_CLIENT_ID` (backend) and `NEXT_PUBLIC_GOOGLE_CLIENT_ID` (frontend; rebuild after changing it).

Signing in with Google links to an existing account with the same email. If that email was never verified, its old password is removed and its sessions are signed out, because registration does not prove who owns an address. "Forgot password" sets a new one.

**Password reset email** — set `FRONTEND_URL` and `MAIL_PROVIDER`:

| `MAIL_PROVIDER` | Use | Also set |
|---|---|---|
| `log` | Local development; prints the link to the console | none |
| `smtp` | Gmail or another SMTP server | `MAIL_USERNAME`, `MAIL_PASSWORD` (a Gmail App Password) |
| `brevo` | Render's free plan, which blocks SMTP ports | `BREVO_API_KEY`, `MAIL_FROM` (sender verified in Brevo) |

Links last 30 minutes and work once. A reset signs the user out everywhere.

## API Surface

All endpoints are JWT-protected (except the sign-in, registration and password reset endpoints) and strictly user-scoped at the service layer.

| Area | Endpoints |
|---|---|
| Auth & Lifecycle | `POST /api/auth/register` · `POST /api/auth/login` · `POST /api/auth/google` · `POST /api/auth/forgot-password` · `POST /api/auth/reset-password` · `GET /api/auth/me` · `DELETE /api/auth/me` |
| Categories | CRUD `/api/categories`, reorder, nested subcategories, `/api/subcategories/{id}` |
| 🎯 Ideal | `/api/ideal/months` (start/list/update) · `/api/ideal/transactions` CRUD · `/api/ideal/summary?month=` |
| 💳 Actual | `/api/actual/accounts` CRUD · `/api/actual/transactions` CRUD (INCOMING/OUTGOING/TRANSFER) |
| 🤝 Splits | `/api/splits/people` · `/api/splits/groups` (+members) · `/api/splits/expenses` (EQUAL/EXACT/PERCENTAGE/SHARE) · `/api/splits/settlements` · `/api/splits/balances` |
| Reports | `GET /api/reports/{ideal\|actual\|splits}/{weekly\|monthly}?ref=` — six domain-owned engines |
| Dashboard | `GET /api/dashboard?month=` — three-system snapshot + recents + empty-state hints |
| Comparison | `GET /api/comparison?month=` — neutral Ideal-vs-Actual rows |
| Recurring | `/api/recurring` CRUD · `GET /prepare?month=` · `POST /{id}/confirm` |
| Export & Health | `GET /api/export/csv` (UTF-8 BOM RFC-4180 formula-safe CSV) · `GET /api/health` and `GET /api/health/live` (process only, for Render) · `GET /api/health/ready` (checks PostgreSQL, `503` on outage; point an external uptime monitor here) |

Error responses use a consistent envelope: `{status, message, timestamp, fieldErrors?}`. Mutable resources include a `version` field (`@Version` optimistic locking returning **409 Conflict** on concurrent stale edits), and `POST` create endpoints honor the `Idempotency-Key` header.

## Notable Engineering Details

- **Database integrity (`V3`–`V5`)**: composite ownership foreign keys (`(user_id, ...)` and `(category_id, subcategory_id)`) prevent cross-user associations directly at the PostgreSQL layer, while redundant single-column indexes backed by unique constraints were replaced with missing foreign-key indexes.
- **Query efficiency**: account balance derivation runs in a single grouped native aggregation (`summarizeAccountMovements`), split participant reads scope by relevant expense IDs (`findBySplitExpenseIdIn`), and hot entity lists use `@EntityGraph` + batch fetching (`default_batch_fetch_size=25`).
- **Split math**: cent remainders distributed by largest-remainder method; ledger derived at read time via greedy largest-debtor→largest-creditor pairing over `net = paid − share` (§7.6).
- **Balances**: pairwise signed debt matrix; settlements subtract as stated and may flip a pair's direction.
- **Reports**: derived at query time only; projections never mutate records; highest/lowest-day and most-frequent ties broken alphabetically (§15).
- **Partial-data rule**: account balances are computed only where starting balances are configured; responses flag `allStartingBalancesConfigured` otherwise (§6.6).
- **Hibernate 7 + PG enums**: enums mapped with `@JdbcTypeCode(NAMED_ENUM)`; enum values are always bound as query **parameters** — HQL enum literals render a wrong type name on PostgreSQL.
- **Recency queries** use `txn_date DESC, created_at DESC, id DESC` — UUIDs don't correlate with insertion order.

## Verification

- **Backend unit suite (`./mvnw.cmd test`)**: JUnit 5 + Mockito tests covering money math, split algorithms, period parsing, guards, CSV formula safety, health readiness probes, and domain services.
- **Backend integration suite (`./mvnw.cmd verify`)**: `*IT` tests against PostgreSQL 18 (Testcontainers in CI or `-Dtest.db.url=...` override) verifying Flyway `V1`–`V5` schema & composite ownership FKs, Hibernate SQL query bounds, optimistic locking `409`, idempotency keys, CSV isolation, and full-account deletion.
- **Frontend unit & E2E (`frontend/`)**: Vitest + React Testing Library tests, `tsc --noEmit`, ESLint, `next build`, and Playwright end-to-end flow (register → Actual account → Ideal month → Settings CSV export → account deletion).

## Deployment

The app deploys on a **free-tier** stack:

| Layer | Service | Notes |
|---|---|---|
| 🗄️ Database | [Neon](https://neon.tech) PostgreSQL | 0.5 GB free storage |
| ⚙️ Backend | [Render](https://render.com) (Docker) | Dockerfile in `Backend/expence-tracker/expence-tracker/` |
| 🌐 Frontend | [Vercel](https://vercel.com) | Root directory: `frontend/` |

**Quick start:**

1. Create a Neon project → copy `DB_URL`, `DB_USER`, `DB_PASSWORD`.
2. On Render, create a Web Service from this repo (use the `render.yaml` Blueprint, or set Root Directory to `Backend/expence-tracker/expence-tracker` and pick Docker). Add env vars: `DB_URL`, `DB_USER`, `DB_PASSWORD`, `JWT_SECRET`, `CORS_ORIGINS`, `FRONTEND_URL`, and optionally the Google and mail variables above.
3. On Vercel, import this repo with Root Directory `frontend`. Add env var `API_ORIGIN` = your Render URL.
4. Update Render's `CORS_ORIGINS` to your Vercel URL.

See `render.yaml` at the repo root for the full Render Blueprint spec.

## Roadmap

- [x] Schema (`V1`–`V5`), auth (+ Google OAuth & reset), categories, Ideal, Actual, Splits, Reports, Dashboard, Comparison, Recurring, Export, Account Deletion
- [x] Next.js 16 frontend (plus Vitest & Playwright E2E)
- [x] Docker packaging & deployment (Vercel / Render / managed PostgreSQL)
- [x] CI/CD pipeline (GitHub Actions `.github/workflows/ci.yml`)

## Security

Secrets live only in git-ignored files or environment variables. `application.properties` contains placeholders exclusively. `.gitignore` blocks `.env*`, `application-local.properties`, build outputs, and IDE folders.

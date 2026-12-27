# ClauseGuard

A grounded document auditor built with **Java 17 / Spring Boot 3.4**, **PostgreSQL 16**, and **React + Vite**. ClauseGuard prevents hallucinated math and fabricated legal interpretations by routing questions strictly by intent and displaying the proof — validated SQL or exact page citations — on every answer.

## Architecture

- **Ingestion & PII Scrubbing (Phase 1)**
  - `POST /documents/bank-statement` parses CSV files structurally via Commons CSV into typed `transactions` (`date`, `merchant`, `amount`, `category`), redacting free-text fields (`merchant`, `category`, filename) via `PiiRedactor` before storage.
  - `POST /documents/rental-agreement` extracts UTF-8 text or PDF pages (Apache PDFBox), scrubs PII, splits into paragraphs stored in `clauses` with page numbers, and maintains a PostgreSQL `GIN`-indexed `tsvector` column via trigger.
- **Scoped Dual-Path Query Engine (Phase 2)**
  - `POST /documents/{documentId}/ask` classifies each question via `KeywordQueryClassifier` into `NUMERIC` or `CLAUSE`.
  - **Numeric path (`NUMERIC → SQL`):** Calls the configured `LlmClient` to generate a single PostgreSQL `SELECT` over `transactions`, validates it with `SqlQueryValidator` (JSqlParser AST check, allow-listed functions, forbidden DDL/DML/joins/sub-tables, mandatory top-level `document_id = :documentId` conjunct), and executes it through a dedicated **SELECT-only PostgreSQL role** (`clauseguard_query`, granted `SELECT` on `transactions` only).
  - **Clause path (`CLAUSE → FTS`):** Runs PostgreSQL full-text search strictly scoped to `document_id` (top 5 clauses), sends only those excerpts as untrusted quoted data to the LLM, enforces mandatory `[Page N]` citation format, and returns `"I don't know."` whenever excerpts do not directly answer the question.
  - **Configurable LLM provider:** Clean `LlmClient` interface with `GeminiLlmClient` (default, `gemini-3.5-flash-lite`) and `AnthropicLlmClient` (preserved behind `LLM_PROVIDER=anthropic`).
- **Audit Ledger UI (Phase 3)**
  - Read-only support endpoints `GET /documents` and `GET /documents/{documentId}` (plus local dev CORS via `WebCorsConfig`).
  - React + Vite split-screen workspace (`frontend/`): document upload, library, and ledger/page viewer on the left; scoped chat interrogation on the right.
  - Every answer visibly renders its routing stamp (`NUMERIC → SQL`, `CLAUSE → FTS`, calm `CLAUSE · UNGROUNDED` for `"I don't know."`, or distinct rejection/unavailable state for HTTP 400/422/502/503). Numeric answers show the validated SQL and result table; clause answers render clickable `[Page N]` citations that scroll and highlight the source clause in the left viewer.

## Internal Evaluation Set Results (Live Gemini)

Evaluated live against `gemini-3.5-flash-lite` using a small 14-question **internal evaluation set** ([`eval/test_set.json`](eval/test_set.json)) across an 8-row bank statement (`eval/sample-statement.csv`) and a 3-page rental agreement (`eval/sample-agreement.txt`). Full per-question output is recorded in [`eval/EVAL_RESULTS.md`](eval/EVAL_RESULTS.md) and [`eval/results.json`](eval/results.json). These results reflect performance on this internal test set, not a general benchmark.

| Metric | Result |
|---|---|
| Internal evaluation set | **14 / 14 passed** |
| Numeric SQL questions | **8 / 8 passed** (0 validator rejections) |
| Grounded clause questions | **5 / 5 passed** (incl. mixed-phrasing regression E9 & ambiguous E14) |
| Unanswerable `"I don't know."` | **1 / 1 passed** (E13 refused to conflate early-termination penalty with late-payment fee) |

## Classifier Bug Found & Fixed

During Phase 2 live verification, the clause question:

> *"How much is the security deposit and when is it returned?"*

was misrouted to `NUMERIC` and failed with HTTP 422 (`"Numeric questions require a bank_statement document"`).

- **Root cause:** `KeywordQueryClassifier` matched `"how much"` in the numeric patterns, while `"security deposit"` / `"deposit"` (and similar contract nouns like `"lock-in"` and `"late fee"`) were absent from the clause patterns.
- **Fix:** Separated patterns into `CLAUSE_DOMAIN_PATTERNS`, `CLAUSE_PERMISSION_PATTERNS`, `NUMERIC_QUANTIFIER_PATTERNS`, and `NUMERIC_TRANSACTION_PATTERNS` so clause-domain nouns (`deposit`, `security deposit`, `penalty`, `notice`, `lease`, `terminate`, `lock-in`, `late fee`, `clause`, `agreement`, `landlord`, `tenant`, `obligation`) always take priority over generic numeric quantifiers (`how much`, `total`, `sum`, `average`, `count`, `how many`). Bare `rent` and bare `fee` were intentionally excluded to avoid hijacking bank-statement queries such as *"What was the average transaction amount excluding Rent?"*.
- **Verification:** Added regression and boundary unit tests in `KeywordQueryClassifierTest` (6/6 passing) and re-verified live on both E9 (`CLAUSE`, HTTP 200, `[Page 1]`) and numeric questions (E1–E8, 8/8 `NUMERIC`).

## Run Locally

### Requirements

- Java 17+, Maven 3.9+
- Node.js 20+ / npm
- Docker Compose
- `GEMINI_API_KEY` (or `ANTHROPIC_API_KEY` with `LLM_PROVIDER=anthropic`)

### 1. Start PostgreSQL

```powershell
docker compose up -d
```

Database listens on `localhost:55432` (database/user/password `clauseguard`, chosen to avoid collisions with local PostgreSQL services on 5432/5433). Local-only credentials — not for production.

### 2. Start the Spring Boot backend

```powershell
mvn spring-boot:run
```

Backend runs on `http://localhost:8080`. Environment overrides: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `QUERY_DB_URL`, `QUERY_DB_USERNAME`, `QUERY_DB_PASSWORD`, `LLM_PROVIDER` (`gemini` default | `anthropic`), `GEMINI_API_KEY`, `GEMINI_MODEL` (`gemini-3.5-flash-lite` default), `ANTHROPIC_API_KEY`, `ANTHROPIC_MODEL`.

### 3. Start the React frontend

```powershell
cd frontend
npm install
npm run dev
```

Open `http://localhost:5173`. Vite proxies `/documents/**` to `http://localhost:8080`.

## Tests

```powershell
# Backend unit + integration tests (requires docker compose up -d)
mvn test

# Frontend production build check
npm --prefix frontend run build

# Live 14-question evaluation suite (requires GEMINI_API_KEY and running PostgreSQL)
powershell -File eval\run_eval.ps1
```

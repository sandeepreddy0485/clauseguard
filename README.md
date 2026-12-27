# 🛡️ ClauseGuard — Grounded Financial & Legal Document Auditor

An AI-powered full-stack document auditing application built with **Java 17 / Spring Boot 3.4**, **PostgreSQL 16**, **React + Vite**, and **Google Gemini** (with **Anthropic Claude** support). ClauseGuard prevents hallucinated math and fabricated legal interpretations by routing every question strictly by intent and displaying verifiable proof — validated read-only SQL or exact `[Page N]` citations — on every answer.

🌐 **Live Demo:** [clauseguard-n0mr.onrender.com](https://clauseguard-n0mr.onrender.com)

---

## 📌 Project Overview

General-purpose document Q&A chatbots often guess numbers by approximating text or fabricate contract clauses when a document doesn't actually contain the answer. ClauseGuard solves both failure modes with a **Scoped Dual-Path Architecture**:

1. **Numeric / Financial Questions** never rely on LLM arithmetic. The LLM generates a single PostgreSQL `SELECT` query, which is AST-validated (`JSqlParser`), forced to scope strictly to `document_id = :documentId`, and executed through a **database-level SELECT-only role** (`clauseguard_query` with `SELECT` on `transactions` only).
2. **Clause / Legal Questions** never rely on general model knowledge. PostgreSQL full-text search (`tsvector` + `GIN` index) retrieves only the top 5 matching paragraphs from the selected document, passes them as untrusted quoted data, enforces mandatory `[Page N]` citations, and returns `"I don't know."` when the excerpts do not directly answer the question.

---

## 🎯 Objectives

- Prevent LLM math hallucinations by executing AST-validated SQL against typed financial records
- Enforce database-level least privilege via a dedicated read-only PostgreSQL role (`clauseguard_query`)
- Ground every contract/agreement answer in retrieved excerpts with verifiable `[Page N]` citations
- Decline unanswerable questions cleanly (`"I don't know."`) instead of guessing
- Scrub sensitive PII (phone numbers, account numbers, PAN, emails) before database persistence
- Support real-world multi-format uploads (`.csv`, `.pdf`, `.docx`, `.txt`)
- Package backend + React UI into a single containerized deployable unit for cloud hosting

---

## ✨ Key Features

### 📄 Multi-Format Document Ingestion & PII Scrubbing
- **Bank Statements (`.csv`, `.pdf`, `.docx`):**
  - Structurally parses CSVs (Commons CSV), Word tables/text (Apache POI), and multi-line PDF bank statements (Apache PDFBox) into typed `transactions` (`date`, `merchant`, `amount`, `category`, `balance`, `row_order`).
  - Automatically handles both unsigned expense CSVs (`amount > 0`) and signed bank statement PDFs (deriving `+` deposit / `-` withdrawal signs from running balance deltas).
- **Rental Agreements (`.txt`, `.pdf`, `.docx`):**
  - Extracts page-indexed text from PDFs, `.docx` documents, or plain text, splits into paragraphs (`clauses`), and indexes `tsv` (`tsvector`) via PostgreSQL trigger + `GIN` index.
- **PII Redaction (`PiiRedactor`):**
  - Redacts phone numbers, PANs, emails, and account numbers before storing merchant names, categories, filenames, or clause text — while preserving typed `BigDecimal` transaction amounts.

### 🔀 Scoped Dual-Path Query Engine
- **Intent Classifier (`KeywordQueryClassifier`):** Routes questions to `NUMERIC` or `CLAUSE`, prioritizing clause-domain vocabulary (`security deposit`, `penalty`, `notice`, `lease`, `lock-in`, `late fee`) over generic quantifiers (`how much`, `total`, `sum`).
- **SQL Validator (`SqlQueryValidator`):**
  - Rejects non-`SELECT` statements, semicolons, comments, DDL/DML/join/union/`OR` keywords, and non-allow-listed SQL functions via JSqlParser AST inspection.
  - Requires `document_id = :documentId` as a top-level `WHERE` conjunct bound as a JDBC parameter.
- **Read-Only Query Role (`clauseguard_query`):**
  - Flyway migration `V2` provisions a dedicated login role granted `SELECT` on `transactions` only (`documents` and `clauses` are denied).
- **Configurable LLM Provider (`LlmClient`):**
  - Clean two-method interface implemented by `GeminiLlmClient` (default: `gemini-3.5-flash-lite`) and `AnthropicLlmClient` (`LLM_PROVIDER=anthropic`).

### 🖥️ Verified Statement UI (React + Vite)
- **Split-Screen Workspace:** Document upload, library, and live searchable ledger/page viewer on the left; document-scoped interrogation on the right.
- **Official Certification Seal Stamps:**
  - `Verified SQL` — Displays the exact executed SQL query (copyable) and result rows.
  - `Cited Clause` — Displays inline clickable `Page N` badges that scroll to and highlight the specific cited clause in the left viewer.
  - `Ungrounded` — Calmly presents `"I don't know."` when excerpts lack direct evidence.
  - Distinct error states for SQL validator rejections (`400`), document-type mismatches (`422`), and provider unavailability (`502`/`503`).
- **Shared-Secret Access Gate (`X-Access-Key`):**
  - Protects `/documents/**` endpoints in production while leaving `GET /healthz` unauthenticated for platform health checks.

---

## 🏗️ System Architecture

```text
User Question + Document ID
           │
           ▼
   KeywordQueryClassifier
     ├──► NUMERIC ──► LlmClient (SQL) ──► SqlQueryValidator (JSqlParser AST)
     │                                              │
     │                                              ▼
     │                               clauseguard_query (SELECT-only role)
     │                                              │
     │                                              ▼
     │                               Verified SQL + Numeric Result
     │
     └──► CLAUSE  ──► PostgreSQL FTS (GIN tsvector, top 5 clauses, scoped)
                                                    │
                                                    ▼
                                     LlmClient (Untrusted Excerpts)
                                                    │
                                                    ▼
                         [Page N] Citation Verification or "I don't know."
```

---

## 🛠️ Tech Stack

**Backend**
- Java 17, Spring Boot 3.4.5 (Web, Data JPA, JDBC)
- Flyway Database Migrations (`V1`–`V3`)
- JSqlParser 4.9 (SQL AST Validation)
- Apache PDFBox 3.0.4, Apache POI 5.3.0 (`poi-ooxml`), Apache Commons CSV 1.12.0

**Database**
- PostgreSQL 16 (GIN full-text search + dedicated `clauseguard_query` read-only role)

**Frontend**
- React 18, Vite 6, Vanilla CSS (`Crisp Cool Slate & Cobalt` theme)
- `Source Serif 4`, `IBM Plex Sans`, `IBM Plex Mono`

**AI / LLM**
- Google Gemini API (`gemini-3.5-flash-lite` default via `GeminiLlmClient`)
- Anthropic Claude API (`AnthropicLlmClient`, selectable via `LLM_PROVIDER=anthropic`)

**Deployment & DevOps**
- Maven (`frontend-maven-plugin` single-JAR bundling)
- Multi-stage Docker (`maven:3.9.9-eclipse-temurin-17` → `eclipse-temurin:17-jre-alpine`)
- Render Blueprint (`render.yaml`) & Docker Compose

---

## 📁 Project Structure

```text
clauseguard/
├── src/
│   ├── main/
│   │   ├── java/com/clauseguard/
│   │   │   ├── api/            # Controllers, CORS, AccessKeyFilter, HealthController
│   │   │   ├── model/          # JPA entities (Document, FinancialTransaction, Clause)
│   │   │   ├── query/          # Classifier, LlmClient, Gemini/Anthropic, SqlQueryValidator, AskService
│   │   │   ├── repository/     # Spring Data JPA repositories
│   │   │   ├── service/        # Multi-format BankStatement & RentalAgreement ingestion
│   │   │   └── util/           # PiiRedactor, DocumentTextExtractor, UploadedFilename
│   │   └── resources/
│   │       ├── application.yml # Default (dev) and prod Spring profiles
│   │       └── db/migration/   # V1 schema, V2 read-only role, V3 balance & row_order
│   └── test/                   # Unit & PostgreSQL integration tests (27 tests)
├── frontend/
│   ├── src/
│   │   ├── components/         # DocumentPane, ChatPane, AuditMessage, RedactedText
│   │   ├── api.js              # Configurable API base URL + X-Access-Key header handling
│   │   ├── App.jsx             # Split-screen shell + passcode prompt
│   │   └── styles.css          # Crisp Cool Slate & Cobalt design system
│   ├── package.json
│   └── vite.config.js
├── eval/                       # 14-question internal evaluation suite & results
├── Dockerfile                  # Multi-stage build (Maven + Node frontend -> JRE Alpine)
├── render.yaml                 # Render Blueprint (Docker web service + free Postgres)
├── docker-compose.yml          # Local PostgreSQL 16 container (port 55432)
└── pom.xml                     # Bundles frontend/dist into target/classes/static
```

---

## 📊 Internal Evaluation Set Results (Live Gemini)

Evaluated live against `gemini-3.5-flash-lite` using a 14-question **internal evaluation set** ([`eval/test_set.json`](eval/test_set.json)) across an 8-row bank statement ([`eval/sample-statement.csv`](eval/sample-statement.csv)) and a 3-page rental agreement ([`eval/sample-agreement.txt`](eval/sample-agreement.txt)). Full per-question outputs are recorded in [`eval/EVAL_RESULTS.md`](eval/EVAL_RESULTS.md) and [`eval/results.json`](eval/results.json). These results reflect performance on this internal test set, not a general benchmark.

| Metric | Result |
|---|---|
| Internal evaluation set | **14 / 14 passed** |
| Numeric SQL questions | **8 / 8 passed** (0 validator rejections) |
| Grounded clause questions | **5 / 5 passed** (incl. mixed-phrasing regression E9 & ambiguous E14) |
| Unanswerable `"I don't know."` | **1 / 1 passed** (E13 refused to conflate early-termination penalty with late-payment fee) |

---

## 🐛 Classifier Bug Found & Fixed

During Phase 2 live verification, the clause question:

> *"How much is the security deposit and when is it returned?"*

was misrouted to `NUMERIC` and failed with `HTTP 422` (`"Numeric questions require a bank_statement document"`).

- **Root cause:** `KeywordQueryClassifier` matched `"how much"` in the numeric patterns, while `"security deposit"` / `"lock-in"` / `"late fee"` were absent from the clause patterns.
- **Fix:** Split patterns into `CLAUSE_DOMAIN_PATTERNS`, `CLAUSE_PERMISSION_PATTERNS`, `NUMERIC_QUANTIFIER_PATTERNS`, and `NUMERIC_TRANSACTION_PATTERNS` so clause-domain nouns (`security deposit`, `penalty`, `notice`, `lease`, `terminate`, `lock-in`, `late fee`, `clause`, `agreement`, `landlord`, `tenant`, `obligation`) always take priority over generic numeric quantifiers (`how much`, `total`, `sum`, `average`, `count`, `how many`). Bare `deposit`, `rent`, and `fee` were intentionally excluded so bank-statement queries like *"calculate total Deposit amount"* and *"What was the average transaction amount excluding Rent?"* stay on the `NUMERIC` route.
- **Verification:** Covered by `KeywordQueryClassifierTest` (6/6 passing) and re-verified live on both E9 (`CLAUSE`, `[Page 1]`) and numeric queries (`E1`–`E8`).

---

## 🚀 Getting Started (Local Development)

### Prerequisites
- Java 17+ and Maven 3.9+
- Node.js 20+ and npm (or let `frontend-maven-plugin` install Node automatically during `mvn package`)
- Docker Desktop / Docker Compose
- `GEMINI_API_KEY` (or `ANTHROPIC_API_KEY` with `LLM_PROVIDER=anthropic`)

### 1. Clone the Repository
```powershell
git clone https://github.com/sandeepreddy0485/clauseguard.git
cd clauseguard
```

### 2. Start PostgreSQL
```powershell
docker compose up -d
```
PostgreSQL listens on `localhost:55432` (local dev credentials `clauseguard`/`clauseguard`, avoiding collisions with 5432/5433).

### 3. Start the Backend
```powershell
mvn spring-boot:run
```
Backend starts on `http://localhost:8080`.

### 4. Start the Frontend (Dev Mode)
```powershell
cd frontend
npm install
npm run dev
```
Open `http://localhost:5173`. Vite proxies `/documents/**` to `http://localhost:8080`.

---

## 🐳 Single-JAR & Docker Build

Build a single self-contained JAR (with the React UI compiled into `static/`):
```powershell
mvn -DskipTests package
java -jar target/clauseguard-0.1.0-SNAPSHOT.jar
```

Or build and run via Docker:
```powershell
docker build -t clauseguard:local .
docker run -p 8080:8080 -e PORT=8080 ... clauseguard:local
```

---

## ☁️ Cloud Deployment (Render)

ClauseGuard includes [`render.yaml`](render.yaml) and [`Dockerfile`](Dockerfile) for single-service deployment on Render alongside managed PostgreSQL.

Required environment variables in `prod` profile (`SPRING_PROFILES_ACTIVE=prod`):

| Variable | Purpose |
|---|---|
| `SPRING_PROFILES_ACTIVE` | `prod` (enforces strict env var requirements with no weak defaults) |
| `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD` | Linked automatically via `fromDatabase` in `render.yaml` (or supply `DB_URL`) |
| `QUERY_DB_PASSWORD` | Password for the `clauseguard_query` read-only role created by Flyway `V2` |
| `GEMINI_API_KEY` | Google Gemini API key |
| `CLAUSEGUARD_ACCESS_KEY` | Shared passcode required via `X-Access-Key` on `/documents/**` |

Health check endpoint: `GET /healthz` → `HTTP 200` `{"status":"ok"}` (excluded from `AccessKeyFilter`).

---

## 🧪 Running Tests

```powershell
# Backend unit + PostgreSQL integration tests (requires docker compose up -d)
mvn test

# Frontend production build check
npm --prefix frontend run build

# Live 14-question evaluation suite (requires GEMINI_API_KEY and running PostgreSQL)
powershell -File eval\run_eval.ps1
```

---

## 👨‍💻 Developer

**Sandeep Reddy Yaramala**
GitHub: [@sandeepreddy0485](https://github.com/sandeepreddy0485)

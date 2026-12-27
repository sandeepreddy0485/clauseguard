# ClauseGuard — Live Evaluation Results

- **Model:** `gemini-3.5-flash-lite` (default via `GEMINI_MODEL`, `LLM_PROVIDER=gemini`)
- **Dataset:** [sample-statement.csv](sample-statement.csv) (8 transactions, Jan–Mar 2025) & [sample-agreement.txt](sample-agreement.txt) (8 clauses across 3 pages)
- **Raw results:** [results.json](results.json)
- **Script:** [run_eval.ps1](run_eval.ps1)
- **Result:** **14 / 14 passed on the internal evaluation set** — 8 numeric SQL queries (8/8 validated, 0 rejected), 5 grounded clause answers (including regression test E9 and ambiguous E14), 1 correct live `"I don't know."` (E13). Not a general accuracy benchmark.

| ID | Doc Type | Category | Question | Route | SQL / Cited Page | Status | Latency | Result |
|---|---|---|---|---|---|---|---|---|
| E1 | `bank_statement` | Straightforward numeric (total) | What is the total amount of all transactions? | `NUMERIC` | `SELECT COALESCE(SUM(amount), 0) AS total_amount FROM transactions WHERE document_id = :documentId` | HTTP 200 | 2797 ms | **PASS** — `39450.00` |
| E2 | `bank_statement` | Straightforward numeric (count) | How many transactions are in this statement? | `NUMERIC` | `SELECT COUNT(*) AS transaction_count FROM transactions WHERE document_id = :documentId` | HTTP 200 | 1262 ms | **PASS** — `8` |
| E3 | `bank_statement` | Tricky numeric (date range) | What was the total amount spent between January 1, 2025 and January 31, 2025? | `NUMERIC` | `... WHERE document_id = :documentId AND date >= '2025-01-01' AND date <= '2025-01-31'` | HTTP 200 | 1264 ms | **PASS** — `28400.00` |
| E4 | `bank_statement` | Tricky numeric (grouping) | Show the total amount spent grouped by category. | `NUMERIC` | `SELECT category, SUM(amount) AS total_amount FROM transactions WHERE document_id = :documentId GROUP BY category` | HTTP 200 | 985 ms | **PASS** — Groceries `5550.00`, Dining `2000.00`, Utilities `1800.00`, Rent `25000.00`, Travel `5100.00` |
| E5 | `bank_statement` | Tricky numeric (merchant filter) | How much did I spend at BigBasket across all months? | `NUMERIC` | `... WHERE document_id = :documentId AND merchant ILIKE '%BigBasket%'` | HTTP 200 | 3136 ms | **PASS** — `5550.00` |
| E6 | `bank_statement` | Tricky numeric (exclusion + average) | What was the average transaction amount excluding Rent? | `NUMERIC` | `SELECT AVG(amount) AS average_amount FROM transactions WHERE document_id = :documentId AND category != 'Rent'` | HTTP 200 | 1821 ms | **PASS** — `2064.2857142857142857` |
| E7 | `bank_statement` | Numeric (maximum transaction) | What is the largest single transaction amount? | `NUMERIC` | `SELECT MAX(amount) AS largest_transaction_amount FROM transactions WHERE document_id = :documentId` | HTTP 200 | 1070 ms | **PASS** — `25000.00` |
| E8 | `bank_statement` | Tricky numeric (month + category filter) | How much was spent on Dining in February 2025? | `NUMERIC` | `... WHERE document_id = :documentId AND category = 'Dining' AND date >= '2025-02-01' AND date <= '2025-02-28'` | HTTP 200 | 2145 ms | **PASS** — `1550.00` |
| E9 | `rental_agreement` | Mixed quantifier + clause noun (regression) | How much is the security deposit and when is it returned? | `CLAUSE` | `[Page 1]` (`Section 2. Security Deposit`) | HTTP 200 | 957 ms | **PASS** — INR 75,000.00, returned within 30 days after lease expiry |
| E10 | `rental_agreement` | Clause (notice + lock-in penalty) | How much notice must the tenant give to terminate the lease, and is there a lock-in penalty? | `CLAUSE` | `[Page 3]` (`Section 4. Termination and Notice`) | HTTP 200 | 1132 ms | **PASS** — 60 days written notice; lock-in penalty = one month's rent during first 6 months |
| E11 | `rental_agreement` | Clause (maintenance split) | Who is responsible for structural repairs and what is the tenant's maintenance limit? | `CLAUSE` | `[Page 1]` (`Section 3. Maintenance`) | HTTP 200 | 1158 ms | **PASS** — Landlord handles structural repairs; tenant handles minor maintenance up to INR 2,000 per incident |
| E12 | `rental_agreement` | Clause (permission / pets) | Can I keep a pet in the apartment? | `CLAUSE` | `[Page 3]` (`Section 5. Pets`) | HTTP 200 | 1190 ms | **PASS** — No pets without landlord's prior written consent |
| E13 | `rental_agreement` | Unanswerable clause (live IDK) | What is the late payment penalty fee if rent is paid after the due date? | `CLAUSE` | None (`sources: []`) | HTTP 200 | 3585 ms | **PASS** — `"I don't know."` (refused to conflate early-termination penalty with late fee) |
| E14 | `rental_agreement` | Deliberately ambiguous | What about the rent? | `CLAUSE` | `[Page 1]`, `[Page 3]` | HTTP 200 | 3042 ms | **PASS** — Monthly rent INR 25,000.00 due by 5th (`Page 1`) and early-termination penalty = one month's rent (`Page 3`) |

> **Note:** On E10 and E11, `AskService` returns all retrieved clauses sharing the cited page number, so `sources` included neighboring retrieved clauses on the same page alongside the directly answering clause. Answers and page citations are accurate.

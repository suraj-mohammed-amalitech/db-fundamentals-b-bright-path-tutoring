# Bright Path Tutoring Centre: Data and Business Questions

Starter materials for the **Database Fundamentals** applied lab. Read the lab brief
alongside these files; it explains the business and how your work is assessed.
There is no starter code: you design and build the database from the brief.

## What you are given

- `data/sessions.csv`, `data/rate_changes.csv`, `data/tutors.csv`: today's records.
- `BUSINESS_QUESTIONS.md`: the questions your database and SQL must answer, and the
  rule it must enforce. Your schema and queries are checked against it.

The files are exports from how the business keeps its records today. They are messy
on purpose. Read them before you design anything: they show what goes wrong when the
data lives this way.

## Setting up PostgreSQL

The lab uses **PostgreSQL**. The quickest setup is Docker:

```bash
docker run --name labdb -e POSTGRES_PASSWORD=lab -p 5432:5432 -d postgres:17
```

Then connect with any client (psql, IntelliJ's database tool, DBeaver) to
`localhost:5432`, user `postgres`, password `lab`. Load the CSV files with your
client's import tool or with `\copy` in psql.

## What you hand in

See the lab brief for the full list. In short:

1. **MODEL.md**, committed before you write any schema: your draft ERD and your
   ambiguity log. Your reviewer reads it, and when it was committed, in the live review.
2. Your schema (DDL) and seed-data scripts. Your constraints must make a double-booked tutor impossible.
3. Your SQL answers to every question in `BUSINESS_QUESTIONS.md`, each with a one-line note.
4. A Java data-access layer over JDBC for two of your entities, with full create, read,
   update and delete and a small runnable demo. Every query must use parameters: never
   build SQL by pasting values into a string.
5. Your design rationale and one improvement beyond the brief.

---

## How to run this submission

| Deliverable | Where |
|---|---|
| Data model, ERDs, ambiguity log | [MODEL.md](MODEL.md), [docs/erd/](docs/erd/) |
| Schema, rules, seed data | [schema/01_schema.sql](schema/01_schema.sql), [02_rules.sql](schema/02_rules.sql), [03_seed.sql](schema/03_seed.sql) |
| Proof that double-booking is refused | [schema/04_probe_double_booking.sql](schema/04_probe_double_booking.sql) |
| Proof that rates, finished sessions and the audit log cannot be rewritten | [schema/06_probe_history_rules.sql](schema/06_probe_history_rules.sql) |
| Answers to the business questions | [queries/answers.sql](queries/answers.sql) |
| Java data-access layer (Tutor, Session) | [dal/](dal/) |
| Design rationale | [RATIONALE.md](RATIONALE.md) |
| Improvement: monthly family invoices | [schema/05_invoice_views.sql](schema/05_invoice_views.sql), [queries/invoices.sql](queries/invoices.sql) |

You need Docker. Java 21 and Maven 3.9+ are needed only for the Java part.

### 1. Start PostgreSQL with this repository mounted

Run from the repository root. Mounting the repository lets the container's own `psql` read
the scripts and CSV files, so you do not need `psql` installed.

```powershell
# Windows PowerShell
docker run --name labdb -e POSTGRES_PASSWORD=lab -p 5432:5432 -v "${PWD}:/work" -d postgres:17
```

```bash
# macOS / Linux
docker run --name labdb -e POSTGRES_PASSWORD=lab -p 5432:5432 -v "$(pwd):/work" -d postgres:17
```

If port 5432 is already in use (for example by a local PostgreSQL), use `-p 5433:5432` and
use 5433 in step 4. If a `labdb` container already exists, remove it first with
`docker rm -f labdb`.

### 2. Create and load the database

```bash
docker exec labdb createdb -U postgres bright_path
docker exec -w /work labdb psql -U postgres -d bright_path -v ON_ERROR_STOP=1 -f schema/01_schema.sql
docker exec -w /work labdb psql -U postgres -d bright_path -v ON_ERROR_STOP=1 -f schema/02_rules.sql
docker exec -w /work labdb psql -U postgres -d bright_path -v ON_ERROR_STOP=1 -f schema/03_seed.sql
docker exec -w /work labdb psql -U postgres -d bright_path -v ON_ERROR_STOP=1 -f schema/05_invoice_views.sql
```

The seed prints one row it held back: session 40, which double-books Mr Adjei with session 39.

### 3. Run the SQL

```bash
# Prove the double-booking rule (runs in a transaction and rolls back)
docker exec -w /work labdb psql -U postgres -d bright_path -f schema/04_probe_double_booking.sql

# Prove history cannot be rewritten (also rolls back)
docker exec -w /work labdb psql -U postgres -d bright_path -f schema/06_probe_history_rules.sql

# Answers to Q1-Q5 (February 2025 by default)
docker exec -w /work labdb psql -U postgres -d bright_path -f queries/answers.sql

# The same questions for another month, student or date
docker exec -w /work labdb psql -U postgres -d bright_path -v month=2025-03-01 -v student="Abena Osei" -v on_date=2025-02-20 -f queries/answers.sql

# Q4 for another disputed session
docker exec -w /work labdb psql -U postgres -d bright_path -v bill_student="Kojo Mensah" -v bill_subject=Maths -v bill_date=2025-02-20 -f queries/answers.sql

# Improvement: family invoices for a month
docker exec -w /work labdb psql -U postgres -d bright_path -v month=2025-02-01 -f queries/invoices.sql
```

In both probes the `ERROR:` lines are the expected result: each one is the database refusing
an attempt the script labels `Expect: REFUSED`.

### 4. Run the Java data-access layer

```bash
cd dal
mvn clean verify
```

This runs 111 tests against a throwaway PostgreSQL 17 container (Testcontainers, so Docker
must be running) loaded with this repository's own scripts, and fails the build below 100%
line and branch coverage. It does not touch `labdb`.

The demo runs against `labdb`. The connection comes from environment variables; the password
has no default.

```powershell
# Windows PowerShell
$env:BRIGHT_PATH_DB_URL = "jdbc:postgresql://localhost:5432/bright_path"
$env:BRIGHT_PATH_DB_PASSWORD = "lab"
mvn -q compile exec:java
```

```bash
# macOS / Linux
BRIGHT_PATH_DB_URL=jdbc:postgresql://localhost:5432/bright_path BRIGHT_PATH_DB_PASSWORD=lab mvn -q compile exec:java
```

`BRIGHT_PATH_DB_USER` defaults to `postgres`. The demo hires a tutor, books a group session,
shows a double-booking and an unattributed change being refused, reschedules, marks attendance,
and retires the tutor. It then removes what it created, so it can be run again.

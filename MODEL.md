# MODEL.md — Data Model and Ambiguity Log

> Written before any schema, from the brief, `BUSINESS_QUESTIONS.md` and
> the three CSV exports in `data/`. It contains the conceptual ERD, the
> logical ERD, the business rules and how the schema will enforce them, and
> every ambiguity with the decision taken and why.

---

## 0. What the sample data shows

Before modelling, I read the three exports line by line. They show the
problems the brief describes, and a few it does not mention:

| # | Finding | Where | Why it matters for the model |
|---|---------|-------|------------------------------|
| 1 | **A tutor is double-booked.** Mr Adjei has Adwoa Frimpong *and* Kojo Mensah at 2025-02-25 13:00, both marked COMPLETED. It is the only clash in the data. | `sessions.csv` rows 39, 40 | The rule "never double-book a tutor" must be enforced by the database, and the seed data must resolve this clash. |
| 2 | **The rate column is wrong for the past.** It always shows today's rate. Kojo Mensah was 60 GHS and Abena Osei 50 GHS until 2025-02-15, but their early-February rows show 70 and 60. | `sessions.csv`, `rate_changes.csv` | A rate must be a timeline per student, not a number on the session. |
| 3 | **Reschedules are linked by a timestamp, not an identity.** Abena's Science session is three rows (36 → 37 → 38) joined only by `rescheduled_from` text. | `sessions.csv` rows 36–38 | The link must be a real key so the chain can always be walked. |
| 4 | **Tutors teach subjects they are not listed for**: 18 sessions. Mr Adjei teaches English and French (7), Ms Bonsu teaches Science (3), Mr Tetteh teaches English and French (8). Ms Owusu is listed but has no sessions. | `tutors.csv` vs `sessions.csv` | The tutor's subject list cannot be used to reject historical sessions. |
| 5 | **Family details repeat on every row**, and one copy has drifted: Fiifi Tetteh's guardian email appears once as `TETTEH.G@example.com`. | `sessions.csv` row 41 | Guardian is its own entity; email must be stored one way only. |
| 6 | **"Mr Tetteh" is both a tutor and a guardian.** | `tutors.csv`, `sessions.csv` | People need surrogate keys; names cannot identify them. |
| 7 | **Progress notes are copy-pasted** (e.g. "Fractions now solid" on English sessions) and blank on about half the rows. | `sessions.csv` | Notes are free-form and unreliable: keep them away from billing data. |
| 8 | **Selorm Agbeko missed four February sessions** (2 cancelled, 2 no-show). Nobody else misses more than one. | `sessions.csv` | Expected answer for Q3; also shows attendance must be per student. |
| 9 | **Every session is 60 minutes**, on the hour. | `sessions.csv` | Duration is still stored per session, so longer sessions need no change. |

---

## 1. Conceptual ERD

The business in one picture: guardians pay for students; a session is one
tutor teaching one subject in one time slot to one or more students; a
session can replace an earlier booking (a reschedule); a student's rate
changes over time; and staff are recorded against every change.

```mermaid
erDiagram
    GUARDIAN ||--o{ STUDENT : "pays for"
    STUDENT }o--o{ SESSION : "attends"
    TUTOR ||--o{ SESSION : "delivers"
    SUBJECT ||--o{ SESSION : "is taught in"
    TUTOR }o--o{ SUBJECT : "is listed to teach"
    SESSION |o--o| SESSION : "replaces (reschedule)"
    STUDENT ||--o{ STUDENT_RATE : "is charged at (over time)"
    SESSION ||--o{ SESSION_NOTE : "is described by"
    TUTOR ||--o{ SESSION_NOTE : "writes"
    STAFF ||--o{ STUDENT_RATE : "sets"
    STAFF ||--o{ SESSION : "books"
    STAFF ||--o{ AUDIT_LOG : "is recorded in"
```

### Key modelling decisions

- **A session is a tutor's time slot, not a tutor–student pair.** Students
  join a session through a participant link. A one-to-one session has one
  participant; a group session has several. The coming group sessions need
  no new table and no new column.
- **Attendance belongs to each student, not to the session.** In a group
  session one student can miss a class the others attend. The session has
  a status (did the slot happen?); each participant has an attendance
  (did this student come?). Billing and the attendance watchlist read the
  participant's attendance.
- **A reschedule is a new booking that replaces the old one.** The old
  booking is kept, marked RESCHEDULED, so the full history can be shown
  to a parent who disputes it.
- **A rate is a timeline.** Each change is a new entry with the date it
  takes effect. The rate for any session is looked up from the timeline
  on the session's date, so it is never stored twice and never lost.
- **Every change is attributed.** Staff are real records, and every change
  to sessions, participants and rates is written to an audit log with who
  and when.

---

## 2. Logical ERD

Tables, attributes, keys (PK / FK / UK) and cardinalities, named as they
will be in the PostgreSQL schema. Exact sizes, defaults and constraints
come in the physical schema. Source file:
`docs/erd/logical.mmd` (and `docs/erd/logical.dbml` for dbdiagram.io).

```mermaid
erDiagram
    guardian {
        int guardian_id PK
        varchar full_name
        varchar phone
        varchar email UK
    }

    student {
        int student_id PK
        int guardian_id FK
        varchar full_name
    }

    student_rate {
        int student_id PK, FK
        date effective_from PK
        numeric rate_ghs
        int changed_by FK
        timestamptz changed_at
    }

    tutor {
        int tutor_id PK
        varchar full_name
        boolean active
    }

    subject {
        int subject_id PK
        varchar name UK
    }

    tutor_subject {
        int tutor_id PK, FK
        int subject_id PK, FK
    }

    session {
        int session_id PK
        int tutor_id FK
        int subject_id FK
        timestamp scheduled_for
        int duration_min
        varchar status
        int supersedes_session_id FK, UK
        int created_by FK
        timestamptz created_at
    }

    session_participant {
        int session_id PK, FK
        int student_id PK, FK
        varchar attendance
    }

    session_note {
        int note_id PK
        int session_id FK
        int author_tutor_id FK
        jsonb content
        timestamptz created_at
    }

    staff {
        int staff_id PK
        varchar full_name
        varchar role
        boolean active
    }

    audit_log {
        int audit_id PK
        varchar entity
        int entity_id
        varchar action
        jsonb old_values
        jsonb new_values
        int changed_by FK
        timestamptz changed_at
    }

    guardian ||--o{ student : "guardian_id"
    student ||--o{ student_rate : "student_id"
    staff ||--o{ student_rate : "changed_by"
    tutor ||--o{ tutor_subject : "tutor_id"
    subject ||--o{ tutor_subject : "subject_id"
    tutor ||--o{ session : "tutor_id"
    subject ||--o{ session : "subject_id"
    session |o--o| session : "supersedes_session_id"
    staff ||--o{ session : "created_by"
    session ||--|{ session_participant : "session_id"
    student ||--o{ session_participant : "student_id"
    session ||--o{ session_note : "session_id"
    tutor |o--o{ session_note : "author_tutor_id"
    staff ||--o{ audit_log : "changed_by"
```

**Allowed values and notes**
- `session.status`: SCHEDULED, COMPLETED, CANCELLED, NO_SHOW, RESCHEDULED (the slot).
- `session_participant.attendance`: BOOKED, ATTENDED, NO_SHOW, CANCELLED, RESCHEDULED (each student).
- `session.supersedes_session_id`: empty unless the session is a reschedule; unique, so a booking is replaced at most once.
- `guardian.email`: stored lowercase.
- `audit_log.entity` / `entity_id`: the table and row that changed (no FK, because it can point at any table); `action` is INSERT, UPDATE or DELETE.

### Why this is in third normal form

- Guardian details exist once, in GUARDIAN, instead of on every session.
- No session stores a rate: the rate depends on the student and the date,
  so it lives only in STUDENT_RATE.
- `attendance` depends on the whole key of SESSION_PARTICIPANT (this
  student in this session), not on either part alone.
- Tutor and subject names exist once; the tutor–subject many-to-many is
  its own table.
- AUDIT_LOG deliberately copies row values at the time of change. That is
  the purpose of an audit log, not redundancy: it must show what a row
  looked like even after the row changes.

---

## 3. Business rules, and how the schema will enforce them

Each rule will be enforced by the database itself, so no application can
forget it.

| # | Rule | Planned enforcement |
|---|------|---------------------|
| 1 | **A tutor can never be in two active sessions at overlapping times.** Cancelled and rescheduled sessions free the slot; scheduled, completed and no-show sessions hold it. | Exclusion constraint on SESSION over (tutor, time range), limited to active statuses. Overlap, not just equal start times, so a 90-minute session cannot clash with a 60-minute one. |
| 2 | A student has exactly one rate on any date. | Primary key (student, effective_from): each rate runs until the next one, so there can be no gaps and no overlaps. |
| 3 | Rates are never edited or removed; a change is a new entry, and it cannot reach back over a session already billed. | Triggers that refuse UPDATE, DELETE and TRUNCATE on STUDENT_RATE, and a new rate starting on or before the student's last billed session. |
| 4 | A session's time, tutor and subject are never edited in place; moving it is a reschedule. | Trigger that refuses changes to those columns. |
| 5 | Only a SCHEDULED session can be rescheduled, with the same tutor and subject, to a different time; a booking is replaced at most once. | Trigger on insert of a reschedule; UNIQUE on `supersedes_session_id`. |
| 6 | Every change to sessions, participants and rates records who made it and when; a change with no named staff member is refused. | Audit triggers reading the acting staff member from the connection. |
| 7 | One family, one guardian record. | Email stored lowercase (CHECK) and UNIQUE. |
| 8 | Statuses and attendance values come from a fixed list. | CHECK constraints. |
| 9 | A session's outcome is final: only a SCHEDULED session can change status. | Trigger on status changes. |
| 10 | Only an active tutor can be booked. | Trigger on insert into SESSION. |
| 11 | A student is only booked on a date their rate covers, so every attended session can be billed. | Trigger on insert into SESSION_PARTICIPANT. |
| 12 | Every session has at least one student. | Constraint trigger checked at commit. |

Rules 9 to 12 were added after the schema was built, when a review tried to break the first eight. The audit log is also protected from TRUNCATE, which skips row triggers.

### Referential actions (what happens on delete)

| Relationship | Action | Business reason |
|---|---|---|
| Student → Guardian | RESTRICT | A family with students cannot be deleted; its billing history depends on it. |
| Participant → Student | RESTRICT | A student with session history is billing evidence. |
| Participant → Session | CASCADE | A participant row only means something as part of its session. |
| Session → Tutor / Subject | RESTRICT | History must outlive people and subjects; tutors are made inactive, not deleted. |
| Session → Session (reschedule) | RESTRICT | A booking that another booking replaced cannot vanish from the chain. |
| Note → Session | CASCADE | A note only describes its session. |
| Rate → Student | RESTRICT | Rates are never deleted (rule 3), so a student with a rate timeline is kept. Students who leave simply stop being booked. |
| *anything* → Staff (who changed it) | RESTRICT | Staff who leave are made inactive, not deleted, so every change keeps a named author (rule 6), and rate rows are never updated (rule 3). |

---

## 4. Ambiguity log

Everything the brief or the data left unclear, the decision, and why.

| # | Ambiguity | Decision | Why |
|---|-----------|----------|-----|
| 1 | One guardian per student, or per family? | GUARDIAN is its own entity; each student has exactly one guardian; several students may share one. | Bills go to the family. A second guardian per student, if ever needed, is an extra link table, not a rebuild. |
| 2 | The tutor list contradicts the sessions (finding 4). Enforce it? | **No.** TUTOR_SUBJECT holds the list exactly as given and is treated as a planning list, not a rule on sessions. | Enforcing it would reject 18 sessions that really happened. The mismatch is reported, not hidden. |
| 3 | How is a reschedule linked? (finding 3) | A new SESSION row with `supersedes_session_id` pointing to the booking it replaces; the old row becomes RESCHEDULED and keeps its time. | Timestamps can collide; keys cannot. The chain can always be walked back, and old bookings are never overwritten. |
| 4 | Which bookings can be rescheduled, and to when? | Only SCHEDULED ones; same tutor and subject; any different time, earlier or later; each booking replaced at most once. | A completed, cancelled or no-show session is history. A change of tutor or subject is a cancellation plus a new booking. |
| 5 | Which rate applies to a session? (finding 2) | The student's rate **on the day the session took place**, looked up from the timeline. | This is what Q2 asks for, and it means a past bill can always be explained. |
| 6 | A rescheduled session crosses a rate change. Which rate? | The rate on the day it actually took place. Earlier bookings in the chain bill nothing. | Abena's Science session was booked for 12 Feb (rate 50) but took place on 19 Feb (rate 60): she is billed 60, once. |
| 7 | What rate did students have before February? | Each student's earliest known rate is taken as effective from 2025-01-01; the two changes on 2025-02-15 come from `rate_changes.csv`. | The exports only show current rates; this is the smallest assumption that explains every February bill. |
| 8 | "Last month" depends on today's date. | Today is 2025-02-28, so last month is February 2025. Queries take the month as a parameter. | Fixed by `BUSINESS_QUESTIONS.md`; parameters mean nothing breaks in March. |
| 9 | Session status vs a student's attendance. | Two separate fields. Session status: SCHEDULED, COMPLETED, CANCELLED, NO_SHOW, RESCHEDULED. Participant attendance: BOOKED, ATTENDED, NO_SHOW, CANCELLED, RESCHEDULED. A status change carries through to the students unless a student's own attendance says otherwise. | With one student they always agree; with a group they can differ. |
| 10 | Which sessions block a tutor's time? | Scheduled, completed and no-show sessions block it; cancelled and rescheduled ones free it. | A no-show still took the tutor's hour; a cancelled slot should be bookable again. |
| 11 | What counts as "slipping on attendance"? | Two or more sessions in the month where **the student's own attendance** is CANCELLED or NO_SHOW. Rescheduled sessions do not count. | The question defines it as cancelled or missed. A reschedule moves a session; the student still attends it. |
| 12 | Is a student who misses a session billed? | No. Only ATTENDED students in a COMPLETED session are billed. | The questions count revenue from completed sessions. A no-show fee would be a new rule for the manager to decide. |
| 13 | Group sessions are coming. How much has to change? | Nothing: a group session is one SESSION row with several SESSION_PARTICIPANT rows. | Attendance, billing, the double-booking rule and the audit already work per session or per student. |
| 14 | The export double-books Mr Adjei (finding 1). Which record is true? | Load session 39 (lower id, so booked first); hold session 40 back for the manager to confirm with the tutor. | One tutor cannot teach two one-to-one sessions in the same hour, and inventing another time would falsify history. Cost, stated: until it is resolved, Kojo's 70 GHS for that hour is not in February's figures. |
| 15 | Who is "who changed it"? The rate log only says "Centre manager". | A STAFF table; every change is linked to a staff record, and a change with no named staff member is refused. | "Who" must be a real reference, or the audit is only as good as the typing. |
| 16 | The exports do not say who booked each session, or when. | Imported history is recorded as made by a "System Import" staff record at load time. | Inventing a person or a time would make the audit trail untrue. Everything booked from now on records the real person and time. |
| 17 | Is "Mr Tetteh" the tutor the same person as Fiifi's guardian? (finding 6) | Treated as two different people. | Nothing says they are the same; joining them would create a false link. |
| 18 | One guardian email appears in uppercase (finding 5). | Emails are stored lowercase and must be unique. | Emails are case-insensitive; the uppercase row is the same family, not a second one. |
| 19 | Do progress notes belong in the database? (finding 7) | A separate SESSION_NOTE table in PostgreSQL with a JSON content column; not a column on SESSION, and not a separate document store for now. | Keeps free-form text off the billing table while keeping notes tied to their session. Full reasoning will be in the design rationale. |
| 20 | Durations are always 60 minutes (finding 9). | Store `duration_min` per session and base the clash check on it. | Hard-coding 60 would turn every 90-minute session into a schema change. |

---

## 5. How the model answers each business question

| Question | How |
|---|---|
| **Q1** Completed sessions per tutor in February, including tutors with none | All tutors, LEFT JOIN sessions that are COMPLETED in February. Ms Owusu appears with 0. |
| **Q2** Revenue by subject at the rate on the day | Completed February sessions → participants who ATTENDED → each student's rate on the session date × hours. |
| **Q3** Students with 2+ cancelled or no-show sessions | Participants whose own attendance is CANCELLED or NO_SHOW in February, grouped by student, at least 2. Expected: Selorm Agbeko (4). |
| **Q4** Full history of Abena's Science session on 2025-02-19 | Find the completed session by student, subject and date, then walk `supersedes_session_id` back through every earlier booking (19 Feb ← 13 Feb ← 12 Feb), with who booked each one, plus the audit log. Rate charged: 60 GHS. |
| **Q5** A student's rate on a date | The rate entry with the latest `effective_from` on or before that date. Kojo Mensah on 2025-02-10: 60 GHS. |

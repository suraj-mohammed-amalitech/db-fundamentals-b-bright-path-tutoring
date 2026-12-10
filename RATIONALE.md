# Design rationale

Why the Bright Path database is shaped the way it is. The decisions themselves are logged in
[MODEL.md](MODEL.md) (section 4); this document explains the reasoning behind the three
questions the brief asks about, the choices that make the rules hold, and one improvement
beyond the brief.

---

## 1. Normalization: from one export to third normal form

`sessions.csv` is one wide row per session. It mixes five different things, and each one
repeats or drifts:

| Problem in the export | Normal form it breaks | Where it lives now |
|---|---|---|
| Guardian name, phone and email are repeated on all 41 rows for only 7 families, and one copy has already drifted (`TETTEH.G@example.com`, row 41). | 3NF: guardian details depend on the guardian, not on the session. | `guardian`, once per family. Email is stored lowercase and is UNIQUE, so the drift cannot happen again. |
| The student's rate is copied onto every session, and it shows today's rate, not the rate on the day (Kojo's early-February rows say 70; he paid 60). | 3NF: the rate depends on the student **and the date**, not on the session. | `student_rate`, a timeline keyed by (student, effective_from). The rate for a session is looked up, never stored on it. |
| `tutors.csv` packs several subjects into one cell (`Maths; Science`). | 1NF: a cell holds a list. | `tutor_subject`, one row per tutor and subject. |
| A reschedule is linked to the old booking by a time written as text (`rescheduled_from`). | Not a normal-form issue, but a missing key: times can collide, text can be mistyped. | `session.supersedes_session_id`, a real foreign key. |
| Attendance is one value per session row. | Fine for one student, wrong as soon as a session has two (see section 2). | `session_participant.attendance`, per student. |

The result is in third normal form: every non-key column depends on the key, the whole key
and nothing but the key.

- `student.full_name` depends on `student_id`; the guardian's details are reached through
  `guardian_id`.
- `session_participant.attendance` depends on the whole key (this student **in** this session),
  not on the session alone or the student alone.
- `student_rate.rate_ghs` depends on the whole key (this student **from** this date).
- Tutor and subject names each exist once.

Two places look like repetition but are deliberate:

- **`audit_log` copies row values** (`old_values`, `new_values`). That is its purpose: it
  must show what a row looked like at the time, even after the row has changed. Copying is
  what makes it evidence.
- **Imported sessions keep the ids from `sessions.csv`**, so any row can be traced back to the
  export a parent or the manager is holding.

The seed script ([schema/03_seed.sql](schema/03_seed.sql)) shows the normalization step by step:
it loads each CSV unchanged with `\copy` into a staging table, then splits it with
`INSERT ... SELECT` (one guardian per lowercase email, subjects split on `;`, the reschedule chain
linked by key, the opening rates taken from `rate_changes.csv`).

---

## 2. Group sessions without a rebuild

The brief says group sessions are coming. The model was shaped for them from the start, so
they need no new table, no new column and no migration.

**A session is a tutor's time slot, not a tutor–student pair.** Students join it through
`session_participant`. A one-to-one session has one participant row; a group session has
several. That is the only difference.

What already works per student, unchanged:

| Concern | Why a group session needs nothing new |
|---|---|
| **Double-booking** | The exclusion constraint is on the *tutor's* time range in `session`. One group session is one row, so it occupies the tutor once, however many students attend. |
| **Attendance** | Each participant has their own `attendance`. In a group session one student can be a no-show while the others attend. Marking the session COMPLETED sets everyone still BOOKED to ATTENDED and leaves an individual NO_SHOW as it is. |
| **Billing (Q2)** | Revenue is summed per *attending participant* at that student's rate on the day, so three students in one session are three charges, each at their own rate. |
| **Attendance watchlist (Q3)** | Counts each student's own attendance, so only the student who missed it is counted. |
| **Reschedules** | Moving the session moves every participant to the new booking in the same transaction. |
| **Audit** | Participant rows are audited too, so who was added, removed or marked absent is recorded. |

This is tested, not only argued: `JdbcSessionDaoTest` books a two-student session, records one
student as a no-show, completes the session and checks that the other student is ATTENDED and
the no-show is kept. The Java demo does the same against the seeded database.

If the centre later wants a maximum class size, that is one column on `session` and one
check; nothing that exists changes.

---

## 3. Progress notes: relational database or document store?

**Decision: keep notes in PostgreSQL, in their own table `session_note`, with the text in a
`jsonb` column. Not on the `session` row, and not in a separate document store.**

### What the data shows

- 21 of the 41 rows have a note; 20 are blank. (20 notes are loaded: session 40's note waits
  with its session, which is held back.)
- There are only **4 distinct texts** across those 21 notes, pasted between students and
  subjects. "Fractions now solid; start decimals next week." appears on English and Science
  sessions; "Struggled with essay structure." on Science, French and Maths sessions.
- Notes are free text. Nothing in the business questions reads them; nothing bills from them.

So notes are free-form, often missing, and unreliable. They are not the kind of data the
billing questions should depend on, but they do belong to a session and a tutor.

### Why not a column on `session`

- It would put free text on the table that every billing query and the double-booking
  constraint run against.
- A session may need more than one note (the tutor's, and later the manager's), which a
  column cannot hold.
- It would make "who wrote this, and when" impossible to record.

### Why not a document store (for example MongoDB)

A document store suits data that is large, schema-less and read on its own. These notes are
none of those:

| Consideration | PostgreSQL `jsonb` side table | Separate document store |
|---|---|---|
| Notes must belong to a real session and tutor | Foreign keys guarantee it; deleting a session removes its notes (CASCADE) | Nothing stops a note pointing at a session that does not exist |
| One backup, one place to secure | Yes | A second system to back up, secure and keep in step |
| Flexible shape (later: tags, skills, a score) | `jsonb` takes any object; the `session_note_is_object` CHECK only insists it is an object | Same |
| Searching notes later | `jsonb` operators and a GIN index when needed | Native |
| Volume | 21 notes a month | Built for millions |
| Report a note next to a session or a bill | One SQL join | Application code across two systems |

`jsonb` gives the flexibility that is the usual argument for a document store, without giving
up the foreign keys, the single backup and the single query language. A document store would
become the right choice only if notes grew into large, independently searched documents (long
reports, attachments) with their own access patterns. Because notes already live in their own
table, moving them then would touch nothing else in the schema.

---

## 4. Making the rules impossible to break

The brief asks for rules the database enforces itself, so no application can forget them.
Each rule below is enforced in [schema/02_rules.sql](schema/02_rules.sql) and proved by a
script that tries to break it: [schema/04_probe_double_booking.sql](schema/04_probe_double_booking.sql)
for double-booking, [schema/06_probe_history_rules.sql](schema/06_probe_history_rules.sql) for
rates, sessions and the audit log. The Java tests cover the same rules through the DAL.

Rules 9 to 12 in MODEL.md, and the stronger rate and audit protection, were added after a review
tried to break the first version: it could delete a past rate, cancel a session that had already
been billed, book a retired tutor, book a student with no rate, and save a session with no
students. Each of those is now refused, and each refusal is an attempt in the probe script.

| Rule | How | Why this way |
|---|---|---|
| A tutor is never double-booked | `EXCLUDE USING gist (tutor_id WITH =, tsrange(start, start + duration) WITH &&)`, only for SCHEDULED, COMPLETED and NO_SHOW sessions | A UNIQUE on (tutor, start time) would miss a 90-minute session overlapping a 60-minute one. Cancelled and rescheduled sessions free the slot; a no-show still took the tutor's hour. |
| The export's double-booking (sessions 39 and 40) | The seed detects the clash in SQL, loads session 39 and holds 40 back | Inventing a different time for 40 would falsify history. The cost is stated in MODEL.md: Kojo's 70 GHS for that hour stays out of February until the manager confirms. |
| A past bill can always be explained | Rates are a timeline. UPDATE, DELETE and TRUNCATE on `student_rate` are refused, and a new rate cannot start on or before the student's last billed session | Editing or deleting a rate would silently change bills already sent: deleting Kojo's 15 Feb change would make 60 apply again on 20 Feb. A change is a new row that only affects the future. |
| A finished session stays finished | Only a SCHEDULED session can change status | A COMPLETED session has been billed; turning it CANCELLED afterwards would quietly remove the charge. |
| Every attended session can be billed | A student cannot join a session on a date their rate does not cover; every session needs at least one student (checked at commit) | Without a rate the charge would be blank and drop out of revenue and invoices without any error. |
| A retired tutor takes no new bookings | Only an active tutor can be booked | "Retire, don't delete" keeps the history; it must also stop the future. |
| A disputed session's history is complete | A session's time, tutor and subject cannot be edited in place; a move is a new row that `supersedes` the old one | The old booking stays, marked RESCHEDULED, so Q4 can walk the chain (12 Feb → 13 Feb → 19 Feb). |
| Every change says who made it | Audit triggers on `session`, `session_participant` and `student_rate`; a change is **refused** unless `app.current_staff` names an active staff member; the audit log itself cannot be edited, deleted or truncated | An audit that can be skipped, or blames "nobody", or can be rewritten, proves nothing. The Java `TransactionManager` sets the staff member for each transaction, so the application cannot forget either. |

### Delete rules

Deletes follow one principle: **history outlives the people in it**.

- Tutors, students (their sessions and rates are billing history), guardians with students,
  and staff are protected by `RESTRICT`. Tutors and staff who leave are made inactive instead.
- Rows that only mean something inside their parent use `CASCADE`: a session's participants
  and notes.
- The full table is in MODEL.md, section 3.

---

## 5. The Java data-access layer

The brief asks for full CRUD on two entities with parameterized queries. The two chosen are
**Tutor** and **Session**: Session because it carries the double-booking rule, reschedules and
group attendance; Tutor because "retire, don't delete" is a real business rule worth showing.

- **Every DAO method takes the caller's `Connection`**, so several operations share one
  transaction: booking a session and adding its students either both happen or neither does.
- **`TransactionManager`** commits or rolls back, and sets `app.current_staff` for the
  transaction, which the audit rule requires.
- **Only `PreparedStatement`**, so no SQL is ever built from input.
- **Database refusals come back as reasons**: the PostgreSQL SQLSTATE (`23P01`, `23503`,
  `42501`, ...) becomes `DOUBLE_BOOKING`, `REFERENCE_VIOLATION`, `NO_ACTING_STAFF`, so the
  caller can react to the rule, not to an error string.
- **Tests run against a real PostgreSQL 17** (Testcontainers) loaded with this repository's own
  SQL scripts; each test is rolled back. 111 tests, 100% line and branch coverage, enforced by
  the build.

---

## 6. Improvement beyond the brief: monthly family invoices

The brief asks how much each subject earns (Q2), but money comes in from families. Before, the
centre had no way to say what each guardian owes, so every invoice would be added up by hand
from the export.

[schema/05_invoice_views.sql](schema/05_invoice_views.sql) adds two views:

- **`billable_attendance`**: one invoice line per student per session they attended, with the
  tutor, subject, length and the rate that applied **on that day** (`rate_on()`).
- **`family_invoice`**: one row per guardian per month, with the students, the number of
  sessions and the total owed. Siblings share a guardian, so they share one invoice.

[queries/invoices.sql](queries/invoices.sql) prints the invoices and their lines for any month
(`-v month=2025-03-01`).

Why it fits this design:

- **It reuses the rules, it does not copy them.** The pricing is the same as Q2 (completed
  session, attended, `rate_on()` for the date, times the hours). For February the seven invoices
  total GHS 2,100.00, the same as the Q2 revenue total, so the two reports agree.
- **It depends on the normalization.** An invoice needs one record per family; the raw export
  had the guardian copied on 41 rows with one email already drifting. The `guardian` table is
  what makes "one invoice per family" a `GROUP BY`.
- **It cannot go stale.** Views store no data, so a corrected attendance mark shows on the
  next read. Mid-month rate changes are priced correctly: Kojo Mensah's
  February invoice has two sessions at GHS 60 and three at GHS 70.

---

## 7. Known limits

Stated plainly, so they are decisions rather than surprises:

- **Opening rates are inferred.** The exports only show current rates, so each student's first
  rate is taken as effective from 2025-01-01 (MODEL.md decision 7).
- **Imported bookings are attributed to "System Import"** at load time, because the exports do
  not say who booked them or when (decision 16). Everything booked from now on records the real
  person and time.
- **The tutor's subject list is not enforced** on sessions, because 18 real sessions fall
  outside it (decision 2). It is kept as the planning list for future bookings.
- **A student can still be booked into two sessions at once.** The brief only forbids
  double-booking a tutor. An exclusion constraint cannot span two tables, so adding it would
  need a trigger on `session_participant` that checks the student's other active sessions for
  an overlapping time, in the same style as the reschedule rules.
- **The acting staff member is declared, not proved.** Any connection can set
  `app.current_staff` to any active staff id, so the audit records who the application *says*
  made a change. In production each staff member would log in as their own database role and
  the trigger would read `session_user`, or the application would set the value only after its
  own login check. The database login itself would also be a restricted role with no
  `TRUNCATE` or `DROP`, rather than `postgres`.
- **Attendance on a finished session can still be corrected**, because a wrong mark needs a
  fix; every correction is audited with who and when. A finished session can also be deleted
  (the Java demo uses this to clean up after itself); the delete is audited too.

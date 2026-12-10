-- Bright Path Tutoring Centre: load the three CSV exports and normalize them.
-- Run after 01_schema.sql and 02_rules.sql, with psql, from the repository
-- root (\copy reads the CSV paths relative to where psql is started):
--
--   psql -h localhost -p 5432 -U postgres -d bright_path -v ON_ERROR_STOP=1 -f schema/03_seed.sql
--
-- Each CSV is copied unchanged into a staging table, then INSERT ... SELECT
-- splits it into the normalized tables. Session ids are kept from
-- sessions.csv so every row can be traced back to the export.

BEGIN;

-- 1. Raw exports, exactly as given --------------------------------------------

CREATE TEMP TABLE staging_tutors (
    line_no   integer GENERATED ALWAYS AS IDENTITY,
    tutor     text,
    subjects  text
) ON COMMIT DROP;

CREATE TEMP TABLE staging_rate_changes (
    student_name    text,
    old_rate_ghs    numeric,
    new_rate_ghs    numeric,
    effective_from  date,
    changed_by      text
) ON COMMIT DROP;

CREATE TEMP TABLE staging_sessions (
    session_id        integer,
    student_name      text,
    guardian_name     text,
    guardian_phone    text,
    guardian_email    text,
    tutor             text,
    subject           text,
    scheduled_for     timestamp,
    duration_min      integer,
    status            text,
    rescheduled_from  timestamp,
    hourly_rate_ghs   numeric,
    progress_notes    text
) ON COMMIT DROP;

\copy staging_tutors (tutor, subjects) FROM 'data/tutors.csv' WITH (FORMAT csv, HEADER true)
\copy staging_rate_changes FROM 'data/rate_changes.csv' WITH (FORMAT csv, HEADER true)
\copy staging_sessions FROM 'data/sessions.csv' WITH (FORMAT csv, HEADER true)

-- 2. Staff --------------------------------------------------------------------

-- The exports do not say who booked each session, so imported history is
-- recorded against a System Import account (MODEL.md decision 16). The rate
-- log only says "Centre manager" (decision 15).
INSERT INTO staff (full_name, role) VALUES
    ('System Import',  'SYSTEM'),
    ('Centre Manager', 'MANAGER'),
    ('Front Desk',     'FRONT_DESK');

SELECT set_config('app.current_staff', staff_id::text, true)
FROM staff
WHERE full_name = 'System Import' \gset

-- 3. Tutors, subjects and the planning list (tutors.csv) ----------------------

INSERT INTO tutor (full_name)
SELECT tutor FROM staging_tutors ORDER BY line_no;

INSERT INTO subject (name)
SELECT DISTINCT trim(name)
FROM (
    SELECT unnest(string_to_array(subjects, ';')) AS name FROM staging_tutors
    UNION
    SELECT subject FROM staging_sessions
) AS all_subjects
ORDER BY 1;

-- Loaded exactly as given, even though 18 sessions fall outside it
-- (MODEL.md decision 2).
INSERT INTO tutor_subject (tutor_id, subject_id)
SELECT t.tutor_id, sub.subject_id
FROM staging_tutors st
CROSS JOIN LATERAL unnest(string_to_array(st.subjects, ';')) AS listed (name)
JOIN tutor t ON t.full_name = st.tutor
JOIN subject sub ON sub.name = trim(listed.name);

-- 4. Guardians and students (sessions.csv) ------------------------------------

-- One row per family, keyed by lowercase email: TETTEH.G@example.com in
-- row 41 is the same family as tetteh.g@example.com (decision 18).
INSERT INTO guardian (full_name, phone, email)
SELECT DISTINCT ON (lower(guardian_email)) guardian_name, guardian_phone, lower(guardian_email)
FROM staging_sessions
ORDER BY lower(guardian_email), session_id;

INSERT INTO student (full_name, guardian_id)
SELECT DISTINCT ON (ss.student_name) ss.student_name, g.guardian_id
FROM staging_sessions ss
JOIN guardian g ON g.email = lower(ss.guardian_email)
ORDER BY ss.student_name, ss.session_id;

-- 5. Rate timeline ------------------------------------------------------------

-- The rate column in sessions.csv always shows today's rate (finding 2), so
-- it is only trusted for students whose rate never changed. Stop if one of
-- them shows two different rates: the opening rate would be a guess.
DO $$
DECLARE
    v_student text;
BEGIN
    SELECT student_name INTO v_student
    FROM staging_sessions
    WHERE student_name NOT IN (SELECT student_name FROM staging_rate_changes)
    GROUP BY student_name
    HAVING count(DISTINCT hourly_rate_ghs) > 1
    LIMIT 1;

    IF v_student IS NOT NULL THEN
        RAISE EXCEPTION 'sessions.csv shows more than one rate for %, which has no rate change',
            v_student;
    END IF;
END
$$;

-- Opening rates are taken as effective from 2025-01-01 (decision 7): the
-- old rate from rate_changes.csv where there was a change, otherwise the
-- only rate shown in sessions.csv. changed_at records when each change was
-- made, not when this script ran.
INSERT INTO student_rate (student_id, effective_from, rate_ghs, changed_at)
SELECT s.student_id,
       DATE '2025-01-01',
       COALESCE(rc.old_rate_ghs, shown.rate_ghs),
       TIMESTAMPTZ '2025-01-01 00:00+00'
FROM student s
JOIN (
    SELECT student_name, max(hourly_rate_ghs) AS rate_ghs
    FROM staging_sessions
    GROUP BY student_name
) AS shown ON shown.student_name = s.full_name
LEFT JOIN (
    SELECT DISTINCT ON (student_name) student_name, old_rate_ghs
    FROM staging_rate_changes
    ORDER BY student_name, effective_from
) AS rc ON rc.student_name = s.full_name;

-- The changes in rate_changes.csv, made by the centre manager.
SELECT set_config('app.current_staff', staff_id::text, true)
FROM staff
WHERE full_name = 'Centre Manager' \gset

INSERT INTO student_rate (student_id, effective_from, rate_ghs, changed_at)
SELECT s.student_id, rc.effective_from, rc.new_rate_ghs, rc.effective_from::timestamptz
FROM staging_rate_changes rc
JOIN student s ON s.full_name = rc.student_name;

SELECT set_config('app.current_staff', staff_id::text, true)
FROM staff
WHERE full_name = 'System Import' \gset

-- 6. Sessions -----------------------------------------------------------------

-- Each staging row with the session it replaced, linked by student, tutor,
-- subject and the old time in rescheduled_from (finding 3).
CREATE TEMP VIEW staging_links AS
SELECT ss.*, earlier.session_id AS supersedes_session_id
FROM staging_sessions ss
LEFT JOIN staging_sessions earlier
       ON ss.rescheduled_from IS NOT NULL
      AND earlier.student_name = ss.student_name
      AND earlier.tutor = ss.tutor
      AND earlier.subject = ss.subject
      AND earlier.scheduled_for = ss.rescheduled_from;

-- A session that clashes with an earlier-booked one for the same tutor is
-- held back for the manager to confirm (decision 14): session 40.
CREATE TEMP TABLE held_back ON COMMIT DROP AS
SELECT later.session_id, earlier.session_id AS clashes_with
FROM staging_sessions later
JOIN staging_sessions earlier
  ON earlier.tutor = later.tutor
 AND earlier.session_id < later.session_id
 AND earlier.status IN ('SCHEDULED', 'COMPLETED', 'NO_SHOW')
 AND later.status IN ('SCHEDULED', 'COMPLETED', 'NO_SHOW')
 AND tsrange(earlier.scheduled_for,
             earlier.scheduled_for + make_interval(mins => earlier.duration_min))
  && tsrange(later.scheduled_for,
             later.scheduled_for + make_interval(mins => later.duration_min));

-- Every original booking. One that was later moved goes in as it was first
-- booked (SCHEDULED); replaying the reschedule below turns it RESCHEDULED.
INSERT INTO session (session_id, tutor_id, subject_id, scheduled_for, duration_min, status)
OVERRIDING SYSTEM VALUE
SELECT sl.session_id, t.tutor_id, sub.subject_id, sl.scheduled_for, sl.duration_min,
       CASE WHEN sl.status = 'RESCHEDULED' THEN 'SCHEDULED' ELSE sl.status END
FROM staging_links sl
JOIN tutor t ON t.full_name = sl.tutor
JOIN subject sub ON sub.name = sl.subject
WHERE sl.supersedes_session_id IS NULL
  AND sl.session_id NOT IN (SELECT session_id FROM held_back)
ORDER BY sl.session_id;

-- Attendance is filled in from each session's status.
INSERT INTO session_participant (session_id, student_id)
SELECT sl.session_id, s.student_id
FROM staging_links sl
JOIN student s ON s.full_name = sl.student_name
JOIN session ON session.session_id = sl.session_id;

-- Replay each reschedule in order through the reschedule rules: the previous
-- booking becomes RESCHEDULED and its student moves to the new one.
DO $$
DECLARE
    v_row record;
BEGIN
    FOR v_row IN
        SELECT sl.session_id, t.tutor_id, sub.subject_id, sl.scheduled_for,
               sl.duration_min, sl.supersedes_session_id
        FROM staging_links sl
        JOIN tutor t ON t.full_name = sl.tutor
        JOIN subject sub ON sub.name = sl.subject
        WHERE sl.supersedes_session_id IS NOT NULL
        ORDER BY sl.scheduled_for
    LOOP
        INSERT INTO session (session_id, tutor_id, subject_id, scheduled_for,
                             duration_min, supersedes_session_id)
        OVERRIDING SYSTEM VALUE
        VALUES (v_row.session_id, v_row.tutor_id, v_row.subject_id, v_row.scheduled_for,
                v_row.duration_min, v_row.supersedes_session_id);
    END LOOP;
END
$$;

-- A rebooked session that then took place (session 38) gets its final status.
UPDATE session
SET status = ss.status
FROM staging_sessions ss
WHERE ss.session_id = session.session_id
  AND ss.status <> 'RESCHEDULED'
  AND session.status <> ss.status;

-- 7. Progress notes -----------------------------------------------------------

-- Kept word for word, copy-paste included (finding 7), as written by the
-- session's tutor. A held-back session's note stays with it.
INSERT INTO session_note (session_id, author_tutor_id, content)
SELECT session.session_id, session.tutor_id, jsonb_build_object('text', ss.progress_notes)
FROM staging_sessions ss
JOIN session ON session.session_id = ss.session_id
WHERE nullif(trim(ss.progress_notes), '') IS NOT NULL
ORDER BY ss.session_id;

-- 8. Finish -------------------------------------------------------------------

-- New sessions continue after the highest imported id.
SELECT setval(pg_get_serial_sequence('session', 'session_id'), max(session_id))
FROM session \gset

\echo 'Held back for the manager to confirm (MODEL.md decision 14):'
SELECT ss.session_id, ss.student_name, ss.tutor, ss.scheduled_for, hb.clashes_with
FROM held_back hb
JOIN staging_sessions ss USING (session_id);

COMMIT;

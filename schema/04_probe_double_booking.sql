-- Bright Path Tutoring Centre: proof that a tutor cannot be double-booked.
-- Run after 03_seed.sql. Everything happens inside one transaction that is
-- rolled back, so the data is left exactly as it was.
--
-- Run: psql -h localhost -p 5432 -U postgres -d bright_path -f schema/04_probe_double_booking.sql
--
-- Expected: attempts 1 and 2 are refused by the exclusion constraint
-- session_no_tutor_double_booking; attempts 3 and 4 are accepted.

-- Keep going after each expected refusal, undoing only the failed statement.
\set ON_ERROR_STOP off
\set ON_ERROR_ROLLBACK on

BEGIN;

SELECT set_config('app.current_staff', staff_id::text, true)
FROM staff
WHERE full_name = 'Front Desk' \gset

\echo
\echo 'Already booked: session 39, Mr Adjei, Maths, 2025-02-25 13:00-14:00'
SELECT s.session_id, t.full_name AS tutor, st.full_name AS student, s.scheduled_for, s.status
FROM session s
JOIN tutor t USING (tutor_id)
JOIN session_participant USING (session_id)
JOIN student st USING (student_id)
WHERE s.session_id = 39;

\echo
\echo '1. Session 40 from the export: Mr Adjei, same hour, for Kojo Mensah. Expect: REFUSED'
INSERT INTO session (tutor_id, subject_id, scheduled_for)
SELECT t.tutor_id, sub.subject_id, '2025-02-25 13:00'
FROM tutor t, subject sub
WHERE t.full_name = 'Mr Adjei' AND sub.name = 'Maths';

\echo
\echo '2. Mr Adjei at 13:30, overlapping the second half of session 39. Expect: REFUSED'
INSERT INTO session (tutor_id, subject_id, scheduled_for)
SELECT t.tutor_id, sub.subject_id, '2025-02-25 13:30'
FROM tutor t, subject sub
WHERE t.full_name = 'Mr Adjei' AND sub.name = 'Maths';

\echo
\echo '3. Ms Owusu at 13:00, the same hour with a free tutor. Expect: ACCEPTED'
INSERT INTO session (tutor_id, subject_id, scheduled_for)
SELECT t.tutor_id, sub.subject_id, '2025-02-25 13:00'
FROM tutor t, subject sub
WHERE t.full_name = 'Ms Owusu' AND sub.name = 'French'
RETURNING session_id, scheduled_for, status;

\echo
\echo '4. Mr Adjei at 14:00, straight after session 39 ends. Expect: ACCEPTED'
INSERT INTO session (tutor_id, subject_id, scheduled_for)
SELECT t.tutor_id, sub.subject_id, '2025-02-25 14:00'
FROM tutor t, subject sub
WHERE t.full_name = 'Mr Adjei' AND sub.name = 'Maths'
RETURNING session_id, scheduled_for, status;

\echo
\echo 'Overlapping active sessions for any tutor in the table. Expect: 0 rows'
SELECT a.session_id, b.session_id AS overlaps_with, a.tutor_id
FROM session a
JOIN session b
  ON b.tutor_id = a.tutor_id
 AND b.session_id > a.session_id
 AND tsrange(a.scheduled_for, a.scheduled_for + make_interval(mins => a.duration_min))
  && tsrange(b.scheduled_for, b.scheduled_for + make_interval(mins => b.duration_min))
WHERE a.status IN ('SCHEDULED', 'COMPLETED', 'NO_SHOW')
  AND b.status IN ('SCHEDULED', 'COMPLETED', 'NO_SHOW');

ROLLBACK;

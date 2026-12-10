-- Bright Path Tutoring Centre: proof that history cannot be rewritten.
-- Run after 03_seed.sql. Everything happens inside one transaction that is
-- rolled back, so the data is left exactly as it was.
--
-- Run: psql -h localhost -p 5432 -U postgres -d bright_path -f schema/06_probe_history_rules.sql
--
-- Expected: every attempt marked REFUSED is refused by a trigger in
-- 02_rules.sql; the last attempt is accepted and appears in the audit log
-- under Front Desk.

-- Keep going after each expected refusal, undoing only the failed statement.
\set ON_ERROR_STOP off
\set ON_ERROR_ROLLBACK on

BEGIN;

\echo
\echo '1. Add a rate for Kojo Mensah without naming a staff member. Expect: REFUSED (MODEL.md rule 6)'
INSERT INTO student_rate (student_id, effective_from, rate_ghs)
SELECT student_id, DATE '2025-03-01', 75
FROM student
WHERE full_name = 'Kojo Mensah';

-- Every attempt from here on is made by Front Desk.
SELECT set_config('app.current_staff', staff_id::text, true)
FROM staff
WHERE full_name = 'Front Desk' \gset

\echo
\echo 'Rates (rule 3): Kojo Mensah paid 60 until 2025-02-14 and 70 from 2025-02-15'

\echo
\echo '2. Change Kojo''s opening rate in place. Expect: REFUSED'
UPDATE student_rate
SET rate_ghs = 50
WHERE student_id = (SELECT student_id FROM student WHERE full_name = 'Kojo Mensah')
  AND effective_from = DATE '2025-01-01';

\echo
\echo '3. Delete Kojo''s 15 Feb rate change, so 60 would apply again. Expect: REFUSED'
DELETE FROM student_rate
WHERE student_id = (SELECT student_id FROM student WHERE full_name = 'Kojo Mensah')
  AND effective_from = DATE '2025-02-15';

\echo
\echo '4. Back-date a new rate to 2025-02-20, over sessions already billed. Expect: REFUSED'
INSERT INTO student_rate (student_id, effective_from, rate_ghs)
SELECT student_id, DATE '2025-02-20', 75
FROM student
WHERE full_name = 'Kojo Mensah';

\echo
\echo '5. Empty the rate table with TRUNCATE. Expect: REFUSED'
TRUNCATE student_rate;

\echo
\echo 'Sessions (rules 4, 9, 10, 11, 12)'

\echo
\echo '6. Move session 38 (Abena''s disputed Science session) to another day. Expect: REFUSED'
UPDATE session
SET scheduled_for = scheduled_for + interval '1 day'
WHERE session_id = 38;

\echo
\echo '7. Turn session 38, completed and billed, into CANCELLED. Expect: REFUSED'
UPDATE session SET status = 'CANCELLED' WHERE session_id = 38;

\echo
\echo '8. Book a tutor who has been retired. Expect: REFUSED'
UPDATE tutor SET active = false WHERE full_name = 'Ms Owusu';
INSERT INTO session (tutor_id, subject_id, scheduled_for)
SELECT t.tutor_id, sub.subject_id, '2025-03-03 15:00'
FROM tutor t, subject sub
WHERE t.full_name = 'Ms Owusu' AND sub.name = 'French';
UPDATE tutor SET active = true WHERE full_name = 'Ms Owusu';

\echo
\echo '9. Book Kojo before his first rate (2025-01-01), so the session could not be billed. Expect: REFUSED'
INSERT INTO session (tutor_id, subject_id, scheduled_for)
SELECT t.tutor_id, sub.subject_id, '2024-12-16 15:00'
FROM tutor t, subject sub
WHERE t.full_name = 'Ms Owusu' AND sub.name = 'French'
RETURNING session_id AS early_session \gset
INSERT INTO session_participant (session_id, student_id)
SELECT :early_session, student_id
FROM student
WHERE full_name = 'Kojo Mensah';

\echo
\echo '10. That session now has no students; check it as a commit would. Expect: REFUSED (rule 12)'
SET CONSTRAINTS session_has_students IMMEDIATE;

\echo
\echo 'Audit log (rule 6)'

\echo
\echo '11. Edit an audit log entry. Expect: REFUSED'
UPDATE audit_log SET changed_by = changed_by WHERE audit_id = (SELECT min(audit_id) FROM audit_log);

\echo
\echo '12. Delete an audit log entry. Expect: REFUSED'
DELETE FROM audit_log WHERE audit_id = (SELECT min(audit_id) FROM audit_log);

\echo
\echo '13. Empty the audit log with TRUNCATE. Expect: REFUSED'
TRUNCATE audit_log;

\echo
\echo '14. Give Kojo a new rate from 2025-03-01, the allowed way. Expect: ACCEPTED'
INSERT INTO student_rate (student_id, effective_from, rate_ghs)
SELECT student_id, DATE '2025-03-01', 75
FROM student
WHERE full_name = 'Kojo Mensah'
RETURNING student_id, effective_from, rate_ghs;

\echo
\echo 'The audit log recorded change 14 and who made it. Expect: 1 row, Front Desk'
SELECT a.entity, a.action, a.new_values ->> 'rate_ghs' AS new_rate, s.full_name AS changed_by
FROM audit_log a
JOIN staff s ON s.staff_id = a.changed_by
WHERE a.entity = 'student_rate'
  AND a.new_values ->> 'effective_from' = '2025-03-01';

\echo
\echo 'Kojo''s rate timeline inside this transaction: the old rows are untouched'
SELECT effective_from, rate_ghs
FROM student_rate
WHERE student_id = (SELECT student_id FROM student WHERE full_name = 'Kojo Mensah')
ORDER BY effective_from;

ROLLBACK;

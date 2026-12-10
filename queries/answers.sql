-- Bright Path Tutoring Centre: answers to BUSINESS_QUESTIONS.md.
-- Today is 2025-02-28, so "last month" is February 2025.
--
-- Run: psql -h localhost -p 5432 -U postgres -d bright_path -f queries/answers.sql
--
-- The month (Q1-Q3), the disputed session (Q4) and the student and date (Q5)
-- are psql variables with these defaults. Pass others to ask again:
--   psql ... -v month=2025-03-01 -v student='Abena Osei' -v on_date=2025-02-20 -f queries/answers.sql
--   psql ... -v bill_student='Kojo Mensah' -v bill_subject=Maths -v bill_date=2025-02-20 -f queries/answers.sql

\if :{?month}
\else
    \set month 2025-02-01
\endif
\if :{?student}
\else
    \set student 'Kojo Mensah'
\endif
\if :{?on_date}
\else
    \set on_date 2025-02-10
\endif
\if :{?bill_student}
\else
    \set bill_student 'Abena Osei'
\endif
\if :{?bill_subject}
\else
    \set bill_subject Science
\endif
\if :{?bill_date}
\else
    \set bill_date 2025-02-19
\endif

-- Q1. How many sessions did each tutor deliver last month? -------------------
-- Note: the month filter sits in the LEFT JOIN, not in WHERE, so tutors with
-- no completed sessions (Ms Owusu) still appear with 0.
\echo
\echo 'Q1. Completed sessions per tutor in the month'
SELECT t.full_name AS tutor,
       count(s.session_id) AS completed_sessions
FROM tutor t
LEFT JOIN session s
       ON s.tutor_id = t.tutor_id
      AND s.status = 'COMPLETED'
      AND s.scheduled_for >= :'month'::date
      AND s.scheduled_for < :'month'::date + interval '1 month'
GROUP BY t.tutor_id, t.full_name
ORDER BY completed_sessions DESC, tutor;

-- Q2. Which subjects bring in the most revenue? ------------------------------
-- Note: each attending student is charged rate_on() for the session's date,
-- from the rate timeline, times the hours; no rate is stored on a session.
\echo
\echo 'Q2. Revenue by subject, at the rate that applied on the day'
SELECT sub.name AS subject,
       coalesce(sum(rate_on(p.student_id, s.scheduled_for::date) * s.duration_min / 60.0), 0)
           ::numeric(10,2) AS revenue_ghs
FROM subject sub
LEFT JOIN session s
       ON s.subject_id = sub.subject_id
      AND s.status = 'COMPLETED'
      AND s.scheduled_for >= :'month'::date
      AND s.scheduled_for < :'month'::date + interval '1 month'
LEFT JOIN session_participant p
       ON p.session_id = s.session_id
      AND p.attendance = 'ATTENDED'
GROUP BY sub.subject_id, sub.name
ORDER BY revenue_ghs DESC, subject;

-- Q3. Which students are slipping on attendance? -----------------------------
-- Note: counts each student's own attendance, so in a group session only the
-- student who missed it counts; rescheduled sessions are moves, not misses.
\echo
\echo 'Q3. Students with two or more cancelled or no-show sessions in the month'
SELECT st.full_name AS student,
       count(*) AS missed_sessions,
       count(*) FILTER (WHERE p.attendance = 'CANCELLED') AS cancelled,
       count(*) FILTER (WHERE p.attendance = 'NO_SHOW') AS no_show
FROM session_participant p
JOIN student st USING (student_id)
JOIN session s USING (session_id)
WHERE p.attendance IN ('CANCELLED', 'NO_SHOW')
  AND s.scheduled_for >= :'month'::date
  AND s.scheduled_for < :'month'::date + interval '1 month'
GROUP BY st.student_id, st.full_name
HAVING count(*) >= 2
ORDER BY missed_sessions DESC, student;

-- Q4. A session's full history, for a disputed bill -------------------------
-- Note: finds the session that took place by student, subject and date (default:
-- Abena Osei, Science, 2025-02-19), then
-- walks supersedes_session_id back through every booking it replaced; only
-- the booking that took place is billed, at the rate on that day.
\echo
\echo 'Q4. Every booking of the disputed session, and the rate charged:' :bill_student :bill_subject :bill_date
WITH RECURSIVE chain AS (
    SELECT s.session_id, s.supersedes_session_id, p.student_id, 0 AS steps_back
    FROM session s
    JOIN session_participant p USING (session_id)
    JOIN student st USING (student_id)
    JOIN subject sub USING (subject_id)
    WHERE st.full_name = :'bill_student'
      AND sub.name = :'bill_subject'
      AND s.status = 'COMPLETED'
      AND s.scheduled_for::date = :'bill_date'::date
    UNION ALL
    SELECT prev.session_id, prev.supersedes_session_id, chain.student_id, chain.steps_back + 1
    FROM session prev
    JOIN chain ON prev.session_id = chain.supersedes_session_id
)
SELECT s.session_id,
       s.scheduled_for,
       s.status,
       p.attendance,
       t.full_name AS tutor,
       chain.supersedes_session_id AS replaces_session,
       booked_by.full_name AS booked_by,
       s.created_at AS booked_at,
       rate_on(chain.student_id, s.scheduled_for::date) AS rate_on_that_day_ghs,
       CASE WHEN p.attendance = 'ATTENDED'
            THEN (rate_on(chain.student_id, s.scheduled_for::date) * s.duration_min / 60.0)
                 ::numeric(10,2)
            ELSE 0
       END AS billed_ghs
FROM chain
JOIN session s USING (session_id)
JOIN session_participant p ON p.session_id = chain.session_id AND p.student_id = chain.student_id
JOIN tutor t ON t.tutor_id = s.tutor_id
JOIN staff booked_by ON booked_by.staff_id = s.created_by
ORDER BY chain.steps_back DESC;

-- Q4 (continued). Who changed these bookings, and when, from the audit trail.
\echo
\echo 'Q4. Audit trail for the same bookings'
WITH RECURSIVE chain AS (
    SELECT s.session_id, s.supersedes_session_id
    FROM session s
    JOIN session_participant p USING (session_id)
    JOIN student st USING (student_id)
    JOIN subject sub USING (subject_id)
    WHERE st.full_name = :'bill_student'
      AND sub.name = :'bill_subject'
      AND s.status = 'COMPLETED'
      AND s.scheduled_for::date = :'bill_date'::date
    UNION ALL
    SELECT prev.session_id, prev.supersedes_session_id
    FROM session prev
    JOIN chain ON prev.session_id = chain.supersedes_session_id
)
SELECT a.audit_id,
       a.entity,
       a.entity_id AS session_id,
       a.action,
       coalesce(a.old_values ->> 'status', a.old_values ->> 'attendance') AS before,
       coalesce(a.new_values ->> 'status', a.new_values ->> 'attendance') AS after,
       changed_by.full_name AS changed_by,
       a.changed_at
FROM audit_log a
JOIN chain ON chain.session_id = a.entity_id
JOIN staff changed_by ON changed_by.staff_id = a.changed_by
WHERE a.entity IN ('session', 'session_participant')
ORDER BY a.audit_id;

-- Q5. What was a student's rate on a given date? -----------------------------
-- Note: the latest rate whose effective_from is on or before the date; the
-- full timeline is shown so the answer can be checked.
\echo
\echo 'Q5. A student''s rate on a date'
SELECT st.full_name AS student,
       :'on_date'::date AS on_date,
       rate_on(st.student_id, :'on_date'::date) AS rate_ghs
FROM student st
WHERE st.full_name = :'student';

\echo
\echo 'Q5. The same student''s full rate timeline'
SELECT r.effective_from,
       r.rate_ghs,
       changed_by.full_name AS changed_by,
       r.changed_at
FROM student_rate r
JOIN student st USING (student_id)
JOIN staff changed_by ON changed_by.staff_id = r.changed_by
WHERE st.full_name = :'student'
ORDER BY r.effective_from;

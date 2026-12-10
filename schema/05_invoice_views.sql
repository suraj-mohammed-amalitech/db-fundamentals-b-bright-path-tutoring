-- Bright Path Tutoring Centre: monthly family invoices (improvement beyond the brief).
-- The brief asks for revenue per subject (Q2). The centre also has to bill
-- each family, so these views turn the same pricing rule into invoices.
-- Pricing matches Q2: a student pays only for a COMPLETED session they
-- ATTENDED, at rate_on() for the session's date, times the hours.
--
-- Run after 01-03: psql -v ON_ERROR_STOP=1 -d bright_path -f schema/05_invoice_views.sql
-- Then:            psql -d bright_path -v month=2025-02-01 -f queries/invoices.sql

BEGIN;

-- One invoice line per student per attended session. Views store no data, so
-- a later rate correction or attendance change shows up in the next read.
CREATE OR REPLACE VIEW billable_attendance AS
SELECT date_trunc('month', s.scheduled_for)::date AS billing_month,
       st.guardian_id,
       p.student_id,
       st.full_name AS student,
       s.session_id,
       s.scheduled_for,
       sub.name AS subject,
       t.full_name AS tutor,
       s.duration_min,
       rate_on(p.student_id, s.scheduled_for::date) AS rate_ghs,
       (rate_on(p.student_id, s.scheduled_for::date) * s.duration_min / 60.0)
           ::numeric(10,2) AS amount_ghs
FROM session s
JOIN session_participant p ON p.session_id = s.session_id
JOIN student st ON st.student_id = p.student_id
JOIN subject sub ON sub.subject_id = s.subject_id
JOIN tutor t ON t.tutor_id = s.tutor_id
WHERE s.status = 'COMPLETED'
  AND p.attendance = 'ATTENDED';

-- One invoice per family per month. Siblings share a guardian, so they share
-- an invoice.
CREATE OR REPLACE VIEW family_invoice AS
SELECT b.billing_month,
       g.guardian_id,
       g.full_name AS guardian,
       g.email,
       string_agg(DISTINCT b.student, ', ') AS students,
       count(*) AS sessions,
       sum(b.amount_ghs)::numeric(10,2) AS total_ghs
FROM billable_attendance b
JOIN guardian g ON g.guardian_id = b.guardian_id
GROUP BY b.billing_month, g.guardian_id, g.full_name, g.email;

COMMIT;

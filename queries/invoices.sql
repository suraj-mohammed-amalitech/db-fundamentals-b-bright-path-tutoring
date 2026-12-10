-- Bright Path Tutoring Centre: family invoices for one month.
-- Needs schema/05_invoice_views.sql.
--
-- Run: psql -d bright_path -v month=2025-02-01 -f queries/invoices.sql

\if :{?month}
\else
    \set month 2025-02-01
\endif

\echo
\echo 'Invoices: one per family for the month'
SELECT guardian, email, students, sessions, total_ghs
FROM family_invoice
WHERE billing_month = :'month'::date
ORDER BY total_ghs DESC, guardian;

\echo
\echo 'Invoice lines: what each family is paying for'
SELECT g.full_name AS guardian,
       b.student,
       b.scheduled_for,
       b.subject,
       b.tutor,
       b.duration_min,
       b.rate_ghs,
       b.amount_ghs
FROM billable_attendance b
JOIN guardian g ON g.guardian_id = b.guardian_id
WHERE b.billing_month = :'month'::date
ORDER BY g.full_name, b.scheduled_for;

\echo
\echo 'Check: no invoice line is lost when lines are grouped into invoices'
\echo '(for February both should equal the Q2 revenue total, 2100.00)'
SELECT (SELECT sum(total_ghs) FROM family_invoice WHERE billing_month = :'month'::date)
           AS invoiced_ghs,
       (SELECT sum(amount_ghs) FROM billable_attendance WHERE billing_month = :'month'::date)
           AS earned_ghs;

-- Bright Path Tutoring Centre: February 2025 data from the three CSV exports.
-- Run after 01_schema.sql and 02_rules.sql.
--
-- Session ids match sessions.csv so every row can be traced to the export.
-- 40 of the 41 sessions are loaded. Session 40 double-books Mr Adjei with
-- session 39 and is held back for the manager to confirm (MODEL.md
-- decision 14); 04_probe_double_booking.sql shows the database refusing it.
--
-- Run: psql -v ON_ERROR_STOP=1 -d bright_path -f schema/03_seed.sql

BEGIN;

-- Staff ----------------------------------------------------------------------

-- The exports do not say who booked each session, so imported history is
-- recorded against a System Import account (MODEL.md decision 16). The rate
-- log only says "Centre manager" (decision 15).
INSERT INTO staff (staff_id, full_name, role) OVERRIDING SYSTEM VALUE VALUES
    (1, 'System Import',  'SYSTEM'),
    (2, 'Centre Manager', 'MANAGER'),
    (3, 'Front Desk',     'FRONT_DESK');

-- Tutors, subjects and the planning list (tutors.csv) -------------------------

INSERT INTO tutor (tutor_id, full_name) OVERRIDING SYSTEM VALUE VALUES
    (1, 'Mr Adjei'),
    (2, 'Ms Bonsu'),
    (3, 'Mr Tetteh'),
    (4, 'Ms Owusu');

INSERT INTO subject (subject_id, name) OVERRIDING SYSTEM VALUE VALUES
    (1, 'Maths'),
    (2, 'Science'),
    (3, 'English'),
    (4, 'French');

-- Loaded exactly as given, even though 18 sessions fall outside it
-- (MODEL.md decision 2).
INSERT INTO tutor_subject (tutor_id, subject_id) VALUES
    (1, 1), (1, 2),
    (2, 3), (2, 4),
    (3, 2), (3, 1),
    (4, 4), (4, 3);

-- Guardians and students (sessions.csv) ---------------------------------------

-- One row per family. Fiifi's guardian also appears as TETTEH.G@example.com
-- in row 41; it is the same family, stored lowercase (decision 18).
INSERT INTO guardian (guardian_id, full_name, phone, email) OVERRIDING SYSTEM VALUE VALUES
    (1, 'Mr Agbeko',    '0277770006', 'agbeko.g@example.com'),
    (2, 'Mrs Quaye',    '0244880007', 'quaye.g@example.com'),
    (3, 'Mr Mensah',    '0201110002', 'mensah.g@example.com'),
    (4, 'Mrs Osei',     '0209990003', 'osei.g@example.com'),
    (5, 'Mrs Iddrisu',  '0246660005', 'iddrisu.g@example.com'),
    (6, 'Mrs Frimpong', '0244555001', 'frimpong.g@example.com'),
    (7, 'Mr Tetteh',    '0559990004', 'tetteh.g@example.com');

INSERT INTO student (student_id, full_name, guardian_id) OVERRIDING SYSTEM VALUE VALUES
    (1, 'Selorm Agbeko',   1),
    (2, 'Esi Quaye',       2),
    (3, 'Kojo Mensah',     3),
    (4, 'Abena Osei',      4),
    (5, 'Maimuna Iddrisu', 5),
    (6, 'Adwoa Frimpong',  6),
    (7, 'Fiifi Tetteh',    7);

-- Rate timeline ---------------------------------------------------------------

-- Opening rates are taken as effective from 2025-01-01 (decision 7): the
-- old rate from rate_changes.csv for Kojo and Abena, the only rate shown in
-- sessions.csv for everyone else. changed_at records when each change was
-- made, not when this script ran.
SET LOCAL app.current_staff = '1';

INSERT INTO student_rate (student_id, effective_from, rate_ghs, changed_at) VALUES
    (1, '2025-01-01', 80.00, '2025-01-01 00:00+00'),
    (2, '2025-01-01', 60.00, '2025-01-01 00:00+00'),
    (3, '2025-01-01', 60.00, '2025-01-01 00:00+00'),
    (4, '2025-01-01', 50.00, '2025-01-01 00:00+00'),
    (5, '2025-01-01', 60.00, '2025-01-01 00:00+00'),
    (6, '2025-01-01', 80.00, '2025-01-01 00:00+00'),
    (7, '2025-01-01', 60.00, '2025-01-01 00:00+00');

-- The two changes in rate_changes.csv, made by the centre manager.
SET LOCAL app.current_staff = '2';

INSERT INTO student_rate (student_id, effective_from, rate_ghs, changed_at) VALUES
    (3, '2025-02-15', 70.00, '2025-02-15 00:00+00'),
    (4, '2025-02-15', 60.00, '2025-02-15 00:00+00');

-- Sessions --------------------------------------------------------------------
-- tutor:   1 Adjei, 2 Bonsu, 3 Tetteh
-- subject: 1 Maths, 2 Science, 3 English, 4 French

SET LOCAL app.current_staff = '1';

-- Session 36 goes in as first booked (SCHEDULED); the reschedules below
-- turn it into RESCHEDULED, the same way a live reschedule would.
INSERT INTO session (session_id, tutor_id, subject_id, scheduled_for, status)
OVERRIDING SYSTEM VALUE VALUES
    ( 1, 1, 2, '2025-02-03 16:00', 'COMPLETED'),
    ( 2, 3, 3, '2025-02-04 15:00', 'COMPLETED'),
    ( 3, 1, 2, '2025-02-04 16:00', 'COMPLETED'),
    ( 4, 3, 3, '2025-02-04 17:00', 'COMPLETED'),
    ( 5, 2, 2, '2025-02-05 15:00', 'COMPLETED'),
    ( 6, 2, 3, '2025-02-05 16:00', 'COMPLETED'),
    ( 7, 2, 4, '2025-02-05 17:00', 'COMPLETED'),
    ( 8, 1, 3, '2025-02-06 16:00', 'COMPLETED'),
    ( 9, 2, 4, '2025-02-06 17:00', 'COMPLETED'),
    (10, 1, 2, '2025-02-07 16:00', 'COMPLETED'),
    (11, 1, 1, '2025-02-07 17:00', 'COMPLETED'),
    (12, 3, 3, '2025-02-10 15:00', 'COMPLETED'),
    (13, 3, 4, '2025-02-11 15:00', 'COMPLETED'),
    (14, 3, 3, '2025-02-11 16:00', 'COMPLETED'),
    (15, 3, 4, '2025-02-11 17:00', 'CANCELLED'),
    (16, 3, 4, '2025-02-12 15:00', 'COMPLETED'),
    (17, 2, 2, '2025-02-12 16:00', 'COMPLETED'),
    (18, 3, 2, '2025-02-12 17:00', 'COMPLETED'),
    (19, 1, 4, '2025-02-14 15:00', 'COMPLETED'),
    (20, 3, 2, '2025-02-17 16:00', 'COMPLETED'),
    (21, 2, 3, '2025-02-18 17:00', 'COMPLETED'),
    (22, 3, 3, '2025-02-19 15:00', 'COMPLETED'),
    (23, 1, 4, '2025-02-19 17:00', 'NO_SHOW'),
    (24, 1, 1, '2025-02-20 15:00', 'COMPLETED'),
    (25, 2, 2, '2025-02-20 16:00', 'NO_SHOW'),
    (26, 1, 3, '2025-02-21 16:00', 'COMPLETED'),
    (27, 1, 2, '2025-02-24 15:00', 'COMPLETED'),
    (28, 1, 3, '2025-02-24 17:00', 'COMPLETED'),
    (29, 1, 3, '2025-02-25 16:00', 'COMPLETED'),
    (30, 3, 1, '2025-02-26 16:00', 'COMPLETED'),
    (31, 3, 1, '2025-02-27 15:00', 'COMPLETED'),
    (32, 1, 4, '2025-02-27 17:00', 'COMPLETED'),
    (33, 2, 3, '2025-02-04 14:00', 'NO_SHOW'),
    (34, 2, 3, '2025-02-11 14:00', 'CANCELLED'),
    (35, 2, 3, '2025-02-18 14:00', 'NO_SHOW'),
    (36, 3, 2, '2025-02-12 18:00', 'SCHEDULED'),
    (39, 1, 1, '2025-02-25 13:00', 'COMPLETED'),
    (41, 2, 4, '2025-02-26 14:00', 'COMPLETED');

-- Participants. Attendance is filled in from each session's status.
-- student: 1 Selorm, 2 Esi, 3 Kojo, 4 Abena, 5 Maimuna, 6 Adwoa, 7 Fiifi
INSERT INTO session_participant (session_id, student_id) VALUES
    ( 1, 1), ( 2, 2), ( 3, 3), ( 4, 1), ( 5, 1), ( 6, 4), ( 7, 5),
    ( 8, 2), ( 9, 3), (10, 6), (11, 2), (12, 4), (13, 7), (14, 4),
    (15, 1), (16, 1), (17, 6), (18, 7), (19, 2), (20, 5), (21, 1),
    (22, 4), (23, 4), (24, 3), (25, 3), (26, 7), (27, 4), (28, 6),
    (29, 3), (30, 5), (31, 3), (32, 4), (33, 1), (34, 1), (35, 1),
    (36, 4), (39, 6), (41, 7);

-- Abena's Science reschedule chain (rows 36 -> 37 -> 38), replayed through
-- the reschedule rules: each step marks the previous booking RESCHEDULED
-- and carries Abena across. Session 38 then took place.
INSERT INTO session (session_id, tutor_id, subject_id, scheduled_for, supersedes_session_id)
OVERRIDING SYSTEM VALUE VALUES (37, 3, 2, '2025-02-13 18:00', 36);

INSERT INTO session (session_id, tutor_id, subject_id, scheduled_for, supersedes_session_id)
OVERRIDING SYSTEM VALUE VALUES (38, 3, 2, '2025-02-19 18:00', 37);

UPDATE session SET status = 'COMPLETED' WHERE session_id = 38;

-- Progress notes, as written by each session's tutor ---------------------------
-- Kept word for word, copy-paste included (finding 7). Session 40's note is
-- held back with its session.
INSERT INTO session_note (session_id, author_tutor_id, content) VALUES
    ( 2, 3, '{"text": "Fractions now solid; start decimals next week."}'),
    ( 4, 3, '{"text": "Fractions now solid; start decimals next week."}'),
    ( 5, 2, '{"text": "Struggled with essay structure."}'),
    ( 6, 2, '{"text": "Struggled with essay structure."}'),
    ( 7, 2, '{"text": "Struggled with essay structure."}'),
    ( 8, 1, '{"text": "Struggled with essay structure."}'),
    ( 9, 2, '{"text": "Needs more practice reading aloud."}'),
    (12, 3, '{"text": "Needs more practice reading aloud."}'),
    (13, 3, '{"text": "Needs more practice reading aloud."}'),
    (14, 3, '{"text": "Struggled with essay structure."}'),
    (16, 3, '{"text": "Excellent progress, ahead of the class."}'),
    (17, 2, '{"text": "Fractions now solid; start decimals next week."}'),
    (18, 3, '{"text": "Fractions now solid; start decimals next week."}'),
    (19, 1, '{"text": "Struggled with essay structure."}'),
    (20, 3, '{"text": "Needs more practice reading aloud."}'),
    (24, 1, '{"text": "Excellent progress, ahead of the class."}'),
    (27, 1, '{"text": "Excellent progress, ahead of the class."}'),
    (28, 1, '{"text": "Struggled with essay structure."}'),
    (29, 1, '{"text": "Needs more practice reading aloud."}'),
    (32, 1, '{"text": "Excellent progress, ahead of the class."}');

-- New rows continue after the imported ids.
SELECT setval(pg_get_serial_sequence('staff', 'staff_id'), (SELECT max(staff_id) FROM staff));
SELECT setval(pg_get_serial_sequence('tutor', 'tutor_id'), (SELECT max(tutor_id) FROM tutor));
SELECT setval(pg_get_serial_sequence('subject', 'subject_id'), (SELECT max(subject_id) FROM subject));
SELECT setval(pg_get_serial_sequence('guardian', 'guardian_id'), (SELECT max(guardian_id) FROM guardian));
SELECT setval(pg_get_serial_sequence('student', 'student_id'), (SELECT max(student_id) FROM student));
SELECT setval(pg_get_serial_sequence('session', 'session_id'), (SELECT max(session_id) FROM session));

COMMIT;

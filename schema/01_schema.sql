-- Bright Path Tutoring Centre: tables, keys and constraints (PostgreSQL 17+).
-- Built from MODEL.md section 2 (logical ERD) and section 3 (delete rules).
-- The booking and audit rules are added in 02_rules.sql.
--
-- Run: psql -v ON_ERROR_STOP=1 -d bright_path -f schema/01_schema.sql

BEGIN;

-- People and reference data ---------------------------------------------------

-- Staff are made inactive, never deleted: every rate, session and audit row
-- must keep a named author (MODEL.md rule 6).
CREATE TABLE staff (
    staff_id   integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    full_name  varchar(80) NOT NULL,
    role       varchar(30) NOT NULL,
    active     boolean     NOT NULL DEFAULT true
);

-- Tutors are made inactive, never deleted: their sessions are billing history.
CREATE TABLE tutor (
    tutor_id   integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    full_name  varchar(80) NOT NULL UNIQUE,
    active     boolean     NOT NULL DEFAULT true
);

CREATE TABLE subject (
    subject_id  integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name        varchar(30) NOT NULL UNIQUE
);

-- The manager's planning list. Not enforced on sessions: the exports show
-- 18 real sessions outside it (MODEL.md decision 2).
CREATE TABLE tutor_subject (
    tutor_id    integer NOT NULL REFERENCES tutor (tutor_id) ON DELETE CASCADE,
    subject_id  integer NOT NULL REFERENCES subject (subject_id) ON DELETE CASCADE,
    PRIMARY KEY (tutor_id, subject_id)
);

-- One record per family. Emails are stored lowercase so the same family
-- cannot be entered twice with different capitals (MODEL.md decision 18).
CREATE TABLE guardian (
    guardian_id  integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    full_name    varchar(80)  NOT NULL,
    phone        varchar(20)  NOT NULL,
    email        varchar(120) NOT NULL UNIQUE,
    CONSTRAINT guardian_email_lowercase CHECK (email = lower(email)),
    CONSTRAINT guardian_email_format CHECK (email ~ '^[^@\s]+@[^@\s]+\.[^@\s]+$')
);

-- RESTRICT: a family with students cannot be deleted; billing depends on it.
CREATE TABLE student (
    student_id   integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    full_name    varchar(80) NOT NULL,
    guardian_id  integer     NOT NULL REFERENCES guardian (guardian_id) ON DELETE RESTRICT
);

-- Rates -----------------------------------------------------------------------

-- A timeline per student: each rate runs until the next effective_from, so
-- the primary key alone gives exactly one rate on any date (MODEL.md rule 2).
-- The primary key index also serves the "rate on a date" lookup.
-- RESTRICT from student: rates are never deleted (rule 3), so neither is a
-- student who has a rate timeline.
CREATE TABLE student_rate (
    student_id      integer      NOT NULL REFERENCES student (student_id) ON DELETE RESTRICT,
    effective_from  date         NOT NULL,
    rate_ghs        numeric(7,2) NOT NULL,
    changed_by      integer      NOT NULL REFERENCES staff (staff_id) ON DELETE RESTRICT,
    changed_at      timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (student_id, effective_from),
    CONSTRAINT student_rate_positive CHECK (rate_ghs > 0)
);

-- Sessions --------------------------------------------------------------------

-- One row per tutor time slot. Students join through session_participant,
-- so a group session is the same shape as a one-to-one session.
CREATE TABLE session (
    session_id             integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tutor_id               integer      NOT NULL REFERENCES tutor (tutor_id) ON DELETE RESTRICT,
    subject_id             integer      NOT NULL REFERENCES subject (subject_id) ON DELETE RESTRICT,
    scheduled_for          timestamp(0) NOT NULL,
    duration_min           integer      NOT NULL DEFAULT 60,
    status                 varchar(12)  NOT NULL DEFAULT 'SCHEDULED',
    supersedes_session_id  integer      UNIQUE REFERENCES session (session_id) ON DELETE RESTRICT,
    created_by             integer      NOT NULL REFERENCES staff (staff_id) ON DELETE RESTRICT,
    created_at             timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT session_duration_range CHECK (duration_min BETWEEN 15 AND 480),
    CONSTRAINT session_status_values CHECK (
        status IN ('SCHEDULED', 'COMPLETED', 'CANCELLED', 'NO_SHOW', 'RESCHEDULED')),
    CONSTRAINT session_not_self_superseding CHECK (supersedes_session_id <> session_id)
);

-- Attendance is per student: in a group session one student can miss a
-- class the others attend. CASCADE from session: a participant row only
-- means something inside its session. RESTRICT from student: a student's
-- session history is billing evidence.
CREATE TABLE session_participant (
    session_id  integer     NOT NULL REFERENCES session (session_id) ON DELETE CASCADE,
    student_id  integer     NOT NULL REFERENCES student (student_id) ON DELETE RESTRICT,
    attendance  varchar(12) NOT NULL DEFAULT 'BOOKED',
    PRIMARY KEY (session_id, student_id),
    CONSTRAINT participant_attendance_values CHECK (
        attendance IN ('BOOKED', 'ATTENDED', 'NO_SHOW', 'CANCELLED', 'RESCHEDULED'))
);

-- Free-form progress notes, kept off the billing table (MODEL.md decision 19).
CREATE TABLE session_note (
    note_id          integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    session_id       integer     NOT NULL REFERENCES session (session_id) ON DELETE CASCADE,
    author_tutor_id  integer     REFERENCES tutor (tutor_id) ON DELETE SET NULL,
    content          jsonb       NOT NULL,
    created_at       timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT session_note_is_object CHECK (jsonb_typeof(content) = 'object')
);

-- Audit -----------------------------------------------------------------------

-- Copies of row values at the time of each change. entity_id has no foreign
-- key because it can point at any audited table.
CREATE TABLE audit_log (
    audit_id    bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    entity      varchar(30) NOT NULL,
    entity_id   integer     NOT NULL,
    action      varchar(6)  NOT NULL,
    old_values  jsonb,
    new_values  jsonb,
    changed_by  integer     NOT NULL REFERENCES staff (staff_id) ON DELETE RESTRICT,
    changed_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT audit_action_values CHECK (action IN ('INSERT', 'UPDATE', 'DELETE'))
);

-- Indexes for the business questions ------------------------------------------
-- Foreign keys are not indexed automatically in PostgreSQL.

CREATE INDEX idx_student_guardian       ON student (guardian_id);
CREATE INDEX idx_session_tutor_time     ON session (tutor_id, scheduled_for);
CREATE INDEX idx_session_subject        ON session (subject_id);
CREATE INDEX idx_session_scheduled_for  ON session (scheduled_for);
CREATE INDEX idx_participant_student    ON session_participant (student_id, attendance);
CREATE INDEX idx_note_session           ON session_note (session_id);
CREATE INDEX idx_audit_entity           ON audit_log (entity, entity_id);

COMMIT;

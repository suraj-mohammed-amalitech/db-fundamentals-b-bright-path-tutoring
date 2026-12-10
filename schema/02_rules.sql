-- Bright Path Tutoring Centre: business rules enforced by the database.
-- Implements MODEL.md section 3. Run after 01_schema.sql.
--
-- Every change must say which staff member is making it:
--   SET app.current_staff = '<staff_id>';      -- for the whole connection
--   SET LOCAL app.current_staff = '<staff_id>'; -- for one transaction
--
-- Run: psql -v ON_ERROR_STOP=1 -d bright_path -f schema/02_rules.sql

BEGIN;

CREATE EXTENSION IF NOT EXISTS btree_gist;

-- Rule 1: a tutor can never be in two active sessions at overlapping times ---

-- Overlap, not equal start times, so a 90-minute session cannot hide a clash
-- with a 60-minute one. CANCELLED and RESCHEDULED sessions free the slot;
-- a NO_SHOW still took the tutor's hour (MODEL.md decision 10).
ALTER TABLE session ADD CONSTRAINT session_no_tutor_double_booking
    EXCLUDE USING gist (
        tutor_id WITH =,
        tsrange(scheduled_for, scheduled_for + make_interval(mins => duration_min)) WITH &&
    ) WHERE (status IN ('SCHEDULED', 'COMPLETED', 'NO_SHOW'));

-- Rule 6: who is making this change ------------------------------------------

-- There is no default: a connection that has not named its staff member
-- cannot change data, so the audit can never blame nobody.
CREATE FUNCTION acting_staff() RETURNS integer
LANGUAGE plpgsql STABLE AS $$
DECLARE
    v_setting text := NULLIF(current_setting('app.current_staff', true), '');
    v_staff_id integer;
BEGIN
    IF v_setting IS NULL THEN
        RAISE EXCEPTION 'no acting staff member: SET app.current_staff to a staff_id first'
            USING ERRCODE = 'insufficient_privilege';
    END IF;

    SELECT staff_id INTO v_staff_id
    FROM staff
    WHERE staff_id = v_setting::integer AND active;

    IF v_staff_id IS NULL THEN
        RAISE EXCEPTION 'app.current_staff = % is not an active staff member', v_setting
            USING ERRCODE = 'insufficient_privilege';
    END IF;
    RETURN v_staff_id;
END
$$;

-- Fills the author column (named by the trigger argument) from the acting
-- staff member when the caller leaves it out.
CREATE FUNCTION fill_author() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF to_jsonb(NEW) ->> TG_ARGV[0] IS NULL THEN
        NEW := jsonb_populate_record(NEW, jsonb_build_object(TG_ARGV[0], acting_staff()));
    END IF;
    RETURN NEW;
END
$$;

CREATE TRIGGER session_fill_created_by
BEFORE INSERT ON session
FOR EACH ROW EXECUTE FUNCTION fill_author('created_by');

CREATE TRIGGER student_rate_fill_changed_by
BEFORE INSERT ON student_rate
FOR EACH ROW EXECUTE FUNCTION fill_author('changed_by');

-- Rule 6: every change to sessions, participants and rates is audited -------

-- The trigger argument names the column that identifies the changed row.
CREATE FUNCTION audit_row() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_row jsonb := CASE WHEN TG_OP = 'DELETE' THEN to_jsonb(OLD) ELSE to_jsonb(NEW) END;
BEGIN
    INSERT INTO audit_log (entity, entity_id, action, old_values, new_values, changed_by)
    VALUES (
        TG_TABLE_NAME,
        (v_row ->> TG_ARGV[0])::integer,
        TG_OP,
        CASE WHEN TG_OP IN ('UPDATE', 'DELETE') THEN to_jsonb(OLD) END,
        CASE WHEN TG_OP IN ('INSERT', 'UPDATE') THEN to_jsonb(NEW) END,
        acting_staff());
    RETURN NULL;
END
$$;

CREATE TRIGGER session_audit
AFTER INSERT OR UPDATE OR DELETE ON session
FOR EACH ROW EXECUTE FUNCTION audit_row('session_id');

CREATE TRIGGER session_participant_audit
AFTER INSERT OR UPDATE OR DELETE ON session_participant
FOR EACH ROW EXECUTE FUNCTION audit_row('session_id');

CREATE TRIGGER student_rate_audit
AFTER INSERT OR UPDATE OR DELETE ON student_rate
FOR EACH ROW EXECUTE FUNCTION audit_row('student_id');

-- The audit trail itself can only grow; otherwise it proves nothing.
CREATE FUNCTION refuse_change() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '%: % is not allowed, %', TG_TABLE_NAME, TG_OP, TG_ARGV[0]
        USING ERRCODE = 'integrity_constraint_violation';
END
$$;

CREATE TRIGGER audit_log_append_only
BEFORE UPDATE OR DELETE ON audit_log
FOR EACH ROW EXECUTE FUNCTION refuse_change('the audit trail can only grow');

-- Rules 2 and 3: a rate is never edited; a change is a new entry -------------

-- Editing a past rate would silently change bills already sent.
CREATE TRIGGER student_rate_append_only
BEFORE UPDATE ON student_rate
FOR EACH ROW EXECUTE FUNCTION refuse_change('add a new rate with a later effective_from');

-- The rate that applied on a day: the latest entry on or before it.
CREATE FUNCTION rate_on(p_student_id integer, p_on date) RETURNS numeric
LANGUAGE sql STABLE AS $$
    SELECT rate_ghs
    FROM student_rate
    WHERE student_id = p_student_id
      AND effective_from <= p_on
    ORDER BY effective_from DESC
    LIMIT 1
$$;

-- Rule 4: a session's time, tutor and subject are never edited in place -----

-- Moving a session is a reschedule (a new row), so the old time stays in the
-- history a parent may ask about. Only the status may change.
CREATE FUNCTION refuse_session_move() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF (NEW.tutor_id, NEW.subject_id, NEW.scheduled_for, NEW.duration_min,
        NEW.supersedes_session_id, NEW.created_by, NEW.created_at)
       IS DISTINCT FROM
       (OLD.tutor_id, OLD.subject_id, OLD.scheduled_for, OLD.duration_min,
        OLD.supersedes_session_id, OLD.created_by, OLD.created_at) THEN
        RAISE EXCEPTION 'session % cannot be edited in place: reschedule it instead',
            OLD.session_id
            USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    RETURN NEW;
END
$$;

CREATE TRIGGER session_no_in_place_move
BEFORE UPDATE ON session
FOR EACH ROW EXECUTE FUNCTION refuse_session_move();

-- Rule 5: reschedules --------------------------------------------------------

-- Checked before the new booking is saved, and the old booking is freed
-- first, so a session can move to a time that overlaps its old slot.
CREATE FUNCTION check_reschedule() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_old session;
BEGIN
    SELECT * INTO v_old
    FROM session
    WHERE session_id = NEW.supersedes_session_id
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'session % does not exist and cannot be rescheduled',
            NEW.supersedes_session_id
            USING ERRCODE = 'foreign_key_violation';
    END IF;

    -- A completed, cancelled or no-show session is history: moving it would
    -- erase what happened (MODEL.md decision 4).
    IF v_old.status <> 'SCHEDULED' THEN
        RAISE EXCEPTION 'session % is % and cannot be rescheduled; only SCHEDULED sessions can move',
            v_old.session_id, v_old.status
            USING ERRCODE = 'check_violation';
    END IF;

    -- A change of tutor or subject is a cancellation plus a new booking.
    IF NEW.tutor_id <> v_old.tutor_id OR NEW.subject_id <> v_old.subject_id THEN
        RAISE EXCEPTION 'a reschedule of session % must keep the same tutor and subject',
            v_old.session_id
            USING ERRCODE = 'check_violation';
    END IF;

    IF NEW.scheduled_for = v_old.scheduled_for THEN
        RAISE EXCEPTION 'a reschedule of session % must change the time', v_old.session_id
            USING ERRCODE = 'check_violation';
    END IF;

    IF NEW.status <> 'SCHEDULED' THEN
        RAISE EXCEPTION 'a reschedule is a new booking and must start as SCHEDULED'
            USING ERRCODE = 'check_violation';
    END IF;

    UPDATE session SET status = 'RESCHEDULED' WHERE session_id = v_old.session_id;
    RETURN NEW;
END
$$;

CREATE TRIGGER session_reschedule_check
BEFORE INSERT ON session
FOR EACH ROW
WHEN (NEW.supersedes_session_id IS NOT NULL)
EXECUTE FUNCTION check_reschedule();

-- The students on the old booking move to the new one.
CREATE FUNCTION carry_participants() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO session_participant (session_id, student_id)
    SELECT NEW.session_id, student_id
    FROM session_participant
    WHERE session_id = NEW.supersedes_session_id;
    RETURN NULL;
END
$$;

CREATE TRIGGER session_reschedule_carry_participants
AFTER INSERT ON session
FOR EACH ROW
WHEN (NEW.supersedes_session_id IS NOT NULL)
EXECUTE FUNCTION carry_participants();

-- Attendance follows the session's status (MODEL.md decision 9) --------------

CREATE FUNCTION attendance_for(p_status varchar) RETURNS varchar
LANGUAGE sql IMMUTABLE AS $$
    SELECT CASE p_status
        WHEN 'SCHEDULED'   THEN 'BOOKED'
        WHEN 'COMPLETED'   THEN 'ATTENDED'
        WHEN 'CANCELLED'   THEN 'CANCELLED'
        WHEN 'NO_SHOW'     THEN 'NO_SHOW'
        WHEN 'RESCHEDULED' THEN 'RESCHEDULED'
    END
$$;

-- BOOKED only makes sense while a session is SCHEDULED. A student added to a
-- session in any other state (loading history, or a reschedule) takes the
-- attendance that matches it.
CREATE FUNCTION default_attendance() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_status varchar;
BEGIN
    SELECT status INTO v_status FROM session WHERE session_id = NEW.session_id;
    -- A missing session is left for the foreign key to report.
    IF FOUND AND NEW.attendance = 'BOOKED' THEN
        NEW.attendance := attendance_for(v_status);
    END IF;
    RETURN NEW;
END
$$;

CREATE TRIGGER session_participant_default_attendance
BEFORE INSERT ON session_participant
FOR EACH ROW EXECUTE FUNCTION default_attendance();

-- When a session is completed, students still BOOKED attended it; anyone
-- already recorded as an individual no-show or cancellation keeps that (the
-- group-session case). Any other status applies to every student.
CREATE FUNCTION sync_attendance() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.status = 'COMPLETED' THEN
        UPDATE session_participant
        SET attendance = 'ATTENDED'
        WHERE session_id = NEW.session_id AND attendance = 'BOOKED';
    ELSE
        UPDATE session_participant
        SET attendance = attendance_for(NEW.status)
        WHERE session_id = NEW.session_id
          AND attendance <> attendance_for(NEW.status);
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER session_status_sync_attendance
AFTER UPDATE OF status ON session
FOR EACH ROW
WHEN (NEW.status IS DISTINCT FROM OLD.status)
EXECUTE FUNCTION sync_attendance();

COMMIT;

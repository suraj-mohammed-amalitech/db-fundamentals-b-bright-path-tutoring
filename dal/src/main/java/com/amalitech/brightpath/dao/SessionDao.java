package com.amalitech.brightpath.dao;

import com.amalitech.brightpath.model.AttendanceChange;
import com.amalitech.brightpath.model.NewSession;
import com.amalitech.brightpath.model.Participant;
import com.amalitech.brightpath.model.Session;
import com.amalitech.brightpath.model.SessionStatus;
import com.amalitech.brightpath.model.TimeSlot;
import java.sql.Connection;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Sessions and the students in them. A session's time, tutor and subject never change in place:
 * moving it is {@link #reschedule}, which keeps the old booking in the history.
 */
public interface SessionDao {

  /** Books the session and its students together; refused if the tutor is already booked. */
  Session create(Connection connection, NewSession booking);

  Optional<Session> findById(Connection connection, int sessionId);

  List<Session> findByTutorOn(Connection connection, int tutorId, LocalDate day);

  List<Participant> findParticipants(Connection connection, int sessionId);

  /** Returns false if the session does not exist. Students' attendance follows the status. */
  boolean updateStatus(Connection connection, int sessionId, SessionStatus status);

  /** Returns false if the student is not in that session. */
  boolean updateAttendance(Connection connection, AttendanceChange change);

  /**
   * Books the same tutor and subject at {@code newSlot}, replacing session {@code sessionId}.
   * The database marks the old booking RESCHEDULED and moves its students across.
   *
   * @throws IllegalArgumentException if session {@code sessionId} does not exist
   */
  Session reschedule(Connection connection, int sessionId, TimeSlot newSlot);

  /** The session and every booking it replaced, oldest first. */
  List<Session> findRescheduleChain(Connection connection, int sessionId);

  /** Returns false if the session does not exist; refused if a later booking replaced it. */
  boolean delete(Connection connection, int sessionId);
}

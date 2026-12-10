package com.amalitech.brightpath.dao;

import com.amalitech.brightpath.db.DataAccessException;
import com.amalitech.brightpath.model.Attendance;
import com.amalitech.brightpath.model.AttendanceChange;
import com.amalitech.brightpath.model.NewSession;
import com.amalitech.brightpath.model.Participant;
import com.amalitech.brightpath.model.Session;
import com.amalitech.brightpath.model.SessionStatus;
import com.amalitech.brightpath.model.TimeSlot;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public final class JdbcSessionDao implements SessionDao {

  private static final String INSERT_SQL =
      """
      INSERT INTO session (tutor_id, subject_id, scheduled_for, duration_min)
      VALUES (?, ?, ?, ?)
      RETURNING session_id, tutor_id, subject_id, scheduled_for, duration_min, status,
                supersedes_session_id
      """;

  private static final String ADD_PARTICIPANT_SQL =
      "INSERT INTO session_participant (session_id, student_id) VALUES (?, ?)";

  private static final String FIND_BY_ID_SQL =
      """
      SELECT session_id, tutor_id, subject_id, scheduled_for, duration_min, status,
             supersedes_session_id
      FROM session
      WHERE session_id = ?
      """;

  private static final String FIND_BY_TUTOR_ON_SQL =
      """
      SELECT session_id, tutor_id, subject_id, scheduled_for, duration_min, status,
             supersedes_session_id
      FROM session
      WHERE tutor_id = ?
        AND scheduled_for >= ?
        AND scheduled_for < ?
      ORDER BY scheduled_for
      """;

  private static final String FIND_PARTICIPANTS_SQL =
      """
      SELECT student_id, attendance
      FROM session_participant
      WHERE session_id = ?
      ORDER BY student_id
      """;

  private static final String UPDATE_STATUS_SQL =
      "UPDATE session SET status = ? WHERE session_id = ?";

  private static final String UPDATE_ATTENDANCE_SQL =
      """
      UPDATE session_participant
      SET attendance = ?
      WHERE session_id = ? AND student_id = ?
      """;

  private static final String RESCHEDULE_SQL =
      """
      INSERT INTO session (tutor_id, subject_id, scheduled_for, duration_min,
                           supersedes_session_id)
      SELECT tutor_id, subject_id, ?, ?, session_id
      FROM session
      WHERE session_id = ?
      RETURNING session_id, tutor_id, subject_id, scheduled_for, duration_min, status,
                supersedes_session_id
      """;

  private static final String FIND_CHAIN_SQL =
      """
      WITH RECURSIVE chain AS (
          SELECT s.*, 0 AS steps_back
          FROM session s
          WHERE s.session_id = ?
          UNION ALL
          SELECT earlier.*, chain.steps_back + 1
          FROM session earlier
          JOIN chain ON earlier.session_id = chain.supersedes_session_id
      )
      SELECT session_id, tutor_id, subject_id, scheduled_for, duration_min, status,
             supersedes_session_id
      FROM chain
      ORDER BY steps_back DESC
      """;

  private static final String DELETE_SQL = "DELETE FROM session WHERE session_id = ?";

  @Override
  public Session create(Connection connection, NewSession booking) {
    try {
      Session session = insertSession(connection, booking);
      addParticipants(connection, session.id(), booking.studentIds());
      return session;
    } catch (SQLException e) {
      throw new DataAccessException(
          "could not book tutor " + booking.tutorId() + " at " + booking.slot().start(), e);
    }
  }

  @Override
  public Optional<Session> findById(Connection connection, int sessionId) {
    try (PreparedStatement statement = connection.prepareStatement(FIND_BY_ID_SQL)) {
      statement.setInt(1, sessionId);
      return ResultSets.first(statement, JdbcSessionDao::toSession);
    } catch (SQLException e) {
      throw new DataAccessException("could not read session " + sessionId, e);
    }
  }

  @Override
  public List<Session> findByTutorOn(Connection connection, int tutorId, LocalDate day) {
    try (PreparedStatement statement = connection.prepareStatement(FIND_BY_TUTOR_ON_SQL)) {
      statement.setInt(1, tutorId);
      statement.setObject(2, day.atStartOfDay());
      statement.setObject(3, day.plusDays(1).atStartOfDay());
      return ResultSets.all(statement, JdbcSessionDao::toSession);
    } catch (SQLException e) {
      throw new DataAccessException("could not list sessions of tutor " + tutorId, e);
    }
  }

  @Override
  public List<Participant> findParticipants(Connection connection, int sessionId) {
    try (PreparedStatement statement = connection.prepareStatement(FIND_PARTICIPANTS_SQL)) {
      statement.setInt(1, sessionId);
      return ResultSets.all(statement, JdbcSessionDao::toParticipant);
    } catch (SQLException e) {
      throw new DataAccessException("could not list students of session " + sessionId, e);
    }
  }

  @Override
  public boolean updateStatus(Connection connection, int sessionId, SessionStatus status) {
    try (PreparedStatement statement = connection.prepareStatement(UPDATE_STATUS_SQL)) {
      statement.setString(1, status.name());
      statement.setInt(2, sessionId);
      return statement.executeUpdate() == 1;
    } catch (SQLException e) {
      throw new DataAccessException("could not mark session " + sessionId + " " + status, e);
    }
  }

  @Override
  public boolean updateAttendance(Connection connection, AttendanceChange change) {
    try (PreparedStatement statement = connection.prepareStatement(UPDATE_ATTENDANCE_SQL)) {
      statement.setString(1, change.attendance().name());
      statement.setInt(2, change.sessionId());
      statement.setInt(3, change.studentId());
      return statement.executeUpdate() == 1;
    } catch (SQLException e) {
      throw new DataAccessException(
          "could not record attendance for session " + change.sessionId(), e);
    }
  }

  @Override
  public Session reschedule(Connection connection, int sessionId, TimeSlot newSlot) {
    try (PreparedStatement statement = connection.prepareStatement(RESCHEDULE_SQL)) {
      bindSlot(statement, 1, newSlot);
      statement.setInt(3, sessionId);
      return ResultSets.first(statement, JdbcSessionDao::toSession)
          .orElseThrow(() -> new IllegalArgumentException("no session " + sessionId));
    } catch (SQLException e) {
      throw new DataAccessException("could not reschedule session " + sessionId, e);
    }
  }

  @Override
  public List<Session> findRescheduleChain(Connection connection, int sessionId) {
    try (PreparedStatement statement = connection.prepareStatement(FIND_CHAIN_SQL)) {
      statement.setInt(1, sessionId);
      return ResultSets.all(statement, JdbcSessionDao::toSession);
    } catch (SQLException e) {
      throw new DataAccessException("could not read the history of session " + sessionId, e);
    }
  }

  @Override
  public boolean delete(Connection connection, int sessionId) {
    try (PreparedStatement statement = connection.prepareStatement(DELETE_SQL)) {
      statement.setInt(1, sessionId);
      return statement.executeUpdate() == 1;
    } catch (SQLException e) {
      throw new DataAccessException("could not delete session " + sessionId, e);
    }
  }

  private static Session insertSession(Connection connection, NewSession booking)
      throws SQLException {
    try (PreparedStatement statement = connection.prepareStatement(INSERT_SQL)) {
      statement.setInt(1, booking.tutorId());
      statement.setInt(2, booking.subjectId());
      bindSlot(statement, 3, booking.slot());
      return ResultSets.single(statement, JdbcSessionDao::toSession);
    }
  }

  private static void addParticipants(Connection connection, int sessionId, List<Integer> students)
      throws SQLException {
    try (PreparedStatement statement = connection.prepareStatement(ADD_PARTICIPANT_SQL)) {
      for (int studentId : students) {
        statement.setInt(1, sessionId);
        statement.setInt(2, studentId);
        statement.addBatch();
      }
      statement.executeBatch();
    }
  }

  private static void bindSlot(PreparedStatement statement, int firstIndex, TimeSlot slot)
      throws SQLException {
    statement.setObject(firstIndex, slot.start());
    statement.setInt(firstIndex + 1, slot.durationMinutes());
  }

  private static Session toSession(ResultSet row) throws SQLException {
    LocalDateTime start = row.getObject("scheduled_for", LocalDateTime.class);
    TimeSlot slot = new TimeSlot(start, row.getInt("duration_min"));
    return new Session(
        row.getInt("session_id"),
        row.getInt("tutor_id"),
        row.getInt("subject_id"),
        slot,
        SessionStatus.valueOf(row.getString("status")),
        row.getObject("supersedes_session_id", Integer.class));
  }

  private static Participant toParticipant(ResultSet row) throws SQLException {
    return new Participant(
        row.getInt("student_id"), Attendance.valueOf(row.getString("attendance")));
  }
}

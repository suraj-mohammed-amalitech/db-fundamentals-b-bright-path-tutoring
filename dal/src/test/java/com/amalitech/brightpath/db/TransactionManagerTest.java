package com.amalitech.brightpath.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.amalitech.brightpath.dao.JdbcSessionDao;
import com.amalitech.brightpath.dao.JdbcTutorDao;
import com.amalitech.brightpath.model.Attendance;
import com.amalitech.brightpath.model.AttendanceChange;
import com.amalitech.brightpath.model.NewTutor;
import com.amalitech.brightpath.support.TestDatabase;
import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

class TransactionManagerTest {

  private static final String CURRENT_STAFF_SQL =
      "SELECT current_setting('app.current_staff', true)::integer WHERE ? IS NOT NULL";
  private static final String STAFF_ID_SQL = "SELECT staff_id FROM staff WHERE full_name = ?";
  private static final String COUNT_TUTORS_NAMED_SQL =
      "SELECT count(*) FROM tutor WHERE full_name = ?";
  private static final String FIRST_STUDENT_SQL =
      "SELECT min(student_id) FROM session_participant WHERE session_id = ?";
  private static final int SEEDED_SESSION_ID = 1;

  private final TransactionManager transactions =
      new TransactionManager(TestDatabase.dataSource());
  private final JdbcTutorDao tutors = new JdbcTutorDao();

  @Test
  void inTransactionMakesTheGivenStaffMemberTheActingStaff() {
    int actingStaff =
        transactions.inTransaction(
            frontDeskId(), c -> TestDatabase.queryInt(c, CURRENT_STAFF_SQL, "now"));

    assertEquals(frontDeskId(), actingStaff);
  }

  @Test
  void inTransactionCommitsTheWork() {
    String name = "Committed Tutor";
    int id =
        transactions.inTransaction(frontDeskId(), c -> tutors.create(c, new NewTutor(name)).id());
    try {
      assertEquals(1, countTutorsNamed(name));
    } finally {
      transactions.inTransaction(frontDeskId(), c -> tutors.delete(c, id));
    }
  }

  @Test
  void aRuntimeFailureRollsBackEverythingAndIsRethrownUnchanged() {
    String name = "Rolled Back Tutor";
    IllegalStateException failure = new IllegalStateException("step two failed");

    IllegalStateException thrown =
        assertThrows(
            IllegalStateException.class,
            () ->
                transactions.inTransaction(
                    frontDeskId(),
                    c -> {
                      tutors.create(c, new NewTutor(name));
                      throw failure;
                    }));

    assertSame(failure, thrown);
    assertEquals(0, countTutorsNamed(name));
  }

  @Test
  void anSqlFailureIsReportedAsADataAccessExceptionWithTheOriginalCause() {
    SQLException cause = new SQLException("broken", "XX000");

    DataAccessException thrown =
        assertThrows(
            DataAccessException.class,
            () ->
                transactions.inTransaction(
                    frontDeskId(),
                    c -> {
                      throw cause;
                    }));

    assertSame(cause, thrown.getCause());
  }

  @Test
  void readRefusesChangesBecauseNoStaffMemberIsActing() {
    JdbcSessionDao sessions = new JdbcSessionDao();

    DataAccessException thrown =
        assertThrows(
            DataAccessException.class,
            () ->
                transactions.read(
                    c -> sessions.updateAttendance(c, markFirstStudentNoShow(c))));

    assertEquals(FailureReason.NO_ACTING_STAFF, thrown.reason());
  }

  @Test
  void aFailedRollbackIsAttachedToTheOriginalFailure() throws SQLException {
    SQLException rollbackFailure = new SQLException("connection lost");
    Connection connection = mock(Connection.class);
    doThrow(rollbackFailure).when(connection).rollback();
    DataSource dataSource = mock(DataSource.class);
    when(dataSource.getConnection()).thenReturn(connection);

    IllegalStateException thrown =
        assertThrows(
            IllegalStateException.class,
            () ->
                new TransactionManager(dataSource)
                    .read(
                        c -> {
                          throw new IllegalStateException("work failed");
                        }));

    assertSame(rollbackFailure, thrown.getSuppressed()[0]);
  }

  @Test
  void aConnectionThatCannotBeOpenedIsReportedWithItsCause() throws SQLException {
    SQLException refused = new SQLException("connection refused", "08001");
    DataSource dataSource = mock(DataSource.class);
    when(dataSource.getConnection()).thenThrow(refused);

    DataAccessException thrown =
        assertThrows(
            DataAccessException.class, () -> new TransactionManager(dataSource).read(c -> null));

    assertSame(refused, thrown.getCause());
  }

  /** An attendance change, which the audit must attribute to a staff member. */
  private static AttendanceChange markFirstStudentNoShow(Connection connection)
      throws SQLException {
    int studentId = TestDatabase.queryInt(connection, FIRST_STUDENT_SQL, SEEDED_SESSION_ID);
    return new AttendanceChange(SEEDED_SESSION_ID, studentId, Attendance.NO_SHOW);
  }

  private int frontDeskId() {
    return transactions.read(c -> TestDatabase.queryInt(c, STAFF_ID_SQL, "Front Desk"));
  }

  private int countTutorsNamed(String name) {
    return transactions.read(c -> TestDatabase.queryInt(c, COUNT_TUTORS_NAMED_SQL, name));
  }
}

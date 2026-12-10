package com.amalitech.brightpath.dao;

import static org.junit.jupiter.api.Assertions.assertThrows;

import com.amalitech.brightpath.db.DataAccessException;
import com.amalitech.brightpath.model.AttendanceChange;
import com.amalitech.brightpath.model.Attendance;
import com.amalitech.brightpath.model.NewSession;
import com.amalitech.brightpath.model.NewTutor;
import com.amalitech.brightpath.model.SessionStatus;
import com.amalitech.brightpath.model.TimeSlot;
import com.amalitech.brightpath.model.Tutor;
import com.amalitech.brightpath.support.TestDatabase;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/** Every DAO operation reports a broken connection as a DataAccessException, with the cause. */
class ClosedConnectionTest {

  private static final TimeSlot SLOT = TimeSlot.standardHourAt(LocalDateTime.of(2025, 3, 3, 9, 0));

  private static Connection closed;

  private final JdbcTutorDao tutors = new JdbcTutorDao();
  private final JdbcSessionDao sessions = new JdbcSessionDao();
  private final JdbcDirectoryDao directory = new JdbcDirectoryDao();

  @BeforeAll
  static void openAndCloseAConnection() throws SQLException {
    closed = TestDatabase.dataSource().getConnection();
    closed.close();
  }

  @AfterAll
  static void forgetTheConnection() {
    closed = null;
  }

  @TestFactory
  Stream<DynamicTest> everyOperationWrapsTheSqlFailure() {
    Map<String, Consumer<Connection>> operations = Map.ofEntries(
        Map.entry("tutors.create", c -> tutors.create(c, new NewTutor("X"))),
        Map.entry("tutors.findById", c -> tutors.findById(c, 1)),
        Map.entry("tutors.findAll", tutors::findAll),
        Map.entry("tutors.findActive", tutors::findActive),
        Map.entry("tutors.update", c -> tutors.update(c, new Tutor(1, "X", true))),
        Map.entry("tutors.delete", c -> tutors.delete(c, 1)),
        Map.entry("sessions.create",
            c -> sessions.create(c, new NewSession(1, 1, SLOT, List.of(1)))),
        Map.entry("sessions.findById", c -> sessions.findById(c, 1)),
        Map.entry("sessions.findByTutorOn", c -> sessions.findByTutorOn(c, 1, LocalDate.now())),
        Map.entry("sessions.findParticipants", c -> sessions.findParticipants(c, 1)),
        Map.entry("sessions.updateStatus",
            c -> sessions.updateStatus(c, 1, SessionStatus.CANCELLED)),
        Map.entry("sessions.updateAttendance",
            c -> sessions.updateAttendance(c, new AttendanceChange(1, 1, Attendance.NO_SHOW))),
        Map.entry("sessions.reschedule", c -> sessions.reschedule(c, 1, SLOT)),
        Map.entry("sessions.findRescheduleChain", c -> sessions.findRescheduleChain(c, 1)),
        Map.entry("sessions.delete", c -> sessions.delete(c, 1)),
        Map.entry("directory.findActiveStaffId", c -> directory.findActiveStaffId(c, "X")));
    return operations.entrySet().stream()
        .map(operation -> DynamicTest.dynamicTest(operation.getKey(),
            () -> assertThrows(DataAccessException.class,
                () -> operation.getValue().accept(closed))));
  }
}

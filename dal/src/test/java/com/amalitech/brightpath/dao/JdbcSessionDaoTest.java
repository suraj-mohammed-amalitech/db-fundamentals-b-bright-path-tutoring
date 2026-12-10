package com.amalitech.brightpath.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.amalitech.brightpath.db.DataAccessException;
import com.amalitech.brightpath.db.FailureReason;
import com.amalitech.brightpath.model.Attendance;
import com.amalitech.brightpath.model.AttendanceChange;
import com.amalitech.brightpath.model.NewSession;
import com.amalitech.brightpath.model.Participant;
import com.amalitech.brightpath.model.Session;
import com.amalitech.brightpath.model.SessionStatus;
import com.amalitech.brightpath.model.TimeSlot;
import com.amalitech.brightpath.support.DatabaseTest;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class JdbcSessionDaoTest extends DatabaseTest {

  private static final int UNKNOWN_ID = 999_999;
  private static final LocalDateTime FREE_SLOT = LocalDateTime.of(2025, 3, 3, 15, 0);
  private static final LocalDateTime LATER_SLOT = FREE_SLOT.plusDays(1);
  /** Every seeded rate starts on 2025-01-01. */
  private static final LocalDateTime BEFORE_ANY_RATE = LocalDateTime.of(2024, 12, 16, 15, 0);

  /** Seeded ids, kept from sessions.csv: Abena's Science session was booked three times. */
  private static final int ABENA_FIRST_BOOKING = 36;
  private static final int ABENA_SECOND_BOOKING = 37;
  private static final int ABENA_SESSION_THAT_TOOK_PLACE = 38;
  private static final int ADJEI_SESSION_AT_13 = 39;
  private static final int ADJEI_SESSION_AT_16 = 29;
  private static final LocalDateTime ADJEI_BOOKED_AT = LocalDateTime.of(2025, 2, 25, 13, 0);

  private final JdbcSessionDao sessions = new JdbcSessionDao();
  private int owusu;
  private int french;
  private int fiifi;
  private int esi;

  @BeforeEach
  void lookUpIds() throws SQLException {
    owusu = tutorId("Ms Owusu");
    french = subjectId("French");
    fiifi = studentId("Fiifi Tetteh");
    esi = studentId("Esi Quaye");
  }

  @Test
  void createBooksTheSessionAsScheduled() {
    Session booked = book(List.of(fiifi));

    assertEquals(
        new Session(booked.id(), owusu, french, TimeSlot.standardHourAt(FREE_SLOT),
            SessionStatus.SCHEDULED, null),
        booked);
  }

  @Test
  void createAddsEveryStudentOfAGroupSessionAsBooked() {
    Session booked = book(List.of(fiifi, esi));

    assertEquals(
        List.of(new Participant(esi, Attendance.BOOKED), new Participant(fiifi, Attendance.BOOKED)),
        sessions.findParticipants(connection, booked.id()));
  }

  @Test
  void createIsRefusedWhenTheTutorIsAlreadyBooked() throws SQLException {
    NewSession clash =
        new NewSession(tutorId("Mr Adjei"), subjectId("Maths"),
            TimeSlot.standardHourAt(ADJEI_BOOKED_AT), List.of(studentId("Kojo Mensah")));

    DataAccessException thrown =
        assertThrows(DataAccessException.class, () -> sessions.create(connection, clash));

    assertEquals(FailureReason.DOUBLE_BOOKING, thrown.reason());
  }

  @Test
  void createIsRefusedForARetiredTutor() {
    JdbcTutorDao tutors = new JdbcTutorDao();
    tutors.update(connection, tutors.findById(connection, owusu).get().retired());

    DataAccessException thrown =
        assertThrows(DataAccessException.class, () -> book(List.of(fiifi)));

    assertEquals(FailureReason.RULE_VIOLATION, thrown.reason());
  }

  @Test
  void createIsRefusedForAStudentWithNoRateOnThatDay() {
    NewSession beforeFirstRate =
        new NewSession(owusu, french, TimeSlot.standardHourAt(BEFORE_ANY_RATE), List.of(fiifi));

    DataAccessException thrown =
        assertThrows(DataAccessException.class, () -> sessions.create(connection, beforeFirstRate));

    assertEquals(FailureReason.RULE_VIOLATION, thrown.reason());
  }

  @Test
  void findByIdReturnsAStoredRescheduledBooking() {
    Session tookPlace = sessions.findById(connection, ABENA_SESSION_THAT_TOOK_PLACE).get();

    assertEquals(ABENA_SECOND_BOOKING, tookPlace.supersedesSessionId());
  }

  @Test
  void findByIdIsEmptyForAnUnknownId() {
    assertTrue(sessions.findById(connection, UNKNOWN_ID).isEmpty());
  }

  @Test
  void findByTutorOnListsThatDaysSessionsInTimeOrder() throws SQLException {
    List<Integer> ids =
        sessions.findByTutorOn(connection, tutorId("Mr Adjei"), ADJEI_BOOKED_AT.toLocalDate())
            .stream()
            .map(Session::id)
            .toList();

    assertEquals(List.of(ADJEI_SESSION_AT_13, ADJEI_SESSION_AT_16), ids);
  }

  @Test
  void findByTutorOnIsEmptyForADayWithNoSessions() {
    assertTrue(sessions.findByTutorOn(connection, owusu, LocalDate.of(2025, 2, 3)).isEmpty());
  }

  @Test
  void updateStatusCarriesTheStatusToEveryStudent() {
    Session booked = book(List.of(fiifi, esi));

    sessions.updateStatus(connection, booked.id(), SessionStatus.CANCELLED);

    assertTrue(sessions.findParticipants(connection, booked.id()).stream()
        .allMatch(participant -> participant.attendance() == Attendance.CANCELLED));
  }

  @Test
  void updateStatusIsRefusedOnceTheSessionHasTakenPlace() {
    DataAccessException thrown =
        assertThrows(DataAccessException.class,
            () -> sessions.updateStatus(
                connection, ABENA_SESSION_THAT_TOOK_PLACE, SessionStatus.CANCELLED));

    assertEquals(FailureReason.RULE_VIOLATION, thrown.reason());
  }

  @Test
  void updateStatusReturnsFalseForAnUnknownSession() {
    assertFalse(sessions.updateStatus(connection, UNKNOWN_ID, SessionStatus.CANCELLED));
  }

  @Test
  void updateAttendanceKeepsOneStudentsNoShowWhenTheSessionIsCompleted() {
    Session booked = book(List.of(fiifi, esi));
    sessions.updateAttendance(
        connection, new AttendanceChange(booked.id(), fiifi, Attendance.NO_SHOW));

    sessions.updateStatus(connection, booked.id(), SessionStatus.COMPLETED);

    assertEquals(
        List.of(
            new Participant(esi, Attendance.ATTENDED), new Participant(fiifi, Attendance.NO_SHOW)),
        sessions.findParticipants(connection, booked.id()));
  }

  @Test
  void updateAttendanceReturnsFalseForAStudentNotInTheSession() {
    Session booked = book(List.of(fiifi));

    assertFalse(sessions.updateAttendance(
        connection, new AttendanceChange(booked.id(), esi, Attendance.NO_SHOW)));
  }

  @Test
  void rescheduleBooksANewSessionThatReplacesTheOldOne() {
    Session booked = book(List.of(fiifi));

    Session moved =
        sessions.reschedule(connection, booked.id(), TimeSlot.standardHourAt(LATER_SLOT));

    assertEquals(booked.id(), moved.supersedesSessionId());
  }

  @Test
  void rescheduleMarksTheOldBookingRescheduled() {
    Session booked = book(List.of(fiifi));

    sessions.reschedule(connection, booked.id(), TimeSlot.standardHourAt(LATER_SLOT));

    Session old = sessions.findById(connection, booked.id()).get();
    assertEquals(SessionStatus.RESCHEDULED, old.status());
  }

  @Test
  void rescheduleMovesTheStudentsAcross() {
    Session booked = book(List.of(fiifi, esi));

    Session moved =
        sessions.reschedule(connection, booked.id(), TimeSlot.standardHourAt(LATER_SLOT));

    assertEquals(2, sessions.findParticipants(connection, moved.id()).size());
  }

  @Test
  void rescheduleThrowsForAnUnknownSession() {
    TimeSlot slot = TimeSlot.standardHourAt(LATER_SLOT);

    assertThrows(
        IllegalArgumentException.class, () -> sessions.reschedule(connection, UNKNOWN_ID, slot));
  }

  @Test
  void rescheduleIsRefusedForASessionThatAlreadyTookPlace() {
    TimeSlot slot = TimeSlot.standardHourAt(LATER_SLOT);

    DataAccessException thrown =
        assertThrows(DataAccessException.class,
            () -> sessions.reschedule(connection, ABENA_SESSION_THAT_TOOK_PLACE, slot));

    assertEquals(FailureReason.RULE_VIOLATION, thrown.reason());
  }

  @Test
  void findRescheduleChainReturnsEveryBookingOldestFirst() {
    List<Integer> ids =
        sessions.findRescheduleChain(connection, ABENA_SESSION_THAT_TOOK_PLACE).stream()
            .map(Session::id)
            .toList();

    assertEquals(
        List.of(ABENA_FIRST_BOOKING, ABENA_SECOND_BOOKING, ABENA_SESSION_THAT_TOOK_PLACE), ids);
  }

  @Test
  void deleteRemovesTheSessionAndItsStudents() {
    Session booked = book(List.of(fiifi));

    sessions.delete(connection, booked.id());

    assertTrue(sessions.findParticipants(connection, booked.id()).isEmpty());
  }

  @Test
  void deleteReturnsFalseForAnUnknownSession() {
    assertFalse(sessions.delete(connection, UNKNOWN_ID));
  }

  @Test
  void deleteIsRefusedForABookingThatALaterOneReplaced() {
    DataAccessException thrown =
        assertThrows(DataAccessException.class,
            () -> sessions.delete(connection, ABENA_SECOND_BOOKING));

    assertEquals(FailureReason.REFERENCE_VIOLATION, thrown.reason());
  }

  private Session book(List<Integer> studentIds) {
    return sessions.create(
        connection, new NewSession(owusu, french, TimeSlot.standardHourAt(FREE_SLOT), studentIds));
  }
}

package com.amalitech.brightpath.demo;

import com.amalitech.brightpath.dao.DataAccess;
import com.amalitech.brightpath.db.FailureReason;
import com.amalitech.brightpath.db.TransactionManager;
import com.amalitech.brightpath.db.TransactionWork;
import com.amalitech.brightpath.model.Attendance;
import com.amalitech.brightpath.model.AttendanceChange;
import com.amalitech.brightpath.model.NewSession;
import com.amalitech.brightpath.model.NewTutor;
import com.amalitech.brightpath.model.Session;
import com.amalitech.brightpath.model.SessionStatus;
import com.amalitech.brightpath.model.TimeSlot;
import com.amalitech.brightpath.model.Tutor;
import java.io.PrintStream;
import java.sql.Connection;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Walks through full CRUD on tutors and sessions against the seeded database, including the
 * changes the database must refuse. Everything it creates is removed at the end.
 */
public final class BrightPathDemo {

  static final String ACTING_STAFF = "Front Desk";
  static final String SUBJECT = "French";
  static final String FIRST_STUDENT = "Fiifi Tetteh";
  static final String SECOND_STUDENT = "Esi Quaye";
  static final String NEW_TUTOR = "Mr Asante";
  static final String NEW_TUTOR_CORRECTED = "Mr Kofi Asante";

  /** The Monday after "today" (2025-02-28). */
  static final LocalDateTime FIRST_BOOKING = LocalDateTime.of(2025, 3, 3, 15, 0);
  static final LocalDateTime CLASHING_BOOKING = FIRST_BOOKING.plusMinutes(30);
  static final LocalDateTime MOVED_BOOKING = FIRST_BOOKING.plusDays(1);

  private final TransactionManager transactions;
  private final DataAccess data;
  private final PrintStream out;
  private final RefusalCheck refusals;

  public BrightPathDemo(TransactionManager transactions, DataAccess data, PrintStream out) {
    this.transactions = Objects.requireNonNull(transactions, "transactions");
    this.data = Objects.requireNonNull(data, "data");
    this.out = Objects.requireNonNull(out, "out");
    this.refusals = new RefusalCheck(out);
  }

  public void run() {
    References references = transactions.read(this::lookUpReferences);
    try (DemoCleanup cleanup = new DemoCleanup(transactions, data, references.staffId())) {
      Tutor tutor = hireTutor(references, cleanup);
      Session booking = bookGroupSession(references, tutor, cleanup);
      refuseDoubleBooking(references, tutor);
      refuseChangeWithoutStaff(booking);
      Session moved = reschedule(references, booking, cleanup);
      completeWithOneNoShow(references, moved);
      retireInsteadOfDeleting(references, tutor);
      cleanup.report(out);
    }
  }

  private References lookUpReferences(Connection connection) {
    return new References(
        required(data.directory().findActiveStaffId(connection, ACTING_STAFF), ACTING_STAFF),
        required(data.directory().findSubjectId(connection, SUBJECT), SUBJECT),
        required(data.directory().findStudentId(connection, FIRST_STUDENT), FIRST_STUDENT),
        required(data.directory().findStudentId(connection, SECOND_STUDENT), SECOND_STUDENT));
  }

  private Tutor hireTutor(References references, DemoCleanup cleanup) {
    heading("1. Tutor create, read, update: hire " + NEW_TUTOR);
    Tutor hired = asStaff(references, c -> data.tutors().create(c, new NewTutor(NEW_TUTOR)));
    cleanup.trackTutor(hired.id());
    out.println("  Created: " + hired);
    Tutor corrected = hired.withFullName(NEW_TUTOR_CORRECTED);
    asStaff(references, c -> data.tutors().update(c, corrected));
    Tutor readBack = read(c -> data.tutors().findById(c, hired.id())).orElseThrow();
    out.println("  After update: " + readBack);
    out.println("  Bookable tutors: " + read(c -> data.tutors().findActive(c)).size());
    return readBack;
  }

  private Session bookGroupSession(References references, Tutor tutor, DemoCleanup cleanup) {
    heading("2. Session create: one group session with " + tutor.fullName());
    NewSession booking = new NewSession(
        tutor.id(), references.subjectId(), TimeSlot.standardHourAt(FIRST_BOOKING),
        List.of(references.firstStudentId(), references.secondStudentId()));
    Session created = asStaff(references, c -> data.sessions().create(c, booking));
    cleanup.trackSession(created.id());
    out.println("  Booked: " + created);
    out.println("  Students: " + read(c -> data.sessions().findParticipants(c, created.id())));
    return created;
  }

  private void refuseDoubleBooking(References references, Tutor tutor) {
    heading("3. The same tutor at " + CLASHING_BOOKING.toLocalTime() + ", overlapping it");
    NewSession clash = new NewSession(
        tutor.id(), references.subjectId(), TimeSlot.standardHourAt(CLASHING_BOOKING),
        List.of(references.firstStudentId()));
    Runnable attempt = () -> asStaff(references, c -> data.sessions().create(c, clash));
    refusals.expect("a double-booking", FailureReason.DOUBLE_BOOKING, attempt);
  }

  private void refuseChangeWithoutStaff(Session booking) {
    heading("4. Cancelling it without saying which staff member is acting");
    SessionStatus cancelled = SessionStatus.CANCELLED;
    int id = booking.id();
    Runnable attempt = () -> read(c -> data.sessions().updateStatus(c, id, cancelled));
    refusals.expect("a change with no staff member", FailureReason.NO_ACTING_STAFF, attempt);
  }

  private Session reschedule(References references, Session booking, DemoCleanup cleanup) {
    heading("5. Session update: move it to " + MOVED_BOOKING);
    Session moved = asStaff(references, c ->
        data.sessions().reschedule(c, booking.id(), TimeSlot.standardHourAt(MOVED_BOOKING)));
    cleanup.trackSession(moved.id());
    out.println("  History: " + read(c -> data.sessions().findRescheduleChain(c, moved.id())));
    out.println("  Students moved across: "
        + read(c -> data.sessions().findParticipants(c, moved.id())));
    return moved;
  }

  private void completeWithOneNoShow(References references, Session session) {
    heading("6. Attendance: " + FIRST_STUDENT + " misses it, the session goes ahead");
    AttendanceChange noShow = new AttendanceChange(
        session.id(), references.firstStudentId(), Attendance.NO_SHOW);
    asStaff(references, c -> data.sessions().updateAttendance(c, noShow));
    asStaff(references, c ->
        data.sessions().updateStatus(c, session.id(), SessionStatus.COMPLETED));
    out.println("  Students: " + read(c -> data.sessions().findParticipants(c, session.id())));
  }

  private void retireInsteadOfDeleting(References references, Tutor tutor) {
    heading("7. Tutor delete: " + tutor.fullName() + " now has session history");
    Runnable attempt = () -> asStaff(references, c -> data.tutors().delete(c, tutor.id()));
    refusals.expect("deleting a tutor with sessions", FailureReason.REFERENCE_VIOLATION, attempt);
    asStaff(references, c -> data.tutors().update(c, tutor.retired()));
    Tutor retired = read(c -> data.tutors().findById(c, tutor.id())).orElseThrow();
    out.println("  Retired instead: " + retired);
  }

  private <T> T asStaff(References references, TransactionWork<T> work) {
    return transactions.inTransaction(references.staffId(), work);
  }

  private <T> T read(TransactionWork<T> work) {
    return transactions.read(work);
  }

  private void heading(String text) {
    out.println();
    out.println(text);
  }

  private static <T> T required(Optional<T> value, String name) {
    return value.orElseThrow(
        () -> new IllegalStateException(name + " not found: load schema/03_seed.sql first"));
  }
}

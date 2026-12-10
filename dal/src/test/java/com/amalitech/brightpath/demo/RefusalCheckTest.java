package com.amalitech.brightpath.demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.amalitech.brightpath.db.DataAccessException;
import com.amalitech.brightpath.db.FailureReason;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;

class RefusalCheckTest {

  private static final DataAccessException DOUBLE_BOOKING =
      new DataAccessException("booking", new SQLException("ERROR: clash\n  Detail: x", "23P01"));

  private final ByteArrayOutputStream printed = new ByteArrayOutputStream();
  private final RefusalCheck check =
      new RefusalCheck(new PrintStream(printed, true, StandardCharsets.UTF_8));

  @Test
  void anExpectedRefusalIsReportedWithTheDatabasesReason() {
    check.expect("a clash", FailureReason.DOUBLE_BOOKING, () -> {
      throw DOUBLE_BOOKING;
    });

    assertEquals(
        "  Refused (DOUBLE_BOOKING): ERROR: clash" + System.lineSeparator(),
        printed.toString(StandardCharsets.UTF_8));
  }

  @Test
  void aRefusalForADifferentReasonIsRethrownUnchanged() {
    DataAccessException thrown =
        assertThrows(DataAccessException.class,
            () -> check.expect("a clash", FailureReason.NO_ACTING_STAFF, () -> {
              throw DOUBLE_BOOKING;
            }));

    assertSame(DOUBLE_BOOKING, thrown);
  }

  @Test
  void anAttemptTheDatabaseAcceptsIsAFailure() {
    assertThrows(IllegalStateException.class,
        () -> check.expect("a clash", FailureReason.DOUBLE_BOOKING, () -> { }));
  }
}

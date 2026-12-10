package com.amalitech.brightpath.db;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.SQLException;
import org.junit.jupiter.api.Test;

class DataAccessExceptionTest {

  private static final SQLException EXCLUSION_VIOLATION =
      new SQLException(
          "ERROR: conflicting key value violates exclusion constraint\n  Detail: Key (...)",
          "23P01");

  @Test
  void sqlStateComesFromTheDatabaseError() {
    assertEquals("23P01", new DataAccessException("booking", EXCLUSION_VIOLATION).sqlState());
  }

  @Test
  void reasonIsReadFromTheSqlState() {
    DataAccessException failure = new DataAccessException("booking", EXCLUSION_VIOLATION);

    assertEquals(FailureReason.DOUBLE_BOOKING, failure.reason());
  }

  @Test
  void databaseMessageKeepsOnlyTheFirstLine() {
    DataAccessException failure = new DataAccessException("booking", EXCLUSION_VIOLATION);

    assertEquals(
        "ERROR: conflicting key value violates exclusion constraint", failure.databaseMessage());
  }

  @Test
  void databaseMessageIsEmptyWhenTheDatabaseGaveNone() {
    DataAccessException failure = new DataAccessException("booking", new SQLException(""));

    assertEquals("", failure.databaseMessage());
  }
}

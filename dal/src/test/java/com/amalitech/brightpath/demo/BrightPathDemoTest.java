package com.amalitech.brightpath.demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import com.amalitech.brightpath.dao.DataAccess;
import com.amalitech.brightpath.dao.DirectoryDao;
import com.amalitech.brightpath.dao.JdbcSessionDao;
import com.amalitech.brightpath.dao.JdbcTutorDao;
import com.amalitech.brightpath.db.TransactionManager;
import com.amalitech.brightpath.support.TestDatabase;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

/** Runs the real demo once against the test database, then checks what it did. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BrightPathDemoTest {

  private static final String COUNTS_SQL =
      "SELECT (SELECT count(*) FROM tutor) * 1000 + (SELECT count(*) FROM session)"
          + " WHERE ? IS NOT NULL";

  private final TransactionManager transactions =
      new TransactionManager(TestDatabase.dataSource());
  private String output;
  private int countsBefore;

  @BeforeAll
  void runTheDemo() {
    countsBefore = counts();
    ByteArrayOutputStream printed = new ByteArrayOutputStream();
    new BrightPathDemo(transactions, DataAccess.jdbc(),
        new PrintStream(printed, true, StandardCharsets.UTF_8)).run();
    output = printed.toString(StandardCharsets.UTF_8);
  }

  @Test
  void theDoubleBookingIsRefusedByTheDatabase() {
    assertTrue(output.contains("Refused (DOUBLE_BOOKING)"));
  }

  @Test
  void aChangeWithNoActingStaffIsRefused() {
    assertTrue(output.contains("Refused (NO_ACTING_STAFF)"));
  }

  @Test
  void aTutorWithSessionsCannotBeDeletedSoIsRetired() {
    assertTrue(output.contains("Retired instead: Tutor[") && output.contains("active=false]"));
  }

  @Test
  void theStudentWhoMissedTheSessionKeepsTheirNoShow() {
    assertTrue(output.contains("attendance=NO_SHOW]"));
  }

  @Test
  void theDemoRemovesEveryRowItCreated() {
    assertEquals(countsBefore, counts());
  }

  @Test
  void missingSeedDataIsReportedBeforeAnythingIsChanged() {
    DataAccess withoutSeed =
        new DataAccess(new JdbcTutorDao(), new JdbcSessionDao(), mock(DirectoryDao.class));
    BrightPathDemo demo =
        new BrightPathDemo(transactions, withoutSeed, new PrintStream(new ByteArrayOutputStream()));

    assertThrows(IllegalStateException.class, demo::run);
  }

  private int counts() {
    return transactions.read(connection -> TestDatabase.queryInt(connection, COUNTS_SQL, "now"));
  }
}

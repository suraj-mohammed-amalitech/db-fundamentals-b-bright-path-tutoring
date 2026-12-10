package com.amalitech.brightpath.support;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

/**
 * Gives each test a connection in an open transaction, acting as the Front Desk, and rolls it
 * back afterwards, so every test starts from the seeded data.
 */
public abstract class DatabaseTest {

  protected static final String FRONT_DESK = "Front Desk";

  private static final String STAFF_ID_SQL = "SELECT staff_id FROM staff WHERE full_name = ?";
  private static final String STUDENT_ID_SQL =
      "SELECT student_id FROM student WHERE full_name = ?";
  private static final String TUTOR_ID_SQL = "SELECT tutor_id FROM tutor WHERE full_name = ?";
  private static final String SUBJECT_ID_SQL = "SELECT subject_id FROM subject WHERE name = ?";
  private static final String SET_ACTING_STAFF_SQL =
      "SELECT set_config('app.current_staff', ?, true)";

  protected Connection connection;

  @BeforeEach
  void openTransactionAsFrontDesk() throws SQLException {
    connection = TestDatabase.dataSource().getConnection();
    connection.setAutoCommit(false);
    int frontDeskId = TestDatabase.queryInt(connection, STAFF_ID_SQL, FRONT_DESK);
    try (PreparedStatement statement = connection.prepareStatement(SET_ACTING_STAFF_SQL)) {
      statement.setString(1, Integer.toString(frontDeskId));
      statement.execute();
    }
  }

  @AfterEach
  void rollBackAndClose() throws SQLException {
    connection.rollback();
    connection.close();
  }

  protected int studentId(String fullName) throws SQLException {
    return TestDatabase.queryInt(connection, STUDENT_ID_SQL, fullName);
  }

  protected int tutorId(String fullName) throws SQLException {
    return TestDatabase.queryInt(connection, TUTOR_ID_SQL, fullName);
  }

  protected int subjectId(String name) throws SQLException {
    return TestDatabase.queryInt(connection, SUBJECT_ID_SQL, name);
  }
}

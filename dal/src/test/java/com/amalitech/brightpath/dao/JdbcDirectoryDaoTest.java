package com.amalitech.brightpath.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.amalitech.brightpath.support.DatabaseTest;
import com.amalitech.brightpath.support.TestDatabase;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class JdbcDirectoryDaoTest extends DatabaseTest {

  private final JdbcDirectoryDao directory = new JdbcDirectoryDao();

  @Test
  void findActiveStaffIdFindsAnActiveStaffMember() throws SQLException {
    int expected = idOf("SELECT staff_id FROM staff WHERE full_name = ?", FRONT_DESK);

    assertEquals(Optional.of(expected), directory.findActiveStaffId(connection, FRONT_DESK));
  }

  @Test
  void findActiveStaffIdLeavesOutAStaffMemberWhoLeft() throws SQLException {
    try (PreparedStatement statement =
        connection.prepareStatement("UPDATE staff SET active = false WHERE full_name = ?")) {
      statement.setString(1, FRONT_DESK);
      statement.executeUpdate();
    }

    assertTrue(directory.findActiveStaffId(connection, FRONT_DESK).isEmpty());
  }

  @Test
  void findStudentIdFindsASeededStudent() throws SQLException {
    assertEquals(
        Optional.of(studentId("Abena Osei")), directory.findStudentId(connection, "Abena Osei"));
  }

  @Test
  void findStudentIdIsEmptyForAnUnknownName() {
    assertTrue(directory.findStudentId(connection, "Nobody Known").isEmpty());
  }

  @Test
  void findSubjectIdFindsASeededSubject() throws SQLException {
    assertEquals(Optional.of(subjectId("Science")), directory.findSubjectId(connection, "Science"));
  }

  private int idOf(String sql, String name) throws SQLException {
    return TestDatabase.queryInt(connection, sql, name);
  }
}

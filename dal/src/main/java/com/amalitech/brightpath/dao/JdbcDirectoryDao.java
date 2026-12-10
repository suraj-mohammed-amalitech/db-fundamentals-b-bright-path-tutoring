package com.amalitech.brightpath.dao;

import com.amalitech.brightpath.db.DataAccessException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Optional;

public final class JdbcDirectoryDao implements DirectoryDao {

  private static final String FIND_ACTIVE_STAFF_SQL =
      "SELECT staff_id FROM staff WHERE full_name = ? AND active";

  private static final String FIND_STUDENT_SQL =
      "SELECT student_id FROM student WHERE full_name = ?";

  private static final String FIND_SUBJECT_SQL = "SELECT subject_id FROM subject WHERE name = ?";

  @Override
  public Optional<Integer> findActiveStaffId(Connection connection, String fullName) {
    return findId(connection, FIND_ACTIVE_STAFF_SQL, fullName);
  }

  @Override
  public Optional<Integer> findStudentId(Connection connection, String fullName) {
    return findId(connection, FIND_STUDENT_SQL, fullName);
  }

  @Override
  public Optional<Integer> findSubjectId(Connection connection, String name) {
    return findId(connection, FIND_SUBJECT_SQL, name);
  }

  private static Optional<Integer> findId(Connection connection, String sql, String name) {
    try (PreparedStatement statement = connection.prepareStatement(sql)) {
      statement.setString(1, name);
      return ResultSets.first(statement, row -> row.getInt(1));
    } catch (SQLException e) {
      throw new DataAccessException("could not look up " + name, e);
    }
  }
}

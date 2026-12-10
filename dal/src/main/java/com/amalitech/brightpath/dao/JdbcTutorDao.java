package com.amalitech.brightpath.dao;

import com.amalitech.brightpath.db.DataAccessException;
import com.amalitech.brightpath.model.NewTutor;
import com.amalitech.brightpath.model.Tutor;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public final class JdbcTutorDao implements TutorDao {

  private static final String INSERT_SQL =
      """
      INSERT INTO tutor (full_name)
      VALUES (?)
      RETURNING tutor_id, full_name, active
      """;

  private static final String FIND_BY_ID_SQL =
      """
      SELECT tutor_id, full_name, active
      FROM tutor
      WHERE tutor_id = ?
      """;

  private static final String FIND_ALL_SQL =
      """
      SELECT tutor_id, full_name, active
      FROM tutor
      ORDER BY tutor_id
      """;

  private static final String FIND_ACTIVE_SQL =
      """
      SELECT tutor_id, full_name, active
      FROM tutor
      WHERE active
      ORDER BY tutor_id
      """;

  private static final String UPDATE_SQL =
      """
      UPDATE tutor
      SET full_name = ?, active = ?
      WHERE tutor_id = ?
      """;

  private static final String DELETE_SQL = "DELETE FROM tutor WHERE tutor_id = ?";

  @Override
  public Tutor create(Connection connection, NewTutor tutor) {
    try (PreparedStatement statement = connection.prepareStatement(INSERT_SQL)) {
      statement.setString(1, tutor.fullName());
      return ResultSets.single(statement, JdbcTutorDao::toTutor);
    } catch (SQLException e) {
      throw new DataAccessException("could not hire tutor " + tutor.fullName(), e);
    }
  }

  @Override
  public Optional<Tutor> findById(Connection connection, int tutorId) {
    try (PreparedStatement statement = connection.prepareStatement(FIND_BY_ID_SQL)) {
      statement.setInt(1, tutorId);
      return ResultSets.first(statement, JdbcTutorDao::toTutor);
    } catch (SQLException e) {
      throw new DataAccessException("could not read tutor " + tutorId, e);
    }
  }

  @Override
  public List<Tutor> findAll(Connection connection) {
    return list(connection, FIND_ALL_SQL);
  }

  @Override
  public List<Tutor> findActive(Connection connection) {
    return list(connection, FIND_ACTIVE_SQL);
  }

  @Override
  public boolean update(Connection connection, Tutor tutor) {
    try (PreparedStatement statement = connection.prepareStatement(UPDATE_SQL)) {
      statement.setString(1, tutor.fullName());
      statement.setBoolean(2, tutor.active());
      statement.setInt(3, tutor.id());
      return statement.executeUpdate() == 1;
    } catch (SQLException e) {
      throw new DataAccessException("could not update tutor " + tutor.id(), e);
    }
  }

  @Override
  public boolean delete(Connection connection, int tutorId) {
    try (PreparedStatement statement = connection.prepareStatement(DELETE_SQL)) {
      statement.setInt(1, tutorId);
      return statement.executeUpdate() == 1;
    } catch (SQLException e) {
      throw new DataAccessException("could not delete tutor " + tutorId, e);
    }
  }

  private static List<Tutor> list(Connection connection, String sql) {
    try (PreparedStatement statement = connection.prepareStatement(sql)) {
      return ResultSets.all(statement, JdbcTutorDao::toTutor);
    } catch (SQLException e) {
      throw new DataAccessException("could not list tutors", e);
    }
  }

  private static Tutor toTutor(ResultSet row) throws SQLException {
    return new Tutor(row.getInt("tutor_id"), row.getString("full_name"), row.getBoolean("active"));
  }
}

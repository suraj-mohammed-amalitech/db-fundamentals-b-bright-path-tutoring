package com.amalitech.brightpath.dao;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Runs a prepared query and maps its rows, closing the result set every time. */
final class ResultSets {

  private ResultSets() {}

  static <T> List<T> all(PreparedStatement statement, RowMapper<T> mapper) throws SQLException {
    try (ResultSet rows = statement.executeQuery()) {
      List<T> results = new ArrayList<>();
      while (rows.next()) {
        results.add(mapper.map(rows));
      }
      return results;
    }
  }

  static <T> Optional<T> first(PreparedStatement statement, RowMapper<T> mapper)
      throws SQLException {
    try (ResultSet rows = statement.executeQuery()) {
      return rows.next() ? Optional.of(mapper.map(rows)) : Optional.empty();
    }
  }

  /** For statements that always return exactly one row, such as INSERT ... RETURNING. */
  static <T> T single(PreparedStatement statement, RowMapper<T> mapper) throws SQLException {
    try (ResultSet rows = statement.executeQuery()) {
      rows.next();
      return mapper.map(rows);
    }
  }
}

package com.amalitech.brightpath.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.amalitech.brightpath.support.DatabaseTest;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.Test;

class ResultSetsTest extends DatabaseTest {

  private static final String THREE_ROWS_SQL = "SELECT generate_series(1, 3)";
  private static final String NO_ROWS_SQL = "SELECT 1 WHERE false";

  @Test
  void allReturnsEveryRowInOrder() throws SQLException {
    try (PreparedStatement statement = connection.prepareStatement(THREE_ROWS_SQL)) {
      assertEquals(List.of(1, 2, 3), ResultSets.all(statement, row -> row.getInt(1)));
    }
  }

  @Test
  void allIsEmptyWhenNoRowsMatch() throws SQLException {
    try (PreparedStatement statement = connection.prepareStatement(NO_ROWS_SQL)) {
      assertTrue(ResultSets.all(statement, row -> row.getInt(1)).isEmpty());
    }
  }

  @Test
  void firstIsEmptyWhenNoRowsMatch() throws SQLException {
    try (PreparedStatement statement = connection.prepareStatement(NO_ROWS_SQL)) {
      assertTrue(ResultSets.first(statement, row -> row.getInt(1)).isEmpty());
    }
  }
}

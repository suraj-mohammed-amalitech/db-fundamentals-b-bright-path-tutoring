package com.amalitech.brightpath.db;

import java.sql.SQLException;

/** A database operation failed. Keeps the original SQLException so its SQLSTATE can be read. */
public final class DataAccessException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  public DataAccessException(String message, SQLException cause) {
    super(message, cause);
  }

  public String sqlState() {
    return ((SQLException) getCause()).getSQLState();
  }

  public FailureReason reason() {
    return FailureReason.fromSqlState(sqlState());
  }

  /** The database's own explanation, without the detail lines PostgreSQL adds after it. */
  public String databaseMessage() {
    return getCause().getMessage().lines().findFirst().orElse("");
  }
}

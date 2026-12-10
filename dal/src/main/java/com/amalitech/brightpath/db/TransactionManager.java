package com.amalitech.brightpath.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Objects;
import javax.sql.DataSource;

/**
 * Runs work in one transaction: everything commits together, or everything is rolled back.
 *
 * <p>The database refuses any change unless {@code app.current_staff} names an active staff
 * member (MODEL.md rule 6), so changes go through {@link #inTransaction(int, TransactionWork)},
 * which sets it for that transaction only.
 */
public final class TransactionManager {

  private static final String SET_ACTING_STAFF_SQL =
      "SELECT set_config('app.current_staff', ?, true)";

  private final DataSource dataSource;

  public TransactionManager(DataSource dataSource) {
    this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
  }

  /** Runs {@code work} on behalf of a staff member; the audit trail records them. */
  public <T> T inTransaction(int actingStaffId, TransactionWork<T> work) {
    return run(
        connection -> {
          setActingStaff(connection, actingStaffId);
          return work.execute(connection);
        });
  }

  /** Runs {@code work} with no acting staff member: reads work, every change is refused. */
  public <T> T read(TransactionWork<T> work) {
    return run(work);
  }

  private <T> T run(TransactionWork<T> work) {
    try (Connection connection = dataSource.getConnection()) {
      connection.setAutoCommit(false);
      return commitOrRollBack(connection, work);
    } catch (SQLException e) {
      throw new DataAccessException("could not open a database connection", e);
    }
  }

  private static <T> T commitOrRollBack(Connection connection, TransactionWork<T> work) {
    try {
      T result = work.execute(connection);
      connection.commit();
      return result;
    } catch (SQLException e) {
      DataAccessException failure = new DataAccessException("transaction rolled back", e);
      rollBack(connection, failure);
      throw failure;
    } catch (RuntimeException e) {
      rollBack(connection, e);
      throw e;
    }
  }

  /** A failed rollback is attached to the original failure, which is the one to report. */
  private static void rollBack(Connection connection, RuntimeException failure) {
    try {
      connection.rollback();
    } catch (SQLException rollbackFailure) {
      failure.addSuppressed(rollbackFailure);
    }
  }

  private static void setActingStaff(Connection connection, int staffId) throws SQLException {
    try (PreparedStatement statement = connection.prepareStatement(SET_ACTING_STAFF_SQL)) {
      statement.setString(1, Integer.toString(staffId));
      statement.execute();
    }
  }
}

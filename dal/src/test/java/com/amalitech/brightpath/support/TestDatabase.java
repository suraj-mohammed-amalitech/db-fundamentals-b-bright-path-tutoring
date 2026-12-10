package com.amalitech.brightpath.support;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * One PostgreSQL 17 container for the whole test run, loaded with the repository's own schema,
 * rules and seed scripts by psql, exactly as the README tells a reviewer to load them.
 */
public final class TestDatabase {

  private static final String IMAGE = "postgres:17";
  private static final Path PROJECT_ROOT = Path.of("..").toAbsolutePath().normalize();
  private static final String WORK_DIR = "/work";
  private static final String LOAD_COMMAND =
      "cd " + WORK_DIR + " && psql -q -v ON_ERROR_STOP=1 -U %s -d %s"
          + " -f schema/01_schema.sql -f schema/02_rules.sql -f schema/03_seed.sql";

  private static final PostgreSQLContainer CONTAINER = startSeededDatabase();

  private TestDatabase() {}

  public static DataSource dataSource() {
    PGSimpleDataSource dataSource = new PGSimpleDataSource();
    dataSource.setUrl(CONTAINER.getJdbcUrl());
    dataSource.setUser(CONTAINER.getUsername());
    dataSource.setPassword(CONTAINER.getPassword());
    return dataSource;
  }

  /** Runs a query that returns one integer, such as an id lookup or a count. */
  public static int queryInt(Connection connection, String sql, Object parameter)
      throws SQLException {
    try (PreparedStatement statement = connection.prepareStatement(sql)) {
      statement.setObject(1, parameter);
      try (ResultSet row = statement.executeQuery()) {
        row.next();
        return row.getInt(1);
      }
    }
  }

  private static PostgreSQLContainer startSeededDatabase() {
    PostgreSQLContainer container =
        new PostgreSQLContainer(IMAGE)
            .withCopyFileToContainer(
                MountableFile.forHostPath(PROJECT_ROOT.resolve("schema")), WORK_DIR + "/schema")
            .withCopyFileToContainer(
                MountableFile.forHostPath(PROJECT_ROOT.resolve("data")), WORK_DIR + "/data");
    container.start();
    loadScripts(container);
    return container;
  }

  private static void loadScripts(PostgreSQLContainer container) {
    String command =
        String.format(LOAD_COMMAND, container.getUsername(), container.getDatabaseName());
    try {
      ExecResult result = container.execInContainer("sh", "-c", command);
      if (result.getExitCode() != 0) {
        throw new IllegalStateException("loading the SQL scripts failed: " + result.getStderr());
      }
    } catch (IOException e) {
      throw new IllegalStateException("could not run psql in the test container", e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("interrupted while loading the SQL scripts", e);
    }
  }
}

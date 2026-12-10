package com.amalitech.brightpath.config;

import java.util.function.Function;
import javax.sql.DataSource;
import org.postgresql.ds.PGSimpleDataSource;

/** Connection settings, read from environment variables so no password lives in the code. */
public record DatabaseConfig(String url, String user, String password) {

  public static final String URL_VARIABLE = "BRIGHT_PATH_DB_URL";
  public static final String USER_VARIABLE = "BRIGHT_PATH_DB_USER";
  public static final String PASSWORD_VARIABLE = "BRIGHT_PATH_DB_PASSWORD";

  static final String DEFAULT_URL = "jdbc:postgresql://localhost:5432/bright_path";
  static final String DEFAULT_USER = "postgres";

  public DatabaseConfig {
    requireText(url, "url");
    requireText(user, "user");
    requireText(password, "password");
  }

  /**
   * Reads the settings through {@code environment}, usually {@code System::getenv}. The URL and
   * user have local defaults; the password does not, so a missing one fails immediately.
   */
  public static DatabaseConfig fromEnvironment(Function<String, String> environment) {
    String password = environment.apply(PASSWORD_VARIABLE);
    if (password == null || password.isBlank()) {
      throw new IllegalStateException("set " + PASSWORD_VARIABLE + " to the database password");
    }
    return new DatabaseConfig(
        valueOrDefault(environment, URL_VARIABLE, DEFAULT_URL),
        valueOrDefault(environment, USER_VARIABLE, DEFAULT_USER),
        password);
  }

  public DataSource dataSource() {
    PGSimpleDataSource dataSource = new PGSimpleDataSource();
    dataSource.setUrl(url);
    dataSource.setUser(user);
    dataSource.setPassword(password);
    return dataSource;
  }

  /** Keeps the password out of logs and stack traces. */
  @Override
  public String toString() {
    return "DatabaseConfig[url=" + url + ", user=" + user + ", password=****]";
  }

  private static String valueOrDefault(
      Function<String, String> environment, String variable, String fallback) {
    String value = environment.apply(variable);
    return value == null || value.isBlank() ? fallback : value;
  }

  private static void requireText(String value, String field) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(field + " must not be blank");
    }
  }
}

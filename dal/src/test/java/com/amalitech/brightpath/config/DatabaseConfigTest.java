package com.amalitech.brightpath.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;

class DatabaseConfigTest {

  private static final String URL = "jdbc:postgresql://db.example:5433/bright_path";
  private static final String SECRET = "s3cret";

  @Test
  void fromEnvironmentUsesLocalDefaultsWhenOnlyThePasswordIsSet() {
    DatabaseConfig config =
        DatabaseConfig.fromEnvironment(Map.of(DatabaseConfig.PASSWORD_VARIABLE, SECRET)::get);

    assertEquals(
        new DatabaseConfig(DatabaseConfig.DEFAULT_URL, DatabaseConfig.DEFAULT_USER, SECRET),
        config);
  }

  @Test
  void fromEnvironmentUsesTheUrlAndUserWhenTheyAreSet() {
    Map<String, String> environment =
        Map.of(
            DatabaseConfig.URL_VARIABLE, URL,
            DatabaseConfig.USER_VARIABLE, "manager",
            DatabaseConfig.PASSWORD_VARIABLE, SECRET);

    assertEquals(
        new DatabaseConfig(URL, "manager", SECRET),
        DatabaseConfig.fromEnvironment(environment::get));
  }

  @Test
  void fromEnvironmentTreatsABlankUrlAsUnset() {
    Map<String, String> environment =
        Map.of(DatabaseConfig.URL_VARIABLE, "  ", DatabaseConfig.PASSWORD_VARIABLE, SECRET);

    assertEquals(
        DatabaseConfig.DEFAULT_URL, DatabaseConfig.fromEnvironment(environment::get).url());
  }

  @Test
  void fromEnvironmentFailsWhenThePasswordIsMissing() {
    Map<String, String> environment = new HashMap<>();

    assertThrows(
        IllegalStateException.class, () -> DatabaseConfig.fromEnvironment(environment::get));
  }

  @Test
  void fromEnvironmentFailsWhenThePasswordIsBlank() {
    Map<String, String> environment = Map.of(DatabaseConfig.PASSWORD_VARIABLE, " ");

    assertThrows(
        IllegalStateException.class, () -> DatabaseConfig.fromEnvironment(environment::get));
  }

  @Test
  void constructorRejectsAMissingUrl() {
    assertThrows(IllegalArgumentException.class, () -> new DatabaseConfig(null, "u", SECRET));
  }

  @Test
  void constructorRejectsABlankUser() {
    assertThrows(IllegalArgumentException.class, () -> new DatabaseConfig(URL, " ", SECRET));
  }

  @Test
  void toStringHidesThePassword() {
    String text = new DatabaseConfig(URL, "manager", SECRET).toString();

    assertFalse(text.contains(SECRET));
  }

  @Test
  void dataSourcePointsAtTheConfiguredDatabase() {
    PGSimpleDataSource dataSource =
        (PGSimpleDataSource) new DatabaseConfig(URL, "manager", SECRET).dataSource();

    assertEquals("bright_path", dataSource.getDatabaseName());
  }

  @Test
  void dataSourceConnectsAsTheConfiguredUser() {
    PGSimpleDataSource dataSource =
        (PGSimpleDataSource) new DatabaseConfig(URL, "manager", SECRET).dataSource();

    assertEquals("manager", dataSource.getUser());
  }
}

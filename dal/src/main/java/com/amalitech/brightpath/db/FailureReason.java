package com.amalitech.brightpath.db;

import java.util.Set;

/** Which database rule refused a change, read from the PostgreSQL SQLSTATE code. */
public enum FailureReason {
  /** The exclusion constraint: the tutor already has a session at an overlapping time. */
  DOUBLE_BOOKING("23P01"),
  /** A row it points to is missing, or other rows still point to it. */
  REFERENCE_VIOLATION("23001", "23503"),
  /** No active staff member was named for the change (app.current_staff). */
  NO_ACTING_STAFF("42501"),
  DUPLICATE("23505"),
  /** A CHECK constraint or one of the rule triggers in 02_rules.sql. */
  RULE_VIOLATION("23000", "23514"),
  OTHER();

  private final Set<String> sqlStates;

  FailureReason(String... sqlStates) {
    this.sqlStates = Set.of(sqlStates);
  }

  public static FailureReason fromSqlState(String sqlState) {
    if (sqlState == null) {
      return OTHER;
    }
    for (FailureReason reason : values()) {
      if (reason.sqlStates.contains(sqlState)) {
        return reason;
      }
    }
    return OTHER;
  }
}

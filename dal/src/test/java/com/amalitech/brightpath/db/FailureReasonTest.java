package com.amalitech.brightpath.db;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FailureReasonTest {

  @ParameterizedTest(name = "SQLSTATE {0} means {1}")
  @CsvSource({
    "23P01, DOUBLE_BOOKING",
    "23001, REFERENCE_VIOLATION",
    "23503, REFERENCE_VIOLATION",
    "42501, NO_ACTING_STAFF",
    "23505, DUPLICATE",
    "23000, RULE_VIOLATION",
    "23514, RULE_VIOLATION",
    "08006, OTHER"
  })
  void fromSqlStateNamesTheRuleThatRefusedTheChange(String sqlState, FailureReason expected) {
    assertEquals(expected, FailureReason.fromSqlState(sqlState));
  }

  @Test
  void fromSqlStateTreatsAMissingCodeAsOther() {
    assertEquals(FailureReason.OTHER, FailureReason.fromSqlState(null));
  }
}

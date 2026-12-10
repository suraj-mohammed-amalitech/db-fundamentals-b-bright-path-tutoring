package com.amalitech.brightpath.demo;

import com.amalitech.brightpath.db.DataAccessException;
import com.amalitech.brightpath.db.FailureReason;
import java.io.PrintStream;
import java.util.Objects;

/** Runs something the database must refuse, and fails loudly if it is accepted. */
final class RefusalCheck {

  private final PrintStream out;

  RefusalCheck(PrintStream out) {
    this.out = Objects.requireNonNull(out, "out");
  }

  /**
   * Runs {@code attempt} and reports the refusal. A refusal for a different reason is a real
   * failure, so it is rethrown unchanged.
   *
   * @throws IllegalStateException if the database accepted {@code attempt}
   */
  void expect(String description, FailureReason expected, Runnable attempt) {
    try {
      attempt.run();
    } catch (DataAccessException e) {
      if (e.reason() != expected) {
        throw e;
      }
      out.println("  Refused (" + expected + "): " + e.databaseMessage());
      return;
    }
    throw new IllegalStateException(description + " was accepted but should have been refused");
  }
}

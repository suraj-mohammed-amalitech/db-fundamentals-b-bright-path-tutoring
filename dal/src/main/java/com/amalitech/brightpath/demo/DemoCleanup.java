package com.amalitech.brightpath.demo;

import com.amalitech.brightpath.dao.DataAccess;
import com.amalitech.brightpath.db.TransactionManager;
import java.io.PrintStream;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Removes the rows the demo created, even when a step fails, so the demo can be run again.
 * Sessions go newest first, because a booking cannot be deleted while a later one replaces it,
 * and the tutor goes last, because a tutor cannot be deleted while they have sessions.
 */
final class DemoCleanup implements AutoCloseable {

  private final TransactionManager transactions;
  private final DataAccess data;
  private final int actingStaffId;
  private final Deque<Integer> sessionIds = new ArrayDeque<>();
  private final Deque<Integer> tutorIds = new ArrayDeque<>();

  DemoCleanup(TransactionManager transactions, DataAccess data, int actingStaffId) {
    this.transactions = transactions;
    this.data = data;
    this.actingStaffId = actingStaffId;
  }

  void trackSession(int sessionId) {
    sessionIds.push(sessionId);
  }

  void trackTutor(int tutorId) {
    tutorIds.push(tutorId);
  }

  void report(PrintStream out) {
    out.println();
    out.println(
        "Removing the demo's " + sessionIds.size() + " sessions and " + tutorIds.size()
            + " tutor. The audit trail keeps the record of every change.");
  }

  @Override
  public void close() {
    transactions.inTransaction(
        actingStaffId,
        connection -> {
          for (int sessionId : sessionIds) {
            data.sessions().delete(connection, sessionId);
          }
          for (int tutorId : tutorIds) {
            data.tutors().delete(connection, tutorId);
          }
          return null;
        });
  }
}

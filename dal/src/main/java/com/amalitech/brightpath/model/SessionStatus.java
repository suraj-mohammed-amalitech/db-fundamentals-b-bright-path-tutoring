package com.amalitech.brightpath.model;

/** What happened to the time slot. Each student's own outcome is an {@link Attendance}. */
public enum SessionStatus {
  SCHEDULED,
  COMPLETED,
  CANCELLED,
  NO_SHOW,
  RESCHEDULED
}

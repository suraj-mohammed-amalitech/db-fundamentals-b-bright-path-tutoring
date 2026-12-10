package com.amalitech.brightpath.model;

/** One student's outcome in a session; in a group session students can differ. */
public enum Attendance {
  BOOKED,
  ATTENDED,
  NO_SHOW,
  CANCELLED,
  RESCHEDULED
}

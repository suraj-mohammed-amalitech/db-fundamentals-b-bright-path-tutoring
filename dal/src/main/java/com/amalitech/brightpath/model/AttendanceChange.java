package com.amalitech.brightpath.model;

import java.util.Objects;

/** Records one student's attendance in one session. */
public record AttendanceChange(int sessionId, int studentId, Attendance attendance) {

  public AttendanceChange {
    Objects.requireNonNull(attendance, "attendance");
  }
}

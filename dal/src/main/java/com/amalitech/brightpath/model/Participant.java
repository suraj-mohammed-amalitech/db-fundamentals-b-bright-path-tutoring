package com.amalitech.brightpath.model;

import java.util.Objects;

/** A student in a session, with their own attendance. */
public record Participant(int studentId, Attendance attendance) {

  public Participant {
    Objects.requireNonNull(attendance, "attendance");
  }
}

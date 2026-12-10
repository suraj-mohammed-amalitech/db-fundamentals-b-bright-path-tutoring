package com.amalitech.brightpath.model;

import java.util.Objects;

/**
 * A tutor's time slot as stored. {@code supersedesSessionId} is the booking this one replaced,
 * or null for an original booking.
 */
public record Session(
    int id,
    int tutorId,
    int subjectId,
    TimeSlot slot,
    SessionStatus status,
    Integer supersedesSessionId) {

  public Session {
    Objects.requireNonNull(slot, "slot");
    Objects.requireNonNull(status, "status");
  }
}

package com.amalitech.brightpath.model;

import java.util.List;
import java.util.Objects;

/**
 * A booking to make. One student is a one-to-one session; several make a group session, with
 * no other difference (MODEL.md decision 13).
 */
public record NewSession(int tutorId, int subjectId, TimeSlot slot, List<Integer> studentIds) {

  public NewSession {
    Objects.requireNonNull(slot, "slot");
    studentIds = List.copyOf(studentIds);
    if (studentIds.isEmpty()) {
      throw new IllegalArgumentException("a session needs at least one student");
    }
  }
}

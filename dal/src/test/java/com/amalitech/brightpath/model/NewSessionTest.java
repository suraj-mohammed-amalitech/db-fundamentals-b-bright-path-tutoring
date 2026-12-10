package com.amalitech.brightpath.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class NewSessionTest {

  private static final TimeSlot SLOT =
      TimeSlot.standardHourAt(LocalDateTime.of(2025, 3, 3, 15, 0));

  @Test
  void aSessionWithNoStudentsIsRejected() {
    List<Integer> nobody = List.of();

    assertThrows(IllegalArgumentException.class, () -> new NewSession(1, 1, SLOT, nobody));
  }

  @Test
  void laterChangesToTheCallersListDoNotChangeTheBooking() {
    List<Integer> students = new ArrayList<>(List.of(3));
    NewSession booking = new NewSession(1, 1, SLOT, students);

    students.add(4);

    assertEquals(List.of(3), booking.studentIds());
  }

  @Test
  void aMissingSlotIsRejected() {
    List<Integer> students = List.of(3);

    assertThrows(NullPointerException.class, () -> new NewSession(1, 1, null, students));
  }
}

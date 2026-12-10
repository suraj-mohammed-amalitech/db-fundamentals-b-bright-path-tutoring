package com.amalitech.brightpath.model;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TimeSlotTest {

  private static final LocalDateTime START = LocalDateTime.of(2025, 3, 3, 15, 0);

  @Test
  void standardHourAtLastsSixtyMinutes() {
    assertEquals(60, TimeSlot.standardHourAt(START).durationMinutes());
  }

  @ParameterizedTest(name = "{0} minutes is allowed")
  @ValueSource(ints = {TimeSlot.SHORTEST_MINUTES, TimeSlot.LONGEST_MINUTES})
  void theShortestAndLongestDurationsAreAllowed(int minutes) {
    assertDoesNotThrow(() -> new TimeSlot(START, minutes));
  }

  @ParameterizedTest(name = "{0} minutes is rejected")
  @ValueSource(ints = {TimeSlot.SHORTEST_MINUTES - 1, TimeSlot.LONGEST_MINUTES + 1})
  void durationsOutsideTheLimitsAreRejected(int minutes) {
    assertThrows(IllegalArgumentException.class, () -> new TimeSlot(START, minutes));
  }

  @Test
  void aMissingStartIsRejected() {
    assertThrows(NullPointerException.class, () -> TimeSlot.standardHourAt(null));
  }
}

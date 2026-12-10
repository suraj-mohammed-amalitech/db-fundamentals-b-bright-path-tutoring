package com.amalitech.brightpath.model;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * When a session starts and how long it lasts. The limits match the session_duration_range
 * CHECK in 01_schema.sql, so an impossible slot fails here, before any SQL runs.
 */
public record TimeSlot(LocalDateTime start, int durationMinutes) {

  public static final int SHORTEST_MINUTES = 15;
  public static final int LONGEST_MINUTES = 480;
  public static final int STANDARD_MINUTES = 60;

  public TimeSlot {
    Objects.requireNonNull(start, "start");
    if (durationMinutes < SHORTEST_MINUTES || durationMinutes > LONGEST_MINUTES) {
      throw new IllegalArgumentException(
          "durationMinutes must be between " + SHORTEST_MINUTES + " and " + LONGEST_MINUTES);
    }
  }

  public static TimeSlot standardHourAt(LocalDateTime start) {
    return new TimeSlot(start, STANDARD_MINUTES);
  }
}

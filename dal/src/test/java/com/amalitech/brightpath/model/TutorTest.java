package com.amalitech.brightpath.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class TutorTest {

  private static final Tutor OWUSU = new Tutor(4, "Ms Owusu", true);

  @Test
  void theNameIsStoredWithoutSurroundingSpaces() {
    assertEquals("Ms Owusu", new Tutor(4, "  Ms Owusu ", true).fullName());
  }

  @Test
  void aMissingNameIsRejected() {
    assertThrows(IllegalArgumentException.class, () -> new Tutor(4, null, true));
  }

  @Test
  void aBlankNameIsRejected() {
    assertThrows(IllegalArgumentException.class, () -> new NewTutor("   "));
  }

  @Test
  void withFullNameChangesOnlyTheName() {
    assertEquals(new Tutor(4, "Ms A Owusu", true), OWUSU.withFullName("Ms A Owusu"));
  }

  @Test
  void retiredKeepsTheTutorButMakesThemInactive() {
    assertEquals(new Tutor(4, "Ms Owusu", false), OWUSU.retired());
  }
}

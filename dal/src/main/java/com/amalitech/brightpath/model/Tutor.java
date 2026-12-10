package com.amalitech.brightpath.model;

/**
 * A tutor as stored. Tutors who leave are retired, not deleted: their sessions are billing
 * history (MODEL.md, delete rules).
 */
public record Tutor(int id, String fullName, boolean active) {

  public Tutor {
    fullName = Require.text(fullName, "fullName");
  }

  public Tutor withFullName(String newFullName) {
    return new Tutor(id, newFullName, active);
  }

  public Tutor retired() {
    return new Tutor(id, fullName, false);
  }
}

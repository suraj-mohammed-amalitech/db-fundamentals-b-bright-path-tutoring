package com.amalitech.brightpath.model;

/** A tutor to hire; the database assigns the id and starts them as active. */
public record NewTutor(String fullName) {

  public NewTutor {
    fullName = Require.text(fullName, "fullName");
  }
}

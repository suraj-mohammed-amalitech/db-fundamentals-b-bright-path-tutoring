package com.amalitech.brightpath.dao;

import java.util.Objects;

/** The DAOs an application needs, passed around as one value. */
public record DataAccess(TutorDao tutors, SessionDao sessions, DirectoryDao directory) {

  public DataAccess {
    Objects.requireNonNull(tutors, "tutors");
    Objects.requireNonNull(sessions, "sessions");
    Objects.requireNonNull(directory, "directory");
  }

  public static DataAccess jdbc() {
    return new DataAccess(new JdbcTutorDao(), new JdbcSessionDao(), new JdbcDirectoryDao());
  }
}

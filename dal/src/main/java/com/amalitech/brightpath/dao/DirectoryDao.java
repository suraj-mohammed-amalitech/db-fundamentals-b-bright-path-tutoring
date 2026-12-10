package com.amalitech.brightpath.dao;

import java.sql.Connection;
import java.util.Optional;

/** Looks up ids by name, so callers never hard-code the seed's id numbers. */
public interface DirectoryDao {

  Optional<Integer> findActiveStaffId(Connection connection, String fullName);

  Optional<Integer> findStudentId(Connection connection, String fullName);

  Optional<Integer> findSubjectId(Connection connection, String name);
}

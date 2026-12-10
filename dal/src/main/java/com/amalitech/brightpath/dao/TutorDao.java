package com.amalitech.brightpath.dao;

import com.amalitech.brightpath.model.NewTutor;
import com.amalitech.brightpath.model.Tutor;
import java.sql.Connection;
import java.util.List;
import java.util.Optional;

/**
 * Tutors. Every method runs on the caller's connection, so several calls can share one
 * transaction (see {@link com.amalitech.brightpath.db.TransactionManager}).
 */
public interface TutorDao {

  /** Refused if another tutor already has that name. */
  Tutor create(Connection connection, NewTutor tutor);

  Optional<Tutor> findById(Connection connection, int tutorId);

  List<Tutor> findAll(Connection connection);

  /** The tutors who can still be booked. */
  List<Tutor> findActive(Connection connection);

  /** Saves the name and active state; returns false if the tutor does not exist. */
  boolean update(Connection connection, Tutor tutor);

  /** Returns false if the tutor does not exist; refused if they have any sessions. */
  boolean delete(Connection connection, int tutorId);
}

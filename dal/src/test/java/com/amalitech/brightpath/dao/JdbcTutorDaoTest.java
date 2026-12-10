package com.amalitech.brightpath.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.amalitech.brightpath.db.DataAccessException;
import com.amalitech.brightpath.db.FailureReason;
import com.amalitech.brightpath.model.NewTutor;
import com.amalitech.brightpath.model.Tutor;
import com.amalitech.brightpath.support.DatabaseTest;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.Test;

class JdbcTutorDaoTest extends DatabaseTest {

  private static final int UNKNOWN_ID = 999_999;
  private static final List<String> SEEDED_TUTORS =
      List.of("Mr Adjei", "Ms Bonsu", "Mr Tetteh", "Ms Owusu");

  private final JdbcTutorDao tutors = new JdbcTutorDao();

  @Test
  void createReturnsAnActiveTutorWithTheIdTheDatabaseAssigned() {
    Tutor hired = tutors.create(connection, new NewTutor("Mr Asante"));

    assertEquals(new Tutor(hired.id(), "Mr Asante", true), hired);
  }

  @Test
  void createIsRefusedForANameAnotherTutorHas() {
    DataAccessException thrown =
        assertThrows(
            DataAccessException.class, () -> tutors.create(connection, new NewTutor("Mr Adjei")));

    assertEquals(FailureReason.DUPLICATE, thrown.reason());
  }

  @Test
  void findByIdReturnsTheStoredTutor() throws SQLException {
    int owusu = tutorId("Ms Owusu");

    assertEquals(new Tutor(owusu, "Ms Owusu", true), tutors.findById(connection, owusu).get());
  }

  @Test
  void findByIdIsEmptyForAnUnknownId() {
    assertTrue(tutors.findById(connection, UNKNOWN_ID).isEmpty());
  }

  @Test
  void findAllReturnsTheSeededTutorsInIdOrder() {
    List<String> names = tutors.findAll(connection).stream().map(Tutor::fullName).toList();

    assertEquals(SEEDED_TUTORS, names);
  }

  @Test
  void findActiveLeavesOutARetiredTutor() throws SQLException {
    Tutor owusu = tutors.findById(connection, tutorId("Ms Owusu")).get();
    tutors.update(connection, owusu.retired());

    assertFalse(tutors.findActive(connection).contains(owusu));
  }

  @Test
  void updateSavesTheNewName() throws SQLException {
    Tutor owusu = tutors.findById(connection, tutorId("Ms Owusu")).get();
    Tutor renamed = owusu.withFullName("Ms A Owusu");

    tutors.update(connection, renamed);

    assertEquals(renamed, tutors.findById(connection, renamed.id()).get());
  }

  @Test
  void updateReturnsFalseForAnUnknownTutor() {
    assertFalse(tutors.update(connection, new Tutor(UNKNOWN_ID, "Nobody", true)));
  }

  @Test
  void deleteRemovesATutorWithNoSessions() {
    Tutor hired = tutors.create(connection, new NewTutor("Mr Asante"));

    tutors.delete(connection, hired.id());

    assertTrue(tutors.findById(connection, hired.id()).isEmpty());
  }

  @Test
  void deleteReturnsFalseForAnUnknownTutor() {
    assertFalse(tutors.delete(connection, UNKNOWN_ID));
  }

  @Test
  void deleteIsRefusedForATutorWithSessionHistory() throws SQLException {
    int adjei = tutorId("Mr Adjei");

    DataAccessException thrown =
        assertThrows(DataAccessException.class, () -> tutors.delete(connection, adjei));

    assertEquals(FailureReason.REFERENCE_VIOLATION, thrown.reason());
  }
}

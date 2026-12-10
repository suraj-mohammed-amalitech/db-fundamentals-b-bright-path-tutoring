package com.amalitech.brightpath.db;

import java.sql.Connection;
import java.sql.SQLException;

/** Work to run on one transaction's connection. */
@FunctionalInterface
public interface TransactionWork<T> {

  T execute(Connection connection) throws SQLException;
}

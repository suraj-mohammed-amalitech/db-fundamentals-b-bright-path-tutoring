package com.amalitech.brightpath.dao;

import java.sql.ResultSet;
import java.sql.SQLException;

@FunctionalInterface
interface RowMapper<T> {

  T map(ResultSet row) throws SQLException;
}

package com.amalitech.brightpath;

import com.amalitech.brightpath.config.DatabaseConfig;
import com.amalitech.brightpath.dao.DataAccess;
import com.amalitech.brightpath.db.TransactionManager;
import com.amalitech.brightpath.demo.BrightPathDemo;
import javax.sql.DataSource;

/** Runs the demo against the database named by the BRIGHT_PATH_DB_* environment variables. */
public final class Main {

  private Main() {}

  public static void main(String[] args) {
    DataSource dataSource = DatabaseConfig.fromEnvironment(System::getenv).dataSource();
    new BrightPathDemo(new TransactionManager(dataSource), DataAccess.jdbc(), System.out).run();
  }
}

package org.apache.olingo.jpa.processor.core.database;

/**
 * Database processor for Microsoft SQL Server.
 */
public class JPA_MSSQLDatabaseProcessor extends AbstractJPADatabaseProcessor {

  /**
   * SQL Server allows 2100 parameters per request. The remaining 100 are left for the other conditions of a query,
   * e.g. $filter. This only matters for pages with more than 1024 key values: their batches are padded up to this
   * limit, smaller pages to the next power of two.
   */
  static final int MAX_KEY_VALUES_PER_QUERY = 2_000;

  @Override
  public int getMaxKeyValuesPerQuery() {
    return MAX_KEY_VALUES_PER_QUERY;
  }

  /**
   * EclipseLink failed with a StackOverflowError at 2000 values of a two column key (tested with H2), independent of
   * the database. Applications using Hibernate only may override this to 2000
   */
  @Override
  public int getMaxCompoundKeyValuesPerQuery() {
    return 1_000;
  }
}

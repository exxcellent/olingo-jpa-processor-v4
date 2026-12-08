package org.apache.olingo.jpa.processor.core.database;

/**
 * Database processor for Microsoft SQL Server.
 */
public class JPA_MSSQLDatabaseProcessor extends AbstractJPADatabaseProcessor {

  /**
   * SQL Server allows 2100 parameters per request. The remaining 100 are left for the other conditions of a query,
   * e.g. $filter. This only matters for pages with more than 2000 key values, smaller pages bind fewer keys.
   */
  static final int MAX_KEY_VALUES_PER_QUERY = 2000;

  @Override
  public int getMaxKeyValuesPerQuery() {
    return MAX_KEY_VALUES_PER_QUERY;
  }
}

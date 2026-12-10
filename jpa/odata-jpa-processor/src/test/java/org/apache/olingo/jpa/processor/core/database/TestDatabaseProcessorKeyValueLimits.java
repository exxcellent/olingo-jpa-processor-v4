package org.apache.olingo.jpa.processor.core.database;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The tests only run on H2, so these checks make sure no processor exceeds a known limit of its database.
 */
public class TestDatabaseProcessorKeyValueLimits {

  @Test
  public void testDefaultStaysWithinOracleInListLimit() {
    assertMaxLimits(new JPA_DefaultDatabaseProcessor(), 1000, 1000, "Oracle allows at most 1000 elements in an IN list");
    assertMaxLimits(new JPA_HANADatabaseProcessor(), 1000, 1000, "Oracle allows at most 1000 elements in an IN list");
  }

  @Test
  public void testMSSQLStaysBelowParameterLimit() {
    assertMaxLimits(new JPA_MSSQLDatabaseProcessor(), 2099, 2099, "SQL Server allows at most 2100 parameters");
  }

  @Test
  public void testDerbyStaysBelowCompoundKeyLimit() {
    // the default processor may also be used with Derby
    assertMaxLimits(new JPA_DefaultDatabaseProcessor(), 1000, 999,
        "Derby failed with 1000 compound key values, the generated method gets too large");
    assertMaxLimits(new JPA_DERBYDatabaseProcessor(), 65535, 999,
        "Derby failed with 1000 compound key values, the generated method gets too large");
  }

  private static void assertMaxLimits(final AbstractJPADatabaseProcessor processor, final int maxKeyValues,
      final int maxCompoundKeyValues, final String reason) {
    assertTrue(processor.getMaxKeyValuesPerQuery() <= maxKeyValues, reason);
    assertTrue(processor.getMaxCompoundKeyValuesPerQuery() <= maxCompoundKeyValues, reason);
  }
}

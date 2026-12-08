package org.apache.olingo.jpa.processor.core.database;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

public class TestDatabaseProcessorKeyValueLimits {

  @Test
  public void testDefaultIsLowestKnownLimit() {
    assertLimits(new JPA_DefaultDatabaseProcessor(), 1000, 1000);
    assertLimits(new JPA_HANADatabaseProcessor(), 1000, 1000);
  }

  @Test
  public void testTestedLimitsOfEmbeddedDatabases() {
    assertLimits(new JPA_H2DatabaseProcessor(), 10000, 1000);
    assertLimits(new JPA_HSQLDBDatabaseProcessor(), 10000, 1000);
    assertLimits(new JPA_DERBYDatabaseProcessor(), 10000, 500);
  }

  @Test
  public void testMSSQLStaysBelowParameterLimit() {
    assertLimits(new JPA_MSSQLDatabaseProcessor(), 2000, 1000);
  }

  private static void assertLimits(final AbstractJPADatabaseProcessor processor, final int keyValues,
      final int compoundKeyValues) {
    assertEquals(keyValues, processor.getMaxKeyValuesPerQuery());
    assertEquals(compoundKeyValues, processor.getMaxCompoundKeyValuesPerQuery());
  }
}

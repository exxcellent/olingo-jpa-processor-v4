package org.apache.olingo.jpa.processor.core.database;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

public class TestDatabaseProcessorKeyValueLimits {

  @Test
  public void testDefaultIsLowestKnownLimit() {
    assertEquals(1000, new JPA_DefaultDatabaseProcessor().getMaxKeyValuesPerQuery());
    assertEquals(1000, new JPA_DERBYDatabaseProcessor().getMaxKeyValuesPerQuery());
    assertEquals(1000, new JPA_H2DatabaseProcessor().getMaxKeyValuesPerQuery());
    assertEquals(1000, new JPA_HSQLDBDatabaseProcessor().getMaxKeyValuesPerQuery());
    assertEquals(1000, new JPA_HANADatabaseProcessor().getMaxKeyValuesPerQuery());
  }

  @Test
  public void testMSSQLStaysBelowParameterLimit() {
    final int limit = new JPA_MSSQLDatabaseProcessor().getMaxKeyValuesPerQuery();
    assertEquals(2000, limit);
  }
}

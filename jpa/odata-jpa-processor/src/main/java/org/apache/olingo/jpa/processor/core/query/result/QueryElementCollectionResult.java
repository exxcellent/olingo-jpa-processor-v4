package org.apache.olingo.jpa.processor.core.query.result;

import java.util.List;
import java.util.Map;

import jakarta.persistence.Tuple;

/**
 * @author Ralf Zozmann
 *
 */
public final class QueryElementCollectionResult {

  private final Map<String, List<Tuple>> resultValues;
  private final NavigationKeyBuilder resultNavigationKeyBuilder;

  /**
   *
   * @param result The key in the map is the 'derived identifier' for the entity
   *               where the result tuple list belongs to.
   */
  public QueryElementCollectionResult(final List<Tuple> result, final NavigationKeyBuilder keyBuilder) {
    super();
    assert result != null;
    this.resultValues = AbstractEntityQueryResult.convertResult(result, keyBuilder);
    resultNavigationKeyBuilder = keyBuilder;
  }

  public final NavigationKeyBuilder getNavigationKeyBuilder() {
    return resultNavigationKeyBuilder;
  }

  public List<Tuple> getDirectMappingsResult(final String owningEntityKey) {
    return resultValues.get(owningEntityKey);
  }

  /**
   * Merges the result of another batch of the same @ElementCollection query into this result.
   *
   * @return This result.
   */
  public QueryElementCollectionResult merge(final QueryElementCollectionResult other) {
    AbstractEntityQueryResult.mergeResult(resultValues, other.resultValues);
    return this;
  }

}

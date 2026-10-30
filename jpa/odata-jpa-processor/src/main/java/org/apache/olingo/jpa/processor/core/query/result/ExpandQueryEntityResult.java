package org.apache.olingo.jpa.processor.core.query.result;

import java.util.List;
import java.util.Map;

import org.apache.olingo.jpa.metadata.core.edm.mapper.api.JPAAssociationPath;
import org.apache.olingo.jpa.processor.core.query.EntityQueryBuilder;
import org.apache.olingo.server.api.ODataApplicationException;

import jakarta.persistence.Tuple;

/**
 * Result class used to convert a {@link QueryEntityResult direct result} from {@link EntityQueryBuilder expand query}
 * into a structure representing the expand relationship relative to an owning parent query result of type
 * {@link QueryEntityResult}.
 */
public final class ExpandQueryEntityResult extends AbstractEntityQueryResult {

  private final JPAAssociationPath navigationPath;
  private final Map<String, List<Tuple>> resultValues;
  private final NavigationKeyBuilder resultNavigationKeyBuilder;

  public ExpandQueryEntityResult(final JPAAssociationPath navigationPath, final QueryEntityResult expandResult,
      final NavigationKeyBuilder owningEntityKeyBuilder)
          throws ODataApplicationException {
    super(expandResult.getEntityType());
    this.navigationPath = navigationPath;
    this.resultValues = convertResult(expandResult.getQueryResult(), owningEntityKeyBuilder);
    putExpandResults(expandResult.getExpandChildren());
    putElementCollectionResults(expandResult.getElementCollections());
    resultNavigationKeyBuilder = owningEntityKeyBuilder;
  }

  public final NavigationKeyBuilder getNavigationKeyBuilder() {
    return resultNavigationKeyBuilder;
  }

  /**
   * @see NavigationKeyBuilder#buildKeyForNavigationTargetRow(Tuple)
   */
  public List<Tuple> getAssociationResult(final String owningEntityKey) {
    return resultValues.get(owningEntityKey);
  }

  /**
   * Merges the result of another batch of the same $expand into this result.
   *
   * @return This result.
   */
  public ExpandQueryEntityResult merge(final ExpandQueryEntityResult other) {
    mergeResult(resultValues, other.resultValues);
    mergeDependentResults(other);
    return this;
  }

  /**
   *
   * @return The navigation path that the expand result represents.
   */
  public JPAAssociationPath getNavigationPath() {
    return navigationPath;
  }

}

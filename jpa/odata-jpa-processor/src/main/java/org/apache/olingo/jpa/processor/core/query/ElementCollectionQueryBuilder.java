package org.apache.olingo.jpa.processor.core.query;

import java.util.List;
import java.util.Locale;
import java.util.logging.Level;

import org.apache.olingo.commons.api.edm.EdmProperty;
import org.apache.olingo.commons.api.edm.EdmStructuredType;
import org.apache.olingo.commons.api.http.HttpStatusCode;
import org.apache.olingo.jpa.metadata.core.edm.mapper.api.AttributeMapping;
import org.apache.olingo.jpa.metadata.core.edm.mapper.api.JPAAttribute;
import org.apache.olingo.jpa.metadata.core.edm.mapper.api.JPASelector;
import org.apache.olingo.jpa.metadata.core.edm.mapper.exception.ODataJPAModelException;
import org.apache.olingo.jpa.processor.JPAODataRequestContext;
import org.apache.olingo.jpa.processor.core.query.result.QueryElementCollectionResult;
import org.apache.olingo.server.api.ODataApplicationException;
import org.apache.olingo.server.api.uri.UriResourceProperty;
import org.apache.olingo.server.core.uri.UriResourceComplexPropertyImpl;
import org.apache.olingo.server.core.uri.UriResourcePrimitivePropertyImpl;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.From;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Selection;
import jakarta.persistence.criteria.Subquery;

class ElementCollectionQueryBuilder extends AbstractCriteriaQueryBuilder<CriteriaQuery<Tuple>, Tuple> {
  private final CriteriaQuery<Tuple> cq;
  private final Root<?> root;
  private final JPAAttribute<?> attribute;
  private final List<JPASelector> paths;

  /**
   *
   * @param attribute
   * @param paths
   * @param context
   * @param uriInfo The resource path or parent entity! Must not lead to the target property/type, because sometimes
   * only one column (of simple type) is selected for @ElementCollection
   * @param em
   * @throws ODataApplicationException
   * @throws ODataJPAModelException
   */
  ElementCollectionQueryBuilder(final EdmStructuredType owningType,
      final JPAAttribute<?> attribute, final List<JPASelector> paths,
      final JPAODataRequestContext context,
      final NavigationIfc uriInfo, final EntityManager em)
          throws ODataApplicationException, ODataJPAModelException {
    super(context, createPropertyUriResourcePath(owningType, attribute, uriInfo), em);
    this.cq = getCriteriaBuilder().createTupleQuery();
    this.root = cq.from(getQueryStartType().getTypeClass());
    this.attribute = attribute;
    if (!attribute.isCollection() || attribute.getAttributeMapping() == AttributeMapping.RELATIONSHIP) {
      throw new IllegalStateException("The element is not a @ElementCollection, bug!");
    }
    this.paths = paths;
    // now we are ready
    initializeQuery();
  }

  /**
   * Create a special uri info resource to produce a navigation manageable by the super class and including the required
   * JOIN's.
   */
  private static NavigationIfc createPropertyUriResourcePath(final EdmStructuredType owningType,
      final JPAAttribute<?> attribute, final NavigationIfc uriInfoParent) {
    final EdmProperty edmProperty = (EdmProperty) owningType.getProperty(attribute.getExternalName());
    UriResourceProperty resourceProperty;
    if (attribute.isComplex()) {
      // complex
      resourceProperty = new UriResourceComplexPropertyImpl(edmProperty);
    } else {
      // primitive
      resourceProperty = new UriResourcePrimitivePropertyImpl(edmProperty);
    }
    return new NavigationViaProperty(uriInfoParent, resourceProperty);

  }

  @Override
  protected <T> Subquery<T> createSubquery(final Class<T> subqueryResultType) {
    return cq.subquery(subqueryResultType);
  }

  @Override
  protected CriteriaQuery<Tuple> getQuery() {
    return cq;
  }

  @SuppressWarnings("unchecked")
  @Override
  public <S> From<S, S> getQueryStartFrom() {
    return (From<S, S>) root;
  }

  public QueryElementCollectionResult execute() throws ODataApplicationException {
    LOG.log(Level.FINE, "Process element collection for: " + getQueryResultNavigationKeyBuilder().getNavigationLabel()
        + "#" + attribute
        .getExternalName() + (attribute.getStructuredType() != null ? " (" + attribute.getStructuredType()
        .getExternalName() + ")" : ""));
    try {
      final List<Selection<?>> selections = createSelectClause(paths);
      cq.select(getCriteriaBuilder().tuple(selections));
      final Expression<Boolean> where = createWhere();
      if (where != null) {
        cq.where(where);
      }

      involveQueryCustomizer();// as last before querying

      final TypedQuery<Tuple> tq = getEntityManager().createQuery(cq);
      // $top/$skip of the owning entity cannot be applied here, because the number of rows differs. Instead, the query
      // is restricted to the keys of the owning entity rows if the owning query has $top/$skip (see
      // setStartEntityRows())
      final List<Tuple> intermediateResult = tq.getResultList();
      return new QueryElementCollectionResult(intermediateResult, getLastAffectingNavigationKeyBuilder());
    } catch (final ODataJPAModelException e) {
      throw new ODataApplicationException(e.getMessage(), HttpStatusCode.INTERNAL_SERVER_ERROR.getStatusCode(),
          Locale.ENGLISH, e);
    }
  }

}

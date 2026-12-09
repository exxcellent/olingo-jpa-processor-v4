package org.apache.olingo.jpa.processor.core.query;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.logging.Level;
import java.util.stream.Collectors;

import org.apache.olingo.commons.api.edm.EdmNavigationProperty;
import org.apache.olingo.commons.api.edm.EdmProperty;
import org.apache.olingo.commons.api.edm.EdmStructuredType;
import org.apache.olingo.commons.api.http.HttpStatusCode;
import org.apache.olingo.jpa.metadata.core.edm.mapper.api.JPAAssociationAttribute;
import org.apache.olingo.jpa.metadata.core.edm.mapper.api.JPAAssociationPath;
import org.apache.olingo.jpa.metadata.core.edm.mapper.api.JPAAttribute;
import org.apache.olingo.jpa.metadata.core.edm.mapper.api.JPAEntityType;
import org.apache.olingo.jpa.metadata.core.edm.mapper.api.JPASelector;
import org.apache.olingo.jpa.metadata.core.edm.mapper.api.JPAStructuredType;
import org.apache.olingo.jpa.metadata.core.edm.mapper.exception.ODataJPAModelException;
import org.apache.olingo.jpa.processor.JPAODataRequestContext;
import org.apache.olingo.jpa.processor.core.exception.ODataJPAQueryException;
import org.apache.olingo.jpa.processor.core.query.result.ExpandQueryEntityResult;
import org.apache.olingo.jpa.processor.core.query.result.QueryElementCollectionResult;
import org.apache.olingo.jpa.processor.core.query.result.QueryEntityResult;
import org.apache.olingo.jpa.processor.transformation.Transformation;
import org.apache.olingo.server.api.ODataApplicationException;
import org.apache.olingo.server.api.ServiceMetadata;
import org.apache.olingo.server.api.serializer.SerializerException;
import org.apache.olingo.server.api.uri.UriInfoResource;
import org.apache.olingo.server.api.uri.UriResource;
import org.apache.olingo.server.api.uri.UriResourceComplexProperty;
import org.apache.olingo.server.api.uri.UriResourceCount;
import org.apache.olingo.server.api.uri.UriResourceNavigation;
import org.apache.olingo.server.api.uri.UriResourcePrimitiveProperty;
import org.apache.olingo.server.api.uri.queryoption.CountOption;
import org.apache.olingo.server.api.uri.queryoption.OrderByItem;
import org.apache.olingo.server.api.uri.queryoption.OrderByOption;
import org.apache.olingo.server.api.uri.queryoption.SelectOption;
import org.apache.olingo.server.api.uri.queryoption.ApplyItem.Kind;
import org.apache.olingo.server.api.uri.queryoption.apply.GroupBy;
import org.apache.olingo.server.api.uri.queryoption.apply.GroupByItem;
import org.apache.olingo.server.api.uri.queryoption.expression.Expression;
import org.apache.olingo.server.api.uri.queryoption.expression.Member;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.From;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Selection;
import jakarta.persistence.criteria.Subquery;

public class EntityQueryBuilder extends AbstractCriteriaQueryBuilder<CriteriaQuery<Tuple>, Tuple> {

  /**
   * Helper class to separate explicit requested attributes from automatic added/required attributes.
   *
   */
  protected final static class PathSelectors {
    /**
     * Paths from $select and other explicit query parts.
     */
    private final List<JPASelector> requestedPaths = new LinkedList<JPASelector>();
    /**
     * Additional path like key attributes, not already selected via {@link #requestedPaths}.
     */
    private final List<JPASelector> additionalPaths = new LinkedList<JPASelector>();

    public List<JPASelector> getAdditionalPaths() {
      return additionalPaths;
    }

    public List<JPASelector> getRequestedPaths() {
      return requestedPaths;
    }

    /**
     *
     * @return Union of {@link #requestedPaths} and {@link #additionalPaths}.
     */
    public List<JPASelector> determineAllPaths() {
      final List<JPASelector> allSelectionPaths = new LinkedList<>();
      allSelectionPaths.addAll(requestedPaths);
      allSelectionPaths.addAll(additionalPaths);
      return allSelectionPaths;
    }
  }

  protected static final String SELECT_ITEM_SEPERATOR = ",";
  protected static final String SELECT_ALL = "*";

  private final ServiceMetadata serviceMetadata;
  private final CriteriaQuery<Tuple> cq;
  private final Root<?> startFrom;

  /**
   *
   * @param edmEntityTypeScope The starting entity type used as scope for FROM.
   * @param context
   * @param uriInfo
   * @param em
   * @param serviceMetadata
   * @throws ODataApplicationException
   * @throws ODataJPAModelException
   */
  public EntityQueryBuilder(final JPAODataRequestContext context, final NavigationIfc uriInfo,
      final EntityManager em,
      final ServiceMetadata serviceMetadata)
          throws ODataApplicationException, ODataJPAModelException {
    super(context, uriInfo, em);
    this.serviceMetadata = serviceMetadata;
    this.cq = getCriteriaBuilder().createTupleQuery();

    // the 'source type' is used as start for relationship/navigation joins, because the reverse navigation is not
    // possible for unidirectional relationships; but the result set entity type will be the 'target type' aka
    // 'joinRoot' (see below)
    this.startFrom = cq.from(getQueryStartType().getTypeClass());

    // now we are ready
    initializeQuery();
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
    return (From<S, S>) startFrom;
  }

  /**
   * @throws SerializerException
   * @see EntityCountQueryBuilder#execute()
   *
   */
  public final <O> O execute(final boolean processExpandOption,
      final Transformation<QueryEntityResult, O> transformer) throws ODataApplicationException,
  ODataJPAModelException, SerializerException {
    final QueryEntityResult queryResult = executeInternal(processExpandOption);
    return transformer.transform(queryResult);
  }

  protected final QueryEntityResult executeInternal(final boolean processExpandOption)
      throws ODataApplicationException, ODataJPAModelException {
    final UriInfoResource uriResource = getNavigation().getLastStep();
    // Pre-process URI parameter, so they can be used at different places
    // TODO check if Path is also required for OrderBy Attributes, as it is for descriptions

    final List<JPAAssociationAttribute> orderByNaviAttributes = extractOrderByNaviAttributes();
    final Map<String, From<?, ?>> resultsetAffectingTables = createFromClause(orderByNaviAttributes);

    final PathSelectors paths = buildSelectionPathList(uriResource);
    List<JPASelector> usedPaths = new LinkedList<JPASelector>(paths.getRequestedPaths());    
    boolean hasExpands = processExpandOption && !Util.determineExpands(getServiceDocument(), getNavigation()).isEmpty();
    final boolean selectsAdditionalPaths = hasExpands || getQueryEndType().hasStream();
    if(selectsAdditionalPaths) {
      //for expands and streams we have to select at least also the key and stream attributes for later... 
      usedPaths.addAll(paths.getAdditionalPaths());
    }
    
    final Map<JPAAttribute<?>, List<JPASelector>> elementCollectionMap = separateElementCollectionPaths(usedPaths);
    if (!selectsAdditionalPaths && !elementCollectionMap.isEmpty()) {
      // the @ElementCollection rows are assigned to their owner by its key
      usedPaths.addAll(paths.getAdditionalPaths());
    }

    // use selection for reduced list
    final List<Selection<?>> joinSelections = createSelectClause(usedPaths);
    cq.select(getCriteriaBuilder().tuple(joinSelections));

    final jakarta.persistence.criteria.Expression<Boolean> whereClause = createWhere();
    if (whereClause != null) {
      cq.where(whereClause);
    }

    // TODO force orderBy if 'hasLimits'
    final List<Order> orderByList = createOrderByList(resultsetAffectingTables, uriResource.getOrderByOption());
    cq.orderBy(orderByList);

    List<JPASelector> groupByAttributes = extractGroupByNaviAttributes();
    
    if (!orderByNaviAttributes.isEmpty() && !groupByAttributes.isEmpty()) {
      // groupBy must have the same attributes as orderBy
      if(usedPaths.size() != groupByAttributes.size()) {
        throw new ODataJPAQueryException(ODataJPAQueryException.MessageKeys.QUERY_PREPARATION_ERROR,
            HttpStatusCode.BAD_REQUEST, new IllegalStateException("groupby and orderby/select must list the same attributes"));        
      }
      for(JPAAssociationAttribute obA: orderByNaviAttributes) {
        if(groupByAttributes.stream().filter(gbA -> gbA.getPathElements().get(gbA.getPathElements().size()-1).getInternalName().equals(obA.getInternalName())).count() < 1) {
          throw new ODataJPAQueryException(ODataJPAQueryException.MessageKeys.QUERY_PREPARATION_ERROR,
              HttpStatusCode.BAD_REQUEST, new IllegalStateException("groupby and orderby/select must list the same attributes: "+obA.getExternalName()+" missing"));        
          
        }
      }
    }
    
    if(!groupByAttributes.isEmpty()) {
      if(uriResource.getSelectOption() == null) {
        throw new ODataJPAQueryException(ODataJPAQueryException.MessageKeys.QUERY_PREPARATION_ERROR,
            HttpStatusCode.BAD_REQUEST, new IllegalStateException("groupby requires explicitly an select option (with subset of grouping attributes)"));        
      }
      cq.groupBy(createGroupBy(groupByAttributes));
    }  else if (!orderByNaviAttributes.isEmpty()) {
      //sorting requires also grouping. Otherwise, strict SQL engines
      // (e.g. SQL Server) reject the query with "not contained in GROUP BY clause".
      // Skip aggregate expressions (e.g. COUNT) as they must not appear in GROUP BY.
      final List<jakarta.persistence.criteria.Expression<?>> groupBy = createGroupBy(usedPaths);
      for (final Order order : orderByList) {
        final jakarta.persistence.criteria.Expression<?> orderExpr = order.getExpression();
        if (orderExpr instanceof jakarta.persistence.criteria.Path && !groupBy.contains(orderExpr)) {
          groupBy.add(orderExpr);
        }
      }
      cq.groupBy(groupBy);
    }

    
    involveQueryCustomizer();// as last before querying

    final TypedQuery<Tuple> tq = getEntityManager().createQuery(cq);
    if (hasQueryLimits()) {
      addTopSkip(tq);
    }

    final List<Tuple> intermediateResult = tq.getResultList();
    final Collection<String> requestedAttributes = usedPaths.stream().map(s -> s.getAlias()).collect(
        Collectors.toList());
    final QueryEntityResult queryResult = new QueryEntityResult(intermediateResult, requestedAttributes,
        getQueryEndType());

    final List<Tuple> startEntityRows = (elementCollectionMap.isEmpty() && !hasExpands) ? Collections.emptyList()
        : determineStartEntityRowsForDependentQueries(intermediateResult);

    if (!intermediateResult.isEmpty()) {
      // load not yet processed @ElementCollection attribute content, only if result is not empty
      queryResult.putElementCollectionResults(readElementCollections(elementCollectionMap, startEntityRows));
    }

    if (processExpandOption && !intermediateResult.isEmpty()) {
      // generate expand queries only for non empty entity result list
      queryResult.putExpandResults(readExpandEntities(startEntityRows));
    }
    // Count entities affected by f$filter+$search etc. if requested
    final CountOption countOption = uriResource.getCountOption();
    if (countOption != null && countOption.getValue()) {
    	//counting needs a separate database call
        final EntityCountQueryBuilder query = new EntityCountQueryBuilder(getContext(), getNavigation(), getEntityManager());
        final long count = query.execute();
        queryResult.setCount(Integer.valueOf(Long.valueOf(count).intValue()));
    }
        
    return queryResult;
  }

  private final List<JPASelector> extractGroupByNaviAttributes() throws ODataApplicationException {

    if(!Util.hasApplyGroupByOption(getNavigation().getLastStep())) {
      return Collections.emptyList();
    }
    final GroupBy groupByOption = (GroupBy) getNavigation().getLastStep().getApplyOption().getApplyItems().stream().filter(i -> i.getKind() == Kind.GROUP_BY).findFirst().get();
    if (groupByOption == null) {
      return Collections.emptyList();
    }
    final List<JPASelector> attributes = new LinkedList<JPASelector>();
    for (final GroupByItem groupByItem : groupByOption.getGroupByItems()) {
      PathSelectors selectors = buildSelectionPathList(groupByItem.getPath(), null);
      attributes.addAll(selectors.getRequestedPaths());
    }
    return attributes;
  }
  
  
  /**
   * $expand is implemented as a recursively processing of all expands with a DB
   * round trip per expand item. Alternatively also a <i>big</i> join could be
   * created. This would lead to a transport of redundant data, but has only one
   * round trip. It has not been measured under which conditions which solution as
   * the better performance.
   * <p>
   * For a general overview see: <a href=
   * "http://docs.oasis-open.org/odata/odata/v4.0/errata02/os/complete/part1-protocol/odata-v4.0-errata02-os-part1-protocol-complete.html#_Toc406398298"
   * >OData Version 4.0 Part 1 - 11.2.4.2 System Query Option $expand</a>
   * <p>
   *
   * For a detailed description of the URI syntax see: <a href=
   * "http://docs.oasis-open.org/odata/odata/v4.0/errata02/os/complete/part2-url-conventions/odata-v4.0-errata02-os-part2-url-conventions-complete.html#_Toc406398162"
   * >OData Version 4.0 Part 2 - 5.1.2 System Query Option $expand</a>
   *
   * @param headers
   * @param naviStartEdmEntitySet
   * @param parentHops
   * @param uriInfo
   * @return
   * @throws ODataApplicationException
   * @throws ODataJPAModelException
   */
  private Map<JPAAssociationPath, ExpandQueryEntityResult> readExpandEntities(final List<Tuple> startEntityRows)
          throws ODataApplicationException, ODataJPAModelException {

    final Map<JPAAssociationPath, ExpandQueryEntityResult> allExpResults =
        new HashMap<JPAAssociationPath, ExpandQueryEntityResult>();
    // x/a?$expand=b/c($expand=d,e/f)

    final Map<NavigationViaExpand, JPAAssociationPath> expandMapList = Util.determineExpands(
        getServiceDocument(), getNavigation());

    final JPAODataRequestContext context = getContext();
    final EntityManager em = getEntityManager();

    for (final Entry<NavigationViaExpand, JPAAssociationPath> itemExpand : expandMapList.entrySet()) {
      LOG.log(Level.FINE, "Process $expand for: " + getQueryResultNavigationKeyBuilder().getNavigationLabel() + "#"
          + itemExpand.getValue().getAlias());
      for (final List<Tuple> batch : splitIntoBatches(startEntityRows)) {
        // an expand is handled as navigation to that entity type, so we can (re)use the entity query
        final EntityQueryBuilder expandQuery = new EntityQueryBuilder(context, itemExpand.getKey(), em,
            serviceMetadata);
        expandQuery.setStartEntityRows(batch);
        final QueryEntityResult expandResult = expandQuery.executeInternal(true);
        // convert result list to expand entity navigation key mapping structure
        allExpResults.merge(itemExpand.getValue(), new ExpandQueryEntityResult(itemExpand.getValue(), expandResult,
            expandQuery.getLastAffectingNavigationKeyBuilder()), ExpandQueryEntityResult::merge);
      }
    }

    return allExpResults;
  }

  private List<jakarta.persistence.criteria.Expression<?>> createGroupBy(final List<JPASelector> selectionPathList)
      throws ODataApplicationException {

    final List<jakarta.persistence.criteria.Expression<?>> groupBy = new ArrayList<jakarta.persistence.criteria.Expression<?>>();

    for (final JPASelector jpaPath : selectionPathList) {
      final Path<?> path = convertToCriteriaAliasPath(getQueryEndFrom(), jpaPath, null);
      if (path == null) {
        continue;
      }
      groupBy.add(path);
    }

    return groupBy;
  }

  private final PathSelectors buildEntityPathList(final JPAEntityType<?> jpaEntity)
      throws ODataApplicationException {

    try {
      final PathSelectors paths = new PathSelectors();
      paths.requestedPaths.addAll(jpaEntity.getPathList());
      return paths;
    } catch (final ODataJPAModelException e) {
      throw new ODataJPAQueryException(e, HttpStatusCode.BAD_REQUEST);
    }
  }

  protected final PathSelectors buildSelectionPathList(final UriInfoResource uriResource)
      throws ODataApplicationException {
    return this.buildSelectionPathList(uriResource.getUriResourceParts(), uriResource.getSelectOption());
  }
  
  /**
   * @param select Optional argument
   */
  protected final PathSelectors buildSelectionPathList(final List<UriResource> resources, SelectOption select)
      throws ODataApplicationException {
    final JPAEntityType<?> jpaEntityType = getQueryEndType();
    // TODO It is also possible to request all actions or functions available for each returned entity:
    // http://host/service/Products?$select=DemoService.*

    // Convert uri select options into a list of jpa attributes
    String selectionText = null;

    selectionText = Util.determinePropertyPath(resources);
    // TODO Combine path selection and $select e.g. Organizations('4')/Address?$select=Country,Region
    if ((selectionText == null || selectionText.isEmpty()) && select != null) {
      selectionText = select.getText();
    }

    final PathSelectors jpaSelectionPaths;
    if (selectionText != null && selectionText.contains(Util.VALUE_RESOURCE)) {
      jpaSelectionPaths = buildPathValue(jpaEntityType, selectionText);
    } else if (selectionText != null && !selectionText.equals(SELECT_ALL) && !selectionText.isEmpty()) {
      jpaSelectionPaths = buildPathList(jpaEntityType, selectionText);
    } else {
      jpaSelectionPaths = buildEntityPathList(jpaEntityType);
    }
    // filter ignored columns here, because we may add later ignored columns to
    // select columns required to $expand
    for (int i = jpaSelectionPaths.requestedPaths.size(); i > 0; i--) {
      final JPASelector selector = jpaSelectionPaths.requestedPaths.get(i - 1);
      if (selector.getLeaf().ignore()) {
        jpaSelectionPaths.requestedPaths.remove(i - 1);
      }
    }

    try {
      if (jpaEntityType.hasStream()) {
        final JPASelector mimeTypeAttribute = jpaEntityType.getContentTypeAttributePath();
        if (mimeTypeAttribute != null) {
          jpaSelectionPaths.additionalPaths.add(mimeTypeAttribute);
        }
      }
    } catch (final ODataJPAModelException e1) {
      throw new ODataJPAQueryException(ODataJPAQueryException.MessageKeys.QUERY_PREPARATION_ERROR,
          HttpStatusCode.INTERNAL_SERVER_ERROR, e1);
    }

    return jpaSelectionPaths;

  }

  private PathSelectors buildPathValue(final JPAEntityType<?> jpaEntity, final String select)
      throws ODataApplicationException {

    String selectString;
    try {
      selectString = select.replace(Util.VALUE_RESOURCE, "");
      if (selectString.isEmpty()) {
        // Stream value
        final PathSelectors paths = new PathSelectors();
        paths.requestedPaths.add(jpaEntity.getStreamAttributePath());
        paths.additionalPaths.addAll(Util.buildKeyPath(jpaEntity));
        return paths;
      } else {
        // Property value
        selectString = selectString.substring(0, selectString.length() - 1);
        return buildPathList(jpaEntity, selectString);
      }
    } catch (final ODataJPAModelException e) {
      throw new ODataJPAQueryException(e, HttpStatusCode.BAD_REQUEST);
    }
  }

  private PathSelectors buildPathList(final JPAEntityType<?> jpaEntity, final String select)
      throws ODataApplicationException {

    final String[] selectList = select.split(SELECT_ITEM_SEPERATOR); // OData separator for $select
    return buildPathList(jpaEntity, selectList);
  }

  private PathSelectors buildPathList(final JPAEntityType<?> jpaEntity, final String[] selectList)
      throws ODataApplicationException {

    final PathSelectors paths = new PathSelectors();
    try {
      for (final String selectItem : selectList) {
        final JPASelector selectItemPath = jpaEntity.getPath(selectItem);
        if (selectItemPath == null) {
          throw new ODataJPAQueryException(ODataJPAQueryException.MessageKeys.QUERY_PREPARATION_ERROR,
              HttpStatusCode.BAD_REQUEST, selectItem + " not reachable as attribute from " + jpaEntity
              .getInternalName());
        }
        if (selectItemPath.getLeaf().isComplex()) {
          // Complex Type
          final List<JPASelector> c = jpaEntity.searchChildPath(selectItemPath);
          paths.requestedPaths.addAll(c);
        } else {
          // Primitive Type
          paths.requestedPaths.add(selectItemPath);
        }
      }
      // add key attributes
      final List<JPASelector> keyPaths = Util.buildKeyPath(jpaEntity);
      for (final JPASelector keyPath : keyPaths) {
        if (!paths.requestedPaths.contains(keyPath)) {
          paths.additionalPaths.add(keyPath);
        }
      }
    } catch (final ODataJPAModelException e) {
      throw new ODataJPAQueryException(e, HttpStatusCode.BAD_REQUEST);
    }
    return paths;
  }

  /**
   * If asc or desc is not specified, the service MUST order by the specified property in ascending order.
   * See:
   * <a
   * href=
   * "http://docs.oasis-open.org/odata/odata/v4.0/errata02/os/complete/part1-protocol/odata-v4.0-errata02-os-part1-protocol-complete.html#_Toc406398305"
   * >OData Version 4.0 Part 1 - 11.2.5.2 System Query Option $orderby</a>
   * <p>
   *
   * @throws ODataJPAModelException
   *
   */
  private final List<Order> createOrderByList(final Map<String, From<?, ?>> joinTables,
      final OrderByOption orderByOption)
          throws ODataApplicationException {
    // .../Organizations?$orderby=Address/Country --> one item, two resourcePaths
    // [...ComplexProperty,...PrimitiveProperty]
    // .../Organizations?$orderby=Roles/$count --> one item, two resourcePaths [...NavigationProperty,...Count]
    // .../Organizations?$orderby=Roles/$count desc,Address/Country asc -->two items
    //
    // SQL example to order by number of entities of the
    // SELECT t0."BusinessPartnerID" ,COUNT(t1."BusinessPartnerID")
    // FROM {oj "OLINGO"."org.apache.olingo.jpa::BusinessPartner" t0
    // LEFT OUTER JOIN "OLINGO"."org.apache.olingo.jpa::BusinessPartnerRole" t1
    // ON (t1."BusinessPartnerID" = t0."BusinessPartnerID")}
    // WHERE (t0."Type" = ?)
    // GROUP BY t0."BusinessPartnerID"
    // ORDER BY COUNT(t1."BusinessPartnerID") DESC

    // TODO Functions and orderBy: Part 1 - 11.5.3.1 Invoking a Function

    final List<Order> orders = new ArrayList<>();
    if (orderByOption == null) {
      return orders;
    }
    final CriteriaBuilder cb = getCriteriaBuilder();
    final JPAEntityType<?> jpaEntityType = getQueryEndType();

    for (final OrderByItem orderByItem : orderByOption.getOrders()) {
      final Expression expression = orderByItem.getExpression();
      if (!(expression instanceof Member)) {
        continue;
      }
      final UriInfoResource resourcePath = ((Member) expression).getResourcePath();
      JPAStructuredType<?> type = jpaEntityType;
      Path<?> currentPath = joinTables.get(jpaEntityType.getInternalName());
      assert currentPath != null;
      for (final UriResource uriResource : resourcePath.getUriResourceParts()) {
        if (uriResource instanceof UriResourcePrimitiveProperty) {
          final EdmProperty edmProperty = ((UriResourcePrimitiveProperty) uriResource).getProperty();
          try {
            final JPAAttribute<?> attribute = type.getPath(edmProperty.getName()).getLeaf();
            currentPath = currentPath.get(attribute.getInternalName());
          } catch (final ODataJPAModelException e) {
            throw new ODataJPAQueryException(e, HttpStatusCode.BAD_REQUEST);
          }
          if (orderByItem.isDescending()) {
            orders.add(cb.desc(currentPath));
          } else {
            orders.add(cb.asc(currentPath));
          }
        } else if (uriResource instanceof UriResourceComplexProperty) {
          final EdmProperty edmProperty = ((UriResourceComplexProperty) uriResource).getProperty();
          try {
            final JPAAttribute<?> attribute = type.getPath(edmProperty.getName()).getLeaf();
            currentPath = currentPath.get(attribute.getInternalName());
            type = attribute.getStructuredType();
          } catch (final ODataJPAModelException e) {
            throw new ODataJPAQueryException(e, HttpStatusCode.BAD_REQUEST);
          }
        } else if (uriResource instanceof UriResourceNavigation) {
          final EdmNavigationProperty edmNaviProperty = ((UriResourceNavigation) uriResource).getProperty();
          From<?, ?> join;
          try {
            final JPAAssociationPath associationPath = jpaEntityType
                    .getAssociationPath(edmNaviProperty.getName());
            join = joinTables.get(associationPath.getLeaf().getInternalName());
            type = associationPath.getTargetType();
          } catch (final ODataJPAModelException e) {
            throw new ODataJPAQueryException(e, HttpStatusCode.BAD_REQUEST);
          }
          currentPath = join;
        } else if (uriResource instanceof UriResourceCount) {
          // for $orderby=NavigationProperty/$count: sort by count of related entities
          if (orderByItem.isDescending()) {
            orders.add(cb.desc(cb.count(currentPath)));
          } else {
            orders.add(cb.asc(cb.count(currentPath)));
          }
        }
      }
    }

    return orders;
  }

  /**
   * All @ElementCollection attributes must be loaded in a separate query for
   * every attribute (being a @ElementCollection).
   *
   * @param completeSelectorList
   * The list to process (must be a modifiable list to
   * remove elements from it)
   * @return The elements removed from <i>completeSelectorList</i>, because are
   * for attributes being a
   * {@link jakarta.persistence.ElementCollection @ElementCollection}. The
   * selector elements are sorted into a map for all selectors starting
   * from the same attribute (first element in path list).
   */
  private final Map<JPAAttribute<?>, List<JPASelector>> separateElementCollectionPaths(
      final List<JPASelector> completeSelectorList) {
    final Map<JPAAttribute<?>, List<JPASelector>> elementCollectionMap = new HashMap<>();
    List<JPASelector> elementCollectionList;
    for (int i = completeSelectorList.size(); i > 0; i--) {
      final JPASelector jpaPath = completeSelectorList.get(i - 1);
      final JPAAttribute<?> firstPathElement = jpaPath.getPathElements().get(0);
      if (!firstPathElement.isJoinCollection()) {
        continue;
      }
      elementCollectionList = elementCollectionMap.get(firstPathElement);
      if (elementCollectionList == null) {
        elementCollectionList = new LinkedList<JPASelector>();
        elementCollectionMap.put(firstPathElement, elementCollectionList);
      }
      elementCollectionList.add(completeSelectorList.remove(i - 1));
    }
    return elementCollectionMap;
  }

  private final Map<JPAAttribute<?>, QueryElementCollectionResult> readElementCollections(
      final Map<JPAAttribute<?>, List<JPASelector>> elementCollectionMap, final List<Tuple> startEntityRows)
          throws ODataApplicationException, ODataJPAModelException {
    if (elementCollectionMap.isEmpty()) {
      return Collections.emptyMap();
    }

    final EdmStructuredType owningType = (EdmStructuredType) getQueryEndEdmType();
    final Map<JPAAttribute<?>, QueryElementCollectionResult> allResults = new HashMap<>();
    // build queries with most elements also used for primary entity selection
    // query, but with a few adaptions for the @ElementCollection selection
    for (final Entry<JPAAttribute<?>, List<JPASelector>> entry : elementCollectionMap.entrySet()) {
      // create separate SELECT for every entry (affected attribute)
      final JPAAttribute<?> attribute = entry.getKey();
      for (final List<Tuple> batch : splitIntoBatches(startEntityRows)) {
        final ElementCollectionQueryBuilder query = new ElementCollectionQueryBuilder(owningType, attribute,
            entry.getValue(), getContext(), getNavigation(), getEntityManager());
        query.setStartEntityRows(batch);
        allResults.merge(attribute, query.execute(), QueryElementCollectionResult::merge);
      }
    }
    return allResults;
  }

}

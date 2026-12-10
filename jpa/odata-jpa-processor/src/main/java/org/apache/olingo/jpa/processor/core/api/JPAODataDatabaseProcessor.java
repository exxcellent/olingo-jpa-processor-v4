package org.apache.olingo.jpa.processor.core.api;

import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Path;

import org.apache.olingo.jpa.metadata.core.edm.mapper.api.JPAEntityType;
import org.apache.olingo.jpa.metadata.core.edm.mapper.api.JPAFunction;
import org.apache.olingo.jpa.processor.core.filter.JPAAggregationOperation;
import org.apache.olingo.jpa.processor.core.filter.JPABooleanOperation;
import org.apache.olingo.jpa.processor.core.filter.JPAExpressionElement;
import org.apache.olingo.jpa.processor.core.filter.JPAUnaryBooleanOperation;
import org.apache.olingo.server.api.ODataApplicationException;
import org.apache.olingo.server.api.uri.UriResourceFunction;
import org.apache.olingo.server.api.uri.queryoption.expression.BinaryOperatorKind;
import org.apache.olingo.server.api.uri.queryoption.expression.MethodKind;
import org.apache.olingo.server.api.uri.queryoption.search.SearchTerm;

public interface JPAODataDatabaseProcessor {

  /**
   * Database specific functionality to implement $search from OData specification.
   *
   * @param search
   *            The earch term given by client.
   * @param searchColumns
   *            The list of columns to inspect for search term
   * @return The WHERE condition part containing the expression.
   * @throws ODataApplicationException
   */
  public Expression<Boolean> createSearchExpression(SearchTerm search, List<Path<?>> searchColumns)
      throws ODataApplicationException;

  public <Y extends Number> Expression<Number> createCalculation(BinaryOperatorKind operator, Expression<Y> operand1,
      Expression<Y> operand2) throws ODataApplicationException;

  public Expression<Boolean> convert(final JPABooleanOperation jpaOperator) throws ODataApplicationException;

  /**
   *
   * @param operator
   * @param operand1
   *            Depending on operator maybe <code>null</code> for 'IS NULL' check
   * @param operand2
   *            Depending on operator maybe <code>null</code> for 'IS NULL' check
   * @return
   * @throws ODataApplicationException
   */
  @SuppressWarnings("rawtypes")
  public <Y extends Comparable> Expression<Boolean> createComparison(BinaryOperatorKind operator,
      Expression<Y> operand1,
      Expression<Y> operand2)
          throws ODataApplicationException;

  public Expression<?> convertBuiltinFunction(final MethodKind methodCall,
      final List<JPAExpressionElement<?>> parameters) throws ODataApplicationException;

  public Expression<Boolean> convert(final JPAUnaryBooleanOperation jpaOperator) throws ODataApplicationException;

  public Expression<Long> convert(final JPAAggregationOperation jpaOperator) throws ODataApplicationException;

  List<?> executeFunctionQuery(UriResourceFunction uriResourceFunction, JPAFunction jpaFunction,
      JPAEntityType<?> returnType, EntityManager em) throws ODataApplicationException;

  /**
   * The maximum number of key values bound as parameters to restrict one query, e.g. the keys of a page ($top/$skip)
   * for the queries of $expand and @ElementCollection. More key values are split into several queries. Used for
   * entities with one key column (<code>key IN (...)</code>).
   *
   * @return 1000 by default, the lowest known limit: Oracle allows at most 1000 elements in an IN list.
   * @see #getMaxCompoundKeyValuesPerQuery()
   */
  default int getMaxKeyValuesPerQuery() {
    return 1_000;
  }

  /**
   * Like {@link #getMaxKeyValuesPerQuery()}, for entities with several key columns. Their keys are restricted with
   * <code>(a = ? AND b = ?) OR (a = ? AND b = ?) OR ...</code>, which some databases and JPA providers handle much worse
   * than an IN list. The limit counts all key values (rows x key columns), so each query contains at least one row and
   * the limit should not be lower than the number of key columns of an entity.
   *
   * @return 500 by default, the tested limit of Derby: 800 values of a compound key worked, 1000 failed.
   */
  default int getMaxCompoundKeyValuesPerQuery() {
    return 500;
  }

}

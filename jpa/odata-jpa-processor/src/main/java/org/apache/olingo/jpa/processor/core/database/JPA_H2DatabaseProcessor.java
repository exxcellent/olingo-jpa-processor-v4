package org.apache.olingo.jpa.processor.core.database;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;

import org.apache.olingo.server.api.ODataApplicationException;

public class JPA_H2DatabaseProcessor extends AbstractJPADatabaseProcessor {

	@Override
	protected Expression<?> cast2Date(final Expression<?> value) throws ODataApplicationException {
		final CriteriaBuilder cb = getCriteriaBuilder();
		return cb.function("PARSEDATETIME", value.getJavaType(), value, cb.literal("YYYY-MM-DD"));
	}

	/**
	 * IN lists with 100,000 values were tested successfully.
	 */
	@Override
	public int getMaxKeyValuesPerQuery() {
		return 10_000;
	}

	/**
	 * Tested with two, three and five key columns: 1500 values worked, EclipseLink failed with a StackOverflowError at
	 * 2000 values of a two column key.
	 */
	@Override
	public int getMaxCompoundKeyValuesPerQuery() {
		return 1_000;
	}
}

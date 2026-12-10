package org.apache.olingo.jpa.processor.core.database;

public class JPA_DERBYDatabaseProcessor extends AbstractJPADatabaseProcessor {

	/**
	 * IN lists with 65,535 values were tested successfully, 100,000 exceeded the constant pool of the class Derby
	 * generates for a statement.
	 */
	@Override
	public int getMaxKeyValuesPerQuery() {
		return 10_000;
	}

	/**
	 * Derby compiles a statement into a Java method, which is limited to 64 KB: 800 values of a compound key worked, 1000
	 * failed.
	 */
	@Override
	public int getMaxCompoundKeyValuesPerQuery() {
		return 500;
	}
}

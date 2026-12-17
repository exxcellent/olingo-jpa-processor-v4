package org.apache.olingo.jpa.processor.core.query;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.time.DayOfWeek;

import org.apache.olingo.client.api.uri.URIBuilder;
import org.apache.olingo.commons.api.ex.ODataException;
import org.apache.olingo.commons.api.http.HttpStatusCode;
import org.apache.olingo.jpa.processor.core.util.ServerCallSimulator;
import org.apache.olingo.jpa.processor.core.util.TestBase;
import org.apache.olingo.jpa.test.util.AbstractTest.JPAProvider;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

public class TestJPASelect extends TestBase {

  @Test
  public void testSimpleGet() throws IOException, ODataException {

    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("Persons").appendKeySegment("99");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ObjectNode p = helper.getJsonObjectValue();
    assertEquals(99, p.get("ID").asLong());
    assertEquals(2, ((ArrayNode) p.get("PhoneNumbers")).size());
    assertNotNull(((ArrayNode) p.get("PhoneNumbers")).get(0).get("phoneNumber"));
  }

  /**
   * The key is required to assign the @ElementCollection to its owner, even if not selected.
   */
  @Test
  public void testSelectElementCollectionWithoutKey() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("Persons").select("FirstName", "PhoneNumbers")
        .filter("ID eq '99'");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ArrayNode persons = helper.getJsonObjectValues();
    assertEquals(1, persons.size());
    assertEquals(2, ((ArrayNode) persons.get(0).get("PhoneNumbers")).size());
  }

  /**
   * @see #testSelectElementCollectionWithoutKey()
   */
  @Test
  public void testSelectElementCollectionWithoutKeyOfPage() throws IOException, ODataException {
    final ServerCallSimulator withKey = new ServerCallSimulator(persistenceAdapter, newUriBuilder()
        .appendEntitySetSegment("Persons").select("ID", "PhoneNumbers").orderBy("ID").skip(1).top(2));
    withKey.execute(HttpStatusCode.OK.getStatusCode());
    final ServerCallSimulator withoutKey = new ServerCallSimulator(persistenceAdapter, newUriBuilder()
        .appendEntitySetSegment("Persons").select("PhoneNumbers").orderBy("ID").skip(1).top(2));
    withoutKey.execute(HttpStatusCode.OK.getStatusCode());

    final ArrayNode expected = withKey.getJsonObjectValues();
    final ArrayNode actual = withoutKey.getJsonObjectValues();
    assertEquals(2, actual.size());
    int numberOfPhoneNumbers = 0;
    for (int i = 0; i < expected.size(); i++) {
      assertEquals(expected.get(i).get("PhoneNumbers"), actual.get(i).get("PhoneNumbers"));
      numberOfPhoneNumbers += actual.get(i).get("PhoneNumbers").size();
    }
    assertTrue(numberOfPhoneNumbers > 0);
  }

  /**
   * Test working datatype conversion between JPA and OData entity.
   */
  @Test
  public void testDatatypeConversionEntities() throws IOException, ODataException {

    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("DatatypeConversionEntities").appendKeySegment(
        Integer.valueOf(1));
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ObjectNode p = helper.getJsonObjectValue();
    assertEquals(1, p.get("ID").asLong());
    // check unexpected time zone conversion
    assertEquals("2016-01-20T09:21:23Z", p.get("ATimestamp2").asString());
    assertEquals(1, p.withArray("EnumCollection").size());
    assertEquals(DayOfWeek.MONDAY.name(), p.withArray("EnumCollection").get(0).asString());
    assertEquals(5, p.withArray("UuidFragments").size());
    assertEquals("11e3", p.withArray("UuidFragments").get(2).asString());
    assertEquals("000000000000", p.withArray("UuidFragments").get(4).asString());
  }

  @Test
  public void testSelectEmbeddedId() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("AdministrativeDivisionDescriptions").select(
        "CodePublisher", "DivisionCode").filter("CodeID eq 'NUTS3'");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);

    helper.execute(HttpStatusCode.OK.getStatusCode());
    final ArrayNode adds = helper.getJsonObjectValues();
    assertEquals(88, adds.size());
    // Not selected non key attributes must not be set
    assertNull(adds.get(0).get("Name"));
  }

  @Test
  public void testEmbeddedComingFromOtherTable() throws IOException, ODataException {
    // skip test with Hibernate
    assumeTrue(
        getJPAProvider() != JPAProvider.Hibernate,
        "Hibernate will produce an invalid query, because an @Embedded with @AttributeOveride's targeting another table will not create a JOIN");

    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("EntityWithSecondaryTableAndEmbeddedSet")
        .appendKeySegment("97");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);

    helper.execute(HttpStatusCode.OK.getStatusCode());
    final ObjectNode entity = helper.getJsonObjectValue();
    assertNotNull(entity);
    assertEquals("97", entity.get("ID").asString());
    assertEquals("Müller", entity.get("lastName").asString());
    // simple attribute from other table
    assertEquals("MY DATA", entity.get("data").asString());
    // complex values from other table
    assertEquals("99", entity.get("editInformation").get("Created").get("By").asString());
    assertEquals("98", entity.get("editInformation").get("Updated").get("By").asString());
  }

  @Test
  public void testSelectRelationshipTargets() throws IOException, ODataException {

    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("RelationshipSourceEntities").appendKeySegment(
        Integer.valueOf(1)).appendNavigationSegment("targets");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());
    final ArrayNode targets = helper.getJsonObjectValues();
    assertEquals(2, targets.size());
  }

  @Test
  public void testSelectRelationshipSource() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("RelationshipTargetEntities").appendKeySegment(
        Integer.valueOf(3)).appendNavigationSegment("SOURCE");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());
    final ObjectNode source = helper.getJsonObjectValue();
    assertNotNull(source);
    assertEquals(1, source.get("ID").asInt());
  }

  @Test
  public void testSelectRelationshipM2NLeftNavigation() throws IOException, ODataException {

    // skip test with Hibernate
    assumeTrue(
        getJPAProvider() != JPAProvider.Hibernate,
        "Hibernate will create a query without condition for target type (like tx.\"Type\" = 'RelationshipTargetEntity'),"
            + " so the result size will 2 instead of 1, because our test data invalid for 1->4 (see *.sql for RELATIONSHIPJoinTable)");

    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("RelationshipSourceEntities").appendKeySegment(
        Integer.valueOf(1)).appendNavigationSegment("leftM2Ns");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());
    final ArrayNode targets = helper.getJsonObjectValues();
    assertEquals(1, targets.size());
  }

  @Test
  public void testSelectRelationshipM2NRightNavigation() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("RelationshipTargetEntities").appendKeySegment(
        Integer.valueOf(5)).appendNavigationSegment("RightM2Ns");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());
    final ArrayNode targets = helper.getJsonObjectValues();
    assertEquals(1, targets.size());
  }

  @Test
  public void testSelectRelationshipOne2Many() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("RelationshipTargetEntities").appendKeySegment(
        Integer.valueOf(5)).appendNavigationSegment("One2ManyTest");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());
    final ArrayNode targets = helper.getJsonObjectValues();
    assertEquals(1, targets.size());
  }

  @Test
  public void testSelectRelationshipSecondM2NLeftNavigation() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("RelationshipEntities").appendKeySegment(
        Integer.valueOf(2)).appendNavigationSegment("SecondLeftM2Ns");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());
    final ArrayNode targets = helper.getJsonObjectValues();
    assertEquals(1, targets.size());
  }

  @Test
  public void testSelectRelationshipSecondM2NRightNavigation() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("RelationshipEntities").appendKeySegment(
        Integer.valueOf(4)).appendNavigationSegment("SecondRightM2Ns");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());
    final ArrayNode targets = helper.getJsonObjectValues();
    assertEquals(3, targets.size());
  }

  @Test
  public void testSelectRelationshipM2NBusinessPartnerRoles() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("BusinessPartners").appendKeySegment("5")
        .appendNavigationSegment("Locations");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());
    final ArrayNode targets = helper.getJsonObjectValues();
    assertEquals(2, targets.size());
  }

}

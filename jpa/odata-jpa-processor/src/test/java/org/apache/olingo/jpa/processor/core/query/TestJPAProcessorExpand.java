package org.apache.olingo.jpa.processor.core.query;

import jakarta.servlet.http.HttpServletResponse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

import org.apache.olingo.client.api.domain.ClientComplexValue;
import org.apache.olingo.client.api.domain.ClientEntity;
import org.apache.olingo.client.api.domain.ClientEntitySet;
import org.apache.olingo.client.api.uri.QueryOption;
import org.apache.olingo.client.api.uri.URIBuilder;
import org.apache.olingo.commons.api.ex.ODataException;
import org.apache.olingo.commons.api.http.HttpStatusCode;
import org.apache.olingo.jpa.processor.core.database.JPA_H2DatabaseProcessor;
import org.apache.olingo.jpa.processor.core.mapping.JPAAdapter;
import org.apache.olingo.jpa.processor.core.util.ServerCallSimulator;
import org.apache.olingo.jpa.processor.core.util.TestBase;
import org.apache.olingo.jpa.processor.core.util.TestGenericJPAPersistenceAdapter;
import org.apache.olingo.jpa.test.util.AbstractTest;
import org.apache.olingo.jpa.test.util.Constant;
import org.apache.olingo.jpa.test.util.DataSourceHelper;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.NullNode;
import tools.jackson.databind.node.ObjectNode;

public class TestJPAProcessorExpand extends TestBase {

  @Test
  public void testExpandEntitySet() throws IOException, ODataException {

    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("Organizations").orderBy("ID").expand("Roles");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ArrayNode orgs = helper.getJsonObjectValues();
    ObjectNode org = (ObjectNode) orgs.get(0);
    ArrayNode roles = (ArrayNode) org.get("Roles");
    assertEquals(1, roles.size());

    org = (ObjectNode) orgs.get(3);
    roles = (ArrayNode) org.get("Roles");
    assertEquals(3, roles.size());
  }

  @Test
  public void testExpandOneEntity() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("Organizations").appendKeySegment("2").expand(
        "Roles");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ObjectNode org = helper.getJsonObjectValue();
    final ArrayNode roles = (ArrayNode) org.get("Roles");
    assertEquals(2, roles.size());
    int found = 0;
    for (final JsonNode role : roles) {
      final String id = role.get("BusinessPartnerID").asString();
      final String code = role.get("RoleCategory").asString();
      if (id.equals("2") && (code.equals("A") || code.equals("C"))) {
        found++;
      }
    }
    assertEquals(2, found);
  }

  @Test
  public void testExpandOneEntityCompoundKey() throws IOException, ODataException {
    final Map<String, Object> mapKeys = new HashMap<String, Object>();
    mapKeys.put("DivisionCode", "BE25");
    mapKeys.put("CodeID", "NUTS2");
    mapKeys.put("CodePublisher", "Eurostat");
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("AdministrativeDivisions").appendKeySegment(
        mapKeys).expand("Parent");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ObjectNode divsion = helper.getJsonObjectValue();
    final ObjectNode parent = (ObjectNode) divsion.get("Parent");
    assertEquals("BE2", parent.get("DivisionCode").asString());

  }

  @Test
  public void testExpandOneEntityCompoundKeyCollection() throws IOException, ODataException {
    final Map<String, Object> mapKeys = new HashMap<String, Object>();
    mapKeys.put("DivisionCode", "BE25");
    mapKeys.put("CodeID", "NUTS2");
    mapKeys.put("CodePublisher", "Eurostat");
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("AdministrativeDivisions").appendKeySegment(
        mapKeys).expandWithOptions("Children", Collections.singletonMap(QueryOption.ORDERBY, "DivisionCode asc"));
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ObjectNode divsion = helper.getJsonObjectValue();
    final ArrayNode parent = (ArrayNode) divsion.get("Children");
    assertEquals(8, parent.size());
    assertEquals("BE251", parent.get(0).get("DivisionCode").asString());

  }

  @Test
  public void testExpandEntitySetWithOutParentKeySelection() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("Organizations").orderBy("Name1").select("Name1").expand("Roles");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ArrayNode orgs = helper.getJsonObjectValues();
    final ObjectNode org = (ObjectNode) orgs.get(9);
    final ArrayNode roles = (ArrayNode) org.get("Roles");
    assertEquals(3, roles.size());

  }

  @Test
  public void testExpandEntitySetViaNonKeyFieldNavi2Hops() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("AdministrativeDivisions").appendKeySegment(
        Map.of("DivisionCode", "BE253", "CodeID", "NUTS3", "CodePublisher", "Eurostat"))
        .appendNavigationSegment("Parent").appendNavigationSegment("Parent").expand("Children");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ObjectNode ad = helper.getJsonObjectValue();
    assertEquals("NUTS1", ad.get("CodeID").asString());// top level!
    assertEquals("BE2", ad.get("DivisionCode").asString());// top level!
    assertEquals(5, ad.withArray("Children").size());// NUTS1/BE2/BEL has 5 children
  }

  @Test
  public void testExpandOfNavigationResultPage() throws IOException, ODataException {
    final ServerCallSimulator all = new ServerCallSimulator(persistenceAdapter, newUriBuilder()
        .appendEntitySetSegment("Organizations").appendKeySegment("2").appendNavigationSegment("Roles").orderBy(
            "RoleCategory").expand("BusinessPartner"));
    all.execute(HttpStatusCode.OK.getStatusCode());
    final ServerCallSimulator page = new ServerCallSimulator(persistenceAdapter, newUriBuilder()
        .appendEntitySetSegment("Organizations").appendKeySegment("2").appendNavigationSegment("Roles").orderBy(
            "RoleCategory").skip(1).top(1).expand("BusinessPartner"));
    page.execute(HttpStatusCode.OK.getStatusCode());

    final ArrayNode allRoles = all.getJsonObjectValues();
    final ArrayNode pageRoles = page.getJsonObjectValues();
    assertTrue(allRoles.size() > 1);
    assertEquals(1, pageRoles.size());
    assertEquals(allRoles.get(1), pageRoles.get(0));
    assertEquals("2", pageRoles.get(0).get("BusinessPartner").get("ID").asString());
  }

  @Test
  public void testExpandEntityViaComplexProperty() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("Organizations").appendKeySegment(
        "3").appendNavigationSegment("Address").expand("AdministrativeDivision");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ObjectNode address = helper.getJsonObjectValue();
    assertEquals("223", address.get("HouseNumber").asString());
    final ObjectNode ad = (ObjectNode) address.get("AdministrativeDivision");
    assertEquals("USA", ad.get("ParentDivisionCode").asString());
  }

  @Test
  public void testNestedExpandNestedExpand2LevelsSelf() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("AdministrativeDivisions").appendKeySegment(
        Map.of("DivisionCode", "BE253", "CodeID", "NUTS3", "CodePublisher", "Eurostat")).expandWithOptions("Parent", Map.of(QueryOption.EXPAND, "Children"));
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ObjectNode div = helper.getJsonObjectValue();
    final ObjectNode parent = (ObjectNode) div.get("Parent");
    assertNotNull(parent.get("Children"));
    final ArrayNode children = (ArrayNode) parent.get("Children");
    assertEquals(8, children.size());
    assertEquals("NUTS3", children.get(0).get("CodeID").asString());
  }

  @Test
  public void testNestedExpandNestedExpand3LevelsSelf() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("AdministrativeDivisions").appendKeySegment(
        Map.of("DivisionCode", "33016", "CodeID", "LAU2", "CodePublisher", "Eurostat")).expand("Parent($expand=Parent($expand=Parent))");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ObjectNode div = helper.getJsonObjectValue();
    final ObjectNode parent = (ObjectNode) div.get("Parent");
    assertNotNull(parent.get("Parent"));
    assertNotNull(parent.get("Parent").get("CodeID"));
    assertEquals("NUTS3", parent.get("CodeID").asString());
    final ObjectNode grandParent = (ObjectNode) parent.get("Parent");
    assertNotNull(grandParent);
    assertNotNull(grandParent.get("CodeID"));
    assertEquals("NUTS2", grandParent.get("CodeID").asString());
    final ObjectNode greateGrandParent = (ObjectNode) grandParent.get("Parent");
    assertNotNull(greateGrandParent);
    assertNotNull(greateGrandParent.get("CodeID"));
    assertEquals("NUTS1", greateGrandParent.get("CodeID").asString());
  }

  @Test
  public void testNestedExpandNestedExpand2LevelsMixed() throws IOException, ODataException {
    // see example:
    // https://services.odata.org/V4/Northwind/Northwind.svc/Customers('ALFKI')/Orders?$select=ShipCity&$expand=Order_Details
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("Organizations").appendKeySegment("3").appendNavigationSegment("Address").select("Country")
    		.expandWithOptions("AdministrativeDivision", Map.of(QueryOption.EXPAND, "Parent"));
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ObjectNode div = helper.getJsonObjectValue();
    assertEquals("USA", div.get("Country").asString());
    assertNull(div.get("CityName"));
    final ObjectNode admin = (ObjectNode) div.get("AdministrativeDivision");
    assertNotNull(admin);
    final ObjectNode parent = (ObjectNode) admin.get("Parent");
    assertEquals("3166-1", parent.get("CodeID").asString());
  }

  @Test
  public void testExpandWithNavigationToProperty() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("AdministrativeDivisions").appendKeySegment(
        Map.of("DivisionCode", "BE253", "CodeID", "NUTS3", "CodePublisher", "Eurostat")).expandWithOptions("Parent", Map.of(QueryOption.SELECT, "CodeID"));
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ObjectNode div = helper.getJsonObjectValue();
    assertNotNull(div.get("Area"));
    final ObjectNode parent = (ObjectNode) div.get("Parent");
    assertNotNull(parent.get("CodeID"));
    assertEquals("NUTS2", parent.get("CodeID").asString());
    // only the keys must be selected (see $select)
    assertNull(parent.get("Area"));
  }

  @Test
  public void testExpandWithOrderByAsc() throws IOException, ODataException {
    final Map<String, Object> mapKeys = new HashMap<String, Object>();
    mapKeys.put("DivisionCode", "BE2");
    mapKeys.put("CodeID", "NUTS1");
    mapKeys.put("CodePublisher", "Eurostat");
    final Map<QueryOption, Object> expandOptionsTargets = new HashMap<>();
    expandOptionsTargets.put(QueryOption.ORDERBY, "DivisionCode asc");
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("AdministrativeDivisions").appendKeySegment(
        mapKeys).expandWithOptions("Children", expandOptionsTargets);
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ObjectNode div = helper.getJsonObjectValue();
    final ArrayNode children = (ArrayNode) div.get("Children");
    assertEquals(5, children.size());
    assertEquals("BE21", children.get(0).get("DivisionCode").asString());
  }

  @Test
  public void testExpandWithOrderByDesc() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("AdministrativeDivisions")
       		.appendKeySegment(Map.of("DivisionCode", "BE2", "CodeID", "NUTS1", "CodePublisher", "Eurostat")).expandWithOptions(
               "Children", Map.of(QueryOption.ORDERBY, "DivisionCode desc"));
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ObjectNode div = helper.getJsonObjectValue();
    final ArrayNode children = (ArrayNode) div.get("Children");
    assertEquals(5, children.size());
    assertEquals("BE25", children.get(0).get("DivisionCode").asString());
    assertEquals("BE21", children.get(4).get("DivisionCode").asString());
  }

  @Test
  public void testExpandWithCount() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("Organizations").orderBy("Roles/$count desc").count(true).expandWithOptions(
        "Roles", Map.of(QueryOption.COUNT, Boolean.TRUE));
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ArrayNode orgs = helper.getJsonObjectValues();
    assertEquals(10, orgs.size());
    final ObjectNode orgWithMostRoles = (ObjectNode) orgs.get(0);
    assertEquals("3", orgWithMostRoles.get("ID").asString());
    assertEquals(3, orgWithMostRoles.withArray("Roles").size());// 3 roles
    assertEquals(3, orgWithMostRoles.get("Roles@odata.count").asInt());// must be present
  }

  @Test
  public void testExpandWithCountAndSecondOrderByCriteria() throws IOException, ODataException {
    // Regression test for combined $orderby with $count and a second criteria:
    // $orderby=Roles/$count desc,Address/Country asc
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("Organizations")
        .orderBy("Roles/$count desc,Address/Country asc")
        .expandWithOptions("Roles", Map.of(QueryOption.COUNT, Boolean.TRUE));
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ArrayNode orgs = helper.getJsonObjectValues();
    assertFalse(orgs.isEmpty(), "Expected at least one result");
    // Organization with most roles must still be first
    final ObjectNode orgWithMostRoles = (ObjectNode) orgs.get(0);
    assertEquals("3", orgWithMostRoles.get("ID").asString());
  }

  @Test
  public void testExpandWithInvalidNestedSkip() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("Organizations").orderBy("Roles/$count desc").expandWithOptions(
        "Roles", Map.of(QueryOption.SKIP, 1));
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.PRECONDITION_FAILED.getStatusCode());
  }

  @Test
  public void testExpandWithInvalidNestedTop() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("Organizations").orderBy("Roles/$count desc").expandWithOptions(
        "Roles", Map.of(QueryOption.TOP, 1));
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.PRECONDITION_FAILED.getStatusCode());
  }

  /**
   * The $expand of a page ($top/$skip) is restricted to the keys of that page, so $top/$skip within the $expand would
   * no longer refer to all rows of the $expand. They must stay rejected.
   */
  @Test
  public void testExpandWithInvalidNestedTopOfPage() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("Organizations").orderBy("ID").skip(1).top(3)
        .expandWithOptions("Roles", Map.of(QueryOption.TOP, 1));
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.PRECONDITION_FAILED.getStatusCode());
  }

  /**
   * @see #testExpandWithInvalidNestedTopOfPage()
   */
  @Test
  public void testExpandWithInvalidNestedSkipOfPage() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("Organizations").orderBy("ID").skip(1).top(3)
        .expandWithOptions("Roles", Map.of(QueryOption.SKIP, 1));
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.PRECONDITION_FAILED.getStatusCode());
  }
  
  @Test
  public void testExpandWithOrderByDescTopSkipAndExternalOrderBy() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("Organizations").orderBy("Roles/$count desc").count(true).expandWithOptions(
            "Roles", Map.of(QueryOption.ORDERBY, "RoleCategory desc"));
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ArrayNode orgs = helper.getJsonObjectValues();
    final ObjectNode org = (ObjectNode) orgs.get(0);
    assertEquals("3", org.get("ID").asString());
    assertNotNull(org.get("Roles"));
    final ArrayNode roles = (ArrayNode) org.get("Roles");
    assertEquals(3, roles.size());
    final ObjectNode firstRole = (ObjectNode) roles.get(0);
    assertEquals("C", firstRole.get("RoleCategory").asString());
  }

  @Test
  public void testOrderByNavigationPropertyPrimitivePropertyDescending() throws IOException, ODataException {
    // Regression test: $orderby=BusinessPartner/Country on BusinessPartnerRoles
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("BusinessPartnerRoles")
        .orderBy("BusinessPartner/Country desc")
        .expand("BusinessPartner($select=Country)");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpServletResponse.SC_OK);

    final ArrayNode roles = helper.getJsonObjectValues();
    assertFalse(roles.isEmpty(), "Expected at least one result");
    // Verify actual descending sort order by the navigation target's Country (alphabetically Z -> A)
    for (int i = 0; i < roles.size() - 1; i++) {
      final String countryCurrent = roles.get(i).get("BusinessPartner").get("Country").asString();
      final String countryNext = roles.get(i + 1).get("BusinessPartner").get("Country").asString();
      assertTrue(countryCurrent.compareTo(countryNext) >= 0,
          "Expected descending alphabetical order by BusinessPartner/Country but got '"
              + countryCurrent + "' before '" + countryNext + "' at index " + i);
    }
  }

  @Test
  public void testOrderByNavigationPropertyPrimitivePropertyAscending() throws IOException, ODataException {
    // Regression test: $orderby=BusinessPartner/Country on BusinessPartnerRoles (ascending, default direction)
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("BusinessPartnerRoles")
        .orderBy("BusinessPartner/Country")
        .expand("BusinessPartner($select=Country)");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpServletResponse.SC_OK);

    final ArrayNode roles = helper.getJsonObjectValues();
    assertFalse(roles.isEmpty(), "Expected at least one result");
    // Verify actual ascending sort order by the navigation target's Country (alphabetically A -> Z)
    for (int i = 0; i < roles.size() - 1; i++) {
      final String countryCurrent = roles.get(i).get("BusinessPartner").get("Country").asString();
      final String countryNext = roles.get(i + 1).get("BusinessPartner").get("Country").asString();
      assertTrue(countryCurrent.compareTo(countryNext) <= 0,
          "Expected ascending alphabetical order by BusinessPartner/Country but got '"
              + countryCurrent + "' before '" + countryNext + "' at index " + i);
    }
  }

  @Test
  public void testExpandWithNestedFilter() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("AdministrativeDivisions")
   		.appendKeySegment(Map.of("DivisionCode", "BE25", "CodeID", "NUTS2", "CodePublisher", "Eurostat")).expandWithOptions(
           "Children", Map.of(QueryOption.FILTER, "DivisionCode eq 'BE252'"));
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);

    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ObjectNode division = helper.getJsonObjectValue();
    assertEquals("BE25", division.get("DivisionCode").asString());
    assertNotNull(division.get("Children"));
    final ArrayNode children = (ArrayNode) division.get("Children");
    assertEquals(1, children.size());
    final ObjectNode firstChild = (ObjectNode) children.get(0);
    assertEquals("BE252", firstChild.get("DivisionCode").asString());
  }

  @Test
  public void testExpandWithFilteredNavigation() throws IOException, ODataException {

    final Map<QueryOption, Object> expandOptionsTargets = new HashMap<>();
    expandOptionsTargets.put(QueryOption.FILTER, "contains(Name, 'rel')");
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("RelationshipSourceEntities")
        .expandWithOptions("targets", expandOptionsTargets).top(3);
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ArrayNode relSources = helper.getJsonObjectValues();
    assertTrue(relSources.size() == 2);
    assertTrue(((ArrayNode) relSources.get(0).get("targets")).size() > 0);
  }

  @Test
  public void testExpandWithTopSkip() throws IOException, ODataException {
    assertPageHasSameContentAsCompleteResult("Organizations", "ID", b -> b.expandWithOptions("Roles", Map.of(
        QueryOption.ORDERBY, "RoleCategory asc")), "Roles", 2, 3);
  }

  @Test
  public void testNestedExpandWithTopSkipCompoundKey() throws IOException, ODataException {
    final Map<QueryOption, Object> expandOptions = new HashMap<>();
    expandOptions.put(QueryOption.ORDERBY, "DivisionCode asc");
    expandOptions.put(QueryOption.EXPAND, "Children($orderby=DivisionCode asc)");
    // the countries of ISO 3166-1 having children with children
    assertPageHasSameContentAsCompleteResult("AdministrativeDivisions", "CodeID asc,DivisionCode desc", b -> b
        .expandWithOptions("Children", expandOptions), "Children", 2, 2);
  }

  /**
   * With $skip only, the dependent queries are not limited to the rows of the result, but the result must be the same.
   */
  @Test
  public void testExpandWithSkipOnly() throws IOException, ODataException {
    final ServerCallSimulator complete = new ServerCallSimulator(persistenceAdapter, newUriBuilder()
        .appendEntitySetSegment("Organizations").orderBy("ID").expand("Roles"));
    complete.execute(HttpStatusCode.OK.getStatusCode());
    final ArrayNode all = complete.getJsonObjectValues();

    final int skip = 2;
    final ServerCallSimulator paged = new ServerCallSimulator(persistenceAdapter, newUriBuilder()
        .appendEntitySetSegment("Organizations").orderBy("ID").expand("Roles").skip(skip));
    paged.execute(HttpStatusCode.OK.getStatusCode());
    final ArrayNode page = paged.getJsonObjectValues();

    assertEquals(all.size() - skip, page.size());
    int numberOfRoles = 0;
    for (int i = 0; i < page.size(); i++) {
      final ObjectNode expected = ((ObjectNode) all.get(skip + i)).deepCopy();
      final ObjectNode actual = ((ObjectNode) page.get(i)).deepCopy();
      assertEquals(sortedEntries(expected.remove("Roles")), sortedEntries(actual.remove("Roles")));
      assertEquals(expected, actual);
      numberOfRoles += page.get(i).get("Roles").size();
    }
    assertTrue(numberOfRoles > 0);
  }

  @Test
  public void testElementCollectionWithTopSkip() throws IOException, ODataException {
    // the page contains the persons 97 and 98 having phone numbers, but not 96 and 99
    assertPageHasSameContentAsCompleteResult("Persons", "ID", UnaryOperator.identity(), "PhoneNumbers", 1, 2);
  }

  /**
   * The $expand or @ElementCollection of a page ($top/$skip) must be the same as for the same entities without
   * paging. Checked with one query per $expand/@ElementCollection and with one query per row of the page (batches).
   *
   * @param options Additional query options, used for the complete and the paged request.
   * @param collection The $expand or @ElementCollection attribute that must not be empty for the page. Compared without
   * order, because an @ElementCollection cannot be sorted.
   */
  private void assertPageHasSameContentAsCompleteResult(final String entitySet, final String orderBy,
      final UnaryOperator<URIBuilder> options, final String collection, final int skip, final int top)
          throws IOException, ODataException {
    final ServerCallSimulator complete = new ServerCallSimulator(persistenceAdapter, options.apply(newUriBuilder()
        .appendEntitySetSegment(entitySet).orderBy(orderBy)));
    complete.execute(HttpStatusCode.OK.getStatusCode());
    final ArrayNode all = complete.getJsonObjectValues();
    assertTrue(all.size() > skip + top);

    assertPageHasSameContent(persistenceAdapter, all, entitySet, orderBy, options, collection, skip, top);
    // the tests use H2 (see TestBase), a limit of one key value means one query per row of the page
    final JPAAdapter oneKeyValuePerQuery = new TestGenericJPAPersistenceAdapter(Constant.PUNIT_NAME, AbstractTest
        .buildEntityManagerFactoryProperties(DataSourceHelper.DatabaseType.H2), new JPA_H2DatabaseProcessor() {
          @Override
          public int getMaxKeyValuesPerQuery() {
            return 1;
          }

          @Override
          public int getMaxCompoundKeyValuesPerQuery() {
            return 1;
          }
        });
    try {
      assertPageHasSameContent(oneKeyValuePerQuery, all, entitySet, orderBy, options, collection, skip, top);
    } finally {
      oneKeyValuePerQuery.dispose();
    }
  }

  private void assertPageHasSameContent(final JPAAdapter adapter, final ArrayNode all, final String entitySet,
      final String orderBy, final UnaryOperator<URIBuilder> options, final String collection, final int skip,
      final int top) throws IOException, ODataException {
    final ServerCallSimulator paged = new ServerCallSimulator(adapter, options.apply(newUriBuilder()
        .appendEntitySetSegment(entitySet).orderBy(orderBy)).skip(skip).top(top));
    paged.execute(HttpStatusCode.OK.getStatusCode());
    final ArrayNode page = paged.getJsonObjectValues();

    assertEquals(top, page.size());
    int numberOfCollectionEntries = 0;
    for (int i = 0; i < top; i++) {
      final ObjectNode expected = ((ObjectNode) all.get(skip + i)).deepCopy();
      final ObjectNode actual = ((ObjectNode) page.get(i)).deepCopy();
      assertEquals(sortedEntries(expected.remove(collection)), sortedEntries(actual.remove(collection)));
      assertEquals(expected, actual);
      numberOfCollectionEntries += page.get(i).get(collection).size();
    }
    assertTrue(numberOfCollectionEntries > 0);
  }

  private static List<String> sortedEntries(final JsonNode collection) {
    final List<String> entries = new ArrayList<>();
    collection.forEach(entry -> entries.add(sortedProperties(entry).toString()));
    Collections.sort(entries);
    return entries;
  }

  /**
   * The order of the properties depends on the JPA provider, e.g. it differs between two Hibernate entity manager
   * factories.
   */
  private static JsonNode sortedProperties(final JsonNode node) {
    if (node.isObject()) {
      final List<String> names = new ArrayList<>(node.propertyNames());
      Collections.sort(names);
      final ObjectNode sorted = JsonNodeFactory.instance.objectNode();
      names.forEach(name -> sorted.set(name, sortedProperties(node.get(name))));
      return sorted;
    }
    if (node.isArray()) {
      final ArrayNode sorted = JsonNodeFactory.instance.arrayNode();
      node.forEach(element -> sorted.add(sortedProperties(element)));
      return sorted;
    }
    return node;
  }

  @Test
  public void testExpandWithNavigationFilter() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("RelationshipSourceEntities").filter(
        "targets/any(d:contains(d/Name, 'rel'))")
        .expand("targets").top(3);
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ArrayNode relSources = helper.getJsonObjectValues();
    assertTrue(relSources.size() == 2);
    assertTrue(((ArrayNode) relSources.get(0).get("targets")).size() > 0);
  }

  @Test
  public void testExpandCompleteEntitySet() throws IOException, ODataException {

    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("Organizations")
        .expand("Roles").orderBy("ID");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.setRequestedResponseContentType("application/json;odata.metadata=full");
    helper.execute(HttpStatusCode.OK.getStatusCode());

    // check json reponse
    final ArrayNode orgs = helper.getJsonObjectValues();
    final ObjectNode org = (ObjectNode) orgs.get(0);
    assertEquals("1", org.get("ID").asString());
    assertNotNull(org.get("Roles"));
    final ArrayNode roles = (ArrayNode) org.get("Roles");
    assertEquals(1, roles.size());
    final ObjectNode firstRole = (ObjectNode) roles.get(0);
    assertEquals("A", firstRole.get("RoleCategory").asString());

    // Olingo client response
    final ClientEntitySet set = helper.getOlingoEntityCollectionValues();
    assertNotNull(set);
  }

  @Test
  public void testExpandTwoNavigationPath() throws IOException, ODataException {
    final Map<String, Object> mapKeys = new HashMap<String, Object>();
    mapKeys.put("DivisionCode", "BE32");
    mapKeys.put("CodeID", "NUTS2");
    mapKeys.put("CodePublisher", "Eurostat");
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("AdministrativeDivisions").appendKeySegment(
        mapKeys).expand("Parent", "Children");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ObjectNode org = helper.getJsonObjectValue();
    assertNotNull(org.get("Parent"));
    final ObjectNode parent = (ObjectNode) org.get("Parent");
    assertNotNull(parent.get("DivisionCode"));
    final ArrayNode children = (ArrayNode) org.get("Children");
    assertEquals(7, children.size());
  }

  @Test
  public void testExpandAllNavigationPathOfPath() throws IOException, ODataException {
    final Map<String, Object> mapKeys = new HashMap<String, Object>();
    mapKeys.put("DivisionCode", "BE32");
    mapKeys.put("CodeID", "NUTS2");
    mapKeys.put("CodePublisher", "Eurostat");
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("AdministrativeDivisions").appendKeySegment(
        mapKeys).expand("*");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ObjectNode org = helper.getJsonObjectValue();
    assertNotNull(org.get("Parent"));
    final ObjectNode parent = (ObjectNode) org.get("Parent");
    assertNotNull(parent.get("DivisionCode"));
    assertEquals(org.get("ParentDivisionCode"), parent.get("DivisionCode"));
    assertEquals(org.get("CodePublisher"), parent.get("CodePublisher"));
    assertEquals(org.get("ParentCodeID"), parent.get("CodeID"));
    final ArrayNode children = (ArrayNode) org.get("Children");
    assertEquals(7, children.size());
  }

  @Test
  public void testExpandLevel1() throws IOException, ODataException {
    final Map<String, Object> mapKeys = new HashMap<String, Object>();
    mapKeys.put("DivisionCode", "38025");
    mapKeys.put("CodeID", "LAU2");
    mapKeys.put("CodePublisher", "Eurostat");
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("AdministrativeDivisions").appendKeySegment(
        mapKeys).expand("Parent($levels=1)");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ObjectNode org = helper.getJsonObjectValue();
    assertNotNull(org.get("Parent"));
    final ObjectNode parent = (ObjectNode) org.get("Parent");
    assertNotNull(parent.get("DivisionCode"));
    assertNull(org.get("Children"));
  }

  @Test
  public void testExpandLevelMax() throws IOException, ODataException {
    final Map<String, Object> mapKeys = new HashMap<String, Object>();
    mapKeys.put("DivisionCode", "BE241");
    mapKeys.put("CodeID", "NUTS3");
    mapKeys.put("CodePublisher", "Eurostat");
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("AdministrativeDivisions").appendKeySegment(
        mapKeys).expand("Parent($levels=max)");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ObjectNode org = helper.getJsonObjectValue();
    assertNotNull(org.get("Parent"));
    final ObjectNode parent = (ObjectNode) org.get("Parent");
    assertNotNull(parent.get("DivisionCode"));
  }

  @Test
  public void testExpandAllNavigationPathWithComplex() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("Organizations").appendKeySegment("3").expand(
        "*");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ObjectNode org = helper.getJsonObjectValue();
    assertNotNull(org.get("Roles"));
    assertNotNull(org.get("PhoneNumbers"));
    assertNotNull(org.get("Locations"));

  }

  @Test
  public void testExpandCompleteEntitySet2() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("AdministrativeDivisions").expand("Parent");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());
  }

  @Test
  public void testExpandNotMappedPersonFromPersonImage() throws IOException, ODataException {

    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("PersonImages").appendKeySegment("99").expand(
        "PersonReferenceWithoutMappedAttribute");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);

    helper.execute(HttpStatusCode.OK.getStatusCode());
    final ObjectNode pi = helper.getJsonObjectValue();
    assertNotNull(pi.get("PersonReferenceWithoutMappedAttribute"));
    assertNotEquals(NullNode.getInstance(), pi.get("PersonReferenceWithoutMappedAttribute"));
  }

  @Test
  public void testExpandAllLoadingNotMappedPersonFromPersonImage() throws IOException, ODataException {

    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("PersonImages").expand(
        "PersonReferenceWithoutMappedAttribute").orderBy("PID asc");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());
    final ArrayNode pis = helper.getJsonObjectValues();
    assertEquals(2, pis.size());
    final ObjectNode pi1 = (ObjectNode) pis.get(0);
    final ObjectNode pi2 = (ObjectNode) pis.get(1);
    assertNotEquals(pi1.get("PID").asString(), pi2.get("PID").asString());
    assertNotEquals(pi1.get("PersonReferenceWithoutMappedAttribute").get("ID").asString(),
        pi2.get("PersonReferenceWithoutMappedAttribute").get("ID").asString());
  }

  @Test
  public void testExpandHavingElementCollections() throws IOException, ODataException {

    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("PersonImages").appendKeySegment("99").expand(
        "PersonReferenceWithoutMappedAttribute");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ObjectNode personImage = helper.getJsonObjectValue();
    assertEquals(99, personImage.get("PID").asLong());
    final ObjectNode person = (ObjectNode) personImage.get("PersonReferenceWithoutMappedAttribute");
    assertNotNull(person);
    assertEquals(98, person.get("ID").asLong());
    assertEquals(2, ((ArrayNode) person.get("PhoneNumbers")).size());
    assertNotNull(((ArrayNode) person.get("PhoneNumbers")).get(0).get("phoneNumber"));
    assertEquals(((ArrayNode) person.get("PhoneNumbersAsString")).size(),
        ((ArrayNode) person.get("PhoneNumbers")).size());
  }

  @Test
  public void testExpandEntitiesWithGeneratedValueAttribute() throws IOException, ODataException {

    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("RelationshipSourceEntities")
        .expand("targets");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ArrayNode entities = helper.getJsonObjectValues();
    assertTrue(entities.size() > 0);
  }

  @Test
  public void testExpandBidirectionalSingleEntityWithGeneratedValueAttribute() throws IOException, ODataException {

    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("RelationshipSourceEntities")
        .appendKeySegment(Integer.valueOf(1))
        .select("ID")
        .expand("targets");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ObjectNode entity = helper.getJsonObjectValue();
    assertNotNull(entity);
    final ArrayNode targets = (ArrayNode) entity.get("targets");
    assertTrue(targets.size() > 0);
    assertTrue(targets.get(0).get("ID").asInt() > 0);
  }

  @Test
  public void testExpandUnidirectionalSingleEntityWithGeneratedValueAttribute() throws IOException, ODataException {

    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("RelationshipSourceEntities")
        .appendKeySegment(Integer.valueOf(1))
        .expand("unidirectionalTargets");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ObjectNode entity = helper.getJsonObjectValue();
    assertNotNull(entity);
    final ArrayNode targets = (ArrayNode) entity.get("unidirectionalTargets");
    assertNotNull(targets);
    assertTrue(targets.size() > 0);
    assertTrue(targets.get(0).get("ID").asInt() > 0);
  }

  @Test
  public void testExpandUnidirectionalEntitySet() throws IOException, ODataException {

    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("RelationshipSourceEntities").orderBy(
        "ID desc")
        .expand("unidirectionalTargets");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ArrayNode entities = helper.getJsonObjectValues();
    assertNotNull(entities);
    assertEquals(2, entities.size());
    // 'source 2' has 2 entries
    assertTrue(entities.get(0).get("ID").asInt() == 4);
    assertTrue(((ArrayNode) entities.get(0).get("unidirectionalTargets")).size() == 1);
    // 'source 1' has 2 entries
    assertTrue(entities.get(1).get("ID").asInt() == 1);
    assertTrue(((ArrayNode) entities.get(1).get("unidirectionalTargets")).size() == 2);
  }

  /**
   * Test whether the response is conform to Olingo client side parser
   */
  @Test
  public void testExpandEntityForOneToOneUnidirectional() throws IOException, ODataException {

    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("Organizations").appendKeySegment("9")
        .expand("ImageUnidirectional");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.setRequestedResponseContentType("application/json;odata.metadata=full");
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ClientEntity entity = helper.getOlingoEntityValue();
    assertNotNull(entity);
  }

  /**
   * Test whether the response is conform to Olingo client side parser
   */
  @Test
  public void testExpandEntitySetForOneToOneUnidirectional1() throws IOException, ODataException {

    // filter for the only entity having an image
    final Map<QueryOption, Object> expandOptionsTargets = new HashMap<>();
    expandOptionsTargets.put(QueryOption.FILTER, "ThumbnailUrl ne 'http://nowhere.com'");
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("Organizations").filter(
        "Name1 eq 'Ninth Org.'")
        .expandWithOptions(
            "ImageUnidirectional", expandOptionsTargets).expandWithOptions("Address/AdministrativeDivision", Collections
                .emptyMap());
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.setRequestedResponseContentType("application/json;odata.metadata=full");
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ClientEntitySet set = helper.getOlingoEntityCollectionValues();
    assertNotNull(set);
    // only Organization('9') should match
    assertTrue(set.getEntities().size() == 1);
    final ClientEntity org = set.getEntities().get(0);
    assertEquals(org.getProperty("ID").getPrimitiveValue().toCastValue(String.class), "9");
    final ClientComplexValue address = set.getEntities().get(0).getProperty("Address").getComplexValue();
    assertEquals(address.get("HouseNumber").getPrimitiveValue().toCastValue(String.class), "93");
    final ClientEntity ad = address.getNavigationLink("AdministrativeDivision").asInlineEntity().getEntity();
    assertNotNull(ad);
    assertEquals("ISO", ad.getProperty("CodePublisher").getPrimitiveValue().toCastValue(String.class));
    assertEquals("3166-2", ad.getProperty("CodeID").getPrimitiveValue().toCastValue(String.class));
    assertEquals("US-MN", ad.getProperty("DivisionCode").getPrimitiveValue().toCastValue(String.class));
  }

  @Test
  public void testExpandEntitySetForOneToOneUnidirectional2() throws IOException, ODataException {

    // skip first 2 orgs with ID '1' and '10'
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("Organizations").expand("ImageUnidirectional")
        .orderBy("ID asc").skip(2);
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.setRequestedResponseContentType("application/json;odata.metadata=full");
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ClientEntitySet set = helper.getOlingoEntityCollectionValues();
    assertNotNull(set);
    assertEquals(8, set.getEntities().size());
    assertEquals("9", set.getEntities().get(7).getProperty("ID").getPrimitiveValue().toCastValue(String.class));
    // Organization('9') must have OrganizationImage
    assertNotNull(set.getEntities().get(7).getNavigationLink("ImageUnidirectional"));
    assertEquals("9", set.getEntities().get(7).getNavigationLink("ImageUnidirectional").asInlineEntity().getEntity()
        .getProperty("ID").getPrimitiveValue().toCastValue(String.class));
    // all other must not have an OrganizationImage
    assertNull(set.getEntities().get(3).getNavigationLink("ImageUnidirectional"));
  }

  @Test
  public void testExpandWithRootFilterTo1Negative() throws IOException, ODataException {
    // see example:
    // https://services.odata.org/V4/Northwind/Northwind.svc/Orders?$expand=Customer&$filter=contains(Customer/City,%20%27Berlin%27))

    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("RelationshipTargetEntities").filter(
        "contains(SOURCE/Name, 'rel')").expand("SOURCE");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ArrayNode ewp = helper.getJsonObjectValues();
    assertEquals(0, ewp.size()); // 0 of 5 entities have a source with 'rel' in name, because source have 'source' in
    // name
  }

  @Test
  public void testNavigationUsingNavigationFilter() throws IOException, ODataException {
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("Persons").appendKeySegment(
        "99").appendNavigationSegment("MemberOfOrganizations").filter("Creator/Image1/OwningPerson/FirstName ne 'WAT'")
        .select("ID", "Name1");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ArrayNode orgs = helper.getJsonObjectValues();
    assertEquals(2, orgs.size());
  }

  @Test
  public void testExpandWithRootFilterTo1Positive() throws IOException, ODataException {
    // see example:
    // https://services.odata.org/V4/Northwind/Northwind.svc/Orders?$expand=Customer&$filter=contains(Customer/City,%20%27Berlin%27))
    // https://services.odata.org/TripPinRESTierService/Airports?$expand=*&$filter=contains(Location/Address,'Francisco')
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("PersonImages").filter(
        "contains(OwningPerson/FirstName, 'rs')").expand("OwningPerson");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ArrayNode ewp = helper.getJsonObjectValues();
    assertEquals(1, ewp.size());
    final ObjectNode op = (ObjectNode) ewp.get(0).get("OwningPerson");
    assertNotNull(op);
    assertEquals("97", op.get("ID").asString());// owning person must be Urs Müller
  }

  @Test
  public void testExpandWithRootFilterToN() throws IOException, ODataException {
    // see example:
    // https://services.odata.org/V4/Northwind/Northwind.svc/Customers?$expand=Orders&$filter=Orders/any(d:contains(d/ShipCity,%20%27Berlin%27))
    final URIBuilder uriBuilder = newUriBuilder().appendEntitySetSegment("Organizations").expand("Locations").filter(
        "Locations/any(d:contains(d/Language,'de'))");
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());

    final ArrayNode orgs = helper.getJsonObjectValues();
    assertEquals(9, orgs.size()); // 9 of 10 organizations
  }
}

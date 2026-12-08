package org.apache.olingo.jpa.processor.core.query;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;

import org.apache.olingo.client.api.uri.URIBuilder;
import org.apache.olingo.commons.api.ex.ODataException;
import org.apache.olingo.commons.api.http.HttpStatusCode;
import org.apache.olingo.jpa.processor.core.util.ServerCallSimulator;
import org.apache.olingo.jpa.processor.core.util.TestBase;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;

import jakarta.persistence.EntityManager;

/**
 * A page ($top) with more rows than the database processor allows key values per query, so the $expand is split into
 * several queries. Uses H2 (see {@link TestBase}): 10000 key values for one key column, 1000 for compound keys.
 */
public class TestJPAProcessorExpandLargePage extends TestBase {

  private static final int ORGANIZATIONS = 12000;
  private static final String NAME = "Large page";
  private static final String ROLE = "L";
  private static final int ROWS_PER_INSERT = 500;

  @Test
  public void testPageLargerThanBatchLimit() throws IOException, ODataException {
    createData();

    // one key column: 12000 organizations in two queries for the roles, only every second organization has one
    final ArrayNode organizations = execute(newUriBuilder().appendEntitySetSegment("Organizations").filter("Name1 eq '"
        + NAME + "'").orderBy("ID").top(ORGANIZATIONS).expand("Roles"));
    assertEquals(ORGANIZATIONS, organizations.size());
    for (int i = 0; i < ORGANIZATIONS; i++) {
      final JsonNode organization = organizations.get(i);
      final String id = organization.get("ID").asText();
      final ArrayNode roles = (ArrayNode) organization.get("Roles");
      assertEquals(id(i), id);
      assertEquals(i % 2 == 0 ? 1 : 0, roles.size(), id);
      if (i % 2 == 0) {
        assertEquals(id, roles.get(0).get("BusinessPartnerID").asText());
      }
    }

    // two key columns: 6000 roles in twelve queries for their business partners
    final ArrayNode roles = execute(newUriBuilder().appendEntitySetSegment("BusinessPartnerRoles").filter(
        "RoleCategory eq '" + ROLE + "'").orderBy("BusinessPartnerID").top(ORGANIZATIONS).expand("BusinessPartner"));
    assertEquals(ORGANIZATIONS / 2, roles.size());
    for (final JsonNode role : roles) {
      assertEquals(role.get("BusinessPartnerID").asText(), role.get("BusinessPartner").get("ID").asText());
    }
  }

  private ArrayNode execute(final URIBuilder uriBuilder) throws IOException, ODataException {
    final ServerCallSimulator helper = new ServerCallSimulator(persistenceAdapter, uriBuilder);
    helper.execute(HttpStatusCode.OK.getStatusCode());
    return helper.getJsonObjectValues();
  }

  private static String id(final int i) {
    return String.format("L%05d", i);
  }

  private void createData() {
    final EntityManager em = persistenceAdapter.getEMF().createEntityManager();
    try {
      em.getTransaction().begin();
      final StringBuilder partners = new StringBuilder();
      final StringBuilder roles = new StringBuilder();
      for (int i = 0; i < ORGANIZATIONS; i++) {
        partners.append(partners.length() == 0 ? "" : ",").append("('").append(id(i)).append("', 0, '2', '', '', null, "
            + "null, '").append(NAME).append("', '', null, 'Test Road', '1', '', 'Test City', '94321', 'ISO', '3166-2', "
                + "'US-CA', 'USA', '', '', '', '', '99', '2016-01-20 09:21:23', '', null, 'USA')");
        if (i % 2 == 0) {
          roles.append(roles.length() == 0 ? "" : ",").append("('").append(id(i)).append("', '").append(ROLE).append(
              "')");
        }
        if ((i + 1) % ROWS_PER_INSERT == 0 || i == ORGANIZATIONS - 1) {
          insert(em, "BusinessPartner", partners);
          insert(em, "BusinessPartnerRole", roles);
        }
      }
      em.getTransaction().commit();
    } finally {
      em.close();
    }
  }

  private static void insert(final EntityManager em, final String table, final StringBuilder values) {
    if (values.length() > 0) {
      em.createNativeQuery("insert into \"OLINGO\".\"org.apache.olingo.jpa::" + table + "\" values " + values)
          .executeUpdate();
      values.setLength(0);
    }
  }
}

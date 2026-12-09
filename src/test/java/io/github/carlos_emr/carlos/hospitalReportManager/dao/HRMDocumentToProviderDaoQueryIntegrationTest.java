/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.hospitalReportManager.dao;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import jakarta.persistence.EntityManager;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Runs three {@link HRMDocumentToProviderDao} queries that no other test calls
 * ({@code deleteAutomaticRouting}, {@code findSignedByHrmDocumentId} and {@code getCountByProviderNo})
 * against an isolated in-memory H2 database with the real Hibernate mapping of
 * {@link HRMDocumentToProvider}. {@code HRMDocumentToProviderDaoIntegrationTest} (through the Spring
 * context) only persists, finds a row and calls {@code findByProviderNoLimit}.
 * No Spring context is started; the DAO's entity manager is set by
 * reflection, as the field is injected in production. All provider numbers and report ids are synthetic.
 *
 * <p>Limits of this harness. The bulk delete {@code deleteAutomaticRouting} is a single statement,
 * {@code delete from HRMDocumentToProvider x where x.id=:id and x.mrpDemographicNo is not null}; it reads
 * and counts rows the same way on H2 and on MariaDB (the "found versus changed rows" difference of MySQL
 * applies to updates, not to deletes), so nothing H2-specific is pinned. What this class cannot show is why
 * the method is a bulk statement: its comment says it avoids the report's eager collection cascade, and
 * that needs the {@code HRMDocument} mapping, which is not loaded here. A bulk statement bypasses the
 * persistence context, so each test clears the entity manager before it reads the table back. The list
 * query has no {@code order by}; its results are compared without order.
 */
@Tag("integration")
@Tag("dao")
@Tag("query")
@Tag("hrm")
@DisplayName("HRMDocumentToProviderDao queries against a real isolated database")
class HRMDocumentToProviderDaoQueryIntegrationTest {
    private Connection keeper;
    private SessionFactory factory;
    private EntityManager manager;
    private HRMDocumentToProviderDao dao;

    @BeforeEach
    void createOwnedDatabase() throws SQLException {
        var source = new DriverManagerDataSource("jdbc:h2:mem:hrm_to_provider_dao_" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_UPPER=false", "sa", "");
        // Closing the last connection destroys this test's database, including when a test fails.
        keeper = source.getConnection();
        Configuration configuration = new Configuration()
                .addAnnotatedClass(HRMDocumentToProvider.class)
                .setProperty("hibernate.hbm2ddl.auto", "create")
                .setProperty("hibernate.show_sql", "false");
        configuration.getProperties().put("hibernate.connection.datasource", source);
        factory = configuration.buildSessionFactory();
        manager = factory.createEntityManager();
        dao = new HRMDocumentToProviderDao();
        ReflectionTestUtils.setField(dao, "entityManager", manager);
    }

    @AfterEach
    void closeOwnedDatabase() throws SQLException {
        try {
            if (manager != null) manager.close();
        } finally {
            try {
                if (factory != null) factory.close();
            } finally {
                if (keeper != null) keeper.close();
            }
        }
    }

    private void inTransaction(Runnable work) {
        manager.getTransaction().begin();
        try {
            work.run();
            manager.getTransaction().commit();
        } catch (RuntimeException failure) {
            if (manager.getTransaction().isActive()) manager.getTransaction().rollback();
            throw failure;
        }
    }

    /** A synthetic routing row; {@code ruleOwnedFor} is the patient whose automatic rule made it, or null. */
    private HRMDocumentToProvider route(int reportId, String providerNo, int signedOff, Integer ruleOwnedFor) {
        var link = new HRMDocumentToProvider();
        link.setHrmDocumentId(reportId);
        link.setProviderNo(providerNo);
        link.setSignedOff(signedOff);
        link.setMrpDemographicNo(ruleOwnedFor);
        inTransaction(() -> manager.persist(link));
        return link;
    }

    private List<Integer> remainingIds() {
        manager.clear();
        return manager.createQuery("select x.id from HRMDocumentToProvider x", Integer.class).getResultList();
    }

    private static List<Integer> ids(List<HRMDocumentToProvider> links) {
        return links.stream().map(HRMDocumentToProvider::getId).toList();
    }

    private int deleteAutomaticRouting(Integer routingId) {
        var deleted = new int[1];
        inTransaction(() -> deleted[0] = dao.deleteAutomaticRouting(routingId));
        return deleted[0];
    }

    @Test
    @DisplayName("should delete a rule-owned routing row and leave every other row of the same report")
    void shouldDeleteOnlyTheRuleOwnedRow_whenItsIdIsGiven() {
        HRMDocumentToProvider manual = route(7, "FAKE-P1", 0, null);
        HRMDocumentToProvider ruleOwned = route(7, "FAKE-P2", 0, 1001);
        HRMDocumentToProvider otherRuleOwned = route(7, "FAKE-P3", 0, 1002);

        assertThat(deleteAutomaticRouting(ruleOwned.getId())).isEqualTo(1);

        assertThat(remainingIds()).containsExactlyInAnyOrder(manual.getId(), otherRuleOwned.getId());
    }

    @Test
    @DisplayName("should keep a manual routing row when its id is given, because only rule-owned rows are deleted")
    void shouldKeepTheManualRow_whenItsIdIsGiven() {
        HRMDocumentToProvider manual = route(7, "FAKE-P1", 0, null);
        HRMDocumentToProvider ruleOwned = route(7, "FAKE-P2", 0, 1001);

        assertThat(deleteAutomaticRouting(manual.getId())).isZero();

        assertThat(remainingIds()).containsExactlyInAnyOrder(manual.getId(), ruleOwned.getId());
    }

    @Test
    @DisplayName("should delete nothing when the id matches no routing row")
    void shouldDeleteNothing_whenTheIdIsUnknown() {
        HRMDocumentToProvider ruleOwned = route(7, "FAKE-P2", 0, 1001);

        assertThat(deleteAutomaticRouting(ruleOwned.getId() + 1000)).isZero();

        assertThat(remainingIds()).containsExactly(ruleOwned.getId());
    }

    @Test
    @DisplayName("should delete a signed rule-owned row too, because the sign-off state is not a condition")
    void shouldDeleteASignedRuleOwnedRow_whenItsIdIsGiven() {
        HRMDocumentToProvider signed = route(7, "FAKE-P2", 1, 1001);

        assertThat(deleteAutomaticRouting(signed.getId())).isEqualTo(1);

        assertThat(remainingIds()).isEmpty();
    }

    @Test
    @DisplayName("should list only the signed routing rows of the given report")
    void shouldListTheSignedRows_whenTheReportIsGiven() {
        HRMDocumentToProvider signedP1 = route(7, "FAKE-P1", 1, null);
        route(7, "FAKE-P2", 0, null);
        HRMDocumentToProvider signedP3 = route(7, "FAKE-P3", 1, 1001);
        route(8, "FAKE-P1", 1, null);
        manager.clear();

        assertThat(ids(dao.findSignedByHrmDocumentId(7)))
                .containsExactlyInAnyOrder(signedP1.getId(), signedP3.getId());
    }

    @Test
    @DisplayName("should list nothing when the report has no signed row or does not exist")
    void shouldListNothing_whenNoRowOfTheReportIsSigned() {
        route(7, "FAKE-P1", 0, null);
        route(7, "FAKE-P2", 0, null);
        manager.clear();

        assertThat(dao.findSignedByHrmDocumentId(7)).isEmpty();
        assertThat(dao.findSignedByHrmDocumentId(999)).isEmpty();
    }

    @Test
    @DisplayName("should count only the given provider's unsigned rows, across reports")
    void shouldCountTheUnsignedRows_whenTheProviderIsGiven() {
        route(7, "FAKE-P1", 0, null);
        route(8, "FAKE-P1", 0, 1001);
        route(9, "FAKE-P1", 1, null);
        route(7, "FAKE-P2", 0, null);
        manager.clear();

        assertThat(dao.getCountByProviderNo("FAKE-P1")).isEqualTo(2);
        assertThat(dao.getCountByProviderNo("FAKE-P2")).isEqualTo(1);
    }

    @Test
    @DisplayName("should count each unsigned row, even when two rows name the same report for the same provider")
    void shouldCountEachUnsignedRow_whenTwoRowsOfOneReportBelongToTheProvider() {
        // The table has no unique key on report and provider, so the count is of rows, not of reports.
        route(7, "FAKE-P1", 0, null);
        route(7, "FAKE-P1", 0, 1001);
        route(8, "FAKE-P2", 0, null);
        manager.clear();

        assertThat(dao.getCountByProviderNo("FAKE-P1")).isEqualTo(2);
    }

    @Test
    @DisplayName("should count zero when the provider has only signed rows or no rows")
    void shouldCountZero_whenTheProviderHasNoUnsignedRow() {
        route(7, "FAKE-P1", 1, null);
        route(8, "FAKE-P1", 1, null);
        route(7, "FAKE-P2", 0, null);
        manager.clear();

        assertThat(dao.getCountByProviderNo("FAKE-P1")).isZero();
        assertThat(dao.getCountByProviderNo("FAKE-P-NONE")).isZero();
    }
}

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

import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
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
 * Runs the three queries of {@link HRMDocumentSubClassDao}, {@code getSubClassesByDocumentId},
 * {@code getActiveSubClassesByDocumentId} and {@code setAllSubClassesForDocumentAsInactive}, against an isolated
 * in-memory H2 database with the real Hibernate mapping of {@link HRMDocumentSubClass}. No test calls them
 * directly: {@code HRMDocumentSubClassDaoIntegrationTest} needs the whole Spring context and only persists a row.
 * No Spring context is started here; the DAO's entity manager is set by reflection, as the field is injected in
 * production. Every report number, sub-class code and facility id is synthetic.
 *
 * <p>Limits of this harness. The queries are JPQL with positional parameters and no vendor syntax. None has an
 * {@code order by}, so lists are compared without regard to order. The bulk update answers whether it matched a
 * row; on MariaDB that count depends on the driver's "found rows versus changed rows" setting for a row that is
 * already inactive, so no case here relies on it: every case that expects {@code true} changes at least one row.
 */
@Tag("integration")
@Tag("dao")
@Tag("query")
@Tag("hrm")
@DisplayName("HRMDocumentSubClassDao queries against a real isolated database")
class HRMDocumentSubClassDaoQueryIntegrationTest {
    private Connection keeper;
    private SessionFactory factory;
    private EntityManager manager;
    private HRMDocumentSubClassDao dao;

    @BeforeEach
    void createOwnedDatabase() throws SQLException {
        var source = new DriverManagerDataSource("jdbc:h2:mem:hrm_document_subclass_dao_" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_UPPER=false", "sa", "");
        // Closing the last connection destroys this test's database, including when a test fails.
        keeper = source.getConnection();
        Configuration configuration = new Configuration()
                .addAnnotatedClass(HRMDocumentSubClass.class)
                .setProperty("hibernate.hbm2ddl.auto", "create")
                .setProperty("hibernate.show_sql", "false");
        configuration.getProperties().put("hibernate.connection.datasource", source);
        factory = configuration.buildSessionFactory();
        manager = factory.createEntityManager();
        dao = new HRMDocumentSubClassDao();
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

    /** A synthetic sub-class row of a report; the code identifies it so a test can say which row came back. */
    private void subClass(int reportId, String code, boolean active) {
        var row = new HRMDocumentSubClass();
        row.setHrmDocumentId(reportId);
        row.setSubClass(code);
        row.setSubClassMnemonic("MN-" + code);
        row.setSubClassDescription("Description " + code);
        row.setSendingFacilityId("FAC1");
        row.setActive(active);
        inTransaction(() -> manager.persist(row));
    }

    /**
     * The shared fixture. Report 101 has three rows, A and C active and B inactive; report 102 has D active and
     * E inactive; report 103 has only an inactive row F; report 104 has none.
     */
    private void fixture() {
        subClass(101, "A", true);
        subClass(101, "B", false);
        subClass(101, "C", true);
        subClass(102, "D", true);
        subClass(102, "E", false);
        subClass(103, "F", false);
        manager.clear();
    }

    /** The bulk update needs a transaction, which Spring supplies in production. */
    private boolean makeInactive(int reportId) {
        boolean[] answer = new boolean[1];
        inTransaction(() -> answer[0] = dao.setAllSubClassesForDocumentAsInactive(reportId));
        return answer[0];
    }

    private static List<String> codes(List<HRMDocumentSubClass> rows) {
        return rows.stream().map(HRMDocumentSubClass::getSubClass).toList();
    }

    @Test
    @DisplayName("should list every sub-class row of the report, active or not, and none of another report")
    void shouldListEveryRowOfTheReport_whenTheReportIsGiven() {
        fixture();

        assertThat(codes(dao.getSubClassesByDocumentId(101))).containsExactlyInAnyOrder("A", "B", "C");
        assertThat(codes(dao.getSubClassesByDocumentId(102))).containsExactlyInAnyOrder("D", "E");
        assertThat(codes(dao.getSubClassesByDocumentId(103))).containsExactly("F");
    }

    @Test
    @DisplayName("should list nothing for a report with no rows or an unknown report")
    void shouldListNothing_whenTheReportHasNoRows() {
        fixture();

        assertThat(dao.getSubClassesByDocumentId(104)).isEmpty();
        assertThat(dao.getSubClassesByDocumentId(999)).isEmpty();
        assertThat(dao.getActiveSubClassesByDocumentId(104)).isEmpty();
        assertThat(dao.getActiveSubClassesByDocumentId(999)).isEmpty();
    }

    @Test
    @DisplayName("should list only the active rows of the report")
    void shouldListOnlyTheActiveRows_whenTheReportIsGiven() {
        fixture();

        assertThat(codes(dao.getActiveSubClassesByDocumentId(101))).containsExactlyInAnyOrder("A", "C");
        assertThat(codes(dao.getActiveSubClassesByDocumentId(102))).containsExactly("D");
    }

    @Test
    @DisplayName("should list no active row for a report whose rows are all inactive")
    void shouldListNoActiveRow_whenEveryRowOfTheReportIsInactive() {
        fixture();

        assertThat(dao.getActiveSubClassesByDocumentId(103)).isEmpty();
    }

    @Test
    @DisplayName("should make every row of the report inactive, keep the rows, and leave other reports alone")
    void shouldMakeEveryRowInactive_whenTheReportIsGiven() {
        fixture();

        assertThat(makeInactive(101)).isTrue();
        manager.clear();

        assertThat(dao.getActiveSubClassesByDocumentId(101)).isEmpty();
        assertThat(codes(dao.getSubClassesByDocumentId(101))).containsExactlyInAnyOrder("A", "B", "C");
        // The other reports are untouched, active and inactive rows alike.
        assertThat(codes(dao.getActiveSubClassesByDocumentId(102))).containsExactly("D");
        assertThat(codes(dao.getSubClassesByDocumentId(102))).containsExactlyInAnyOrder("D", "E");
        assertThat(dao.getActiveSubClassesByDocumentId(103)).isEmpty();
    }

    @Test
    @DisplayName("should answer true when exactly one row of the report changes")
    void shouldAnswerTrue_whenExactlyOneRowChanges() {
        subClass(105, "G", true);
        manager.clear();

        assertThat(makeInactive(105)).isTrue();
        manager.clear();

        assertThat(dao.getActiveSubClassesByDocumentId(105)).isEmpty();
        assertThat(codes(dao.getSubClassesByDocumentId(105))).containsExactly("G");
    }

    @Test
    @DisplayName("should answer false and change nothing for a report with no rows")
    void shouldAnswerFalse_whenTheReportHasNoRows() {
        fixture();

        assertThat(makeInactive(104)).isFalse();
        assertThat(makeInactive(999)).isFalse();
        manager.clear();

        assertThat(codes(dao.getActiveSubClassesByDocumentId(101))).containsExactlyInAnyOrder("A", "C");
        assertThat(codes(dao.getActiveSubClassesByDocumentId(102))).containsExactly("D");
    }

    @Test
    @DisplayName("should keep each row's own details when it is made inactive")
    void shouldKeepTheRowDetails_whenTheRowIsMadeInactive() {
        fixture();

        makeInactive(102);
        manager.clear();

        HRMDocumentSubClass d = dao.getSubClassesByDocumentId(102).stream()
                .filter(row -> "D".equals(row.getSubClass())).findFirst().orElseThrow();
        assertThat(d.isActive()).isFalse();
        assertThat(d.getHrmDocumentId()).isEqualTo(102);
        assertThat(d.getSubClassMnemonic()).isEqualTo("MN-D");
        assertThat(d.getSubClassDescription()).isEqualTo("Description D");
        assertThat(d.getSendingFacilityId()).isEqualTo("FAC1");
    }
}

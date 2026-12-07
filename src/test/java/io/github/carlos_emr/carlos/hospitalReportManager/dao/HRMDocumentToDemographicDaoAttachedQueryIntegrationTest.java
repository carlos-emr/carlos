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

import io.github.carlos_emr.carlos.commn.model.ConsultDocs;
import io.github.carlos_emr.carlos.commn.model.EFormDocs;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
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
 * Runs the two "attached to" queries of {@link HRMDocumentToDemographicDao}
 * ({@code findHRMDocumentsAttachedToConsultation} and {@code findHRMDocumentsAttachedToEForm}) against an
 * isolated in-memory H2 database with the real Hibernate mappings of {@link HRMDocumentToDemographic},
 * {@link ConsultDocs} and {@link EFormDocs}. No other test calls them. {@code HRMDocumentToDemographicDaoIntegrationTest} (through the Spring
 * context) only persists, finds a row and calls {@code findHrmIdsForDemographic}.
 * No Spring context is started; the DAO's entity
 * manager is set by reflection, as the field is injected in production. All ids are synthetic.
 *
 * <p>Limits of this harness. Both queries are plain JPQL with a sub-select, with no vendor syntax, so nothing
 * here depends on H2 versus MariaDB. Neither query has an {@code order by}, so the results are compared
 * without order. The two methods swallow a bad id (not a number, empty, the text "null") and answer an empty
 * list; that is what the unusable-input tests pin, with attached reports present so an empty answer cannot be
 * an empty table.
 */
@Tag("integration")
@Tag("dao")
@Tag("query")
@Tag("hrm")
@DisplayName("HRMDocumentToDemographicDao attached-to queries against a real isolated database")
class HRMDocumentToDemographicDaoAttachedQueryIntegrationTest {
    private Connection keeper;
    private SessionFactory factory;
    private EntityManager manager;
    private HRMDocumentToDemographicDao dao;

    @BeforeEach
    void createOwnedDatabase() throws SQLException {
        var source = new DriverManagerDataSource("jdbc:h2:mem:hrm_to_demographic_dao_" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_UPPER=false", "sa", "");
        // Closing the last connection destroys this test's database, including when a test fails.
        keeper = source.getConnection();
        Configuration configuration = new Configuration()
                .addAnnotatedClass(HRMDocumentToDemographic.class)
                .addAnnotatedClass(ConsultDocs.class)
                .addAnnotatedClass(EFormDocs.class)
                .setProperty("hibernate.hbm2ddl.auto", "create")
                .setProperty("hibernate.show_sql", "false");
        configuration.getProperties().put("hibernate.connection.datasource", source);
        factory = configuration.buildSessionFactory();
        manager = factory.createEntityManager();
        dao = new HRMDocumentToDemographicDao();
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

    /** A synthetic link of the report to a patient; the queries answer these rows. */
    private void link(int reportId) {
        var link = new HRMDocumentToDemographic();
        link.setHrmDocumentId(reportId);
        link.setDemographicNo(1000 + reportId);
        inTransaction(() -> manager.persist(link));
    }

    private void attachToConsultation(int requestId, int documentNo, String docType, String deleted) {
        var attachment = new ConsultDocs();
        attachment.setRequestId(requestId);
        attachment.setDocumentNo(documentNo);
        attachment.setDocType(docType);
        attachment.setDeleted(deleted);
        inTransaction(() -> manager.persist(attachment));
    }

    private void attachToEForm(int fdid, int documentNo, String docType, String deleted) {
        var attachment = new EFormDocs();
        attachment.setFdid(fdid);
        attachment.setDocumentNo(documentNo);
        attachment.setDocType(docType);
        attachment.setDeleted(deleted);
        inTransaction(() -> manager.persist(attachment));
    }

    private static List<Integer> reportIds(List<HRMDocumentToDemographic> links) {
        return links.stream().map(HRMDocumentToDemographic::getHrmDocumentId).toList();
    }

    /**
     * Reports 101 and 108 are live HRM attachments of request/form 5; 102 is a deleted one, 103 an attached
     * document of another type with the same number space, 104 an attachment of request/form 6, 105 is
     * linked to a patient but attached nowhere.
     */
    private void consultationFixture() {
        for (int report : new int[] {101, 102, 103, 104, 105, 108}) link(report);
        attachToConsultation(5, 101, "H", null);
        attachToConsultation(5, 108, "H", null);
        attachToConsultation(5, 102, "H", "Y");
        attachToConsultation(5, 103, "D", null);
        attachToConsultation(6, 104, "H", null);
        manager.clear();
    }

    private void eformFixture() {
        for (int report : new int[] {101, 102, 103, 104, 105, 108}) link(report);
        attachToEForm(5, 101, "H", null);
        attachToEForm(5, 108, "H", null);
        attachToEForm(5, 102, "H", "Y");
        attachToEForm(5, 103, "L", null);
        attachToEForm(6, 104, "H", null);
        manager.clear();
    }

    @Test
    @DisplayName("should list the patient links of the live HRM reports attached to the consultation, and no others")
    void shouldListTheAttachedReports_whenTheConsultationIsGiven() {
        consultationFixture();

        assertThat(reportIds(dao.findHRMDocumentsAttachedToConsultation("5")))
                .containsExactlyInAnyOrder(101, 108);
        assertThat(reportIds(dao.findHRMDocumentsAttachedToConsultation("6"))).containsExactly(104);
    }

    @Test
    @DisplayName("should list nothing when no report is attached to the consultation")
    void shouldListNothing_whenTheConsultationHasNoAttachedReport() {
        consultationFixture();

        assertThat(dao.findHRMDocumentsAttachedToConsultation("999")).isEmpty();
    }

    @Test
    @DisplayName("should list nothing when the consultation id is missing, empty, the text null or not a number")
    void shouldListNothing_whenTheConsultationIdIsNotUsable() {
        consultationFixture();

        assertThat(dao.findHRMDocumentsAttachedToConsultation(null)).isEmpty();
        assertThat(dao.findHRMDocumentsAttachedToConsultation("")).isEmpty();
        assertThat(dao.findHRMDocumentsAttachedToConsultation("null")).isEmpty();
        assertThat(dao.findHRMDocumentsAttachedToConsultation("NULL")).isEmpty();
        assertThat(dao.findHRMDocumentsAttachedToConsultation("five")).isEmpty();
    }

    @Test
    @DisplayName("should list the patient links of the live HRM reports attached to the eForm, and no others")
    void shouldListTheAttachedReports_whenTheEFormIsGiven() {
        eformFixture();

        assertThat(reportIds(dao.findHRMDocumentsAttachedToEForm("5"))).containsExactlyInAnyOrder(101, 108);
        assertThat(reportIds(dao.findHRMDocumentsAttachedToEForm("6"))).containsExactly(104);
    }

    @Test
    @DisplayName("should list nothing when no report is attached to the eForm")
    void shouldListNothing_whenTheEFormHasNoAttachedReport() {
        eformFixture();

        assertThat(dao.findHRMDocumentsAttachedToEForm("999")).isEmpty();
    }

    @Test
    @DisplayName("should list nothing when the eForm id is missing, empty, the text null or not a number")
    void shouldListNothing_whenTheEFormIdIsNotUsable() {
        eformFixture();

        assertThat(dao.findHRMDocumentsAttachedToEForm(null)).isEmpty();
        assertThat(dao.findHRMDocumentsAttachedToEForm("")).isEmpty();
        assertThat(dao.findHRMDocumentsAttachedToEForm("null")).isEmpty();
        assertThat(dao.findHRMDocumentsAttachedToEForm("five")).isEmpty();
    }

    @Test
    @DisplayName("should keep the consultation and the eForm attachments apart")
    void shouldKeepTheAttachmentKindsApart_whenBothKindsUseTheSameNumber() {
        for (int report : new int[] {101, 104}) link(report);
        attachToConsultation(5, 101, "H", null);
        attachToEForm(5, 104, "H", null);
        manager.clear();

        assertThat(reportIds(dao.findHRMDocumentsAttachedToConsultation("5"))).containsExactly(101);
        assertThat(reportIds(dao.findHRMDocumentsAttachedToEForm("5"))).containsExactly(104);
    }

    @Test
    @DisplayName("should list only the HRM attachments when other document types share the consultation or eForm")
    void shouldListOnlyTheHrmAttachments_whenOtherDocumentTypesAreAttachedToo() {
        // Document numbers of the other types are the numbers of linked reports on purpose: a type filter
        // that let them through would list those reports.
        for (int report : new int[] {101, 102, 103, 104, 105, 106, 107}) link(report);
        attachToConsultation(5, 101, "H", null);
        attachToConsultation(5, 102, "L", null);
        attachToConsultation(5, 103, "D", null);
        attachToConsultation(5, 104, "E", null);
        attachToEForm(5, 105, "H", null);
        attachToEForm(5, 106, "L", null);
        attachToEForm(5, 107, "D", null);
        manager.clear();

        assertThat(reportIds(dao.findHRMDocumentsAttachedToConsultation("5"))).containsExactly(101);
        assertThat(reportIds(dao.findHRMDocumentsAttachedToEForm("5"))).containsExactly(105);
    }
}

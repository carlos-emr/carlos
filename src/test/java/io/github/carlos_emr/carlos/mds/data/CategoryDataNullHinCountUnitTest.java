/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.mds.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.DateSearchType;
import io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver;
import io.github.carlos_emr.carlos.inboxhub.inboxdata.InboxPatientFilter;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Instant;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Verifies {@link CategoryData} and {@link InboxCategoryDao} null-HIN inclusion/exclusion
 * semantics against real H2 in MySQL compatibility mode across documents, labs, and HRM.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@DisplayName("CategoryData null-HIN count semantics against H2 MySQL mode")
class CategoryDataNullHinCountUnitTest extends CarlosUnitTestBase {

    private SessionFactory sessionFactory;
    private EntityManager entityManager;
    private InboxCategoryDao inboxCategoryDao;
    private InboxDateSearchTypeResolver dateSearchTypeResolver;

    @BeforeEach
    void setUp() {
        Configuration cfg = new Configuration();
        cfg.setProperty("hibernate.connection.driver_class", "org.h2.Driver");
        cfg.setProperty("hibernate.connection.url",
                "jdbc:h2:mem:category_data_null_hin_" + System.nanoTime()
                        + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        cfg.setProperty("hibernate.connection.username", "sa");
        cfg.setProperty("hibernate.connection.password", "");
        cfg.setProperty("hibernate.dialect", "org.hibernate.dialect.H2Dialect");
        sessionFactory = cfg.buildSessionFactory();
        entityManager = sessionFactory.createEntityManager();

        entityManager.getTransaction().begin();
        entityManager.createNativeQuery("""
                CREATE TABLE demographic (
                    demographic_no INT PRIMARY KEY,
                    first_name VARCHAR(60),
                    last_name VARCHAR(60),
                    hin VARCHAR(30)
                )
                """).executeUpdate();
        entityManager.createNativeQuery("""
                CREATE TABLE providerLabRouting (
                    id INT PRIMARY KEY,
                    provider_no VARCHAR(20),
                    lab_no INT,
                    status VARCHAR(5),
                    timestamp TIMESTAMP,
                    lab_type VARCHAR(10)
                )
                """).executeUpdate();
        entityManager.createNativeQuery("""
                CREATE TABLE patientLabRouting (
                    id INT PRIMARY KEY,
                    demographic_no INT,
                    lab_no INT,
                    lab_type VARCHAR(10)
                )
                """).executeUpdate();
        entityManager.createNativeQuery("""
                CREATE TABLE hl7TextInfo (
                    id INT PRIMARY KEY,
                    lab_no INT,
                    result_status VARCHAR(5),
                    obr_date VARCHAR(30)
                )
                """).executeUpdate();
        entityManager.createNativeQuery("""
                CREATE TABLE ctl_document (
                    id INT PRIMARY KEY,
                    module VARCHAR(30),
                    module_id INT,
                    document_no INT
                )
                """).executeUpdate();
        entityManager.createNativeQuery("""
                CREATE TABLE document (
                    document_no INT PRIMARY KEY,
                    abnormal BOOLEAN,
                    observationdate VARCHAR(30),
                    contentdatetime VARCHAR(30),
                    status CHAR(1)
                )
                """).executeUpdate();
        entityManager.createNativeQuery("""
                CREATE TABLE HRMDocument (
                    id INT PRIMARY KEY,
                    timeReceived VARCHAR(30)
                )
                """).executeUpdate();
        entityManager.createNativeQuery("""
                CREATE TABLE HRMDocumentToDemographic (
                    id INT PRIMARY KEY,
                    hrmDocumentId INT,
                    demographicNo INT
                )
                """).executeUpdate();
        entityManager.createNativeQuery("""
                CREATE TABLE HRMDocumentToProvider (
                    id INT PRIMARY KEY,
                    hrmDocumentId INT,
                    providerNo VARCHAR(20),
                    signedOff INT,
                    signedOffTimestamp TIMESTAMP
                )
                """).executeUpdate();

        // Patient 100: NULL HIN (uninsured / newborn) with 1 lab, 1 document, 1 HRM.
        entityManager.createNativeQuery(
                "INSERT INTO demographic (demographic_no, first_name, last_name, hin) "
                        + "VALUES (100, 'FAKE-NullHin', 'FAKE-Alpha', NULL)").executeUpdate();
        // Patient 200: populated HIN with 1 lab, 1 document, 1 HRM.
        entityManager.createNativeQuery(
                "INSERT INTO demographic (demographic_no, first_name, last_name, hin) "
                        + "VALUES (200, 'FAKE-WithHin', 'FAKE-Beta', '9876543210')").executeUpdate();

        // Labs routed to provider 999998
        entityManager.createNativeQuery(
                "INSERT INTO hl7TextInfo (id, lab_no, result_status, obr_date) VALUES (1, 1001, 'N', '2026-06-01')").executeUpdate();
        entityManager.createNativeQuery(
                "INSERT INTO hl7TextInfo (id, lab_no, result_status, obr_date) VALUES (2, 1002, 'A', '2026-06-02')").executeUpdate();
        entityManager.createNativeQuery(
                "INSERT INTO providerLabRouting (id, provider_no, lab_no, status, lab_type) VALUES (1, '999998', 1001, 'N', 'HL7')").executeUpdate();
        entityManager.createNativeQuery(
                "INSERT INTO providerLabRouting (id, provider_no, lab_no, status, lab_type) VALUES (2, '999998', 1002, 'N', 'HL7')").executeUpdate();
        entityManager.createNativeQuery(
                "INSERT INTO patientLabRouting (id, demographic_no, lab_no, lab_type) VALUES (1, 100, 1001, 'HL7')").executeUpdate();
        entityManager.createNativeQuery(
                "INSERT INTO patientLabRouting (id, demographic_no, lab_no, lab_type) VALUES (2, 200, 1002, 'HL7')").executeUpdate();

        // Documents routed to provider 999998
        entityManager.createNativeQuery(
                "INSERT INTO document (document_no, abnormal, observationdate, contentdatetime) VALUES (2001, FALSE, '2026-06-01', '2026-06-01 10:00:00')").executeUpdate();
        entityManager.createNativeQuery(
                "INSERT INTO document (document_no, abnormal, observationdate, contentdatetime) VALUES (2002, FALSE, '2026-06-02', '2026-06-02 10:00:00')").executeUpdate();
        entityManager.createNativeQuery(
                "INSERT INTO ctl_document (id, module, module_id, document_no) VALUES (1, 'demographic', 100, 2001)").executeUpdate();
        entityManager.createNativeQuery(
                "INSERT INTO ctl_document (id, module, module_id, document_no) VALUES (2, 'demographic', 200, 2002)").executeUpdate();
        entityManager.createNativeQuery(
                "INSERT INTO providerLabRouting (id, provider_no, lab_no, status, lab_type) VALUES (3, '999998', 2001, 'N', 'DOC')").executeUpdate();
        entityManager.createNativeQuery(
                "INSERT INTO providerLabRouting (id, provider_no, lab_no, status, lab_type) VALUES (4, '999998', 2002, 'N', 'DOC')").executeUpdate();

        // HRMs routed to provider 999998
        entityManager.createNativeQuery(
                "INSERT INTO HRMDocument (id, timeReceived) VALUES (3001, '2026-06-01 11:00:00')").executeUpdate();
        entityManager.createNativeQuery(
                "INSERT INTO HRMDocument (id, timeReceived) VALUES (3002, '2026-06-02 11:00:00')").executeUpdate();
        entityManager.createNativeQuery(
                "INSERT INTO HRMDocumentToDemographic (id, hrmDocumentId, demographicNo) VALUES (1, 3001, 100)").executeUpdate();
        entityManager.createNativeQuery(
                "INSERT INTO HRMDocumentToDemographic (id, hrmDocumentId, demographicNo) VALUES (2, 3002, 200)").executeUpdate();
        entityManager.createNativeQuery(
                "INSERT INTO HRMDocumentToProvider (id, hrmDocumentId, providerNo, signedOff) VALUES (1, 3001, '999998', 0)").executeUpdate();
        entityManager.createNativeQuery(
                "INSERT INTO HRMDocumentToProvider (id, hrmDocumentId, providerNo, signedOff) VALUES (2, 3002, '999998', 0)").executeUpdate();
        entityManager.getTransaction().commit();

        inboxCategoryDao = new InboxCategoryDao();
        EntityManager h2SqlEntityManager = (EntityManager) java.lang.reflect.Proxy.newProxyInstance(
                EntityManager.class.getClassLoader(),
                new Class<?>[] { EntityManager.class },
                (proxy, method, args) -> {
                    if ("createNativeQuery".equals(method.getName()) && args != null && args.length > 0
                            && args[0] instanceof String sql) {
                        args[0] = sql.replace("SELECT HIGH_PRIORITY ", "SELECT ");
                    }
                    return method.invoke(entityManager, args);
                });
        ReflectionTestUtils.setField(inboxCategoryDao, "entityManager", h2SqlEntityManager);
        dateSearchTypeResolver = mock(InboxDateSearchTypeResolver.class);
        when(dateSearchTypeResolver.resolve()).thenReturn(DateSearchType.SERVICE_OBSERVATION);
    }

    @AfterEach
    void tearDown() {
        if (entityManager != null && entityManager.isOpen()) {
            entityManager.close();
        }
        if (sessionFactory != null) {
            sessionFactory.close();
        }
    }

    @Test
    void shouldIncludeNullHinPatientsAcrossLabsDocsAndHrm_whenHealthNumberFilterIsBlank() throws Exception {
        CategoryData blankHin = new CategoryData(
                inboxCategoryDao, dateSearchTypeResolver,
                "", "", "", false, true, "999998", "N", "all", "", "");

        blankHin.populateCountsAndPatients();

        assertThat(blankHin.getTotalLabs()).isEqualTo(2);
        assertThat(blankHin.getMatchedHRMCount()).isEqualTo(2);
        assertThat(blankHin.getTotalDocs()).isEqualTo(4);
        assertThat(blankHin.getPatientList())
                .extracting(PatientInfo::getId)
                .containsExactly(100, 200);
    }

    @Test
    void shouldExcludeYesterdaysPatientsOnlyForTodaysAcknowledgements_whenReadingTotalsAndSidebar() throws Exception {
        var midnight = Instant.parse("2026-10-15T04:00:00Z");
        entityManager.getTransaction().begin();
        // The first patient's three reports were acknowledged just before the clinic day began.
        entityManager.createNativeQuery("UPDATE providerLabRouting SET status = 'A', timestamp = "
                        + "CASE WHEN lab_no IN (1001, 2001) THEN ?1 ELSE ?2 END")
                .setParameter(1, Timestamp.from(midnight.minusSeconds(1)))
                .setParameter(2, Timestamp.from(midnight)).executeUpdate();
        entityManager.createNativeQuery("UPDATE HRMDocumentToProvider SET signedOff = 1, signedOffTimestamp = "
                        + "CASE WHEN hrmDocumentId = 3001 THEN ?1 ELSE ?2 END")
                .setParameter(1, Timestamp.from(midnight.minusSeconds(1)))
                .setParameter(2, Timestamp.from(midnight)).executeUpdate();
        entityManager.getTransaction().commit();

        var visibility = mock(InboxPatientFilter.class);
        when(visibility.prepareLabs(anyList())).thenReturn((patient, report) -> true);
        when(visibility.prepareDocuments(anyList())).thenReturn((patient, report) -> true);
        var data = new CategoryData(inboxCategoryDao, dateSearchTypeResolver,
                "", "", "", false, true, "999998", "A", "all", "", "");
        data.setPatientFilter(visibility);
        data.setHrmPatientReadable(patient -> true);
        data.setAcknowledgedSince(midnight);
        data.populateCountsOnly(false);
        assertThat(data.getTotalNumDocs()).isEqualTo(3);
        data.populateCountsAndPatients();
        assertThat(data.getPatientList()).extracting(PatientInfo::getId).containsExactly(200);
        assertThat(data.getTotalNumDocs()).isEqualTo(3);
        assertThat(data.getNormalCount()).isZero();

        data.setAcknowledgedSince(null);
        data.populateCountsOnly(false);
        assertThat(data.getTotalNumDocs()).isEqualTo(6);
        data.populateCountsAndPatients();
        assertThat(data.getPatientList()).extracting(PatientInfo::getId).containsExactly(100, 200);
        assertThat(data.getTotalNumDocs()).isEqualTo(6);
        assertThat(data.getNormalCount()).isOne();
    }

    @Test
    void shouldExcludeNullHinPatients_whenHealthNumberFilterIsNonBlank() throws Exception {
        CategoryData filteredHin = new CategoryData(
                inboxCategoryDao, dateSearchTypeResolver,
                "", "", "98765", true, true, "999998", "N", "all", "", "");

        filteredHin.populateCountsAndPatients();

        assertThat(filteredHin.getTotalLabs()).isEqualTo(1);
        assertThat(filteredHin.getMatchedHRMCount()).isEqualTo(1);
        assertThat(filteredHin.getTotalDocs()).isEqualTo(2);
        assertThat(filteredHin.getPatientList())
                .extracting(PatientInfo::getId)
                .containsExactly(200);
    }
}

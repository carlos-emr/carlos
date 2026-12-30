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
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.inboxhub.inboxdata.InboxPatientFilter;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManagerImpl;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.hibernate.SessionFactory;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link PatientLabRoutingDao} covering lab-to-patient
 * routing lookups, lab type filtering, and demographic-based queries.
 *
 * <p>Migrated from legacy {@code PatientLabRoutingDaoTest} (JUnit 4 / DaoTestFixtures).</p>
 *
 * @since 2026-03-07
 * @see PatientLabRoutingDao
 */
@DisplayName("PatientLabRoutingDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("lab")
@Transactional
public class PatientLabRoutingDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private PatientLabRoutingDao patientLabRoutingDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private static final int DEMO_1 = 50001;
    private static final int DEMO_2 = 50002;

    private PatientLabRouting createRouting(int demographicNo, int labNo, String labType) {
        PatientLabRouting routing = new PatientLabRouting();
        routing.setDemographicNo(demographicNo);
        routing.setLabNo(labNo);
        routing.setLabType(labType);
        routing.setCreated(new Date());
        patientLabRoutingDao.persist(routing);
        return routing;
    }

    @Test
    void shouldBindTypesAndUseThePatientPredicate_whenLabNumbersCollideWithPatients() {
        var first = createRouting(DEMO_1, 81001, "HL7");
        var second = createRouting(DEMO_1, 81002, "DOC");
        createRouting(DEMO_2, DEMO_1, "HL7");
        assertThat(patientLabRoutingDao.findByDemographicAndLabType(DEMO_1, "HL7"))
                .extracting(PatientLabRouting::getId).containsExactly(first.getId());
        assertThat(patientLabRoutingDao.findByDemographicAndLabType(DEMO_1, "DOC"))
                .extracting(PatientLabRouting::getId).containsExactly(second.getId());
        assertThat(patientLabRoutingDao.findRoutesByLabNos(List.of(81001, 81002)))
                .extracting(PatientLabRouting::getId).containsExactlyInAnyOrder(first.getId(), second.getId());
        assertThat(patientLabRoutingDao.findRoutesByLabNos(List.of())).isEmpty();
        assertThat(patientLabRoutingDao.findDocRoutesByDocumentNos(List.of(81001, 81002)))
                .extracting(PatientLabRouting::getId).containsExactly(second.getId());
        assertThat(patientLabRoutingDao.findByDemographicAndLabType(DEMO_1, "")).isEmpty();
        assertThat(patientLabRoutingDao.findByDemographicAndLabType(DEMO_1, "' OR 1=1 --")).isEmpty();
    }

    @Test
    void shouldReadAllOwnersAndPatientLocksInBatches_whenTheChartGrowsTenfold() {
        var login = new LoggedInInfo();
        login.setLoggedInProvider(new Provider("999768"));
        var security = new SecurityInfoManagerImpl();
        applicationContext.getAutowireCapableBeanFactory().autowireBean(security);
        var restriction = new SecObjPrivilege();
        restriction.setId(new SecObjPrivilegePrimaryKey("999768", "_eChart$" + DEMO_2));
        restriction.setPrivilege("|o|");
        entityManager.persist(restriction);

        List<LabResultData> reports = new ArrayList<>();
        for (int id = 82001; id <= 83180; id++) {
            createRouting(DEMO_1, id, "HL7");
            var report = new LabResultData("HL7");
            report.segmentID = Integer.toString(id);
            reports.add(report);
        }
        createRouting(DEMO_2, 82001, "HL7");
        createRouting(DEMO_2, 82002, "BCP");
        entityManager.flush();
        entityManager.clear();

        var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean enabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            for (int size : List.of(118, 1180)) {
                var page = reports.subList(0, size);
                page.forEach(report -> report.isMatchedToPatient = null);
                long before = stats.getPrepareStatementCount();
                var visible = LabPatientAccess.visibleResults(page, security, patientLabRoutingDao, login);
                assertThat(visible).containsExactlyElementsOf(page.subList(1, size));
                assertThat(visible).allMatch(LabResultData::isMatchedToPatient);
                // Routing, provider/role name collision check (#7751), active roles and policy rows.
                assertThat(stats.getPrepareStatementCount() - before).isLessThanOrEqualTo(4L);
            }
        } finally {
            stats.setStatisticsEnabled(enabled);
        }
    }

    @Test
    void shouldReadLabPermissionsOncePerWindow_whenTheInboxGrowsFromOneToOneHundredPatients() {
        var login = new LoggedInInfo();
        login.setLoggedInProvider(new Provider("999768"));
        var security = new SecurityInfoManagerImpl();
        applicationContext.getAutowireCapableBeanFactory().autowireBean(security);
        var grant = new SecObjPrivilege();
        grant.setId(new SecObjPrivilegePrimaryKey("999768", "_lab"));
        grant.setPrivilege("r");
        entityManager.persist(grant);
        var ids = new ArrayList<Integer>();
        for (int id = 84001; id <= 84100; id++) {
            ids.add(id);
            createRouting(id + 1000, id, "HL7");
        }
        entityManager.flush();
        entityManager.clear();

        var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean enabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            for (int size : List.of(1, 100)) {
                var page = ids.subList(0, size);
                var filter = new InboxPatientFilter(security, login, patientLabRoutingDao::findRoutesByLabNos,
                        ignored -> List.of());
                long before = stats.getPrepareStatementCount();
                var visible = filter.prepareLabs(page);
                assertThat(page).allMatch(id -> visible.test(id + 1000, id));
                // One routing query, two identity queries and one batch of at most 301 object names.
                assertThat(stats.getPrepareStatementCount() - before).isLessThanOrEqualTo(4L);
            }
        } finally {
            stats.setStatisticsEnabled(enabled);
        }
    }

    @Nested
    @DisplayName("CRUD operations")
    class CrudOperations {

        @Test
        @Tag("create")
        @DisplayName("should persist lab routing with generated ID")
        void shouldPersistRouting_whenValidDataProvided() {
            PatientLabRouting routing = createRouting(DEMO_1, 1001, "HL7");
            assertThat(routing.getId()).isPositive();
        }

        @Test
        @Tag("read")
        @DisplayName("should find routing by ID")
        void shouldFindRouting_whenValidIdProvided() {
            PatientLabRouting saved = createRouting(DEMO_1, 1002, "HL7");
            PatientLabRouting found = patientLabRoutingDao.find(saved.getId());
            assertThat(found).isNotNull();
            assertThat(found.getDemographicNo()).isEqualTo(DEMO_1);
        }
    }

    @Nested
    @DisplayName("findByDemographicAndLabType queries")
    class FindByDemographicAndLabType {

        @BeforeEach
        void setUp() {
            createRouting(DEMO_1, 2001, "HL7");
            createRouting(DEMO_1, 2002, "HL7");
            createRouting(DEMO_1, 2003, "DOC");
            createRouting(DEMO_2, 2004, "HL7");
        }

        @Test
        @Tag("query")
        @DisplayName("should count all routing records")
        void shouldCountAllRecords() {
            long count = patientLabRoutingDao.getCountAll();
            assertThat(count).isGreaterThanOrEqualTo(4);
        }

        @Test
        @Tag("query")
        @DisplayName("should find all records")
        void shouldFindAllRecords() {
            List<PatientLabRouting> all = patientLabRoutingDao.findAll(0, 100);
            assertThat(all).hasSizeGreaterThanOrEqualTo(4);
        }
    }

    @Nested
    @DisplayName("Ownership lookup (issue #3867)")
    class OwnershipLookup {

        @Test
        @Tag("query")
        @DisplayName("should return only lab numbers routed to the patient for the lab type")
        void shouldReturnOwnedLabNos_forDemographicAndLabType() {
            createRouting(DEMO_1, 81001, "HL7");
            createRouting(DEMO_2, 81002, "HL7");
            createRouting(DEMO_1, 81003, "CML");

            List<Integer> owned = patientLabRoutingDao.findLabNosForDemographic(
                    DEMO_1, PatientLabRoutingDao.HL7, List.of(81001, 81002, 81003, 89999));

            assertThat(owned).containsExactly(81001);
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty without querying for an empty id list")
        void shouldReturnEmpty_forEmptyIdList() {
            assertThat(patientLabRoutingDao.findLabNosForDemographic(DEMO_1, PatientLabRoutingDao.HL7, List.of())).isEmpty();
            assertThat(patientLabRoutingDao.findLabNosForDemographic(DEMO_1, null, List.of(81001))).isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("should bind labType, demographicNo, and exact caret-delimited testName for findMdsRoutings (#6912 BUG-D03-02)")
        void shouldBindParametersInOrder_whenExecutingFindMdsRoutings() {
            int matchSeg = 88101;
            int fastingSeg = 88102;
            int otherDemoSeg = 88103;
            createRouting(DEMO_1, matchSeg, "MDS");
            createRouting(DEMO_1, fastingSeg, "MDS");
            createRouting(DEMO_2, otherDemoSeg, "MDS");

            entityManager.createNativeQuery(
                    "INSERT INTO mdsMSH (segmentID, dateTime, messageConID, demographic_no) VALUES (?1, '2026-01-02 12:00:00', 'ACC1-1', ?2)")
                    .setParameter(1, matchSeg).setParameter(2, DEMO_1).executeUpdate();
            entityManager.createNativeQuery(
                    "INSERT INTO mdsOBX (segmentID, obxID, observationIden, observationValue, associatedOBR) VALUES (?1, 1, '123^GLUCOSE^LN', '5.4', 1)")
                    .setParameter(1, matchSeg).executeUpdate();

            // Insert the earlier report last, with a higher ID, so only chronological order passes.
            int earlierSeg = 88104;
            createRouting(DEMO_1, earlierSeg, "MDS");
            entityManager.createNativeQuery(
                    "INSERT INTO mdsMSH (segmentID, dateTime, messageConID, demographic_no) VALUES (?1, '2026-01-01 12:00:00', 'ACC4-1', ?2)")
                    .setParameter(1, earlierSeg).setParameter(2, DEMO_1).executeUpdate();
            entityManager.createNativeQuery(
                    "INSERT INTO mdsOBX (segmentID, obxID, observationIden, observationValue, associatedOBR) VALUES (?1, 1, '123^GLUCOSE', '4.8', 1)")
                    .setParameter(1, earlierSeg).executeUpdate();

            entityManager.createNativeQuery(
                    "INSERT INTO mdsMSH (segmentID, dateTime, messageConID, demographic_no) VALUES (?1, CURRENT_TIMESTAMP, 'ACC2-1', ?2)")
                    .setParameter(1, fastingSeg).setParameter(2, DEMO_1).executeUpdate();
            entityManager.createNativeQuery(
                    "INSERT INTO mdsOBX (segmentID, obxID, observationIden, observationValue, associatedOBR) VALUES (?1, 2, '123^GLUCOSE FASTING^LN', '4.9', 1)")
                    .setParameter(1, fastingSeg).executeUpdate();

            entityManager.createNativeQuery(
                    "INSERT INTO mdsMSH (segmentID, dateTime, messageConID, demographic_no) VALUES (?1, CURRENT_TIMESTAMP, 'ACC3-1', ?2)")
                    .setParameter(1, otherDemoSeg).setParameter(2, DEMO_2).executeUpdate();
            entityManager.createNativeQuery(
                    "INSERT INTO mdsOBX (segmentID, obxID, observationIden, observationValue, associatedOBR) VALUES (?1, 3, '123^GLUCOSE^LN', '6.1', 1)")
                    .setParameter(1, otherDemoSeg).executeUpdate();
            entityManager.flush();

            List<Object[]> results = patientLabRoutingDao.findMdsRoutings(DEMO_1, "GLUCOSE", "MDS");
            assertThat(results).extracting(row -> row[3]).containsExactly("4.8", "5.4");
            assertThat(results).extracting(row -> row[1]).containsExactly("123^GLUCOSE", "123^GLUCOSE^LN");

            assertThat(patientLabRoutingDao.findMdsRoutings(DEMO_1, "NONEXISTENT", "MDS")).isEmpty();
        }
    }
}

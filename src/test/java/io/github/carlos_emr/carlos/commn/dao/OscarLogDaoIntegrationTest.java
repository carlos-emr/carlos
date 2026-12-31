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

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.commn.dao.utils.EntityDataGenerator;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link OscarLogDao} covering demographic-based lookups
 * and read-status checks.
 *
 * <p>Migrated from legacy {@code OscarLogDaoTest} (JUnit 4 / DaoTestFixtures)
 * with BDD-style naming and AssertJ assertions.</p>
 *
 * @since 2026-03-07
 * @see OscarLogDao
 */
@DisplayName("OscarLogDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("log")
@Transactional
public class OscarLogDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private OscarLogDao dao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private OscarLog createOscarLog(Integer demographicId, String providerNo, String action,
                                     String content, String contentId) throws Exception {
        return createOscarLog(demographicId, providerNo, action, content, contentId, new Date());
    }

    private OscarLog createOscarLog(Integer demographicId, String providerNo, String action,
                                     String content, String contentId, Date created) throws Exception {
        OscarLog log = new OscarLog();
        EntityDataGenerator.generateTestDataForModelClass(log);
        log.setDemographicId(demographicId);
        log.setProviderNo(providerNo);
        log.setAction(action);
        log.setContent(content);
        log.setContentId(contentId);
        dao.persist(log);
        entityManager.flush();
        // OscarLog does not expose a mutable timestamp setter and production writes use the current time,
        // so the test updates the stored timestamp directly to create deterministic ordering assertions.
        entityManager.createNativeQuery("update log set dateTime = ?1 where id = ?2")
                .setParameter(1, new Timestamp(created.getTime()))
                .setParameter(2, log.getId())
                .executeUpdate();
        entityManager.flush();
        entityManager.clear();
        return dao.find(log.getId());
    }

    private int createRecentPatient() throws Exception {
        Demographic patient = new Demographic();
        EntityDataGenerator.generateTestDataForModelClass(patient);
        patient.setPatientStatus(Demographic.PatientStatus.AC.name());
        entityManager.persist(patient);
        entityManager.flush();
        return patient.getDemographicNo();
    }

    @Test
    @DisplayName("should sort persisted recent patients with NULL and blank providers without dropping rows")
    void shouldSortRecentPatients_whenProviderIsMissing() throws Exception {
        int assigned = createRecentPatient();
        int missing = createRecentPatient();
        int blank = createRecentPatient();
        entityManager.find(Demographic.class, assigned).setProviderNo("999998");
        entityManager.find(Demographic.class, missing).setProviderNo(null);
        entityManager.find(Demographic.class, blank).setProviderNo("");
        entityManager.flush();
        createOscarLog(assigned, "recent", "read", "demographic", "assigned", new Date(3000));
        createOscarLog(missing, "recent", "read", "demographic", "missing", new Date(2000));
        createOscarLog(blank, "recent", "read", "demographic", "blank", new Date(1000));
        entityManager.clear();

        List<Demographic> patients = new ArrayList<>();
        for (Integer id : dao.getRecentDemographicsAccessedByProvider("recent", 0, 3)) {
            patients.add(entityManager.find(Demographic.class, id));
        }
        assertThat(patients).extracting(Demographic::getDemographicNo).containsExactly(assigned, missing, blank);
        assertThat(patients).extracting(Demographic::getProviderNo).containsExactly("999998", null, "");

        patients.sort(Demographic.ProviderNoComparator);

        assertThat(patients).extracting(Demographic::getDemographicNo).containsExactly(missing, blank, assigned);
    }

    @Test
    @DisplayName("should exclude missing patients before recent-patient pagination without deleting history")
    void shouldExcludeMissingPatients_beforeRecentPatientPagination() throws Exception {
        int first = createRecentPatient();
        int second = createRecentPatient();
        // Allocate our own chart so unrelated audit rows for a shared placeholder cannot affect this test.
        int missing = createRecentPatient();
        createOscarLog(first, "recent", "read", "demographic", "1", new Date(1000));
        createOscarLog(second, "recent", "read", "demographic", "2", new Date(2000));
        createOscarLog(first, "recent", "read", "demographic", "3", new Date(3000));
        OscarLog history = createOscarLog(missing, "recent", "read", "demographic", "4", new Date(4000));
        createOscarLog(second, "other", "read", "demographic", "5", new Date(5000));
        entityManager.remove(entityManager.find(Demographic.class, missing));
        entityManager.flush();
        entityManager.clear();

        assertThat(dao.getRecentDemographicsAccessedByProvider("recent", 0, 2)).containsExactly(first, second);
        assertThat(dao.getRecentDemographicsAccessedByProvider("recent", 1, 1)).containsExactly(second);
        assertThat(dao.findByDemographicId(missing)).extracting(OscarLog::getId).containsExactly(history.getId());
    }

    @Test
    @DisplayName("should not list a patient as recently opened when the provider was only refused access")
    void shouldExcludeRefusedPatients_fromEveryRecentPatientList() throws Exception {
        int opened = createRecentPatient();
        int refused = createRecentPatient();
        createOscarLog(opened, "recent", "read", "demographic", String.valueOf(opened), new Date(1000));
        // The audit row of a refused attempt names the patient so that it can be found from the chart.
        createOscarLog(refused, "recent", io.github.carlos_emr.carlos.log.LogConst.NORIGHT, "demographic",
                String.valueOf(refused), new Date(2000));

        assertThat(dao.getRecentDemographicsAccessedByProvider("recent", 0, 5)).containsExactly(opened);
        assertThat(dao.getRecentDemographicsAccessedByProvider("recent", 0, 5, java.util.Set.of(Integer.MAX_VALUE)))
                .containsExactly(opened);
        assertThat(dao.getRecentDemographicsViewedByProvider("recent", 0, 5))
                .extracting(row -> row[0]).containsExactly(opened);
        assertThat(dao.getRecentDemographicsViewedByProviderAfterDateIncluded("recent", new Date(0), 0, 5))
                .extracting(row -> row[0]).containsExactly(opened);
        // The refusal stays on the patient's own audit trail.
        assertThat(dao.findByDemographicId(refused)).extracting(OscarLog::getAction)
                .containsExactly(io.github.carlos_emr.carlos.log.LogConst.NORIGHT);
    }

    @Test
    @DisplayName("should keep a patient recent when the provider opened the record and was later refused")
    void shouldKeepPatientRecent_whenAnEarlierOpenPrecedesARefusal() throws Exception {
        int patient = createRecentPatient();
        createOscarLog(patient, "recent", "read", "demographic", String.valueOf(patient), new Date(1000));
        createOscarLog(patient, "recent", io.github.carlos_emr.carlos.log.LogConst.NORIGHT, "demographic",
                String.valueOf(patient), new Date(2000));

        // The refusal neither removes the patient from the list nor counts as the latest access.
        assertThat(dao.getRecentDemographicsAccessedByProvider("recent", 0, 5)).containsExactly(patient);
        List<Object[]> viewed = dao.getRecentDemographicsViewedByProvider("recent", 0, 5);
        assertThat(viewed).hasSize(1);
        assertThat(((Date) viewed.get(0)[1]).getTime()).isEqualTo(1000L);
    }

    @Test
    @DisplayName("should return no recent patients when only stale or non-patient audit entries exist")
    void shouldReturnNoRecentPatients_whenOnlyStaleHistoryExists() throws Exception {
        createOscarLog(Integer.MAX_VALUE, "recent", "read", "demographic", "1");
        createOscarLog(null, "recent", "read", "login", "2");
        createOscarLog(-1, "recent", "read", "login", "3");
        assertThat(dao.getRecentDemographicsAccessedByProvider("recent", 0, 3)).isEmpty();
    }

    @Test
    @DisplayName("should exclude active merge sources before pagination and retain undone merges")
    void shouldExcludeMergeSources_beforeRecentPatientPagination() throws Exception {
        int head = createRecentPatient();
        int source = createRecentPatient();
        DemographicMerged merge = new DemographicMerged();
        merge.setDemographicNo(source);
        merge.setMergedTo(head);
        merge.setDeleted(0);
        entityManager.persist(merge);
        entityManager.flush();
        int mergeId = merge.getId();
        createOscarLog(head, "recent", "read", "demographic", "1", new Date(1000));
        createOscarLog(source, "recent", "read", "demographic", "2", new Date(2000));

        assertThat(dao.getRecentDemographicsAccessedByProvider("recent", 0, 1)).containsExactly(head);
        assertThat(dao.findByDemographicId(source)).hasSize(1);
        entityManager.find(DemographicMerged.class, mergeId).setDeleted(1);
        entityManager.flush();
        assertThat(dao.getRecentDemographicsAccessedByProvider("recent", 0, 1)).containsExactly(source);
    }

    @Test
    @DisplayName("should exclude soft-deleted patients before recent-patient pagination and retain history")
    void shouldExcludeSoftDeletedPatients_beforeRecentPatientPagination() throws Exception {
        int visible = createRecentPatient();
        int deleted = createRecentPatient();
        entityManager.find(Demographic.class, deleted).setPatientStatus(Demographic.PatientStatus.DE.name());
        entityManager.flush();
        createOscarLog(visible, "recent", "read", "demographic", "1", new Date(1000));
        createOscarLog(deleted, "recent", "read", "demographic", "2", new Date(2000));

        assertThat(dao.getRecentDemographicsAccessedByProvider("recent", 0, 1)).containsExactly(visible);
        assertThat(dao.getRecentDemographicsAccessedByProvider("recent", 1, 1)).isEmpty();
        assertThat(dao.findByDemographicId(deleted)).hasSize(1);
        assertThat(entityManager.find(Demographic.class, deleted).getPatientStatus()).isEqualTo("DE");
    }

    @Test
    @DisplayName("should retain a valid recent patient with a persisted NULL status")
    void shouldRetainRecentPatient_whenPersistedStatusIsNull() throws Exception {
        int patient = createRecentPatient();
        createOscarLog(patient, "recent", "read", "demographic", "1", new Date(1000));
        // The Java getter normalizes null to an empty string. Write an actual SQL
        // NULL to exercise SQL three-valued logic rather than that getter behavior.
        entityManager.createNativeQuery("update demographic set patient_status = null where demographic_no = ?1")
                .setParameter(1, patient).executeUpdate();
        entityManager.flush();
        entityManager.clear();
        assertThat(entityManager.createNativeQuery("select patient_status from demographic where demographic_no = ?1")
                .setParameter(1, patient).getSingleResult()).isNull();
        assertThat(dao.getRecentDemographicsAccessedByProvider("recent", 0, 1)).containsExactly(patient);
    }

    @Nested
    @DisplayName("findByDemographicId")
    class FindByDemographicId {

        @Test
        @Tag("query")
        @DisplayName("should return logs for specific demographic ID")
        void shouldReturnLogs_forSpecificDemographicId() throws Exception {
            // Given
            int demoId1 = 100;
            int demoId2 = 200;

            OscarLog log1 = createOscarLog(demoId1, "prov1", "read", "content", "1");
            createOscarLog(demoId2, "prov1", "read", "content", "2");
            OscarLog log3 = createOscarLog(demoId1, "prov1", "read", "content", "3");

            // When
            List<OscarLog> result = dao.findByDemographicId(demoId1);

            // Then
            assertThat(result).hasSize(2);
            assertThat(result).extracting(OscarLog::getId)
                    .containsExactly(log1.getId(), log3.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty list when no logs for demographic")
        void shouldReturnEmptyList_whenNoLogsForDemographic() throws Exception {
            // Given
            createOscarLog(100, "prov1", "read", "content", "1");

            // When
            List<OscarLog> result = dao.findByDemographicId(99999);

            // Then
            assertThat(result).isEmpty();
        }
    }

    @Nested
    @DisplayName("hasRead")
    class HasRead {

        @Test
        @Tag("query")
        @DisplayName("should return true when provider has read the content")
        void shouldReturnTrue_whenProviderHasReadContent() throws Exception {
            // Given
            String providerNo = "100";
            String content = "epsilon";
            String contentId = "111";

            createOscarLog(null, providerNo, "read", content, contentId);
            createOscarLog(null, "200", "NotRead", "lambda", "222");
            createOscarLog(null, providerNo, "NotRead", content, contentId);

            // When
            boolean result = dao.hasRead(providerNo, content, contentId);

            // Then
            assertThat(result).isTrue();
        }

        @Test
        @Tag("query")
        @DisplayName("should return false when provider has not read the content")
        void shouldReturnFalse_whenProviderHasNotReadContent() throws Exception {
            // Given
            createOscarLog(null, "100", "write", "epsilon", "111");

            // When
            boolean result = dao.hasRead("100", "epsilon", "111");

            // Then
            assertThat(result).isFalse();
        }
    }

    @Nested
    @DisplayName("findReadContentIds")
    class FindReadContentIds {

        @Test
        @Tag("query")
        @DisplayName("should use one statement per batch for the current provider's HRM reads")
        void shouldUseOneStatementPerBatch_forHrmReads() throws Exception {
            int lastId = OscarLogDaoImpl.READ_BATCH + 1;
            createOscarLog(null, "100", "read", "hrm", "1");
            createOscarLog(null, "100", "read", "hrm", String.valueOf(lastId));
            createOscarLog(null, "200", "read", "hrm", "2");
            createOscarLog(null, "100", "read", "lab", "3");
            createOscarLog(null, "100", "write", "hrm", "4");

            List<String> ids = IntStream.rangeClosed(1, lastId).mapToObj(String::valueOf).toList();
            var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
            boolean enabled = stats.isStatisticsEnabled();
            stats.setStatisticsEnabled(true);
            try {
                long before = stats.getPrepareStatementCount();
                assertThat(dao.findReadContentIds("100", "hrm", ids.subList(0, 18))).containsExactly("1");
                assertThat(stats.getPrepareStatementCount() - before).isOne();

                before = stats.getPrepareStatementCount();
                assertThat(dao.findReadContentIds("100", "hrm", ids))
                        .containsExactlyInAnyOrder("1", String.valueOf(lastId));
                assertThat(stats.getPrepareStatementCount() - before).isEqualTo(2);
            } finally {
                stats.setStatisticsEnabled(enabled);
            }
        }

        @Test
        @Tag("query")
        @DisplayName("should answer, in one call, the ids hasRead would answer true for")
        void shouldMatchHasRead_forEachId() throws Exception {
            createOscarLog(null, "100", "read", "lab", "1");
            createOscarLog(null, "100", "read", "lab", "3");
            createOscarLog(null, "100", "write", "lab", "4");
            createOscarLog(null, "200", "read", "lab", "5");
            createOscarLog(null, "100", "read", "hrm", "6");

            java.util.List<String> ids = java.util.Arrays.asList("1", "2", "3", "4", "5", "6", null);
            java.util.Set<String> read = dao.findReadContentIds("100", "lab", ids);

            assertThat(read).containsExactlyInAnyOrder("1", "3");
            for (String id : java.util.List.of("1", "2", "3", "4", "5", "6")) {
                assertThat(read.contains(id)).as(id).isEqualTo(dao.hasRead("100", "lab", id));
            }
        }

        @Test
        @Tag("query")
        @DisplayName("should answer nothing for no ids, and cover a list longer than one query's batch")
        void shouldAnswerEveryId_forEmptyAndLongLists() throws Exception {
            assertThat(dao.findReadContentIds("100", "lab", java.util.List.of())).isEmpty();
            assertThat(dao.findReadContentIds("100", "lab", null)).isEmpty();
            createOscarLog(null, "100", "read", "lab", "1203");
            java.util.List<String> many = java.util.stream.IntStream.rangeClosed(1, 1300).mapToObj(String::valueOf).toList();

            assertThat(dao.findReadContentIds("100", "lab", many)).containsExactly("1203");
        }
    }

    @Nested
    @DisplayName("findForReport")
    class FindForReport {

        /**
         * A time of its own. The report reads the rows of every provider in its window, and other test
         * classes of the same JVM commit audit rows at the present time.
         */
        private final Date now = Date.from(Instant.parse("2001-02-03T17:00:00Z"));

        @ParameterizedTest
        @CsvSource({
                "2004-02-29 00:00:00, 2004-03-01 00:00:00, unrestricted",
                "2004-02-29 00:00:00, 2004-03-01 00:00:00, provider",
                "2004-02-29 00:00:00, 2004-03-01 00:00:00, site",
                "2003-12-31 00:00:00, 2004-01-02 00:00:00, unrestricted",
                "2003-12-31 00:00:00, 2004-01-02 00:00:00, provider",
                "2003-12-31 00:00:00, 2004-01-02 00:00:00, site"
        })
        @Tag("query")
        @DisplayName("should include the start and exclude next midnight for every report provider scope")
        void shouldUseHalfOpenDateWindow_forEveryProviderScope(String startText, String endText, String scope)
                throws Exception {
            Date start = Timestamp.valueOf(startText);
            Date endExclusive = Timestamp.valueOf(endText);
            createOscarLog(null, "edge", "read", "admin", "before", new Date(start.getTime() - 1_000));
            OscarLog first = createOscarLog(null, "edge", "read", "admin", "start", start);
            OscarLog middle = createOscarLog(null, "edge", "read", "admin", "middle", new Date(start.getTime() + 43_200_000));
            OscarLog last = createOscarLog(null, "edge", "read", "admin", "last", new Date(endExclusive.getTime() - 1_000));
            createOscarLog(null, "edge", "read", "admin", "next-midnight", endExclusive);
            createOscarLog(null, "edge", "read", "admin", "after", new Date(endExclusive.getTime() + 1_000));
            createOscarLog(null, "edge", "read", "login", "other-content", start);
            if (!"unrestricted".equals(scope)) {
                createOscarLog(null, "outside", "read", "admin", "other-provider", start);
            }

            List<OscarLog> result = dao.findForReport(start, endExclusive, "admin",
                    "provider".equals(scope) ? "edge" : null,
                    "site".equals(scope) ? List.of("edge") : null);

            assertThat(result).extracting(OscarLog::getId)
                    .containsExactly(last.getId(), middle.getId(), first.getId());
        }

        @ParameterizedTest
        @CsvSource({
                "%, unrestricted", "%, provider", "%, site",
                ", unrestricted", ", provider", ", site"
        })
        @Tag("query")
        @DisplayName("should include rows without a content type when every content type is asked for")
        void shouldReturnRowsWithoutContent_whenAllContentTypesAreRequested(String content, String scope)
                throws Exception {
            OscarLog typed = createOscarLog(null, "edge", "update", "admin", "1", now);
            OscarLog untyped = createOscarLog(null, "edge", "olis.config.save", null, null,
                    new Date(now.getTime() - 1_000));
            if (!"unrestricted".equals(scope)) {
                createOscarLog(null, "outside", "olis.config.save", null, null, now);
            }

            List<OscarLog> result = dao.findForReport(
                    new Date(now.getTime() - 10_000), new Date(now.getTime() + 10_000), content,
                    "provider".equals(scope) ? "edge" : null,
                    "site".equals(scope) ? List.of("edge") : null);

            assertThat(result).extracting(OscarLog::getId).containsExactly(typed.getId(), untyped.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should leave out rows without a content type when one content type is asked for")
        void shouldLeaveOutRowsWithoutContent_whenOneContentTypeIsRequested() throws Exception {
            OscarLog login = createOscarLog(null, "edge", "log in", "login", null, now);
            createOscarLog(null, "edge", "olis.config.save", null, null, now);

            assertThat(dao.findForReport(new Date(now.getTime() - 10_000), new Date(now.getTime() + 10_000),
                    "login", null, null))
                    .extracting(OscarLog::getId).containsExactly(login.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should return matching logs when filtered by site providers")
        void shouldReturnMatchingLogs_whenFilteredBySiteProviders() throws Exception {

            OscarLog newestMatch = createOscarLog(101, "prov1", "read", "admin", "1", new Date(now.getTime() + 1_000));
            OscarLog olderMatch = createOscarLog(102, "prov2", "read", "admin", "2", new Date(now.getTime() - 1_000));
            createOscarLog(103, "prov3", "read", "admin", "3", now);
            createOscarLog(104, "prov1", "read", "login", "4", now);

            List<OscarLog> result = dao.findForReport(
                    new Date(now.getTime() - 10_000),
                    new Date(now.getTime() + 10_000),
                    "admin",
                    null,
                    List.of("prov1", "prov2"));

            assertThat(result).extracting(OscarLog::getId)
                    .containsExactly(newestMatch.getId(), olderMatch.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should return provider logs when specific provider is requested")
        void shouldReturnProviderLogs_whenSpecificProviderIsRequested() throws Exception {

            createOscarLog(201, "prov1", "read", "admin", "1", now);
            OscarLog matchingLog = createOscarLog(202, "prov2", "read", "login", "2", now);
            createOscarLog(203, "prov2", "read", "admin", "3", now);

            List<OscarLog> result = dao.findForReport(
                    new Date(now.getTime() - 10_000),
                    new Date(now.getTime() + 10_000),
                    "login",
                    "prov2",
                    null);

            assertThat(result).extracting(OscarLog::getId)
                    .containsExactly(matchingLog.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should treat plain content values as exact-match like patterns")
        void shouldTreatPlainContentValues_asExactMatchLikePatterns() throws Exception {

            OscarLog exactMatch = createOscarLog(301, "prov1", "read", "admin", "1", now);
            createOscarLog(302, "prov1", "read", "admin-extra", "2", now);

            List<OscarLog> result = dao.findForReport(
                    new Date(now.getTime() - 10_000),
                    new Date(now.getTime() + 10_000),
                    "admin",
                    null,
                    null);

            assertThat(result).extracting(OscarLog::getId)
                    .containsExactly(exactMatch.getId());
        }
    }

    @Nested
    @DisplayName("JPA migration regressions")
    class JpaMigrationRegressions {

        @Test
        @Tag("query")
        @DisplayName("should return demographic IDs opened since cutoff")
        void shouldReturnDemographicIds_whenOpenedSinceCutoff() throws Exception {
            Date cutoff = new Date(System.currentTimeMillis() - 10_000);

            OscarLog matchingLog = createOscarLog(401, "prov1", "read", "demographic", "401",
                    new Date(cutoff.getTime() + 1_000));
            createOscarLog(402, "prov1", "read", "demographic", "402",
                    new Date(cutoff.getTime() - 1_000));

            List<Integer> result = dao.getDemographicIdsOpenedSinceTime(cutoff);

            assertThat(result).contains(matchingLog.getDemographicId());
            assertThat(result).doesNotContain(402);
        }
    }

}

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
import io.github.carlos_emr.carlos.commn.model.DHIRSubmissionLog;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.drools.DroolsCompilationException;
import io.github.carlos_emr.carlos.drools.DroolsHelper;
import io.github.carlos_emr.carlos.prevention.PreventionItem;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.text.DateFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link PreventionDao} covering demographic-based queries,
 * deleted/active filtering, type+date searches, and date-based lookups.
 *
 * <p>Migrated from legacy {@code PreventionDaoTest} (JUnit 4 / DaoTestFixtures)
 * with expanded coverage including edge cases for date ranges and deletion flags.</p>
 *
 * @since 2026-03-07
 * @see PreventionDao
 */
@DisplayName("PreventionDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("prevention")
@Transactional
public class PreventionDaoIntegrationTest extends CarlosTestBase {

    @PersistenceContext
    private EntityManager entityManager;

    @Autowired
    private PreventionDao preventionDao;
    @Autowired
    private PartialDateDao partialDateDao;
    @Autowired
    private PreventionExtDao preventionExtDao;

    private void markImported(Prevention prevention) {
        var provenance = new io.github.carlos_emr.carlos.commn.model.PreventionExt();
        provenance.setPreventionId(prevention.getId());
        provenance.setKeyval("cdsDatePrecision");
        provenance.setVal("YEAR");
        preventionExtDao.persist(provenance);
    }

    private static final int DEMO_1 = 20001;
    private static final int DEMO_2 = 20002;
    private final DateFormat dfm = new SimpleDateFormat("yyyyMMdd");

    private Prevention createPrevention(int demographicId, String type, Date preventionDate,
                                         boolean deleted, boolean refused) {
        Prevention p = new Prevention();
        p.setDemographicId(demographicId);
        p.setPreventionType(type);
        p.setPreventionDate(preventionDate);
        p.setDeleted(deleted);
        p.setRefused(refused);
        p.setProviderNo("999998");
        p.setCreatorProviderNo("999998");
        p.setLastUpdateDate(new Date());
        preventionDao.persist(p);
        return p;
    }

    @Autowired
    private DHIRSubmissionLogDao submissionDao;

    @Test
    void shouldIncludeOnlyActiveHistoriesWithImportProvenance_whenLoadingPatientsTogether() {
        Prevention imported = createSimplePrevention(DEMO_1, false);
        markImported(imported);
        createSimplePrevention(DEMO_1, true);
        Prevention second = createSimplePrevention(DEMO_2, false);
        createSimplePrevention(30001, false);
        entityManager.flush();
        entityManager.clear();

        var rows = preventionDao.findActiveByDemoIds(List.of(DEMO_1, DEMO_2));
        entityManager.clear();
        assertThat(rows.get(DEMO_1)).extracting(Prevention::getId).containsExactly(imported.getId());
        assertThat(rows.get(DEMO_2)).extracting(Prevention::getId).containsExactly(second.getId());
        assertThat(rows.get(DEMO_1)).singleElement()
                .satisfies(row -> assertThat(row.getPreventionExts()).hasSize(1));
        assertThat(preventionDao.findActiveByDemoIds(List.of())).isEmpty();
    }

    @Test
    void shouldReadOnlyLatestSubmissionBadges_forListedPreventions() {
        Prevention first = createSimplePrevention(DEMO_1, false);
        Prevention pending = createSimplePrevention(DEMO_1, false);
        Prevention missing = createSimplePrevention(DEMO_1, false);
        Prevention other = createSimplePrevention(DEMO_2, false);
        addSubmission(first, "Submitted", 2000L);
        addSubmission(first, "Pending", 1000L);
        addSubmission(pending, "Pending", 3000L);
        addSubmission(other, "Submitted", 4000L);
        entityManager.flush();
        entityManager.clear();

        var statuses = submissionDao.findLatestStatuses(List.of(first.getId(), pending.getId(), missing.getId()));

        assertThat(statuses).hasSize(2).containsEntry(first.getId(), "Submitted").containsEntry(pending.getId(), "Pending");
        assertThat(submissionDao.findLatestStatuses(List.of())).isEmpty();
    }

    @Test
    void shouldKeepBothBatchesAndResolveEqualTimestamps_whenReadingMoreThanFiveHundredBadgeIds() {
        Prevention first = createSimplePrevention(DEMO_1, false);
        Prevention last = createSimplePrevention(DEMO_1, false);
        addSubmission(first, "Pending", 1000L);
        addSubmission(first, "Submitted", 1000L);
        addSubmission(last, "Pending", 2000L);
        entityManager.flush();
        entityManager.clear();

        var ids = new ArrayList<Integer>();
        ids.add(first.getId());
        // Missing ids fill the first query without inserting hundreds of unrelated records.
        for (int id = 1; id < 500; id++) {
            ids.add(-id);
        }
        ids.add(last.getId());

        assertThat(submissionDao.findLatestStatuses(ids)).hasSize(2)
                .containsEntry(first.getId(), "Submitted").containsEntry(last.getId(), "Pending");
    }

    private void addSubmission(Prevention prevention, String status, long created) {
        var submission = new DHIRSubmissionLog();
        submission.setDemographicNo(prevention.getDemographicId());
        submission.setPreventionId(prevention.getId());
        submission.setDateCreated(new Date(created));
        submission.setStatus(status);
        submissionDao.persist(submission);
    }

    @Test
    void shouldLockTheClinicalRecord_whenClaimingADhirSubmission() {
        var patientRecord = createSimplePrevention(DEMO_1, false);
        int id = patientRecord.getId();
        entityManager.flush();
        entityManager.clear();
        var locked = submissionDao.lockPrevention(id);
        assertThat(locked.getDemographicId()).isEqualTo(DEMO_1);
        assertThat(entityManager.getLockMode(locked)).isEqualTo(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
    }

    private Prevention createSimplePrevention(int demographicId, boolean deleted) {
        return createPrevention(demographicId, "Flu", new Date(), deleted, false);
    }

    @Test
    void shouldKeepUnknownRowsInactive_whenProjectingNullableFlags() {
        var missing = createSimplePrevention(DEMO_1, false);
        var given = createSimplePrevention(DEMO_1, false);
        entityManager.flush();
        entityManager.createNativeQuery("UPDATE preventions SET refused = NULL, never = NULL WHERE id = :id")
                .setParameter("id", missing.getId()).executeUpdate();
        entityManager.clear();

        var rows = preventionDao.findPreventionDTOsByDemographicId(DEMO_1);
        assertThat(rows).extracting(row -> row.getId(), row -> row.getRefused(), row -> row.isActive())
                .containsExactlyInAnyOrder(tuple(missing.getId(), '?', false), tuple(given.getId(), '0', true));
    }

    @Test
    void shouldKeepStorageAnchor_forNativeYearOnlyPrevention() {
        Date anchor = java.sql.Date.valueOf("2019-01-01");
        Prevention nativeRecord = createPrevention(DEMO_1, "Td", anchor, false, false);
        partialDateDao.persist(new PartialDate(4, nativeRecord.getId(), 7, "YYYY"));
        // aaaf4444 selected these native rows using their stored dates, including
        // the latest-per-type query. CDS provenance must not change that contract.
        assertThat(preventionDao.findUniqueByDemographicId(DEMO_1)).singleElement()
                .satisfies(row -> assertThat(row.getPreventionDate().getTime()).isEqualTo(anchor.getTime()));
        assertThat(preventionDao.findByTypeAndDate("Td", anchor, java.sql.Date.valueOf("2019-12-31")))
                .extracting(Prevention::getId).contains(nativeRecord.getId());
        assertThat(preventionDao.hasUncertainPreventionDates(DEMO_1)).isFalse();
    }

    @Test
    void shouldPreservePartialAndUnknownDates_inLightweightProjection() {
        Prevention exact = createPrevention(DEMO_1, "Td", java.sql.Date.valueOf("2019-01-01"), false, false);
        Prevention partial = createPrevention(DEMO_1, "Td", java.sql.Date.valueOf("2019-01-01"), false, false);
        Prevention unknown = createPrevention(DEMO_1, "Td", null, false, false);
        markImported(partial);
        markImported(unknown);
        partialDateDao.persist(new PartialDate(4, partial.getId(), 7, "YYYY"));

        assertThat(preventionDao.hasUncertainPreventionDates(DEMO_1)).isTrue();
        assertThat(preventionDao.hasUncertainPreventionDates(DEMO_2)).isFalse();
        assertThat(preventionDao.hasUncertainPreventionDates(null)).isFalse();

        var rows = preventionDao.findPreventionDTOsByDemographicId(DEMO_1);
        assertThat(rows).hasSize(3);
        var exactRow = rows.stream().filter(p -> p.getId().equals(exact.getId())).findFirst().orElseThrow();
        assertThat(exactRow.getPreventionDateInfo().getPrecision()).isEqualTo(PreventionDateDTO.Precision.FULL_DATE);
        assertThat(exactRow.getPreventionDate()).isNotNull();
        assertThat(exactRow.getPreventionDate().getTime()).isEqualTo(exact.getPreventionDate().getTime());
        var partialRow = rows.stream().filter(p -> p.getId().equals(partial.getId())).findFirst().orElseThrow();
        assertThat(partialRow.getPreventionDateInfo().getPrecision()).isEqualTo(PreventionDateDTO.Precision.YEAR);
        assertThat(partialRow.getPreventionDateInfo().getOriginalValue()).isEqualTo("2019");
        assertThatThrownBy(partialRow::getPreventionDate).isInstanceOf(PreventionDatePrecisionException.class);
        var unknownRow = rows.stream().filter(p -> p.getId().equals(unknown.getId())).findFirst().orElseThrow();
        assertThat(unknownRow.getPreventionDateInfo().getPrecision()).isEqualTo(PreventionDateDTO.Precision.UNKNOWN);
    }

    @Test
    void shouldUseLatestNativeFormat_whenPrecisionMetadataIsCleared() {
        Prevention partial = createPrevention(DEMO_1, "Td", java.sql.Date.valueOf("2019-01-01"), false, false);
        partialDateDao.persist(new PartialDate(4, partial.getId(), 7, "YYYY"));
        partialDateDao.persist(new PartialDate(4, partial.getId(), 7, null));
        assertThat(preventionDao.findPreventionDTOsByDemographicId(DEMO_1)).singleElement()
                .satisfies(row -> assertThat(row.getPreventionDateInfo().isExact()).isTrue());
    }

    @Test
    void shouldRefuseDateOnlyQueries_whenTimingIsUncertain() {
        Prevention partial = createPrevention(DEMO_1, "Td", java.sql.Date.valueOf("2019-01-01"), false, false);
        markImported(partial);
        partialDateDao.persist(new PartialDate(4, partial.getId(), 7, "YYYY"));
        assertThatThrownBy(() -> preventionDao.findUniqueByDemographicId(DEMO_1))
                .isInstanceOf(PreventionDatePrecisionException.class);
        assertThatThrownBy(() -> preventionDao.findByTypeAndDate("Td", java.sql.Date.valueOf("2019-05-01"),
                java.sql.Date.valueOf("2019-06-01"))).isInstanceOf(PreventionDatePrecisionException.class);
    }

    @Nested
    @DisplayName("findByDemographicId")
    class FindByDemographicId {

        @Test
        @Tag("query")
        @DisplayName("should return all preventions for demographic")
        void shouldReturnAllPreventions_forDemographic() {
            createSimplePrevention(DEMO_1, false);
            createSimplePrevention(DEMO_1, true);
            createSimplePrevention(DEMO_2, false);

            List<Prevention> results = preventionDao.findByDemographicId(DEMO_1);
            assertThat(results).hasSize(2);
            assertThat(results).allMatch(p -> p.getDemographicId() == DEMO_1);
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty for demographic with no preventions")
        void shouldReturnEmpty_forDemographicWithNoPreventions() {
            List<Prevention> results = preventionDao.findByDemographicId(99999);
            assertThat(results).isEmpty();
        }
    }

    @Nested
    @DisplayName("findNotDeletedByDemographicId")
    class FindNotDeleted {

        @BeforeEach
        void setUp() {
            createSimplePrevention(DEMO_1, false);
            createSimplePrevention(DEMO_1, false);
            createSimplePrevention(DEMO_1, true);
            createSimplePrevention(DEMO_2, false);
        }

        @Test
        @Tag("filter")
        @DisplayName("should return only non-deleted preventions for demographic")
        void shouldReturnOnlyNonDeleted_forDemographic() {
            List<Prevention> results = preventionDao.findNotDeletedByDemographicId(DEMO_1);
            assertThat(results).hasSize(2);
            assertThat(results).allMatch(p -> !p.isDeleted());
        }

        @Test
        @Tag("filter")
        @DisplayName("should not include preventions from other demographics")
        void shouldNotIncludePreventions_fromOtherDemographics() {
            List<Prevention> results = preventionDao.findNotDeletedByDemographicId(DEMO_1);
            assertThat(results).allMatch(p -> p.getDemographicId() == DEMO_1);
        }
    }

    @Nested
    @DisplayName("findByTypeAndDate (type + date range filter)")
    class FindByTypeAndDate {

        @Test
        @Tag("query")
        @DisplayName("should find preventions matching type within date range")
        void shouldFindPreventions_matchingTypeWithinDateRange() throws ParseException {
            Date startDate = dfm.parse("20081012");
            Date endDate = dfm.parse("20121001");
            String type = "delta";

            // In range, correct type, not deleted, not refused
            Prevention inRange = createPrevention(DEMO_1, type, dfm.parse("20100915"), false, false);
            // Out of range (too late)
            createPrevention(DEMO_1, type, dfm.parse("20130101"), false, false);
            // Wrong type
            createPrevention(DEMO_1, "omega", dfm.parse("20091025"), false, false);
            // Deleted
            createPrevention(DEMO_1, type, dfm.parse("20091025"), true, false);

            List<Prevention> results = preventionDao.findByTypeAndDate(type, startDate, endDate);
            assertThat(results)
                .extracting(Prevention::getId)
                .contains(inRange.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty when no preventions match criteria")
        void shouldReturnEmpty_whenNoCriteriaMatch() throws ParseException {
            Date startDate = dfm.parse("20200101");
            Date endDate = dfm.parse("20200601");

            createPrevention(DEMO_1, "flu", dfm.parse("20190101"), false, false);

            List<Prevention> results = preventionDao.findByTypeAndDate("flu", startDate, endDate);
            assertThat(results).isEmpty();
        }
    }

    @Nested
    @DisplayName("findActiveByDemoId")
    class FindActiveByDemoId {

        @Test
        void shouldReturnNoHistoryWithoutQuerying_whenNoChartIsRequested() {
            var mergedDao = new PreventionMergedDemographicDaoImpl();
            assertThat(mergedDao.findActiveByDemoId(null)).isEmpty();
            assertThat(mergedDao.hasUncertainPreventionDates(null)).isFalse();
            assertThat(mergedDao.findActiveByDemoIds(List.of())).isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("schedule warning reads grow by batch for charts with one dose and no merge links")
        void shouldBoundHistoryAndPrecisionQueries_whenScheduleSpansTwoBatches() {
            var mergedDao = new PreventionMergedDemographicDaoImpl();
            mergedDao.entityManager = entityManager;
            List<Integer> patients = new ArrayList<>();
            for (int patient = 30001; patient <= 30501; patient++) {
                patients.add(patient);
                createPrevention(patient, "Inf", java.sql.Date.valueOf("2025-10-15"), false, false);
            }
            entityManager.flush();
            entityManager.clear();

            var statistics = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
            boolean enabled = statistics.isStatisticsEnabled();
            statistics.setStatisticsEnabled(true);
            try {
                long before = statistics.getPrepareStatementCount();
                var histories = mergedDao.findActiveByDemoIds(patients);
                var doses = histories.values().stream().flatMap(List::stream).map(Prevention::getId).toList();
                assertThat(doses).hasSize(501);
                // Two merge lookups and two history reads, including extensions.
                assertThat(statistics.getPrepareStatementCount() - before).isEqualTo(4);

                partialDateDao.findFormatsByTableFieldAndIds(PartialDate.PREVENTION,
                        PartialDate.PREVENTION_PREVENTIONDATE, doses);
                assertThat(statistics.getPrepareStatementCount() - before).isEqualTo(6);
            } finally {
                statistics.setStatisticsEnabled(enabled);
            }
        }

        @Test
        void shouldFollowOnlyActiveLinksOnce_whenMergedChartsAreNested() {
            var mergedDao = new PreventionMergedDemographicDaoImpl();
            mergedDao.entityManager = entityManager;
            MergedClinicHistoryFixture.link(entityManager, DEMO_1, DEMO_2);
            int grandchild = 20003;
            int excluded = 20004;
            MergedClinicHistoryFixture.link(entityManager, grandchild, excluded);
            var link = new io.github.carlos_emr.carlos.commn.model.DemographicMerged();
            link.setDemographicNo(grandchild);
            link.setMergedTo(DEMO_2);
            entityManager.persist(link);
            entityManager.createQuery("update DemographicMerged m set m.deleted = 1 where m.demographicNo = :child")
                    .setParameter("child", excluded).executeUpdate();
            var cycle = new io.github.carlos_emr.carlos.commn.model.DemographicMerged();
            cycle.setDemographicNo(DEMO_1);
            cycle.setMergedTo(grandchild);
            entityManager.persist(cycle);
            var newest = createPrevention(grandchild, "MAM", java.sql.Date.valueOf("2026-03-01"), false, false);
            var older = createPrevention(DEMO_1, "MAM", java.sql.Date.valueOf("2025-01-01"), false, false);
            createPrevention(excluded, "MAM", java.sql.Date.valueOf("2026-04-01"), false, false);
            entityManager.flush();
            entityManager.clear();

            assertThat(mergedDao.findActiveByDemoId(DEMO_1)).extracting(Prevention::getId)
                    .containsExactly(older.getId(), newest.getId());
            var histories = mergedDao.findActiveByDemoIds(List.of(DEMO_1, DEMO_2, 30001));
            assertThat(histories).containsOnlyKeys(DEMO_1, DEMO_2, 30001);
            assertThat(histories.get(30001)).isEmpty();
            for (int head : List.of(DEMO_1, DEMO_2)) {
                assertThat(histories.get(head)).extracting(Prevention::getId)
                        .containsExactlyInAnyOrder(older.getId(), newest.getId());
            }
            assertThat(mergedDao.hasUncertainPreventionDates(DEMO_1)).isFalse();
            markImported(newest);
            partialDateDao.persist(new PartialDate(4, newest.getId(), 7, "YYYY"));
            assertThat(mergedDao.hasUncertainPreventionDates(DEMO_1)).isTrue();
        }

        @Test
        @Tag("query")
        void shouldOrderTheWholeActiveHistory_whenAReminderBelongsToAMergedChart() throws DroolsCompilationException {
            // The test context wires the plain DAO. Exercise the production merged reader.
            var mergedDao = new PreventionMergedDemographicDaoImpl();
            mergedDao.entityManager = entityManager;
            MergedClinicHistoryFixture.link(entityManager, DEMO_1, DEMO_2);

            var today = LocalDate.now();
            var head = createPrevention(DEMO_1, "MAM", java.sql.Date.valueOf(today.minusMonths(16)), false, false);
            var older = createPrevention(DEMO_2, "MAM", java.sql.Date.valueOf(today.minusYears(3)), false, false);
            var newer = createPrevention(DEMO_2, "MAM", java.sql.Date.valueOf(today.minusMonths(6)), false, false);
            var followUp = java.sql.Date.valueOf(today.minusMonths(1));
            newer.setNextDate(followUp);
            createPrevention(DEMO_2, "MAM", java.sql.Date.valueOf(today), true, false);
            entityManager.flush();
            entityManager.clear();

            var history = mergedDao.findActiveByDemoId(DEMO_1);
            assertThat(history).extracting(Prevention::getId)
                    .containsExactly(older.getId(), head.getId(), newer.getId());
            assertThat(history.getLast().getNextDate().getTime()).isEqualTo(followUp.getTime());
            var scheduled = mergedDao.findActiveByDemoIds(List.of(DEMO_1, DEMO_2));
            assertThat(scheduled.get(DEMO_1)).containsExactlyInAnyOrderElementsOf(history);
            assertThat(scheduled.get(DEMO_2)).extracting(Prevention::getId)
                    .containsExactlyInAnyOrder(older.getId(), newer.getId());
            // Use the rule facts directly in the DAO fixture. The manager suite separately
            // verifies display-name normalization and partial-date ordering.
            var patient = new io.github.carlos_emr.carlos.prevention.Prevention(
                    "F", java.sql.Date.valueOf(today.minusYears(60)));
            var records = scheduled.get(DEMO_1);
            records.sort(java.util.Comparator.comparing(Prevention::getPreventionDate).thenComparing(Prevention::getId));
            for (var record : records) {
                patient.addPreventionItem(new PreventionItem(record, PreventionDateDTO.from(record.getPreventionDate(), null)));
            }
            var session = DroolsHelper.loadFromUrl(getClass().getResource("/oscar/prevention/prevention.drl")).newKieSession();
            try {
                session.insert(patient);
                session.fireAllRules();
            } finally {
                session.dispose();
            }
            assertThat(patient.getWarningMsgs().get("MAM")).isEqualTo("MAM is overdue for this patient");

            entityManager.createQuery("update DemographicMerged m set m.deleted = 1 "
                    + "where m.mergedTo = :head and m.demographicNo = :child")
                    .setParameter("head", DEMO_1).setParameter("child", DEMO_2).executeUpdate();
            assertThat(mergedDao.findActiveByDemoId(DEMO_1)).extracting(Prevention::getId)
                    .containsExactly(head.getId());
            assertThat(mergedDao.findActiveByDemoIds(List.of(DEMO_1)).get(DEMO_1))
                    .extracting(Prevention::getId).containsExactly(head.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should return active preventions for demographic")
        void shouldReturnActivePreventions_forDemographic() {
            createSimplePrevention(DEMO_1, false);
            createSimplePrevention(DEMO_1, true);

            List<Prevention> results = preventionDao.findActiveByDemoId(DEMO_1);
            assertThat(results).hasSize(1);
            assertThat(results).allMatch(p -> !p.isDeleted());
            assertThat(results).allMatch(p -> p.getDemographicId() == DEMO_1);
        }

        @Test
        @Tag("query")
        @DisplayName("should return non-null result for demographic with no records")
        void shouldReturnNonNullResult_forDemographicWithNoRecords() {
            List<Prevention> results = preventionDao.findActiveByDemoId(99999);
            assertThat(results).isEmpty();
        }
    }

    @Nested
    @DisplayName("findByUpdateDate (date-based queries)")
    class FindByUpdateDate {

        @Test
        @Tag("query")
        @DisplayName("should find preventions updated after yesterday")
        void shouldFindPreventions_updatedAfterYesterday() {
            createSimplePrevention(DEMO_1, false);
            Calendar cal = new GregorianCalendar();
            cal.add(Calendar.DAY_OF_YEAR, -1);
            List<Prevention> results = preventionDao.findByUpdateDate(cal.getTime(), 99);
            assertThat(results).hasSize(1);
            assertThat(results.get(0).getDemographicId()).isEqualTo(DEMO_1);
            assertThat(preventionDao.findByUpdateDateAndId(cal.getTime(), Integer.MAX_VALUE, 99))
                    .containsExactlyElementsOf(results);
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty for future update date")
        void shouldReturnEmpty_forFutureUpdateDate() {
            createSimplePrevention(DEMO_1, false);
            Calendar cal = new GregorianCalendar();
            cal.add(Calendar.DAY_OF_YEAR, 1);
            List<Prevention> results = preventionDao.findByUpdateDate(cal.getTime(), 99);
            assertThat(results).isEmpty();
        }
    }

    @Nested
    @DisplayName("findNonDeletedIdsByDemographic")
    class FindNonDeletedIds {

        @Test
        @Tag("query")
        @DisplayName("should return IDs of non-deleted preventions only")
        void shouldReturnIds_ofNonDeletedPreventionsOnly() {
            Prevention active = createSimplePrevention(DEMO_1, false);
            Prevention deleted = createSimplePrevention(DEMO_1, true);

            List<Integer> ids = preventionDao.findNonDeletedIdsByDemographic(DEMO_1);
            assertThat(ids).contains(active.getId());
            assertThat(ids).doesNotContain(deleted.getId());
        }
    }
}

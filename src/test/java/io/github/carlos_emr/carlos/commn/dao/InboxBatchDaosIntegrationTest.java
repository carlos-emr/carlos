/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.hibernate.Hibernate;
import org.hibernate.SessionFactory;
import org.hibernate.stat.QueryStatistics;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * H2 integration tests for the Track 4C.3 batch DAO queries across HL7, lab routing, and HRM.
 *
 * @since 2026-12-25
 */
@Tag("integration")
@Tag("dao")
@Tag("lab")
@DisplayName("Inbox & HRM batch DAO integration tests")
@Transactional
class InboxBatchDaosIntegrationTest extends CarlosTestBase {

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Autowired
    private Hl7TextMessageDao hl7TextMessageDao;

    @Autowired
    private Hl7TextInfoDao hl7TextInfoDao;

    @Autowired
    private PatientLabRoutingDao patientLabRoutingDao;

    @Autowired
    private ProviderLabRoutingDao providerLabRoutingDao;

    @Autowired
    private HRMDocumentDao hrmDocumentDao;

    @Autowired
    private HRMDocumentToDemographicDao hrmDocumentToDemographicDao;

    @Autowired
    private HRMDocumentToProviderDao hrmDocumentToProviderDao;

    @Autowired
    private HRMCategoryDao hrmCategoryDao;

    @Test
    void shouldReadOnlyRequiredBodies_whenResolvingOneVersionSource() {
        Hl7TextMessage msg = new Hl7TextMessage();
        msg.setType("GDML");
        msg.setServiceName("FAKE");
        msg.setBase64EncodedeMessage("RkFLRS1ITDc=");
        hl7TextMessageDao.persist(msg);
        int cml = persistReport("CML", "FAKE-CML", "2026-03-01 11:00:00", 1);
        int olis = persistReport("OLIS_HL7", "FAKE-OLIS", "2026-03-01 11:00:00", 1);
        entityManager.flush();
        entityManager.clear();

        var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean enabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            long before = stats.getPrepareStatementCount();
            long loaded = stats.getEntityLoadCount();
            assertThat(hl7TextMessageDao.findVersionSourceById(msg.getId()))
                    .isEqualTo(new Hl7TextMessageDao.VersionSource("GDML", null));
            assertThat(stats.getEntityLoadCount()).isEqualTo(loaded);
            for (int id : List.of(cml, olis)) {
                var source = hl7TextMessageDao.findVersionSourceById(id);
                assertThat(source.message().getId()).isEqualTo(id);
                assertThat(source.message().getType()).isEqualTo(source.type());
                assertThat(source.message().getBase64EncodedeMessage()).isNotEmpty();
            }
            assertThat(stats.getPrepareStatementCount() - before).isEqualTo(3);
            assertThat(hl7TextMessageDao.findVersionSourceById(-999_999)).isNull();
            assertThat(hl7TextMessageDao.findVersionSourceById(null)).isNull();
        } finally {
            stats.setStatisticsEnabled(enabled);
        }
    }

    private int persistReport(String type, String accession, String date, int finals) {
        return persistReport(type, accession, date, finals, null);
    }

    private int persistReport(String type, String accession, String date, int finals, String facility) {
        Hl7TextMessage message = new Hl7TextMessage();
        message.setType(type);
        message.setServiceName("FAKE");
        message.setBase64EncodedeMessage("RkFLRS1ITDc=");
        entityManager.persist(message);
        Hl7TextInfo info = new Hl7TextInfo();
        info.setLabNumber(message.getId());
        info.setAccessionNumber(accession);
        info.setSendingFacility(facility);
        if ("MDS".equals(type)) info.setHealthNumber("9999999999");
        info.setObrDate(date);
        info.setReportStatus("F");
        info.setFinalResultCount(finals);
        entityManager.persist(info);
        return message.getId();
    }

    @Test
    void shouldKeepTheOriginalJoinForAmbiguousReports_whenOneLabHasTwoInfoRows() {
        String date = "2026-12-01 09:00:00";
        int first = persistReport("MDS", "FAKE-PRIMARY", date, 1);
        int second = persistReport("MDS", "FAKE-SECONDARY", date, 2);
        Hl7TextInfo alternate = new Hl7TextInfo();
        alternate.setLabNumber(first);
        alternate.setAccessionNumber("FAKE-SECONDARY");
        alternate.setHealthNumber("9999999999");
        alternate.setObrDate(date);
        alternate.setReportStatus("F");
        alternate.setFinalResultCount(1);
        entityManager.persist(alternate);
        entityManager.flush();
        entityManager.clear();

        var histories = Hl7textResultsData.preloadListingVersions(Set.of(first, second));
        assertThat(histories.ordinaryIds(first)).isNull();
        assertThat(histories.history(Integer.toString(first)))
                .isEqualTo(Hl7textResultsData.getMatchingLabs(Integer.toString(first)));
        assertThat(histories.ordinaryIds(second)).containsExactly(first, second);
    }

    @Test
    void shouldSkipMetadataQueries_whenNoReportsAreVisible() {
        var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean enabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            long before = stats.getPrepareStatementCount();
            assertThat(hl7TextMessageDao.findEncodedLengths(List.of())).isEmpty();
            assertThat(hl7TextMessageDao.findTypesByIds(List.of())).isEmpty();
            assertThat(hl7TextMessageDao.findTypesByIds(null)).isEmpty();
            assertThat(hl7TextInfoDao.findChartVersions(Set.of())).isEmpty();
            assertThat(hl7TextInfoDao.findVersionCandidatesByLabIds(List.of())).isEmpty();
            assertThat(hl7TextInfoDao.findLabIdsWithMultipleVersionRows(List.of())).isEmpty();
            assertThat(stats.getPrepareStatementCount()).isEqualTo(before);
        } finally {
            stats.setStatisticsEnabled(enabled);
        }
    }

    @Test
    void shouldUseBoundedQueriesAndPreserveRoutedChains_whenChartGrowsTenfold() {
        String date = "2026-12-01 09:00:00";
        List<LabResultData> visible = new java.util.ArrayList<>();
        for (int i = 0; i < 1_200; i++) {
            String type = i % 2 == 0 ? "GDML" : "ExcellerisON";
            int id = persistReport(type, "FAKE-GROUP-" + (i / 10), date, i % 10);
            var info = hl7TextInfoDao.findLabId(id);
            info.setSendingFacility(i % 10 == 6 ? "OTHER" : "FAKE");
            info.setHealthNumber(i % 10 == 4 ? "9999999998" : "9999999999");
            entityManager.persist(new PatientLabRouting(id, PatientLabRoutingDao.HL7, 111));
            if (i % 10 == 8) entityManager.persist(new PatientLabRouting(id, PatientLabRoutingDao.HL7, 222));
            var lab = new LabResultData(LabResultData.HL7TEXT);
            lab.setSegmentID(Integer.toString(id));
            visible.add(lab);
        }
        entityManager.flush();
        entityManager.clear();

        var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean enabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            var messageIds = visible.stream().map(lab -> Integer.valueOf(lab.getSegmentID())).toList();
            assertThat(hl7TextMessageDao.findEncodedLengths(messageIds).values()).hasSize(visible.size())
                    .containsOnly("RkFLRS1ITDc=".length());
            for (int size : List.of(120, 1_200)) {
                long before = stats.getPrepareStatementCount();
                var latest = CommonLabResultData.latestVisibleVersions(visible.subList(0, size));
                assertThat(stats.getPrepareStatementCount() - before).isEqualTo(3);
                // Two feeds, one other health number, one other facility and one shared report.
                assertThat(latest).hasSize(size / 2);
                assertThat(latest.subList(0, 5)).containsExactly(visible.get(2), visible.get(9),
                        visible.get(4), visible.get(6), visible.get(8));
            }
            var ids = visible.stream().map(lab -> Integer.valueOf(lab.getSegmentID()))
                    .collect(java.util.stream.Collectors.toSet());
            var chart = Hl7textResultsData.preloadListingVersions(ids).forChart(ids);
            for (LabResultData lab : visible.subList(0, 10)) {
                assertThat(chart.apply(lab.getSegmentID())).isEqualTo(Hl7textResultsData.getMatchingLabs(lab.getSegmentID()));
            }
        } finally {
            stats.setStatisticsEnabled(enabled);
        }
    }

    @Test
    void shouldReadOneRowPerRevision_whenManyVisibleReportsHaveTheSameAccession() {
        var ids = new java.util.LinkedHashSet<Integer>();
        for (int i = 0; i < 32; i++) {
            ids.add(persistReport("MDS", "FAKE-ONE-CHAIN", "2026-12-01 09:00:00", i + 1));
        }
        entityManager.flush();
        entityManager.clear();
        assertThat(hl7TextInfoDao.findVersionCandidatesByLabIds(ids)).hasSize(ids.size())
                .extracting(Hl7TextInfoDao.VersionCandidate::labNumber).containsExactlyElementsOf(ids);
        var visible = ids.stream().map(id -> {
            var lab = new LabResultData(LabResultData.HL7TEXT);
            lab.setSegmentID(id.toString());
            return lab;
        }).toList();
        assertThat(CommonLabResultData.latestVisibleVersions(visible)).containsExactly(visible.getLast());
    }

    @Test
    void shouldReadAnAccessionOnce_whenItsRevisionsSpanListingBatches() {
        var ids = new java.util.LinkedHashSet<Integer>();
        String accession = "FAKE-LONG-CHAIN";
        String date = "2026-12-01 09:00:00";
        for (int i = 0; i < 500; i++) {
            ids.add(persistReport("MDS", accession, date, 1));
        }
        int recycled = persistReport("MDS", accession, "2025-01-01 09:00:00", 2);
        int ambiguous = persistReport("MDS", accession, date, 3);
        // The first batch finds this report as a sibling but cannot see its second accession.
        Hl7TextInfo alternate = new Hl7TextInfo();
        alternate.setLabNumber(ambiguous);
        alternate.setAccessionNumber("FAKE-UNSEEN");
        alternate.setObrDate(date);
        alternate.setReportStatus("F");
        entityManager.persist(alternate);
        int unrelated = persistReport("MDS", "FAKE-OTHER", date, 1);
        int noAccession = persistReport("MDS", null, date, 1);
        ids.addAll(List.of(recycled, ambiguous, unrelated, noAccession));
        entityManager.flush();
        entityManager.clear();

        var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean enabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            long before = queryRows(stats);
            var histories = Hl7textResultsData.preloadListingVersions(ids);
            // 504 types, 502 siblings, one ambiguous ID and one unrelated candidate.
            assertThat(queryRows(stats) - before).isEqualTo(1_008);
            assertThat(histories.ordinary().get(recycled).candidates())
                    .isSameAs(histories.ordinary().get(ids.getFirst()).candidates()).hasSize(502);
            assertThat(histories.ordinaryIds(recycled)).containsExactly(recycled);
            assertThat(histories.ordinaryIds(unrelated)).containsExactly(unrelated);
            assertThat(histories.ordinaryIds(noAccession)).containsExactly(noAccession);
            assertThat(histories.ordinaryIds(ambiguous)).isNull();
            assertThat(histories.history(Integer.toString(ambiguous)))
                    .isEqualTo(Hl7textResultsData.getMatchingLabs(Integer.toString(ambiguous)));
        } finally {
            stats.setStatisticsEnabled(enabled);
        }
    }

    private static long queryRows(org.hibernate.stat.Statistics stats) {
        return java.util.Arrays.stream(stats.getQueries())
                .mapToLong(query -> stats.getQueryStatistics(query).getExecutionRowCount()).sum();
    }

    @Test
    void shouldBatchHistoriesAndReuseSpecializedTypes_whenInboxRowsShareAnAccession() {
        String accession = "FAKE-INBOX-VERSIONS";
        int first = persistReport("MDS", accession, "2026-12-01 09:00:00", 2);
        int correction = persistReport("MDS", accession, "2026-12-02 09:00:00", 1);
        int recycled = persistReport("MDS", accession, "2025-01-01 09:00:00", 1);
        int noAccession = persistReport("MDS", null, "2026-12-01 09:00:00", 1);
        int otherFeed = persistReport("GDML", accession, "2026-12-01 09:00:00", 1);
        entityManager.flush();
        entityManager.clear();

        var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean enabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            long before = stats.getPrepareStatementCount();
            var batch = Hl7textResultsData.preloadInboxVersions(
                    Set.of(first, correction, recycled, noAccession, otherFeed));
            // Types, ordinary histories, their batched routes, related IDs and the GDML candidates.
            assertThat(stats.getPrepareStatementCount() - before).isEqualTo(5);
            var versions = batch.ordinary();
            assertThat(versions).containsOnlyKeys(first, correction, recycled, noAccession);
            assertThat(batch.specializedTypes()).containsExactlyEntriesOf(Map.of(otherFeed, "GDML"));
            assertThat(batch.ordinaryIds(first)).containsExactly(correction, first);
            assertThat(batch.ordinaryIds(correction)).containsExactly(correction, first);
            assertThat(batch.ordinaryIds(recycled)).containsExactly(recycled);
            assertThat(batch.ordinaryIds(noAccession)).containsExactly(noAccession);

            // GDML already ran its matching query during preload.
            long beforeSpecialized = stats.getPrepareStatementCount();
            assertThat(batch.specializedHistory(otherFeed)).isEqualTo(Integer.toString(otherFeed));
            assertThat(stats.getPrepareStatementCount()).isEqualTo(beforeSpecialized);

            // A chart uses the same history order while keeping only reports visible to this patient.
            var visible = List.of(correction, first, recycled, noAccession).stream().map(id -> {
                var lab = new LabResultData(LabResultData.HL7TEXT);
                lab.setSegmentID(id.toString());
                return lab;
            }).toList();
            long beforeChart = stats.getPrepareStatementCount();
            assertThat(CommonLabResultData.latestVisibleVersions(visible))
                    .containsExactly(visible.get(1), visible.get(2), visible.get(3));
            assertThat(stats.getPrepareStatementCount() - beforeChart).isEqualTo(3);

            for (var entry : versions.entrySet()) {
                String chain = Hl7textResultsData.getMatchingLabs(entry.getKey().toString());
                assertThat(chain.split(",")).containsExactlyElementsOf(
                        batch.ordinaryIds(entry.getKey()).stream().map(String::valueOf).toList());
            }
        } finally {
            stats.setStatisticsEnabled(enabled);
        }
    }

    @ParameterizedTest
    @CsvSource({"GDML, 31, 23, 1", "ExcellerisON, 31, 23, 1", "GDML, 2001, 2, 2"})
    void shouldBatchRoutingAcrossInboxReports_whenVersionsExtendOffPage(
            String type, int total, int visible, int expectedSelects) {
        String accession = "FAKE-ROUTED";
        String date = "2026-12-01 09:00:00";
        var ids = new ArrayList<Integer>();
        // No health numbers. Both feeds must compare the selected and candidate owners.
        for (int i = 0; i < total; i++) {
            int id = persistReport(type, accession, date, total - i, "FAKE");
            entityManager.persist(new PatientLabRouting(id, PatientLabRoutingDao.HL7, 111));
            ids.add(id);
        }
        // The 31-key fixture returns 33 candidates. Recycled accessions fall outside the window.
        for (String old : List.of("2025-01-01 09:00:00", "2025-01-02 09:00:00")) {
            int id = persistReport(type, accession, old, 1, "FAKE");
            entityManager.persist(new PatientLabRouting(id, PatientLabRoutingDao.HL7, 111));
        }
        var page = Set.copyOf(ids.subList(0, visible));
        String expected = ids.reversed().stream().map(String::valueOf).collect(Collectors.joining(","));
        entityManager.flush();
        entityManager.clear();

        var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean enabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            long before = routingCount(stats, QueryStatistics::getExecutionCount);
            long rowsBefore = routingCount(stats, QueryStatistics::getExecutionRowCount);
            var versions = Hl7textResultsData.preloadInboxVersions(page);
            for (Integer id : page) {
                assertThat(versions.history(id.toString())).isEqualTo(expected);
            }
            assertThat(routingCount(stats, QueryStatistics::getExecutionCount) - before).isEqualTo(expectedSelects);
            assertThat(routingCount(stats, QueryStatistics::getExecutionRowCount) - rowsBefore).isEqualTo(total);
        } finally {
            stats.setStatisticsEnabled(enabled);
        }
    }

    private static long routingCount(Statistics stats, ToLongFunction<QueryStatistics> counter) {
        return java.util.Arrays.stream(stats.getQueries())
                .filter(query -> query.contains("PatientLabRouting"))
                .map(stats::getQueryStatistics).mapToLong(counter).sum();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GDML", "ExcellerisON"})
    void shouldRequireOneDistinctPositiveOwner_whenInboxVersionsNeedRouting(String type) {
        String date = "2026-12-01 09:00:00";
        Integer[][] routes = {{111}, {}, {111, 111}, {111, 222}, {null}, {null, 111}, {0}, {-1}, {111}};
        var ids = new ArrayList<Integer>();
        for (Integer[] owners : routes) {
            int id = persistReport(type, "FAKE-OWNERS", date, 1, "FAKE");
            for (Integer owner : owners) {
                entityManager.persist(new PatientLabRouting(id, PatientLabRoutingDao.HL7, owner));
            }
            ids.add(id);
        }
        entityManager.flush();
        entityManager.clear();

        var versions = Hl7textResultsData.preloadInboxVersions(Set.copyOf(ids));
        String matched = ids.getFirst() + "," + ids.get(2) + "," + ids.getLast();
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i).toString();
            String expected = i == 0 || i == 2 || i == 8 ? matched : id;
            assertThat(versions.history(id)).as("routing case %s", i).isEqualTo(expected)
                    .isEqualTo(Hl7textResultsData.getMatchingLabs(id));
        }
    }

    @Test
    void shouldRefreshRoutingForOpenAndNextInbox_whenOffPageVersionGainsAnotherOwner() {
        String date = "2026-12-01 09:00:00";
        int first = persistReport("GDML", "FAKE-REFRESH", date, 1, "FAKE");
        int second = persistReport("GDML", "FAKE-REFRESH", date, 2, "FAKE");
        int offPage = persistReport("GDML", "FAKE-REFRESH", date, 3, "FAKE");
        for (int id : List.of(first, second, offPage)) {
            entityManager.persist(new PatientLabRouting(id, PatientLabRoutingDao.HL7, 111));
        }
        entityManager.flush();
        entityManager.clear();
        var page = Set.of(first, second);
        String selected = Integer.toString(first);
        String visible = first + "," + second;
        assertThat(Hl7textResultsData.preloadInboxVersions(page).history(selected)).isEqualTo(visible + "," + offPage);

        entityManager.persist(new PatientLabRouting(offPage, PatientLabRoutingDao.HL7, 222));
        entityManager.flush();
        entityManager.clear();
        assertThat(Hl7textResultsData.getMatchingLabs(selected)).isEqualTo(visible);
        assertThat(Hl7textResultsData.preloadInboxVersions(page).history(selected)).isEqualTo(visible);
    }

    @Test
    void shouldReturnFirstDemographicPerLabNoAndRespectLabType_whenBatchLoadingPatientMatches() {
        entityManager.persist(new PatientLabRouting(8101, PatientLabRoutingDao.HL7, 4242));
        entityManager.persist(new PatientLabRouting(8101, PatientLabRoutingDao.HL7, 4242));
        entityManager.persist(new PatientLabRouting(8102, PatientLabRoutingDao.HL7, 0));
        entityManager.persist(new PatientLabRouting(8103, "DOC", 6000));
        entityManager.flush();
        entityManager.clear();

        var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean enabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            long before = stats.getPrepareStatementCount();
            Map<Integer, Integer> matched = patientLabRoutingDao.findFirstDemographicNosByLabTypeAndLabNos(
                    PatientLabRoutingDao.HL7, List.of(8101, 8102, 8103, 8104, 8101));

            assertThat(matched).containsEntry(8101, 4242).containsEntry(8102, 0);
            assertThat(matched).doesNotContainKeys(8103, 8104);
            assertThat(patientLabRoutingDao.findFirstDemographicNosByLabTypeAndLabNos(null, List.of(8101))).isEmpty();
            assertThat(patientLabRoutingDao.findFirstDemographicNosByLabTypeAndLabNos("HL7", null)).isEmpty();
            assertThat(patientLabRoutingDao.findFirstDemographicNosByLabTypeAndLabNos("HL7", List.of())).isEmpty();
            assertThat(patientLabRoutingDao.findFirstDemographicNosByLabTypeAndLabNos(
                    "HL7", java.util.Collections.singletonList(null))).isEmpty();
            assertThat(stats.getPrepareStatementCount() - before).isEqualTo(1);
        } finally {
            stats.setStatisticsEnabled(enabled);
        }
    }

    @Test
    void shouldUseLegacyLookupOncePerReport_whenPatientRoutesDisagreeInEitherOrder() {
        String type = PatientLabRoutingDao.HL7;
        entityManager.persist(new PatientLabRouting(8111, type, 0));
        entityManager.persist(new PatientLabRouting(8111, type, 5000));
        entityManager.persist(new PatientLabRouting(8112, type, 4242));
        entityManager.persist(new PatientLabRouting(8112, type, 0));
        entityManager.persist(new PatientLabRouting(8112, "DOC", 6000));
        entityManager.persist(new PatientLabRouting(8113, type, 7000));
        entityManager.persist(new PatientLabRouting(8113, type, 6500));
        entityManager.persist(new PatientLabRouting(8113, type, 6600));
        entityManager.persist(new PatientLabRouting(8114, type, 8000));
        entityManager.flush();
        entityManager.clear();

        var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean enabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            long before = stats.getPrepareStatementCount();
            var matched = patientLabRoutingDao.findFirstDemographicNosByLabTypeAndLabNos(
                    type, List.of(8111, 8112, 8113, 8114, 8113));
            assertThat(stats.getPrepareStatementCount() - before).isEqualTo(4);
            assertThat(matched).hasSize(4).containsEntry(8114, 8000);
            for (int id : List.of(8111, 8112, 8113)) {
                assertThat(matched).containsEntry(id, patientLabRoutingDao.findDemographics(type, id).getDemographicNo());
            }
        } finally {
            stats.setStatisticsEnabled(enabled);
        }
    }

    @Test
    void shouldBatchCountAcknowledgedRoutingsByLabNoAndType_whenQueried() {
        Date now = new Date();
        entityManager.persist(new ProviderLabRoutingModel("900001", 8201, "A", "", now, "HL7"));
        entityManager.persist(new ProviderLabRoutingModel("900002", 8201, "A", "", now, "HL7"));
        entityManager.persist(new ProviderLabRoutingModel("900003", 8201, "N", "", now, "HL7"));
        entityManager.persist(new ProviderLabRoutingModel("900001", 8201, "A", "", now, "DOC"));
        entityManager.persist(new ProviderLabRoutingModel("900001", 8202, "A", "", now, "HL7"));
        entityManager.flush();
        entityManager.clear();

        Map<Integer, Integer> hl7Counts = providerLabRoutingDao.countByLabNosAndTypeAndStatus(
                List.of(8201, 8202, 8203), "HL7", "A");
        assertThat(hl7Counts).containsEntry(8201, 2).containsEntry(8202, 1).doesNotContainKey(8203);

        Map<Integer, Integer> docCounts = providerLabRoutingDao.countByLabNosAndTypeAndStatus(
                List.of(8201), "DOC", "A");
        assertThat(docCounts).containsEntry(8201, 1);
    }

    @Test
    void shouldBatchLoadHrmLinksDocumentsCategoriesAndSignedCounts_whenQueried() {
        HRMCategory cat = new HRMCategory();
        cat.setCategoryName("FAKE-Cardiology");
        cat.setSubClassNameMnemonic("CARD");
        hrmCategoryDao.persist(cat);

        HRMCategory otherCat = new HRMCategory();
        otherCat.setCategoryName("FAKE-Neurology");
        otherCat.setSubClassNameMnemonic("NEUR");
        hrmCategoryDao.persist(otherCat);

        HRMDocument doc1 = new HRMDocument();
        doc1.setReportFile("fake-1.xml");
        doc1.setHrmCategoryId(cat.getId());
        doc1.setTimeReceived(new Date());
        hrmDocumentDao.persist(doc1);

        HRMDocument doc2 = new HRMDocument();
        doc2.setReportFile("fake-2.xml");
        doc2.setTimeReceived(new Date());
        hrmDocumentDao.persist(doc2);

        for (String name : List.of("CT", "MRI")) {
            HRMDocumentSubClass subClass = new HRMDocumentSubClass();
            subClass.setHrmDocumentId(doc1.getId());
            subClass.setSubClass(name);
            entityManager.persist(subClass);
        }

        HRMDocumentToDemographic link1 = new HRMDocumentToDemographic();
        link1.setHrmDocumentId(doc1.getId());
        link1.setDemographicNo(4242);
        hrmDocumentToDemographicDao.persist(link1);

        HRMDocumentToDemographic link2 = new HRMDocumentToDemographic();
        link2.setHrmDocumentId(doc2.getId());
        link2.setDemographicNo(4243);
        hrmDocumentToDemographicDao.persist(link2);

        HRMDocumentToProvider signed1 = new HRMDocumentToProvider();
        signed1.setHrmDocumentId(doc1.getId());
        signed1.setProviderNo("900001");
        signed1.setSignedOff(1);
        hrmDocumentToProviderDao.persist(signed1);

        HRMDocumentToProvider signed2 = new HRMDocumentToProvider();
        signed2.setHrmDocumentId(doc1.getId());
        signed2.setProviderNo("900002");
        signed2.setSignedOff(1);
        hrmDocumentToProviderDao.persist(signed2);

        HRMDocumentToProvider unsigned = new HRMDocumentToProvider();
        unsigned.setHrmDocumentId(doc2.getId());
        unsigned.setProviderNo("900001");
        unsigned.setSignedOff(0);
        hrmDocumentToProviderDao.persist(unsigned);

        entityManager.flush();
        entityManager.clear();

        assertThat(hrmCategoryDao.findByIds(List.of(cat.getId(), -1)))
                .extracting(HRMCategory::getCategoryName)
                .containsExactly("FAKE-Cardiology");
        assertThat(hrmCategoryDao.findByIds(acrossBatches(cat.getId(), otherCat.getId())))
                .extracting(HRMCategory::getId)
                .containsExactly(cat.getId(), otherCat.getId());
        assertDocumentBatch(List.of(doc1.getId(), doc2.getId()), 1, doc1.getId(), doc2.getId());
        var documentIds = acrossBatches(doc1.getId(), doc2.getId());
        assertDocumentBatch(documentIds, 2, doc1.getId(), doc2.getId());
        assertThat(hrmDocumentToDemographicDao.findByHrmDocumentIds(documentIds))
                .extracting(HRMDocumentToDemographic::getDemographicNo)
                .containsExactly(4242, 4243);
        assertThat(hrmDocumentToProviderDao.countSignedByHrmDocumentIds(List.of(doc1.getId(), doc2.getId())))
                .containsEntry(doc1.getId(), 2)
                .doesNotContainKey(doc2.getId());
    }

    private void assertDocumentBatch(List<Integer> ids, int expectedStatements, int first, int second) {
        entityManager.clear();
        var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean enabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            long before = stats.getPrepareStatementCount();
            var documents = hrmDocumentDao.findByIds(ids);
            assertThat(stats.getPrepareStatementCount() - before).isEqualTo(expectedStatements);
            entityManager.clear();
            assertThat(documents).extracting(HRMDocument::getId).containsExactly(first, second);
            assertThat(documents.getFirst().getAccompanyingSubClasses())
                    .extracting(HRMDocumentSubClass::getSubClass).containsExactlyInAnyOrder("CT", "MRI");
            assertThat(documents.getLast().getAccompanyingSubClasses()).isEmpty();
            for (HRMDocument document : documents) {
                assertThat(Hibernate.isInitialized(document.getMatchedDemographics())).isFalse();
                assertThat(Hibernate.isInitialized(document.getMatchedProviders())).isFalse();
            }
        } finally {
            stats.setStatisticsEnabled(enabled);
        }
    }

    /** The smaller ID follows a full batch containing the larger ID and 499 absent keys. */
    private static List<Integer> acrossBatches(int first, int second) {
        List<Integer> ids = new java.util.ArrayList<>();
        ids.add(second);
        for (int i = 1; i < 500; i++) ids.add(-i);
        ids.add(first);
        return ids;
    }

    @Test
    void shouldSkipOnlyLoneRoutedReports_evenWithOffPageSiblingsAndDuplicateRows() {
        String date = "2026-12-01 09:00:00";
        int shared = persistReport("GDML", "FAKE-SHARED", date, 1);
        persistReport("GDML", "FAKE-SHARED", date, 2);
        int empty = persistReport("GDML", "", date, 1);
        persistReport("GDML", "", date, 2);
        int lone = persistReport("ExcellerisON", "FAKE-LONE", date, 1);
        int duplicate = persistReport("ExcellerisON", null, date, 1);
        var extra = new Hl7TextInfo();
        extra.setLabNumber(duplicate);
        extra.setAccessionNumber("FAKE-OTHER");
        extra.setObrDate(date);
        extra.setReportStatus("F");
        entityManager.persist(extra);
        entityManager.flush();
        entityManager.clear();
        var ids = Set.of(shared, empty, lone, duplicate);
        assertThat(hl7TextInfoDao.findLabIdsWithRelatedRows(ids)).containsExactlyInAnyOrder(shared, duplicate);
        assertThat(hl7TextInfoDao.findLabIdsWithRelatedRows(List.of())).isEmpty();
        var versions = Hl7textResultsData.preloadInboxVersions(ids);
        assertThat(versions.ordinaryIds(empty)).containsExactly(empty);
        assertThat(versions.ordinaryIds(lone)).containsExactly(lone);
        assertThat(versions.specializedTypes()).containsOnlyKeys(shared, duplicate);
    }

    @Test
    void shouldSeparateFeedsAndFacilities_whenAnAccessionAndHealthNumberAreReused() {
        String date = "2026-12-01 09:00:00";
        String accession = "FAKE-FEEDS";
        int first = persistReport("MDS", accession, date, 1, "FAKE");
        int correction = persistReport("MDS", accession, date, 2, "FAKE");
        int otherSite = persistReport("MDS", accession, date, 3, "OTHER");
        int otherFeed = persistReport("CDL", accession, date, 4, "FAKE");
        hl7TextInfoDao.findLabId(otherFeed).setHealthNumber("9999999999");
        entityManager.flush();
        entityManager.clear();

        var inbox = Hl7textResultsData.preloadInboxVersions(Set.of(first, otherSite, otherFeed));
        for (int id : List.of(first, otherSite, otherFeed)) {
            String lab = Integer.toString(id);
            String expected = id == first ? first + "," + correction : lab;
            assertThat(Hl7textResultsData.getMatchingLabs(lab)).isEqualTo(expected);
            assertThat(inbox.history(lab)).isEqualTo(expected);
        }
    }
}

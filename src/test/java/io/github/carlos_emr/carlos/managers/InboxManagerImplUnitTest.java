/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.InboxDocumentResults;
import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.inbox.InboxManagerQuery;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.lab.service.InboxReportAccessService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@Tag("unit")
@ExtendWith(MockitoExtension.class)
class InboxManagerImplUnitTest {
    @Mock private InboxReportAccessService access;
    @Mock private InboxResultsDao inbox;
    @Mock private LoggedInInfo user;
    @InjectMocks private InboxManagerImpl manager;

    @ParameterizedTest
    @ValueSource(strings = {"74", "HAR100"})
    void shouldReturnValidDocumentsAndAnOmissionCount_whenARoutedDocumentIsUnavailable(String providerNo) {
        var query = new InboxManagerQuery();
        query.setView(InboxManager.DOCUMENTS);
        query.setPageSize(3);
        when(user.getLoggedInProviderNo()).thenReturn(providerNo);
        when(access.readableInboxDocuments(user, Set.of(52))).thenReturn(Set.of(52));
        try (var spring = mockStatic(SpringUtils.class);
             var labs = mockConstruction(CommonLabResultData.class);
             var hrm = mockConstruction(HRMResultsData.class, (reader, context) -> when(
                    reader.populateHRMdocumentsResultsData(user, providerNo, "N", null, null, true, 0, 3))
                    .thenReturn(List.of()))) {
            spring.when(() -> SpringUtils.getBean(InboxResultsDao.class)).thenReturn(inbox);
            var document = new LabResultData();
            document.setSegmentID("52");
            document.setAcknowledgedStatus("N");
            document.setLabPatientId("13");
            document.patientName = "Synthetic patient";
            document.labType = "DOC";
            when(inbox.readDocumentResults(providerNo, null, null, null, null, "N", true, 0, 3,
                    false, null, null, null, null)).thenReturn(new InboxDocumentResults(List.of(document, document), 1));
            // A repeated row on the next raw page must not trigger another queue lookup.
            var other = new LabResultData();
            other.setSegmentID("53");
            other.labType = LabResultData.DOCUMENT;
            when(inbox.readDocumentResults(providerNo, null, null, null, null, "N", true, 1, 3,
                    false, null, null, null, null)).thenReturn(new InboxDocumentResults(List.of(document, other), 0));
            when(access.readableInboxDocuments(user, Set.of(53))).thenReturn(Set.of());

            var response = manager.getInboxResults(user, query);

            assertThat(response.getLabdocs()).containsExactly(document);
            assertThat(response.getOmittedDocumentRows()).isEqualTo(1);
            org.mockito.Mockito.verify(access).readableInboxDocuments(user, Set.of(52));
            org.mockito.Mockito.verify(access).readableInboxDocuments(user, Set.of(53));
            org.mockito.Mockito.verifyNoMoreInteractions(access);
        }
    }

    @Test
    void shouldKeepLabAndDocument_whenBothHaveTheSameSegmentId() {
        var query = new InboxManagerQuery();
        query.setView(InboxManager.ALL);
        when(user.getLoggedInProviderNo()).thenReturn("74");
        when(access.readableInboxDocuments(user, Set.of(42))).thenReturn(Set.of(42));

        try (var spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(InboxResultsDao.class)).thenReturn(inbox);
            var document = new LabResultData();
            document.setSegmentID("42");
            document.setAcknowledgedStatus("N");
            document.setLabPatientId("13");
            document.patientName = "Synthetic document patient";
            document.labType = LabResultData.DOCUMENT;

            var lab = new LabResultData();
            lab.setSegmentID("42");
            lab.setAcknowledgedStatus("N");
            lab.setLabPatientId("14");
            lab.patientName = "Synthetic lab patient";
            lab.labType = "HL7";

            when(inbox.readDocumentResults("74", null, null, null, null, "N", true, 0, 20,
                    true, null, null, null, null))
                    .thenReturn(new InboxDocumentResults(List.of(document, document), 0));
            try (var labs = mockConstruction(CommonLabResultData.class, (reader, context) -> when(
                         reader.populateLabResultsData(user, "74", null, null, null, null,
                                 "N", query.getScannedDocStatus(), true, 0, 20, true, null))
                         .thenReturn(new java.util.ArrayList<>(List.of(lab, lab))));
                 var hrm = mockConstruction(HRMResultsData.class, (reader, context) -> when(
                         reader.populateHRMdocumentsResultsData(user, "74", "N", null, null, true, 0, 20))
                         .thenReturn(List.of()))) {
                var response = manager.getInboxResults(user, query);
                assertThat(response.getLabdocs()).containsExactlyInAnyOrder(document, lab);
                // Totals count both retained rows although the ID-keyed metadata maps collapse them.
                assertThat(response.getTotalDocs()).isEqualTo(1);
                assertThat(response.getTotalHl7()).isEqualTo(1);
                assertThat(response.getTypeDocLab().get("DOC")).containsExactly("42");
                assertThat(response.getTypeDocLab().get("HL7")).containsExactly("42");
                assertThat(response.getTypeDocLab()).containsOnlyKeys("DOC", "HL7");
            }
        }
    }

    /** A new row looks its log reader up, so the lookup is stubbed for this moment. */
    private static LabResultData labOf(String type, String number, boolean readable) {
        try (var spring = mockStatic(SpringUtils.class)) {
            var lab = readable ? new LabResultData(type) : LabResultData.unavailable(type);
            lab.setSegmentID(number);
            lab.setAcknowledgedStatus("N");
            if (readable) lab.patientName = "FAKE-Synthetic";
            return lab;
        }
    }

    @Test
    void shouldKeepLabsOfEveryType_whenTheyShareASegmentId() {
        var hl7 = labOf("HL7", "42", true);
        var mds = labOf("MDS", "42", true);
        for (var lab : List.of(hl7, mds)) {
            lab.dateTime = "2026-11-05 12:00:00";
            lab.setDateObj(java.sql.Timestamp.valueOf("2026-11-05 12:00:00"));
            lab.accessionNumber = "FAKE-1";
        }

        assertThat(listSince("2026-01-01", hl7, mds, hl7)).containsExactlyInAnyOrder(hl7, mds);
    }

    @Test
    void shouldKeepALabWithoutDetails_whenDatesAreAskedFor() {
        var unreadable = labOf("MDS", "43", false);

        assertThat(listSince("2026-01-01", unreadable)).containsExactly(unreadable);
    }

    private List<LabResultData> listSince(String start, LabResultData... found) {
        when(user.getLoggedInProviderNo()).thenReturn("74");
        var query = new InboxManagerQuery();
        query.setView(InboxManager.LABS);
        query.setStartDate(java.sql.Date.valueOf(start));
        try (var spring = mockStatic(SpringUtils.class);
             var labs = mockConstruction(CommonLabResultData.class, (reader, context) -> when(
                     reader.populateLabResultsData(user, "74", null, null, null, null, "N",
                             query.getScannedDocStatus(), true, 0, 20, false, null))
                     .thenReturn(new java.util.ArrayList<>(List.of(found))));
             var hrm = mockConstruction(HRMResultsData.class)) {
            return manager.getInboxResults(user, query).getLabdocs();
        }
    }

    @Test
    void shouldFilterBothDateBoundsAndKeepOlderAccessionFamiliesAndUndatedReports() {
        var before = labOf("MDS", "10", true);
        before.setDateObj(java.sql.Date.valueOf("2025-12-31"));
        var after = labOf("MDS", "11", true);
        after.setDateObj(java.sql.Date.valueOf("2027-01-01"));
        var early = labOf("MDS", "12", true);
        early.setDateObj(java.sql.Date.valueOf("2026-01-01"));
        early.accessionNumber = "FAKE-shared";
        var late = labOf("MDS", "13", true);
        late.setDateObj(java.sql.Date.valueOf("2026-12-31"));
        late.accessionNumber = early.accessionNumber;
        var unknown = labOf("MDS", "14", false);
        unknown.accessionNumber = "null";
        var hospital = labOf("HRM", "15", true);
        hospital.accessionNumber = "";
        var query = new InboxManagerQuery();
        query.setView(InboxManager.LABS);
        query.setStartDate(java.sql.Date.valueOf("2026-01-01"));
        query.setEndDate(java.sql.Date.valueOf("2026-12-31"));
        when(user.getLoggedInProviderNo()).thenReturn("74");
        try (var spring = mockStatic(SpringUtils.class);
             var labs = mockConstruction(CommonLabResultData.class, (reader, context) -> when(
                     reader.populateLabResultsData(user, "74", null, null, null, null,
                             "N", query.getScannedDocStatus(), true, 0, 20, false, null))
                     .thenReturn(new java.util.ArrayList<>(List.of(before, after, early, late, unknown))));
             var hrm = mockConstruction(HRMResultsData.class, (reader, context) -> when(
                     reader.populateHRMdocumentsResultsData(user, "74", "N", null, query.getStartDate(), true, 0, 20))
                     .thenReturn(List.of(hospital, hospital)))) {
            assertThat(manager.getInboxResults(user, query).getLabdocs())
                    .containsExactlyInAnyOrder(early, late, unknown, hospital);
        }
    }

    @Test
    void shouldSearchHospitalReportsInTheDatesAskedFor_onEveryPage() {
        var from = java.sql.Date.valueOf("2026-01-01");
        var to = java.sql.Date.valueOf("2026-12-31");
        when(user.getLoggedInProviderNo()).thenReturn("74");
        var lab = labOf("HL7", "42", true);
        lab.dateTime = "2026-11-05 12:00:00";

        for (int page : new int[] {0, 2, 3}) {
            var query = new InboxManagerQuery();
            query.setView(InboxManager.LABS);
            query.setPage(page);
            query.setStartDate(from);
            query.setNewestDate(to);
            int offset = Math.max(0, page - 1);
            try (var spring = mockStatic(SpringUtils.class);
                 var labs = mockConstruction(CommonLabResultData.class, (reader, context) -> when(
                         reader.populateLabResultsData(user, "74", null, null, null, null, "N",
                                 query.getScannedDocStatus(), true, offset, 20, false, null))
                         .thenReturn(new java.util.ArrayList<>(List.of(lab))));
                 var hrm = mockConstruction(HRMResultsData.class, (reader, context) ->
                         when(reader.isPageOccupied()).thenReturn(offset < 2))) {
                var response = manager.getInboxResults(user, query);

                org.mockito.Mockito.verify(hrm.constructed().getFirst())
                        .populateHRMdocumentsResultsData(user, "74", "N", to, from, true, offset, 20);
                assertThat(response.isHospitalReportPageOccupied()).isEqualTo(offset < 2);
            }
        }
    }

    @Test
    void shouldSkipInvalidIdsAndEmptyBatchesAndRejectInvalidPageBounds() {
        var malformed = labOf("DOC", "00012", true);
        java.util.function.IntFunction<InboxDocumentResults> fetch =
                index -> new InboxDocumentResults(List.of(malformed), 0);
        java.util.function.Function<Set<Integer>, Set<Integer>> unexpected =
                ids -> { throw new AssertionError("Unexpected document lookup"); };
        assertThat(InboxManagerImpl.visibleDocuments(0, 2, fetch, unexpected).items()).isEmpty();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> InboxManagerImpl.visibleDocuments(-1, 2, fetch, unexpected))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> InboxManagerImpl.visibleDocuments(1, 0, fetch, unexpected))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldPageVisibleRows_whenTheFirstDocumentIsRestricted() {
        var rows = java.util.stream.IntStream.range(1, 6).mapToObj(id -> {
            var row = org.mockito.Mockito.mock(LabResultData.class);
            when(row.getSegmentID()).thenReturn(String.valueOf(id));
            return row;
        }).toList();
        java.util.function.IntFunction<InboxDocumentResults> fetch = index ->
                new InboxDocumentResults(rows.subList(index * 2, Math.min(5, index * 2 + 2)), 0);
        assertThat(InboxManagerImpl.visibleDocuments(0, 2, fetch, ids -> Set.of(2, 3, 4, 5)).items())
                .containsExactly(rows.get(1), rows.get(2));
        assertThat(InboxManagerImpl.visibleDocuments(1, 2, fetch, ids -> Set.of(2, 3, 4, 5)).items())
                .containsExactly(rows.get(3), rows.get(4));
    }

    @Test
    void shouldKeepDistinctHl7Reports_whenTheyShareAnAccessionNumber() {
        var hl7One = labOf("HL7", "101", true);
        var hl7Two = labOf("HL7", "102", true);
        var mdsOne = labOf("MDS", "201", true);
        var mdsTwo = labOf("MDS", "202", true);
        for (var lab : List.of(hl7One, hl7Two, mdsOne, mdsTwo)) {
            lab.dateTime = "2026-11-05 12:00:00";
            lab.setDateObj(java.sql.Timestamp.valueOf("2026-11-05 12:00:00"));
            lab.accessionNumber = "FAKE-SHARED-ACC";
        }

        List<LabResultData> listed = listSince("2026-01-01", hl7One, hl7Two, mdsOne, mdsTwo);

        assertThat(listed).contains(hl7One, hl7Two);
        assertThat(listed.stream().filter(lab -> "MDS".equals(lab.labType)).count()).isEqualTo(1);
    }
}

/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentResultsDao;
import io.github.carlos_emr.carlos.commn.dao.InboxDocumentResults;
import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.Queue;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.inbox.InboxManagerQuery;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@Tag("unit")
@ExtendWith(MockitoExtension.class)
class InboxManagerImplUnitTest {
    @Mock private QueueDocumentLinkDao queues;
    @Mock private SecUserRoleDao roles;
    @Mock private InboxResultsDao inbox;
    @Mock private DocumentResultsDao documents;
    @Mock private LoggedInInfo user;
    @InjectMocks private InboxManagerImpl manager;
    private org.mockito.MockedStatic<io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse> access;

    @org.junit.jupiter.api.BeforeEach
    void allowStoredDocumentReads() {
        access = mockStatic(io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse.class);
        access.when(() -> io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse
                .positiveId(org.mockito.ArgumentMatchers.anyString())).thenCallRealMethod();
    }

    @org.junit.jupiter.api.AfterEach
    void releaseDocumentChecks() {
        access.close();
    }

    @ParameterizedTest
    @CsvSource({"74, true", "HAR100, true", "74, false", "HAR100, false"})
    void shouldReturnValidDocumentsAndAnOmissionCount_whenARoutedDocumentIsUnavailable(String providerNo, boolean defaultQueue) {
        var query = new InboxManagerQuery();
        query.setView(InboxManager.DOCUMENTS);
        query.setPageSize(3);
        when(user.getLoggedInProviderNo()).thenReturn(providerNo);
        when(roles.getUserRoles(providerNo)).thenReturn(List.of());

        var link = new QueueDocumentLink();
        link.setDocId(52);
        link.setQueueId(defaultQueue ? Queue.DEFAULT_QUEUE_ID : 6);
        when(queues.findQueueLinksByDocumentIds(Set.of(52))).thenReturn(List.of(link));
        when(documents.isSentToProvider("52", providerNo)).thenReturn(true);
        try (var spring = mockStatic(SpringUtils.class);
             var labs = mockConstruction(CommonLabResultData.class);
             var hrm = mockConstruction(HRMResultsData.class, (reader, context) -> when(
                    reader.populateHRMdocumentsResultsData(user, providerNo, "N", null, null, true, 0, 3))
                    .thenReturn(List.of()))) {
            spring.when(() -> SpringUtils.getBean(InboxResultsDao.class)).thenReturn(inbox);
            spring.when(() -> SpringUtils.getBean(DocumentResultsDao.class)).thenReturn(documents);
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
            when(queues.findQueueLinksByDocumentIds(Set.of(53))).thenReturn(List.of());
            when(documents.isSentToProvider("53", providerNo)).thenReturn(false);

            var response = manager.getInboxResults(user, query);

            assertThat(response.getLabdocs()).containsExactly(document);
            assertThat(response.getOmittedDocumentRows()).isEqualTo(1);
            org.mockito.Mockito.verify(queues).findQueueLinksByDocumentIds(Set.of(52));
            org.mockito.Mockito.verify(queues).findQueueLinksByDocumentIds(Set.of(53));
            org.mockito.Mockito.verifyNoMoreInteractions(queues);
        }
    }

    @Test
    void shouldKeepLabAndDocument_whenBothHaveTheSameSegmentId() {
        var query = new InboxManagerQuery();
        query.setView(InboxManager.ALL);
        when(user.getLoggedInProviderNo()).thenReturn("74");
        when(roles.getUserRoles("74")).thenReturn(List.of());
        when(queues.findQueueLinksByDocumentIds(Set.of(42))).thenReturn(List.of());
        when(documents.isSentToProvider("42", "74")).thenReturn(true);

        try (var spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(InboxResultsDao.class)).thenReturn(inbox);
            spring.when(() -> SpringUtils.getBean(DocumentResultsDao.class)).thenReturn(documents);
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
        when(roles.getUserRoles("74")).thenReturn(List.of());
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
    void shouldSearchHospitalReportsInTheDatesAskedFor_onEveryPage() {
        var from = java.sql.Date.valueOf("2026-01-01");
        var to = java.sql.Date.valueOf("2026-12-31");
        when(user.getLoggedInProviderNo()).thenReturn("74");
        when(roles.getUserRoles("74")).thenReturn(List.of());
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
    void shouldHonorPriorityDenyAndActiveRoles_onNonDefaultDocumentQueues() {
        var query = new InboxManagerQuery();
        query.setView(InboxManager.DOCUMENTS);
        when(user.getLoggedInProviderNo()).thenReturn("74");
        var doctorRole = new io.github.carlos_emr.carlos.PMmodule.model.SecUserRole();
        doctorRole.setRoleName("doctor");
        doctorRole.setActive(true);
        var nullNameRole = new io.github.carlos_emr.carlos.PMmodule.model.SecUserRole();
        when(roles.getUserRoles("74")).thenReturn(List.of(doctorRole, nullNameRole));

        var linkAllowed = new QueueDocumentLink();
        linkAllowed.setDocId(60);
        linkAllowed.setQueueId(5);
        var linkDenied = new QueueDocumentLink();
        linkDenied.setDocId(61);
        linkDenied.setQueueId(6);
        var linkValidProviderAllowed = new QueueDocumentLink();
        linkValidProviderAllowed.setDocId(62);
        linkValidProviderAllowed.setQueueId(5);
        var linkUnassignedDenied = new QueueDocumentLink();
        linkUnassignedDenied.setDocId(63);
        linkUnassignedDenied.setQueueId(6);
        var linkDirectProviderInDeniedQueue = new QueueDocumentLink();
        linkDirectProviderInDeniedQueue.setDocId(64);
        linkDirectProviderInDeniedQueue.setQueueId(6);
        var linkDefaultUnassigned = new QueueDocumentLink();
        linkDefaultUnassigned.setDocId(65);
        linkDefaultUnassigned.setQueueId(io.github.carlos_emr.carlos.commn.model.Queue.DEFAULT_QUEUE_ID);
        when(queues.findQueueLinksByDocumentIds(Set.of(60, 61, 62, 63, 64, 65, 66, 67))).thenReturn(List.of(
                linkAllowed, linkDenied, linkValidProviderAllowed, linkUnassignedDenied,
                linkDirectProviderInDeniedQueue, linkDefaultUnassigned));
        when(documents.isSentToProvider(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.eq("74")))
                .thenAnswer(call -> List.of("64", "66").contains(call.getArgument(0)));

        var secObjPrivilegeDao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao.class);
        var allowRow = new io.github.carlos_emr.carlos.commn.model.SecObjPrivilege();
        allowRow.setId(new io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey("doctor", "_queue.5"));
        allowRow.setPrivilege("r");
        allowRow.setPriority(0);
        var denyRoleRow = new io.github.carlos_emr.carlos.commn.model.SecObjPrivilege();
        denyRoleRow.setId(new io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey("doctor", "_queue.6"));
        denyRoleRow.setPrivilege("x");
        denyRoleRow.setPriority(0);
        var denyProviderRow = new io.github.carlos_emr.carlos.commn.model.SecObjPrivilege();
        denyProviderRow.setId(new io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey("74", "_queue.6"));
        denyProviderRow.setPrivilege("o");
        denyProviderRow.setPriority(0);
        when(secObjPrivilegeDao.findByObjectNames(List.of("_queue.5"))).thenReturn(List.of(allowRow));
        when(secObjPrivilegeDao.findByObjectNames(List.of("_queue.6"))).thenReturn(List.of(denyRoleRow, denyProviderRow));

        try (var spring = mockStatic(SpringUtils.class);
             var labs = mockConstruction(CommonLabResultData.class);
             var hrm = mockConstruction(HRMResultsData.class, (reader, context) -> when(
                     reader.populateHRMdocumentsResultsData(user, "74", "N", null, null, true, 0, 20))
                     .thenReturn(List.of()))) {
            spring.when(() -> SpringUtils.getBean(InboxResultsDao.class)).thenReturn(inbox);
            spring.when(() -> SpringUtils.getBean(DocumentResultsDao.class)).thenReturn(documents);
            spring.when(() -> SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao.class))
                    .thenReturn(secObjPrivilegeDao);

            var doc60 = new LabResultData();
            doc60.setSegmentID("60");
            doc60.setAcknowledgedStatus("N");
            doc60.setLabPatientId("13");
            doc60.patientName = "Synthetic patient";
            doc60.labType = "DOC";
            var doc61 = new LabResultData();
            doc61.setSegmentID("61");
            doc61.setAcknowledgedStatus("N");
            doc61.setLabPatientId("14");
            doc61.patientName = "Synthetic patient 2";
            doc61.labType = "DOC";
            var doc62 = new LabResultData();
            doc62.setSegmentID("62");
            doc62.setAcknowledgedStatus("N");
            doc62.setLabPatientId("15");
            doc62.patientName = "Synthetic patient 3";
            doc62.labType = "DOC";
            var doc63 = new LabResultData();
            doc63.setSegmentID("63");
            doc63.setAcknowledgedStatus("N");
            doc63.setLabPatientId("16");
            doc63.patientName = "Synthetic patient 4";
            doc63.labType = "DOC";
            var doc64 = new LabResultData();
            doc64.setSegmentID("64");
            doc64.setAcknowledgedStatus("N");
            doc64.setLabPatientId("17");
            doc64.patientName = "Synthetic patient 5";
            doc64.labType = "DOC";
            var doc65 = new LabResultData();
            doc65.setSegmentID("65");
            doc65.setAcknowledgedStatus("N");
            doc65.setLabPatientId("18");
            doc65.patientName = "Synthetic patient 6";
            doc65.labType = "DOC";
            var doc66UnqueuedDirect = new LabResultData();
            doc66UnqueuedDirect.setSegmentID("66");
            doc66UnqueuedDirect.setAcknowledgedStatus("N");
            doc66UnqueuedDirect.setLabPatientId("19");
            doc66UnqueuedDirect.patientName = "Synthetic unqueued direct";
            doc66UnqueuedDirect.labType = "DOC";
            var doc67UnqueuedOtherProvider = new LabResultData();
            doc67UnqueuedOtherProvider.setSegmentID("67");
            doc67UnqueuedOtherProvider.setAcknowledgedStatus("N");
            doc67UnqueuedOtherProvider.setLabPatientId("20");
            doc67UnqueuedOtherProvider.patientName = "Synthetic unqueued other";
            doc67UnqueuedOtherProvider.labType = "DOC";
            when(inbox.readDocumentResults("74", null, null, null, null, "N", true, 0, 20,
                    false, null, null, null, null)).thenReturn(new InboxDocumentResults(
                    List.of(doc60, doc61, doc62, doc63, doc64, doc65,
                            doc66UnqueuedDirect, doc66UnqueuedDirect, doc67UnqueuedOtherProvider), 0));

            var response = manager.getInboxResults(user, query);

            assertThat(response.getLabdocs()).containsExactlyInAnyOrder(doc60, doc62, doc64, doc66UnqueuedDirect);
            // Queue privileges must be queried at most once per distinct queue ID across the inbox loop.
            org.mockito.Mockito.verify(secObjPrivilegeDao, org.mockito.Mockito.times(1))
                    .findByObjectNames(List.of("_queue.5"));
            org.mockito.Mockito.verify(secObjPrivilegeDao, org.mockito.Mockito.times(1))
                    .findByObjectNames(List.of("_queue.6"));
        }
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
        assertThat(InboxManagerImpl.visibleDocuments(0, 2, fetch, row -> row != rows.getFirst()).items())
                .containsExactly(rows.get(1), rows.get(2));
        assertThat(InboxManagerImpl.visibleDocuments(1, 2, fetch, row -> row != rows.getFirst()).items())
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

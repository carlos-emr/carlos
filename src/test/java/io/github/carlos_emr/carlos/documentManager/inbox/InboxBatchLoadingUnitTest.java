/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.documentManager.inbox;

import io.github.carlos_emr.carlos.lab.service.InboxReportAccessService;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultResponseDocDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDocsDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.inbox.InboxManagerQuery;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.InboxManager;
import io.github.carlos_emr.carlos.managers.InboxManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests verifying batched read-status, acknowledgement-count, queue-link, and HL7
 * patient-match preloading in inbox assembly paths.
 *
 * @since 2026-12-25
 */
@Tag("unit")
@Tag("lab")
@Isolated("Replaces cached static HL7 DAO during test execution")
@DisplayName("Inbox batch loading unit tests")
class InboxBatchLoadingUnitTest extends CarlosUnitTestBase {

    @BeforeEach
    void registerStaticInitializerBeans() {
        createAndRegisterMock(OscarLogDao.class);
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(ConsultDocsDao.class);
        createAndRegisterMock(ConsultResponseDocDao.class);
        createAndRegisterMock(Hl7TextInfoDao.class);
        createAndRegisterMock(EFormDocsDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.LabPatientPhysicianInfoDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.LabTestResultsDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.MdsMSHDao.class);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPreserveAcknowledgements_whenVersionBatchSucceedsOrNeedsRetry(boolean retry) {
        Hl7TextMessageDao messages = createAndRegisterMock(Hl7TextMessageDao.class);
        Hl7TextInfoDao infos = createAndRegisterMock(Hl7TextInfoDao.class);
        Hl7TextInfo previous = new Hl7TextInfo();
        previous.setLabNumber(100);
        previous.setHealthNumber("9999999999");
        previous.setObrDate("2026-12-01 10:00:00");
        Hl7TextInfo current = new Hl7TextInfo();
        current.setLabNumber(101);
        current.setHealthNumber("9999999999");
        current.setObrDate("2026-12-01 10:00:00");
        List<Object[]> candidates = List.of(new Object[]{previous, current}, new Object[]{current, current});
        if (retry) {
            when(messages.findTypesByIds(anyCollection())).thenThrow(new IllegalStateException("batch unavailable"));
            when(messages.findVersionSourceById(101)).thenReturn(new Hl7TextMessageDao.VersionSource("MDS", null));
            when(messages.findVersionSourceById(102)).thenReturn(new Hl7TextMessageDao.VersionSource("CML", null));
            when(infos.findByLabIdViaMagic(101)).thenReturn(candidates);
        } else {
            when(messages.findTypesByIds(anyCollection())).thenReturn(Map.of(101, "MDS", 102, "CML"));
            when(infos.findVersionCandidatesByLabIds(anyCollection())).thenReturn(List.of(
                    new Hl7TextInfoDao.VersionCandidate(100, previous.getObrDate(), 1L, previous.getHealthNumber(), null),
                    new Hl7TextInfoDao.VersionCandidate(101, current.getObrDate(), 1L, current.getHealthNumber(), null)));
        }
        // The CML index has a candidate, but its stored source is unavailable.
        Hl7TextInfo cml = new Hl7TextInfo();
        cml.setLabNumber(102);
        cml.setObrDate("2026-12-01 10:00:00");
        when(infos.findByLabIdViaMagic(102)).thenReturn(List.<Object[]>of(new Object[]{cml, cml}));
        OscarLogDao logDao = createAndRegisterMock(OscarLogDao.class);
        SystemPreferencesDao prefDao = createAndRegisterMock(SystemPreferencesDao.class);
        ProviderLabRoutingDao routingDao = createAndRegisterMock(ProviderLabRoutingDao.class);
        PatientLabRoutingDao patientRoutingDao = createAndRegisterMock(PatientLabRoutingDao.class);
        HRMDocumentToProviderDao hrmDao = createAndRegisterMock(HRMDocumentToProviderDao.class);

        when(logDao.findReadContentIds(eq("999998"), eq("lab"), anyCollection())).thenReturn(Set.of("101"));
        when(logDao.findReadContentIds(eq("999998"), eq("document"), anyCollection())).thenReturn(Set.of());
        when(logDao.findReadContentIds(eq("999998"), eq("hrm"), anyCollection())).thenReturn(Set.of("301"));

        when(hrmDao.countSignedByHrmDocumentIds(anyCollection())).thenReturn(Map.of(301, 2));
        when(routingDao.countByLabNosAndTypeAndStatus(anyCollection(), eq(LabResultData.DOCUMENT), eq("A")))
                .thenReturn(Map.of(201, 1));
        when(routingDao.countByLabNosAndTypeAndStatus(anyCollection(), eq(LabResultData.HL7TEXT), eq("A")))
                .thenReturn(Map.of(101, 1, 100, 3));

        LabResultData hl7 = new LabResultData(LabResultData.HL7TEXT);
        hl7.labType = LabResultData.HL7TEXT;
        hl7.setSegmentID("101");
        hl7.isMatchedToPatient = Boolean.TRUE;

        LabResultData cmlBroken = new LabResultData(LabResultData.HL7TEXT);
        cmlBroken.labType = LabResultData.HL7TEXT;
        cmlBroken.setSegmentID("102");
        cmlBroken.isMatchedToPatient = Boolean.TRUE;

        LabResultData doc = new LabResultData(LabResultData.DOCUMENT);
        doc.labType = LabResultData.DOCUMENT;
        doc.setSegmentID("201");
        doc.isMatchedToPatient = Boolean.TRUE;

        LabResultData hrm = new LabResultData(LabResultData.HRM);
        hrm.labType = LabResultData.HRM;
        hrm.setSegmentID("301");
        hrm.isMatchedToPatient = Boolean.TRUE;

        InboxViewModelAssembler assembler = new InboxViewModelAssembler(
                logDao, prefDao, patientRoutingDao, hrmDao, routingDao);
        MockHttpServletRequest request = new MockHttpServletRequest();

        InboxPageViewModel vm = assembler.buildPageViewModel(
                request, List.of(hl7, cmlBroken, doc, hrm), 0, 20, "999998", "999998", "N", false, false);

        assertThat(vm.rows()).hasSize(4);
        assertThat(vm.rows().get(0).unreadMarker()).isEmpty();
        assertThat(vm.rows().get(0).ackCount()).isEqualTo(1);
        assertThat(vm.rows().get(0).multipleAckCount()).isEqualTo(4);
        assertThat(vm.rows().get(0).multipleAckCountUnavailable()).isFalse();

        assertThat(vm.rows().get(1).unreadMarker()).isEqualTo("*");
        assertThat(vm.rows().get(1).ackCount()).isZero();
        assertThat(vm.rows().get(1).multipleAckCount()).isEqualTo(-1);
        assertThat(vm.rows().get(1).multipleAckCountUnavailable()).isTrue();

        assertThat(vm.rows().get(2).unreadMarker()).isEqualTo("*");
        assertThat(vm.rows().get(2).ackCount()).isEqualTo(1);
        assertThat(vm.rows().get(2).multipleAckCount()).isEqualTo(-1);

        assertThat(vm.rows().get(3).unreadMarker()).isEmpty();
        assertThat(vm.rows().get(3).ackCount()).isEqualTo(2);
        assertThat(vm.rows().get(3).multipleAckCount()).isEqualTo(-1);

        verify(logDao, never()).hasRead(anyString(), anyString(), anyString());
        verify(routingDao, never()).findByStatusANDLabNoType(any(), anyString(), anyString());
        verify(hrmDao, never()).findSignedByHrmDocumentId(any());
        verify(messages).findTypesByIds(Set.of(101, 102));
        verify(messages).find(102);
        if (retry) {
            verify(messages).findVersionSourceById(101);
            verify(messages).findVersionSourceById(102);
        } else {
            verify(infos).findVersionCandidatesByLabIds(Set.of(101));
            verify(messages, never()).findVersionSourceById(any());
        }
    }

    @Test
    void shouldIsolateUnreadMarkerFailures_whenOneContentBatchFails() {
        OscarLogDao logDao = createAndRegisterMock(OscarLogDao.class);
        SystemPreferencesDao prefDao = createAndRegisterMock(SystemPreferencesDao.class);

        when(logDao.findReadContentIds(eq("999998"), eq("lab"), anyCollection()))
                .thenThrow(new RuntimeException("log unavailable"));
        when(logDao.findReadContentIds(eq("999998"), eq("document"), anyCollection()))
                .thenReturn(Set.of());

        when(logDao.hasRead("999998", "lab", "101")).thenThrow(new RuntimeException("row unavailable"));
        when(logDao.hasRead("999998", "lab", "102")).thenReturn(false);

        LabResultData hl7 = new LabResultData(LabResultData.HL7TEXT);
        hl7.labType = LabResultData.HL7TEXT;
        hl7.setSegmentID("101");
        hl7.isMatchedToPatient = Boolean.TRUE;
        hl7.setAckCount(0);
        hl7.setMultipleAckCount(-1);

        LabResultData otherLab = new LabResultData(LabResultData.HL7TEXT);
        otherLab.labType = LabResultData.HL7TEXT;
        otherLab.setSegmentID("102");
        otherLab.isMatchedToPatient = Boolean.TRUE;
        otherLab.setAckCount(0);
        otherLab.setMultipleAckCount(-1);

        LabResultData doc = new LabResultData(LabResultData.DOCUMENT);
        doc.labType = LabResultData.DOCUMENT;
        doc.setSegmentID("201");
        doc.isMatchedToPatient = Boolean.TRUE;
        doc.setAckCount(0);
        doc.setMultipleAckCount(-1);

        InboxViewModelAssembler assembler = new InboxViewModelAssembler(logDao, prefDao);
        InboxPageViewModel vm;
        try (LogCapture log = LogCapture.forLogger(InboxViewModelAssembler.class)) {
            vm = assembler.buildPageViewModel(new MockHttpServletRequest(), List.of(hl7, otherLab, doc),
                    0, 20, "999998", "999998", "N", false, false);
            assertThat(log.messages()).anyMatch(message -> message.contains("Unable to preload inbox read status"))
                    .anyMatch(message -> message.contains("Unable to read inbox item status"))
                    .noneMatch(message -> message.contains("row unavailable"));
        }

        assertThat(vm.rows().get(0).unreadMarker()).isEmpty();
        assertThat(vm.rows().get(1).unreadMarker()).isEqualTo("*");
        assertThat(vm.rows().get(2).unreadMarker()).isEqualTo("*");
        verify(logDao, never()).hasRead("999998", "document", "201");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldKeepHubReadStatusSeparateByTypeAndRetryOnlyTheFailedBatch(boolean retrySucceeds) {
        OscarLogDao logs = createAndRegisterMock(OscarLogDao.class);
        LabResultData lab = new LabResultData(LabResultData.HL7TEXT);
        LabResultData doc = new LabResultData(LabResultData.DOCUMENT);
        LabResultData hrm = new LabResultData(LabResultData.HRM);
        doc.labType = LabResultData.DOCUMENT;
        for (var item : List.of(lab, doc, hrm)) item.setSegmentID("10");
        when(logs.findReadContentIds("74", "lab", Set.of("10"))).thenReturn(Set.of("10"));
        when(logs.findReadContentIds("74", "document", Set.of("10"))).thenReturn(Set.of());
        when(logs.findReadContentIds("74", "hrm", Set.of("10"))).thenThrow(new IllegalStateException());
        if (retrySucceeds) {
            when(logs.hasRead("74", "hrm", "10")).thenReturn(true);
        } else {
            when(logs.hasRead("74", "hrm", "10")).thenThrow(new IllegalStateException());
        }

        var assembler = new InboxViewModelAssembler(logs, null);
        assertThat(assembler.unreadMarkers(List.of(lab, doc, hrm, lab), "74"))
                .containsExactly("", "*", retrySucceeds ? "" : "*", "");
        verify(logs).findReadContentIds("74", "lab", Set.of("10"));
        verify(logs).findReadContentIds("74", "document", Set.of("10"));
        verify(logs).findReadContentIds("74", "hrm", Set.of("10"));
        verify(logs).hasRead("74", "hrm", "10");
        org.mockito.Mockito.verifyNoMoreInteractions(logs);
    }

    @Test
    void shouldPreserveHubPositionsWhenSomeIdsAreMissingAndAvoidQueryingWithoutAnIdentity() {
        var logs = createAndRegisterMock(OscarLogDao.class);
        var missing = new LabResultData(LabResultData.MDS);
        var valid = new LabResultData(LabResultData.HRM);
        valid.setSegmentID("24");
        var assembler = new InboxViewModelAssembler(logs, null);
        assertThat(assembler.unreadMarkers(null, "74")).isEmpty();
        assertThat(assembler.unreadMarkers(List.of(), "74")).isEmpty();
        assertThat(assembler.unreadMarkers(List.of(missing), "74")).containsExactly("*");
        assertThat(assembler.unreadMarkers(List.of(valid), " ")).containsExactly("*");
        assertThat(assembler.unreadMarkers(List.of(valid), null)).containsExactly("*");
        verifyNoInteractions(logs);
        when(logs.findReadContentIds("74", "hrm", Set.of("24"))).thenReturn(Set.of("24"));
        assertThat(assembler.unreadMarkers(java.util.Arrays.asList(missing, null, valid), "74"))
                .containsExactly("*", "*", "");
        verify(logs).findReadContentIds("74", "hrm", Set.of("24"));
    }

    @Test
    void shouldKeepTheRowAndUseDisplayDefaultsIfIndividualFlagAndCountLookupsFail() {
        var assembler = new InboxViewModelAssembler();
        var item = mock(LabResultData.class);
        when(item.isMatchedToPatient()).thenThrow(new IllegalStateException("match unavailable"));
        when(item.getAckCount()).thenThrow(new IllegalStateException("acknowledgements unavailable"));
        when(item.getMultipleAckCount()).thenThrow(new IllegalStateException("versions unavailable"));
        when(item.getDuplicateLabIds()).thenReturn(new java.util.ArrayList<>(java.util.Arrays.asList(2, null, 3)));
        var row = assembler.toRowViewModel(item, "74", null);
        assertThat(row.matchedToPatient()).isFalse();
        assertThat(row.ackCount()).isZero();
        assertThat(row.multipleAckCount()).isEqualTo(-1);
        assertThat(row.duplicateLabIdsCsv()).isEqualTo("2,3");
        assertThat(row.unreadMarker()).isEmpty();
        assertThat(row.itemKind()).isEqualTo(InboxPageRowViewModel.ItemKind.BC_LAB);
    }

    @Test
    void shouldDeferCountsOnMalformedIdsUnavailableBatchesAndInconsistentHistories() {
        var routes = createAndRegisterMock(ProviderLabRoutingDao.class);
        var items = new java.util.ArrayList<LabResultData>();
        for (String id : java.util.Arrays.asList(null, "", "invalid", "1", "2", "3", "4")) {
            var item = new LabResultData(LabResultData.MDS);
            item.setSegmentID(id);
            items.add(item);
        }
        when(routes.countByLabNosAndTypeAndStatus(Set.of(1, 2, 3, 4), "MDS", "A"))
                .thenThrow(new IllegalStateException("offline"));
        try (var labs = mockConstruction(CommonLabResultData.class, (reader, context) -> {
            when(reader.getMatchingLabs("1", "MDS")).thenReturn("1");
            when(reader.getMatchingLabs("2", "MDS")).thenReturn("2,invalid");
            when(reader.getMatchingLabs("3", "MDS")).thenThrow(new IllegalStateException("offline"));
        })) {
            var assembler = new InboxViewModelAssembler(null, null, null, null, routes);
            assembler.preloadListFlags(items);
            assertThat(items).noneMatch(LabResultData::hasPreloadedAckCount);
            assertThat(items.get(3).hasPreloadedMultipleAckCount()).isTrue();
            assertThat(items.get(3).getMultipleAckCount()).isEqualTo(-1);
            assertThat(items.get(4).hasPreloadedMultipleAckCount()).isFalse();
            assertThat(items.get(5).hasPreloadedMultipleAckCount()).isFalse();
            assertThat(items.get(6).hasPreloadedMultipleAckCount()).isFalse();
            verify(routes).countByLabNosAndTypeAndStatus(Set.of(1, 2, 3, 4), "MDS", "A");
            assembler.preloadListFlags(items.subList(0, 3));
            org.mockito.Mockito.verifyNoMoreInteractions(routes);
        }
    }

    @Test
    void shouldSkipQueueDocumentLinkQueries_whenInboxViewIsLabsOrAbnormal() {
        var access = mock(InboxReportAccessService.class);
        InboxResultsDao inboxResultsDao = createAndRegisterMock(InboxResultsDao.class);
        InboxManagerImpl manager = new InboxManagerImpl();
        ReflectionTestUtils.setField(manager, "reportAccess", access);
        ReflectionTestUtils.setField(manager, "inboxResultsDao", inboxResultsDao);

        LoggedInInfo info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("999998");

        for (String view : List.of(InboxManager.LABS, InboxManager.ABNORMAL)) {
            InboxManagerQuery query = new InboxManagerQuery();
            query.setView(view);
            query.setPage(0);
            query.setPageSize(20);
            try (MockedConstruction<CommonLabResultData> labs = mockConstruction(CommonLabResultData.class,
                         (reader, ctx) -> when(reader.populateLabResultsData(any(), anyString(), any(), any(), any(),
                                 any(), anyString(), any(), eq(true), eq(0), eq(20), eq(false), any()))
                                 .thenReturn(new java.util.ArrayList<>()));
                 MockedConstruction<HRMResultsData> hrm = mockConstruction(HRMResultsData.class,
                         (reader, ctx) -> when(reader.populateHRMdocumentsResultsData(any(), anyString(), anyString(),
                                 any(), any(), eq(true), eq(0), eq(20))).thenReturn(List.of()))) {
                manager.getInboxResults(info, query);
            }
        }

        verifyNoInteractions(access);
        verifyNoInteractions(inboxResultsDao);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldDeferPatientMatchesUntilDisplay_andRetryFailedBatchesPerReport(boolean retry) {
        Hl7TextInfoDao infoDao = createAndRegisterMock(Hl7TextInfoDao.class);
        PatientLabRoutingDao patientRoutingDao = createAndRegisterMock(PatientLabRoutingDao.class);

        Object originalInfoDao = ReflectionTestUtils.getField(Hl7textResultsData.class, "hl7TxtInfoDao");
        try {
            ReflectionTestUtils.setField(Hl7textResultsData.class, "hl7TxtInfoDao", infoDao);
            Object[] rowMatched = new Object[]{
                    "CBC", 501, "F", "1234567890", "N", "2026-12-01 10:00:00", "R",
                    "Dr. Ordering", "CHEM", "FAKE-Last", "FAKE-First", "F", "ACC-1", 1, "N"};
            Object[] rowUnmatched = new Object[]{
                    "BMP", 502, "M", "", "A", "2026-12-02 10:00:00", "S",
                    "Dr. Ordering", "CHEM", "FAKE-Unmatched", "FAKE-Two", "F", "ACC-2", 1, "N"};
            Object[] rowZeroDemo = new Object[]{
                    "LIPID", 503, "M", "", "N", "2026-12-03 10:00:00", "R",
                    "Dr. Ordering", "CHEM", "FAKE-Zero", "FAKE-Three", "F", "ACC-3", 1, "N"};
            when(infoDao.findLabAndDocsViaMagic(anyString(), any(), anyString(), anyString(), anyString(),
                    anyString(), eq(true), eq(0), eq(20), eq(true), any(), eq(true), eq(false), any(), any(), any()))
                    .thenReturn(List.of(rowMatched, rowUnmatched, rowZeroDemo));
            var lookup = when(patientRoutingDao.findFirstDemographicNosByLabTypeAndLabNos(
                    eq(LabResultData.HL7TEXT), anyCollection()));
            if (retry) {
                lookup.thenThrow(new IllegalStateException("batch unavailable"));
                when(patientRoutingDao.findDemographics(LabResultData.HL7TEXT, 501))
                        .thenReturn(new PatientLabRouting(501, LabResultData.HL7TEXT, 4242));
                when(patientRoutingDao.findDemographics(LabResultData.HL7TEXT, 503))
                        .thenReturn(new PatientLabRouting(503, LabResultData.HL7TEXT, 0));
            } else {
                lookup.thenReturn(Map.of(501, 4242, 503, 0));
            }

            List<LabResultData> results = Hl7textResultsData.populateHl7ResultsData(
                    "999998", null, "", "", "", "N", true, 0, 20, true, null, null, null, null);

            assertThat(results).hasSize(3);
            // The REST inbox consumes the raw page without needing display flags.
            verifyNoInteractions(patientRoutingDao);
            LabResultData preloaded = new LabResultData(LabResultData.HL7TEXT);
            preloaded.setSegmentID("504");
            preloaded.isMatchedToPatient = true;
            results.add(preloaded);
            for (LabResultData result : results) {
                result.setAckCount(0);
                result.setMultipleAckCount(-1);
            }
            var page = new InboxViewModelAssembler(null, null, patientRoutingDao, null, null).buildPageViewModel(
                    null, results, 0, 20, "999998", "999998", "N", false, false);
            assertThat(page.rows()).extracting(InboxPageRowViewModel::matchedToPatient)
                    .containsExactly(true, false, false, true);
            verify(patientRoutingDao).findFirstDemographicNosByLabTypeAndLabNos(
                    eq(LabResultData.HL7TEXT), eq(Set.of(501, 502, 503)));
            verify(patientRoutingDao, org.mockito.Mockito.times(retry ? 3 : 0)).findDemographics(anyString(), any());
        } finally {
            ReflectionTestUtils.setField(Hl7textResultsData.class, "hl7TxtInfoDao", originalInfoDao);
        }
    }
}

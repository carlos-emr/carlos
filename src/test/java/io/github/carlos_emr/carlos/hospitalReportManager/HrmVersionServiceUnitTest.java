/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.*;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class HrmVersionServiceUnitTest extends CarlosUnitTestBase {
    @Test void shouldOrderHistoryAndShowUnknownDates_withoutChangingTheInput() {
        HRMDocument first = new HRMDocument(); org.springframework.test.util.ReflectionTestUtils.setField(first, "id", 1); first.setReportDate(new Date(1000));
        HRMDocument second = new HRMDocument(); org.springframework.test.util.ReflectionTestUtils.setField(second, "id", 2); second.setReportDate(new Date(1000));
        HRMDocument unknown = new HRMDocument(); org.springframework.test.util.ReflectionTestUtils.setField(unknown, "id", 3);
        List<HRMDocument> input = List.of(first, unknown, second);
        Map<HRMDocument, HRMReport> unreadable = new LinkedHashMap<>();
        input.forEach(document -> unreadable.put(document, null));
        var rows = HrmVersionService.format(unreadable, Locale.ENGLISH);
        assertThat(rows).extracting(HrmVersionService.Version::id).containsExactly(2, 1, 3);
        assertThat(rows.getLast().label()).contains("Unknown date");
        assertThat(unreadable.keySet()).containsExactly(first, unknown, second);
    }
    @Test void shouldMarkMissingAndMalformedIdsIncomplete_withoutRenderingUnverifiedIds() {
        var docs = mock(HRMDocumentDao.class); var links = mock(HRMDocumentToDemographicDao.class);
        var security = mock(SecurityInfoManager.class); var info = mock(LoggedInInfo.class);
        when(security.hasPrivilege(info, "_hrm", "r", (String) null)).thenReturn(true);
        HRMDocument shown = new HRMDocument(); org.springframework.test.util.ReflectionTestUtils.setField(shown, "id", 1);
        authorizeDisplayedPatient(links, security, info);
        var service = new HrmVersionService(docs, links, security);
        var result = service.history(info, shown, mock(HRMReport.class), "2,bad,-3,2", Locale.ENGLISH);
        assertThat(result.incomplete()).isTrue(); assertThat(result.versions()).isEmpty();
        verify(docs, times(1)).find(2);
    }
    @Test void shouldPropagateQueryFailure_insteadOfClaimingEmptyHistory() {
        var docs = mock(HRMDocumentDao.class); var links = mock(HRMDocumentToDemographicDao.class);
        var security = mock(SecurityInfoManager.class); var info = mock(LoggedInInfo.class);
        when(security.hasPrivilege(info, "_hrm", "r", (String) null)).thenReturn(true);
        when(docs.find(2)).thenThrow(new IllegalStateException("synthetic query failure"));
        HRMDocument shown = new HRMDocument(); org.springframework.test.util.ReflectionTestUtils.setField(shown, "id", 1);
        authorizeDisplayedPatient(links, security, info);
        var service = new HrmVersionService(docs, links, security);
        assertThatThrownBy(() -> service.history(info, shown, mock(HRMReport.class), "2", Locale.ENGLISH))
                .isInstanceOf(IllegalStateException.class).hasMessage("synthetic query failure");
    }

    @Test void shouldRenderOnlySameGroupAndPatientHistory_withNullDatesAndStableTies() {
        var docs = mock(HRMDocumentDao.class); var links = mock(HRMDocumentToDemographicDao.class);
        var security = mock(SecurityInfoManager.class); var info = mock(LoggedInInfo.class);
        when(security.hasPrivilege(info, "_hrm", "r", (String) null)).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(info, 5)).thenReturn(true);
        when(security.hasPrivilege(info, "_demographic", "r", "5")).thenReturn(true);
        when(security.hasPrivilege(info, "_hrm", "r", "5")).thenReturn(true);
        HRMDocument shown = document(1), old = document(2), tied = document(3), foreign = document(4), otherGroup = document(6);
        var patient = new io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic(); patient.setDemographicNo(5);
        var another = new io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic(); another.setDemographicNo(9);
        for (var row : List.of(shown, old, tied, otherGroup)) when(links.findByHrmDocumentId(row.getId())).thenReturn(List.of(patient));
        when(links.findByHrmDocumentId(4)).thenReturn(List.of(another));
        for (var row : List.of(old, tied, foreign, otherGroup)) when(docs.find(row.getId().intValue())).thenReturn(row);
        HRMReport group = mock(HRMReport.class), different = mock(HRMReport.class);
        when(group.getSendingFacilityId()).thenReturn("DEMO"); when(group.getSendingFacilityReportNo()).thenReturn("same-report");
        when(group.getDeliverToUserId()).thenReturn("7"); when(different.getSendingFacilityId()).thenReturn("OTHER");
        try (var parser = mockStatic(HRMReportParser.class)) {
            parser.when(() -> HRMReportParser.parseReport(info, "2.xml")).thenReturn(group);
            parser.when(() -> HRMReportParser.parseReport(info, "3.xml")).thenReturn(group);
            parser.when(() -> HRMReportParser.parseReport(info, "6.xml")).thenReturn(different);
            var result = new HrmVersionService(docs, links, security).history(info, shown, group, "2,4,6,3,2,bad,99", Locale.ENGLISH);
            assertThat(result.versions()).extracting(HrmVersionService.Version::id).containsExactly(3, 2);
            assertThat(result.versions()).allSatisfy(v -> assertThat(v.label()).contains("Unknown date"));
            assertThat(result.incomplete()).isTrue();
            parser.verify(() -> HRMReportParser.parseReport(info, "4.xml"), never());
        }
    }
    @Test void shouldOfferAnEarlierVersion_whenItWasStoredFromAnotherRecipientsCopy() {
        var docs = mock(HRMDocumentDao.class); var links = mock(HRMDocumentToDemographicDao.class);
        var security = mock(SecurityInfoManager.class); var info = mock(LoggedInInfo.class);
        when(security.hasPrivilege(info, "_hrm", "r", (String) null)).thenReturn(true);
        authorizeDisplayedPatient(links, security, info);
        var patient = new io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic();
        patient.setDemographicNo(5);
        HRMDocument shown = document(1), original = document(2), unlinked = document(3);
        shown.setParentReport(2);
        for (var row : List.of(original, unlinked)) {
            when(links.findByHrmDocumentId(row.getId())).thenReturn(List.of(patient));
            when(docs.find(row.getId().intValue())).thenReturn(row);
        }
        HRMReport cancellation = version("1002", "8"), first = version("1001", "7");
        try (var parser = mockStatic(HRMReportParser.class)) {
            parser.when(() -> HRMReportParser.parseReport(info, "2.xml")).thenReturn(first);
            parser.when(() -> HRMReportParser.parseReport(info, "3.xml")).thenReturn(first);
            var service = new HrmVersionService(docs, links, security);
            var result = service.history(info, shown, cancellation, "2", Locale.ENGLISH);
            assertThat(result.versions()).extracting(HrmVersionService.Version::id).containsExactly(2);
            assertThat(result.incomplete()).isFalse();
            result = service.history(info, shown, cancellation, "3", Locale.ENGLISH);
            assertThat(result.versions()).isEmpty();
            assertThat(result.incomplete()).isTrue();
        }
    }
    private HRMDocument document(int id) {
        var row = new HRMDocument(); org.springframework.test.util.ReflectionTestUtils.setField(row, "id", id);
        row.setReportFile(id + ".xml"); return row;
    }

    @Test void shouldKeepDistinctSourceFieldsAndPatientSets_inVersionIdentity() {
        var first = mock(HRMReport.class);
        var second = mock(HRMReport.class);
        when(first.getSendingFacilityId()).thenReturn("MAIN:EAST");
        when(first.getSendingFacilityReportNo()).thenReturn("5");
        when(first.getDeliverToUserId()).thenReturn("7");
        when(second.getSendingFacilityId()).thenReturn("MAIN");
        when(second.getSendingFacilityReportNo()).thenReturn("EAST:5");
        when(second.getDeliverToUserId()).thenReturn("7");
        var known = HrmVersionService.ReportGroup.of(first, Set.of(3), 10);
        assertThat(HrmVersionService.ReportGroup.of(second, Set.of(3), 20)).isNotEqualTo(known);
        assertThat(HrmVersionService.ReportGroup.of(first, Set.of(3, 4), 20)).isNotEqualTo(known);
        assertThat(HrmVersionService.ReportGroup.of(first, Set.of(3), 20)).isEqualTo(known);
        when(first.getDeliverToUserId()).thenReturn("");
        assertThat(HrmVersionService.ReportGroup.of(first, Set.of(3), 10))
                .isNotEqualTo(HrmVersionService.ReportGroup.of(first, Set.of(3), 20));
    }

    @Test void shouldWithholdHistory_whenTheProviderCannotReadOneLinkedPatientsHrm() {
        var docs = mock(HRMDocumentDao.class);
        var links = mock(HRMDocumentToDemographicDao.class);
        var security = mock(SecurityInfoManager.class);
        var info = mock(LoggedInInfo.class);
        when(security.hasPrivilege(info, "_hrm", "r", (String) null)).thenReturn(true);
        authorizeDisplayedPatient(links, security, info);
        when(security.hasPrivilege(info, "_hrm", "r", "5")).thenReturn(false);
        var result = new HrmVersionService(docs, links, security)
                .history(info, document(1), mock(HRMReport.class), "2", Locale.ENGLISH);
        assertThat(result.incomplete()).isTrue();
        assertThat(result.versions()).isEmpty();
        verifyNoInteractions(docs);
    }

    private static void authorizeDisplayedPatient(HRMDocumentToDemographicDao links,
            SecurityInfoManager security, LoggedInInfo info) {
        var patient = new io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic();
        patient.setDemographicNo(5);
        when(links.findByHrmDocumentId(1)).thenReturn(List.of(patient));
        when(security.isAllowedAccessToPatientRecord(info, 5)).thenReturn(true);
        when(security.hasPrivilege(info, "_demographic", "r", "5")).thenReturn(true);
        when(security.hasPrivilege(info, "_hrm", "r", "5")).thenReturn(true);
    }

    @Test void shouldSkipDeletedVersions_andRefuseHistoryWithoutAPatient() {
        var docs = mock(HRMDocumentDao.class); var links = mock(HRMDocumentToDemographicDao.class);
        var security = mock(SecurityInfoManager.class); var info = mock(LoggedInInfo.class);
        when(security.hasPrivilege(info, "_hrm", "r", (String) null)).thenReturn(true);
        var service = new HrmVersionService(docs, links, security);
        assertThat(service.history(info, document(1), mock(HRMReport.class), "2", Locale.ENGLISH).incomplete())
                .isTrue();
        verifyNoInteractions(docs);
    }
    @Test void shouldReplaceEveryOlderVersionByTheNewest_forAnInboxView() {
        var docs = mock(HRMDocumentDao.class);
        // Version 12 was stored after version 11 although the hospital sent it earlier. Report 14 is
        // filed to another patient, report 15 went to another recipient and report 16 cannot be read.
        when(docs.findVersionCandidates("7", 0)).thenReturn(List.of(candidate(10, 5), candidate(11, 5), candidate(12, 5),
                candidate(14, 9), candidate(15, 5), candidate(16, 5)));
        var service = new HrmVersionService(docs, mock(HRMDocumentToDemographicDao.class), mock(SecurityInfoManager.class));
        HRMReport first = version("1001", "7"), third = version("1003", "7"), second = version("1002", "7");
        HRMReport otherPatient = version("1009", "7"), otherRecipient = version("1009", "8");
        try (var parser = mockStatic(HRMReportParser.class)) {
            parser.when(() -> HRMReportParser.parseReport(null, "10.xml")).thenReturn(first);
            parser.when(() -> HRMReportParser.parseReport(null, "11.xml")).thenReturn(third);
            parser.when(() -> HRMReportParser.parseReport(null, "12.xml")).thenReturn(second);
            parser.when(() -> HRMReportParser.parseReport(null, "14.xml")).thenReturn(otherPatient);
            parser.when(() -> HRMReportParser.parseReport(null, "15.xml")).thenReturn(otherRecipient);

            var versions = service.inboxVersions("7", 0);

            assertThat(versions.superseded()).containsExactlyInAnyOrder(10, 12);
            assertThat(versions.earlierVersionsOf(11)).containsExactly(12, 10);
            assertThat(versions.earlierVersionsOf(16)).isEmpty();
            service.inboxVersions("7", 0);
            parser.verify(() -> HRMReportParser.parseReport(null, "11.xml"), times(1));
            parser.verify(() -> HRMReportParser.parseReport(null, "16.xml"), times(2));
        }
    }

    /** The versions are given in the order they were stored: process date, message date and status of each. */
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            no dates, the cancellation arrived last        | - - S, - - C                                       | 2 1
            no dates, sent again after the cancellation    | - - S, - - C, - - S                                | 3 2 1
            same message date, the process date decides    | 20261203080000001 9 C, 20261203080000000 9 S       | 1 2
            same message date, no process date             | - 9 S, - 9 C                                       | 2 1
            the cancellation has no message date           | 20261202080000000 9 S, 20261203080000000 - C       | 2 1
            the original has no message date               | 20261202080000000 - S, 20261203080000000 9 C       | 2 1
            the original came later and has no date        | 20261203080000000 9 C, 20261202080000000 - S       | 1 2
            the message date goes before the process date  | 20261202080000000 9 S, 20261203080000000 8 C       | 1 2
            one without a date between two sent in reverse | 20261201080000000 9 S, 20261202080000000 - C, 20261203080000000 8 S | 2 1 3
            """)
    void shouldPutTheNewestVersionFirst_whenAMessageDateIsMissingOrShared(String name, String stored, String newestFirst) {
        var reports = new ArrayList<HRMDocument>();
        try (var parser = mockStatic(HRMReportParser.class)) {
            for (String version : stored.split(", ")) {
                String[] parts = version.replace("-", "").split(" ", -1);
                HRMDocument document = document(reports.size() + 1);
                HRMReport report = mock(HRMReport.class);
                when(report.getMessageUniqueId()).thenReturn(parts[0] + "^FAKE^FAKE^MR^1^" + parts[1] + "^P");
                when(report.getResultStatus()).thenReturn(parts[2]);
                parser.when(() -> HRMReportParser.parseReport(null, document.getReportFile())).thenReturn(report);
                reports.add(document);
            }
            HRMDocument damaged = document(9);
            reports.addFirst(damaged);
            var service = new HrmVersionService(mock(HRMDocumentDao.class), mock(HRMDocumentToDemographicDao.class),
                    mock(SecurityInfoManager.class));

            assertThat(service.newestFirst(reports)).extracting(report -> String.valueOf(report.getId()))
                    .as("the file of 9 cannot be read").containsExactly((newestFirst + " 9").split(" "));
        }
    }

    @Test void shouldGroupLinkedVersions_forDifferentRecipientsOfTheSamePatient() {
        var docs = mock(HRMDocumentDao.class);
        // 21 to 23 are linked to 20. 23 was corrected to another patient. 24 came without a link, but its file
        // names the same report and recipient as 22. 25 names a recipient of its own and has no link.
        when(docs.findVersionCandidates(null, null)).thenReturn(List.of(candidate(20, 5), candidate(24, 5),
                candidate(21, 5, 20), candidate(22, 5, 20), candidate(23, 9, 20), candidate(25, 5)));
        var service = new HrmVersionService(docs, mock(HRMDocumentToDemographicDao.class), mock(SecurityInfoManager.class));
        Map<Integer, HRMReport> files = Map.of(20, version("1001", "7"), 21, version("1002", "8"), 22, version("1004", "9"),
                23, version("1009", "7"), 24, version("1003", "9"), 25, version("1008", "6"));
        try (var parser = mockStatic(HRMReportParser.class)) {
            files.forEach((id, file) -> parser.when(() -> HRMReportParser.parseReport(null, id + ".xml")).thenReturn(file));

            var versions = service.inboxVersions(null, null);

            assertThat(versions.earlierByNewest()).containsExactly(Map.entry(22, List.of(24, 21, 20)));
        }
    }

    /**
     * All five carry one report number. A user marked 31 as a report of its own: 33 corrects it, and 30 is the
     * report that it was taken for, with its correction 32. 34 belongs to another patient.
     */
    @Test void shouldKeepAnIndependentReportApart_withItsOwnCorrections() {
        var docs = mock(HRMDocumentDao.class);
        var links = mock(HRMDocumentToDemographicDao.class);
        var security = mock(SecurityInfoManager.class);
        var info = mock(LoggedInInfo.class);
        when(security.hasPrivilege(info, "_hrm", "r", (String) null)).thenReturn(true);
        authorizeDisplayedPatient(links, security, info);
        when(docs.findVersionCandidates(null, null)).thenReturn(List.of(candidate(30, 5), candidate(32, 5, 30),
                independent(31, 5, 31), independent(33, 5, 31), independent(34, 9, 31)));
        var patient = new io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic();
        patient.setDemographicNo(5);
        for (int id : new int[] {30, 31, 32, 33}) {
            HRMDocument stored = document(id);
            stored.setIndependent(id == 31 || id == 33);
            if (id > 31) stored.setParentReport(id - 2);
            when(docs.find(id)).thenReturn(stored);
            when(links.findByHrmDocumentId(id)).thenReturn(List.of(patient));
        }
        var service = new HrmVersionService(docs, links, security);
        try (var parser = mockStatic(HRMReportParser.class)) {
            for (int id = 30; id <= 34; id++) {
                HRMReport file = version("10" + id, "7");
                String name = id + ".xml";
                parser.when(() -> HRMReportParser.parseReport(any(), eq(name))).thenReturn(file);
            }

            assertThat(service.inboxVersions(null, null).earlierByNewest())
                    .containsOnly(Map.entry(32, List.of(30)), Map.entry(33, List.of(31)));

            for (int[] pair : new int[][] {{33, 31}, {32, 30}, {31, 33}}) {
                assertThat(service.history(info, docs.find(pair[0]), version("1000", "7"), "30,31,32,33", Locale.ENGLISH)
                        .versions()).as("history of %d", pair[0]).extracting(HrmVersionService.Version::id)
                        .containsExactly(pair[1]);
            }
        }
    }

    private static HRMDocumentDao.VersionCandidate independent(int id, int patient, int original) {
        return new HRMDocumentDao.VersionCandidate(id, id + ".xml", patient, original, true);
    }

    private static HRMDocumentDao.VersionCandidate candidate(int id, int patient) {
        return candidate(id, patient, id);
    }

    private static HRMDocumentDao.VersionCandidate candidate(int id, int patient, int original) {
        return new HRMDocumentDao.VersionCandidate(id, id + ".xml", patient, original, false);
    }

    private static HRMReport version(String messageDate, String recipient) {
        var report = mock(HRMReport.class);
        when(report.getSendingFacilityId()).thenReturn("DEMO");
        when(report.getSendingFacilityReportNo()).thenReturn("same-report");
        when(report.getDeliverToUserId()).thenReturn(recipient);
        when(report.getMessageUniqueId()).thenReturn("^^^^^" + messageDate);
        return report;
    }

    @Test void shouldMarkExcessiveHistoryHintsIncomplete_withoutLookingUpReports() {
        var docs = mock(HRMDocumentDao.class); var links = mock(HRMDocumentToDemographicDao.class);
        var security = mock(SecurityInfoManager.class); var info = mock(LoggedInInfo.class);
        when(security.hasPrivilege(info, "_hrm", "r", (String) null)).thenReturn(true);
        var result = new HrmVersionService(docs, links, security).history(info, document(1), mock(HRMReport.class),
                "2,".repeat(100) + "2", Locale.ENGLISH);
        assertThat(result.incomplete()).isTrue(); assertThat(result.versions()).isEmpty();
        verifyNoInteractions(docs, links);
    }
}

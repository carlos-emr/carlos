/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.decisionSupport.model.DSConsequence;
import io.github.carlos_emr.carlos.decisionSupport.model.DSGuideline;
import io.github.carlos_emr.carlos.decisionSupport.service.DSService;
import io.github.carlos_emr.carlos.encounter.display.EchartPatientDoctorResolver;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for the ChartSpace boxes ported from the rest of the legacy encounter page (#4349):
 * Family Doctor, Messenger, Disease Registry, Health Care Team, the issue lists, HRM and Decision
 * Support Alerts. Each reads what its legacy box reads, with the same checks.
 *
 * @since 2026-12-03
 */
@Tag("unit")
@DisplayName("ChartSpace record boxes")
class RecordBlockLoadersUnitTest {

    private LoggedInInfo info;
    private SecurityInfoManager security;

    @BeforeEach
    void setUp() {
        info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        security = mock(SecurityInfoManager.class);
    }

    private static List<String> titles(RowBlockDto dto) {
        return dto.items().stream().map(RowBlockDto.Row::title).toList();
    }

    @Nested
    @DisplayName("Family Doctor")
    class FamilyDoctor {

        private DemographicManager demographics;
        private EchartPatientDoctorResolver doctors;
        private FamilyDoctorBlockLoader loader;

        @BeforeEach
        void setUp() {
            demographics = mock(DemographicManager.class);
            doctors = mock(EchartPatientDoctorResolver.class);
            loader = new FamilyDoctorBlockLoader(security, demographics, doctors);
        }

        @Test
        @DisplayName("should show the family doctor as one row opening the master record")
        void shouldShowFamilyDoctor_openingMasterRecord() {
            Demographic patient = new Demographic(2, "FAKE-Given", "FAKE-Family");
            when(security.hasPrivilege(info, "_demographic", "r", "2")).thenReturn(true);
            when(demographics.getDemographic(info, "2")).thenReturn(patient);
            when(doctors.familyDoctorName(info, patient)).thenReturn(" FAKE-Doctor, FAKE-Family ");

            RowBlockDto dto = loader.load(info, 2);

            assertThat(titles(dto)).containsExactly("FAKE-Doctor, FAKE-Family");
            assertThat(dto.items().get(0).path()).isEqualTo("/demographic/DemographicEdit?demographic_no=2");
        }

        @Test
        @DisplayName("should be empty without a recorded family doctor, and no access without _demographic")
        void shouldBeEmpty_orNoAccess() {
            when(security.hasPrivilege(info, "_demographic", "r", "2")).thenReturn(true);
            when(doctors.familyDoctorName(any(), any())).thenReturn("");
            assertThat(loader.load(info, 2).status()).isEqualTo(BlockStatus.EMPTY);

            when(security.hasPrivilege(info, "_demographic", "r", "2")).thenReturn(false);
            assertThat(loader.load(info, 2).status()).isEqualTo(BlockStatus.NO_ACCESS);
        }
    }

    @Nested
    @DisplayName("Messenger")
    class Messenger {

        @Test
        @DisplayName("should list linked messages newest first, each opening the message for this chart's patient")
        void shouldListMessages_newestFirst() {
            MessagingManager messaging = mock(MessagingManager.class);
            when(security.hasPrivilege(info, "_msg", "r", null)).thenReturn(true);
            when(messaging.getMessagesLinkedToDemographic(info, 2)).thenReturn(List.of(
                    message(1, "Older", new Date(1_000_000_000_000L)), message(2, "Newer", new Date(1_700_000_000_000L))));

            RowBlockDto dto = new MessengerBlockLoader(security, messaging).load(info, 2);

            assertThat(titles(dto)).containsExactly("Newer", "Older");
            // The chart's patient goes with it, as the legacy box sends it (#6934).
            assertThat(dto.items().get(0).path())
                    .isEqualTo("/messenger/ViewMessage?from=encounter&boxType=0&messageID=2&demographic_no=2");
            assertThat(dto.items().get(0).date()).matches("\\d{4}-\\d{2}-\\d{2}");
        }

        @Test
        @DisplayName("should answer no access without _msg, reading nothing")
        void shouldAnswerNoAccess_withoutMsg() {
            MessagingManager messaging = mock(MessagingManager.class);

            assertThat(new MessengerBlockLoader(security, messaging).load(info, 2).status()).isEqualTo(BlockStatus.NO_ACCESS);
            verify(messaging, never()).getMessagesLinkedToDemographic(any(), org.mockito.ArgumentMatchers.anyInt());
        }

        private MessageTbl message(int id, String subject, Date date) {
            MessageTbl message = new MessageTbl();
            message.setId(id);
            message.setSubject(subject);
            message.setDate(date);
            message.setTime(date);
            return message;
        }
    }

    @Nested
    @DisplayName("Disease Registry")
    class DiseaseRegistry {

        @Test
        @DisplayName("should list active entries newest update first, with the start date in the tooltip")
        void shouldListActiveEntries_newestFirst() {
            when(security.hasPrivilege(info, "_dxresearch", "r", null)).thenReturn(true);
            DiseaseRegistryBlockLoader loader = new DiseaseRegistryBlockLoader(security, patient -> List.of(
                    entry("Hypertension", "2019", "2024-05-08 10:00:00.0", "A"),
                    entry("Asthma", "2010-03-04", "2025-01-02", "A"),
                    entry("Deleted one", "2001-01-01", "2026-01-01", "D"),
                    entry("Completed one", "2001-01-01", "2026-01-01", "C")));

            RowBlockDto dto = loader.load(info, 2);

            assertThat(titles(dto)).containsExactly("Asthma", "Hypertension");
            assertThat(dto.items().get(0).date()).isEqualTo("2025-01-02");
            assertThat(dto.items().get(1).hint()).isEqualTo("Hypertension 2019");
            assertThat(dto.items()).allSatisfy(row -> assertThat(row.path()).isEmpty());
        }

        @Test
        @DisplayName("should answer ERROR, not an empty registry, when the read failed")
        void shouldAnswerError_whenRegistryReadFailed() {
            when(security.hasPrivilege(info, "_dxresearch", "r", null)).thenReturn(true);

            assertThat(new DiseaseRegistryBlockLoader(security, patient -> null).load(info, 2).status())
                    .isEqualTo(BlockStatus.ERROR);
        }

        @Test
        @DisplayName("should answer no access without _dxresearch")
        void shouldAnswerNoAccess_withoutDxResearch() {
            assertThat(new DiseaseRegistryBlockLoader(security, patient -> List.of()).load(info, 2).status())
                    .isEqualTo(BlockStatus.NO_ACCESS);
        }

        @Test
        @DisplayName("should read only full or partial dates")
        void shouldReadDates_only() {
            assertThat(DiseaseRegistryBlockLoader.day("null")).isNull();
            assertThat(DiseaseRegistryBlockLoader.startDate("2019-05")).isEqualTo("2019-05");
            assertThat(DiseaseRegistryBlockLoader.startDate("<b>")).isEmpty();
        }

        private DiseaseRegistryBlockLoader.Entry entry(String description, String start, String updated, String status) {
            return new DiseaseRegistryBlockLoader.Entry(description, start, updated, status);
        }
    }

    @Nested
    @DisplayName("Health Care Team")
    class HealthCareTeam {

        @Test
        @DisplayName("should list professional contacts, starring those without consent, leaving personal ones out")
        void shouldListContacts_whenProfessional() {
            DemographicContactDao links = mock(DemographicContactDao.class);
            ContactDao contacts = mock(ContactDao.class);
            Contact pharmacist = new Contact();
            pharmacist.setLastName("FAKE-Pharm");
            pharmacist.setFirstName("FAKE-Ann");
            pharmacist.setWorkPhone("555-0100");
            when(contacts.find(5)).thenReturn(pharmacist);
            when(links.findActiveByDemographicNo(2)).thenReturn(List.of(
                    link(10, DemographicContact.TYPE_CONTACT, "5", "professional", false),
                    link(11, DemographicContact.TYPE_CONTACT, "6", DemographicContact.CATEGORY_PERSONAL, true)));

            RowBlockDto dto = new HealthCareTeamBlockLoader(links, contacts, mock(ProviderDao.class),
                    mock(ProfessionalSpecialistDao.class)).load(info, 2);

            assertThat(titles(dto)).containsExactly("* FAKE-Pharm,FAKE-Ann  555-0100");
            assertThat(dto.items().get(0).hint()).isEqualTo("FAKE-Pharm,FAKE-Ann 555-0100 Do not contact");
            assertThat(dto.items().get(0).path())
                    .isEqualTo("/demographic/Contact?method=editHealthCareTeam&contactId=10&role=Pharmacist");
        }

        @Test
        @DisplayName("should link no editor for an internal provider")
        void shouldLinkNoEditor_forProvider() {
            assertThat(HealthCareTeamBlockLoader.path(link(1, DemographicContact.TYPE_PROVIDER, "999998", "professional", true), true))
                    .isEmpty();
            assertThat(HealthCareTeamBlockLoader.path(link(1, DemographicContact.TYPE_PROFESSIONALSPECIALIST, "7", "professional", true),
                    false)).isEqualTo("/encounter/EditSpecialists?specId=7");
        }

        private DemographicContact link(int id, int type, String contactId, String category, boolean consent) {
            DemographicContact link = new DemographicContact();
            // The entity has no id setter: the id is generated on save.
            org.springframework.test.util.ReflectionTestUtils.setField(link, "id", id);
            link.setType(type);
            link.setContactId(contactId);
            link.setCategory(category);
            link.setRole("Pharmacist");
            link.setConsentToContact(consent);
            return link;
        }
    }

    @Nested
    @DisplayName("issue lists")
    class Issues {

        private CaseManagementManager manager;

        @BeforeEach
        void setUp() {
            manager = mock(CaseManagementManager.class);
            List<CaseManagementIssue> all = List.of(issue(1, "Diabetes", false), issue(1, "Diabetes", false),
                    issue(2, "Fracture", true), issue(3, "Smoker", false, "SocHistory"));
            when(manager.getIssues(2)).thenReturn(all);
            when(manager.filterIssues(eq(info), eq("999998"), any(), eq("10016"))).thenReturn(all);
            when(manager.filterIssues(eq(info), eq("999998"), any(), eq(""))).thenReturn(new ArrayList<>());
        }

        @Test
        @DisplayName("should list unresolved issues once each and resolved ones apart, leaving CPP issues out")
        void shouldSplitResolved_andLeaveCppOut() {
            ChartSpaceIssueBlocks config = new ChartSpaceIssueBlocks();
            ChartSpaceBlockContext context = new ChartSpaceBlockContext(info, 2, "10016");

            assertThat(titles((RowBlockDto) config.unresolvedIssuesBlock(manager).load(context))).containsExactly("Diabetes");
            assertThat(titles((RowBlockDto) config.resolvedIssuesBlock(manager).load(context))).containsExactly("Fracture");
            assertThat(config.unresolvedIssuesBlock(manager).needsProgram()).isTrue();
        }

        @Test
        @DisplayName("should show nothing without the chart's program, as the legacy filter")
        void shouldShowNothing_withoutProgram() {
            IssueListBlockLoader loader = new IssueListBlockLoader("unresolvedIssues", false, manager);

            assertThat(loader.load(new ChartSpaceBlockContext(info, 2, null)).status()).isEqualTo(BlockStatus.EMPTY);
        }

        private CaseManagementIssue issue(long issueId, String description, boolean resolved) {
            return issue(issueId, description, resolved, "D" + issueId);
        }

        private CaseManagementIssue issue(long issueId, String description, boolean resolved, String code) {
            Issue issue = new Issue();
            issue.setCode(code);
            issue.setDescription(description);
            CaseManagementIssue link = new CaseManagementIssue();
            link.setIssue(issue);
            link.setIssue_id(issueId);
            link.setResolved(resolved);
            return link;
        }
    }

    @Nested
    @DisplayName("HRM Documents")
    class Hrm {

        @Test
        @DisplayName("should list reports newest first, marking unread ones, each opening the report")
        void shouldListReports_markingUnread() {
            when(security.hasPrivilege(info, "_hrm", "r", null)).thenReturn(true);
            HrmBlockLoader loader = new HrmBlockLoader(security, new HrmBlockLoader.HrmReads() {
                @Override
                public List<? extends Map<String, ?>> reports(LoggedInInfo who, String patient) {
                    return List.of(report("4", "Old report", "2023-01-25"), report("9", "New report", "2025-02-01 00:00:00"),
                            report("<x>", "Bad id", "2025-02-01"));
                }

                @Override
                public java.util.Set<String> readReports(String providerNo, java.util.Collection<String> reportIds) {
                    return reportIds.stream().filter(reportId -> "4".equals(reportId)).collect(java.util.stream.Collectors.toSet());
                }
            });

            RowBlockDto dto = loader.load(info, 2);

            assertThat(titles(dto)).containsExactly("New report", "Old report");
            assertThat(dto.items().get(0).flags()).containsExactly(RowFlag.UNREAD);
            assertThat(dto.items().get(1).flags()).isEmpty();
            assertThat(dto.items().get(0).path()).isEqualTo("/hospitalReportManager/Display?id=9&segmentID=9&demographicNo=2");
        }

        @Test
        @DisplayName("should send a report's earlier versions with it, as the legacy box does, and nothing malformed")
        void shouldSendEarlierVersions_withTheReport() {
            when(security.hasPrivilege(info, "_hrm", "r", null)).thenReturn(true);
            Map<String, Object> revised = report("9", "Revised report", "2025-02-01");
            revised.put("duplicateLabIds", "4,7");
            Map<String, Object> malformed = report("8", "Odd report", "2024-02-01");
            malformed.put("duplicateLabIds", "4,&x=1");
            HrmBlockLoader loader = new HrmBlockLoader(security, new HrmBlockLoader.HrmReads() {
                @Override
                public List<? extends Map<String, ?>> reports(LoggedInInfo who, String patient) {
                    return List.of(revised, malformed);
                }

                @Override
                public java.util.Set<String> readReports(String providerNo, java.util.Collection<String> reportIds) {
                    return java.util.Set.of();
                }
            });

            RowBlockDto dto = loader.load(info, 2);

            assertThat(dto.items()).extracting(RowBlockDto.Row::path).containsExactly(
                    "/hospitalReportManager/Display?id=9&segmentID=9&demographicNo=2&duplicateLabIds=4,7",
                    "/hospitalReportManager/Display?id=8&segmentID=8&demographicNo=2");
        }

        @Test
        @DisplayName("should show the date the hospital gave and sort by the stored one")
        void shouldSortByTheStoredDate_whenTheHospitalGaveNoFullDate() {
            when(security.hasPrivilege(info, "_hrm", "r", null)).thenReturn(true);
            Map<String, Object> year = report("4", "Year only", "2018");
            year.put("report_date_order", "2018-01-01 00:00:00");
            Map<String, Object> undated = report("5", "Undated", "Unknown date");
            undated.put("report_date_order", "2026-12-23 20:46:18");
            HrmBlockLoader loader = new HrmBlockLoader(security, new HrmBlockLoader.HrmReads() {
                @Override
                public List<? extends Map<String, ?>> reports(LoggedInInfo who, String patient) {
                    return List.of(report("6", "Oldest", "2016-05-05 00:00:00"), year, undated,
                            report("7", "Newest", "2026-12-24 00:00:00"));
                }

                @Override
                public java.util.Set<String> readReports(String providerNo, java.util.Collection<String> reportIds) {
                    return java.util.Set.of();
                }
            });

            assertThat(loader.load(info, 2).items()).extracting(row -> row.title() + " " + row.date())
                    .containsExactly("Newest 2026-12-24", "Undated Unknown date", "Year only 2018", "Oldest 2016-05-05");
        }

        @Test
        @DisplayName("should answer no access without _hrm")
        void shouldAnswerNoAccess_withoutHrm() {
            HrmBlockLoader.HrmReads reads = mock(HrmBlockLoader.HrmReads.class);

            assertThat(new HrmBlockLoader(security, reads).load(info, 2).status()).isEqualTo(BlockStatus.NO_ACCESS);
            verify(reads, never()).reports(any(), anyString());
        }

        private Map<String, Object> report(String id, String name, String date) {
            Map<String, Object> report = new HashMap<>();
            report.put("id", id);
            report.put("name", name);
            report.put("report_date", date);
            return report;
        }
    }

    @Nested
    @DisplayName("Decision Support Alerts")
    class DecisionSupport {

        private DSService dsService;

        @BeforeEach
        void setUp() {
            dsService = mock(DSService.class);
        }

        @Test
        @DisplayName("should retain useful warnings and identify an incomplete evaluation")
        void shouldMarkWarningsIncomplete_whenOneGuidelineFails() throws Exception {
            when(security.hasPrivilege(info, "_newCasemgmt.decisionSupportAlerts", "r", "2")).thenReturn(true);
            DSGuideline diabetes = guideline(7, "Diabetes follow-up");
            when(diabetes.evaluate(info, "2")).thenReturn(List.of(
                    consequence(DSConsequence.ConsequenceType.warning, DSConsequence.ConsequenceStrength.warning, "A1C overdue"),
                    consequence(DSConsequence.ConsequenceType.java, null, "not shown")));
            DSGuideline broken = guideline(8, "Broken");
            when(broken.evaluate(info, "2")).thenThrow(new IllegalStateException("bad guideline"));
            when(dsService.getDsGuidelinesByProvider("999998")).thenReturn(List.of(broken, diabetes));

            RowBlockDto dto = new DecisionSupportBlockLoader(dsService, security).load(info, 2);

            assertThat(dto.status()).isEqualTo(BlockStatus.OK);
            assertThat(dto.incomplete()).isTrue();
            assertThat(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(dto))
                    .contains("\"incomplete\":true");
            assertThat(titles(dto)).containsExactly("Diabetes follow-up");
            assertThat(dto.items().get(0).hint()).isEqualTo("A1C overdue");
            assertThat(dto.items().get(0).flags()).containsExactly(RowFlag.HIGH_PRIORITY);
            assertThat(dto.items().get(0).path()).isEqualTo("/encounter/decisionSupport/guidelineAction?method=detail"
                    + "&guidelineId=7&provider_no=999998&demographic_no=2&parentAjaxId=Guidelines");
        }

        @Test
        void shouldShowAnError_whenAFailedEvaluationWouldOtherwiseLookEmpty() throws Exception {
            when(security.hasPrivilege(info, "_newCasemgmt.decisionSupportAlerts", "r", "2")).thenReturn(true);
            DSGuideline broken = guideline(7, "FAKE");
            when(broken.evaluate(info, "2")).thenThrow(new IllegalStateException("bad guideline"));
            when(dsService.getDsGuidelinesByProvider("999998")).thenReturn(List.of(broken));

            RowBlockDto dto = new DecisionSupportBlockLoader(dsService, security).load(info, 2);

            assertThat(dto.status()).isEqualTo(BlockStatus.ERROR);
            assertThat(dto.items()).isEmpty();
        }

        @Test
        void shouldAllowAnEmptyResult_whenTheGuidelineEvaluatesWithoutWarnings() throws Exception {
            when(security.hasPrivilege(info, "_newCasemgmt.decisionSupportAlerts", "r", "2")).thenReturn(true);
            DSGuideline clear = guideline(7, "FAKE");
            when(clear.evaluate(info, "2")).thenReturn(List.of());
            DSGuideline noMatch = guideline(8, "No match");
            when(noMatch.evaluate(info, "2")).thenReturn(null);
            when(dsService.getDsGuidelinesByProvider("999998")).thenReturn(List.of(clear, noMatch));

            RowBlockDto dto = new DecisionSupportBlockLoader(dsService, security).load(info, 2);

            assertThat(dto.status()).isEqualTo(BlockStatus.EMPTY);
            assertThat(dto.incomplete()).isFalse();
            assertThat(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(dto))
                    .doesNotContain("incomplete");
        }

        @Test
        @DisplayName("should answer no access without the patient's decision support read, evaluating nothing")
        void shouldAnswerNoAccess_withoutPrivilege() {
            assertThat(new DecisionSupportBlockLoader(dsService, security).load(info, 2).status()).isEqualTo(BlockStatus.NO_ACCESS);
            verify(security).hasPrivilege(info, "_newCasemgmt.decisionSupportAlerts", "r", "2");
            verify(dsService, never()).getDsGuidelinesByProvider(anyString());
        }

        private DSGuideline guideline(int id, String title) {
            DSGuideline guideline = mock(DSGuideline.class);
            when(guideline.getId()).thenReturn(id);
            when(guideline.getTitle()).thenReturn(title);
            return guideline;
        }

        private DSConsequence consequence(DSConsequence.ConsequenceType type, DSConsequence.ConsequenceStrength strength,
                                          String text) {
            DSConsequence consequence = new DSConsequence();
            consequence.setConsequenceType(type);
            consequence.setConsequenceStrength(strength);
            consequence.setText(text);
            return consequence;
        }
    }
}

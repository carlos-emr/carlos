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
package io.github.carlos_emr.carlos.security;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.dao.ClientImageDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.ChartIssueAccess;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationClinicalDataController;
import io.github.carlos_emr.carlos.integration.dashboard.OutcomesDashboardController;
import io.github.carlos_emr.carlos.integration.dashboard.OutcomesDashboardService;
import io.github.carlos_emr.carlos.managers.*;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.ui.ImageController;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import org.apache.logging.log4j.core.layout.PatternLayout;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Exercises real request handlers and captured Log4j events with hostile request/stored values.
 * Refused inputs retain their original responses; successful routing updates still reach their DAO.
 *
 * @since 2026-10-25
 */
@Tag("unit")
class InheritedHandlerLogPrivacyUnitTest extends CarlosUnitTestBase {
    private static final String PRIVATE = "FAKE_PRIVATE_PATIENT";
    private static final String FORGED = "FORGED_AUDIT";
    private static final String ATTACK = PRIVATE + "\r\n" + FORGED + "\u2028";
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo login;
    private SecurityInfoManager security;
    private PrescriptionManager prescriptions;
    private AllergyManager allergies;
    private CaseManagementManager notes;
    private DashboardManager dashboards;
    private ProviderManager2 providers;

    @BeforeEach
    void initializeAuthorizedRequest() {
        request = new MockHttpServletRequest("POST", "/owned-handler-test");
        response = new MockHttpServletResponse();
        login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(eq(login), anyString(), anyString(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(login, 101)).thenReturn(true);
        prescriptions = createAndRegisterMock(PrescriptionManager.class);
        allergies = createAndRegisterMock(AllergyManager.class);
        notes = createAndRegisterMock(CaseManagementManager.class);
        dashboards = createAndRegisterMock(DashboardManager.class);
        providers = createAndRegisterMock(ProviderManager2.class);
        createAndRegisterMock(ClientImageDAO.class);
    }

    private void clinicalData(String handler) throws Exception {
        PageRequests.call(newController(ConsultationClinicalDataController.class), handler, request, response, login);
    }

    private static void assertPrivateValuesAbsent(LogCapture capture) {
        assertThat(capture.events()).isNotEmpty();
        PatternLayout layout = PatternLayout.newBuilder().withPattern("%m%n%throwable").build();
        String rendered = capture.events().stream().map(layout::toSerializable).reduce("", String::concat);
        assertThat(rendered).doesNotContain(PRIVATE, FORGED);
        assertThat(capture.events()).allSatisfy(event -> assertThat(event.getThrown()).isNull());
    }

    @ParameterizedTest
    @ValueSource(strings = {"longTermMedications", "allergies", "issueNote"})
    void shouldRefuseMalformedClinicalSelection_beforeManagerReadsAndWithoutLoggingIt(String handler) {
        request.setParameter("demographicNo", handler.equals("issueNote") ? "101" : ATTACK);
        request.setParameter("issueType", ATTACK);
        try (var capture = LogCapture.forLogger(ConsultationClinicalDataController.class)) {
            assertThatThrownBy(() -> clinicalData(handler)).isInstanceOfSatisfying(ResponseStatusException.class,
                    refusal -> {
                        assertThat(refusal.getStatusCode().value()).isEqualTo(400);
                        assertThat(refusal.getMessage()).doesNotContain(PRIVATE, FORGED);
                    });
            verifyNoInteractions(prescriptions, allergies, notes);
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(capture.events()).isEmpty();
        }
    }

    @Test
    void shouldRefuseAClinicalSelection_whenItNamesNoSection() {
        request.setParameter("demographicNo", "101");
        assertThatThrownBy(() -> clinicalData("issueNote")).isInstanceOfSatisfying(ResponseStatusException.class,
                refusal -> assertThat(refusal.getStatusCode().value()).isEqualTo(400));
        verifyNoInteractions(notes);
    }

    @Test
    void shouldRejectConsultationData_whenPatientRecordIsRestricted() {
        request.setParameter("demographicNo", "101");
        when(security.isAllowedAccessToPatientRecord(login, 101)).thenReturn(false);
        org.junit.jupiter.api.Assertions.assertThrows(SecurityException.class,
                () -> clinicalData("longTermMedications"));
        verifyNoInteractions(prescriptions, allergies, notes);
    }

    @Test
    void shouldFilterActiveConsultationNotes_whenNoProgramIsSelected() throws Exception {
        request.setParameter("demographicNo", "101");
        when(notes.isClientInProgramDomain("999998", "101")).thenReturn(true);
        var issue = new io.github.carlos_emr.carlos.casemgmt.model.Issue();
        issue.setId(18L);
        issue.setCode("RiskFactors");
        when(notes.getIssueByCode("RiskFactors")).thenReturn(issue);
        var note = new io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote();
        note.setNote("synthetic excluded text");
        when(notes.getActiveNotes(login, "101", new String[]{"18"})).thenReturn(List.of(note));
        try (var gate = org.mockito.Mockito.mockStatic(ChartIssueAccess.class)) {
            gate.when(() -> ChartIssueAccess.canReadIssueCode(security, login, "101", "RiskFactors")).thenReturn(true);
            clinicalData("riskFactors");
        }
        verify(notes).filterNotes(eq(login), eq("999998"), eq(List.of(note)), any());
        assertThat(new String(response.getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8))
                .contains("RiskFactors").doesNotContain("synthetic excluded text");
    }

    @ParameterizedTest
    @ValueSource(strings = {"riskFactors", "issueNote"})
    void shouldExcludeLockedAndArchivedNotes_whenCopyingVisibleClinicalSections(String handler) throws Exception {
        request.setParameter("demographicNo", "101");
        request.setParameter("issueType", "MEDHISTORY");
        when(notes.isClientInProgramDomain("999998", "101")).thenReturn(true);
        var issue = new Issue();
        issue.setId(18L);
        issue.setCode("riskFactors".equals(handler) ? "RiskFactors" : "MedHistory");
        when(notes.getIssueByCode("RiskFactors")).thenReturn(issue);
        when(notes.getIssueByCode(CaseManagementManager.IssueType.MEDHISTORY)).thenReturn(issue);
        var locked = new CaseManagementNote();
        locked.setNote("locked note");
        locked.setLocked(true);
        var archived = new CaseManagementNote();
        archived.setNote("archived note");
        archived.setArchived(true);
        var current = new CaseManagementNote();
        current.setNote("current note");
        var visible = List.of(locked, archived, current);
        when(notes.getActiveNotes(login, "101", new String[]{"18"})).thenReturn(visible);
        when(notes.filterNotes(eq(login), eq("999998"), eq(visible), any())).thenReturn(visible);
        try (var gate = mockStatic(ChartIssueAccess.class)) {
            gate.when(() -> ChartIssueAccess.canReadIssueCode(security, login, "101", issue.getCode()))
                    .thenReturn(true);
            clinicalData(handler);
        }
        assertThat(new String(response.getContentAsByteArray(), StandardCharsets.UTF_8))
                .contains("current note").doesNotContain("locked note", "archived note");
    }

    @Test
    void shouldDenyTheClinicalCopy_whenTheIssueSectionIsUnavailable() {
        request.setParameter("demographicNo", "101");
        request.setParameter("issueType", "MEDHISTORY");
        when(notes.isClientInProgramDomain("999998", "101")).thenReturn(true);
        var issue = new Issue();
        issue.setId(18L);
        issue.setCode("MedHistory");
        when(notes.getIssueByCode(CaseManagementManager.IssueType.MEDHISTORY)).thenReturn(issue);
        try (var gate = mockStatic(ChartIssueAccess.class)) {
            gate.when(() -> ChartIssueAccess.canReadIssueCode(security, login, "101", "MedHistory"))
                    .thenReturn(false);
            assertThatThrownBy(() -> clinicalData("issueNote")).isInstanceOf(SecurityException.class);
        }
        verify(notes, never()).getActiveNotes(any(), anyString(), any(String[].class));
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldStillServeValidLongTermMedicationRequests_whenPatientIsAuthorized() throws Exception {
        request.setParameter("demographicNo", "101");
        when(notes.isClientInProgramDomain("999998", "101")).thenReturn(true);
        when(prescriptions.getLongTermDrugs(login, 101)).thenReturn(List.of());
        clinicalData("longTermMedications");
        verify(prescriptions).getLongTermDrugs(login, 101);
        assertThat(response.getContentType()).startsWith("application/json");
    }

    @Test
    void shouldFinishAnUnknownIndicatorRequest_withoutEchoingDecodedQueryData() throws Exception {
        var outcomes = mock(OutcomesDashboardService.class);
        when(outcomes.isDashboardSharingEnabled("999998")).thenReturn(true);
        when(dashboards.getIndicatorLibrary(login, true)).thenReturn(List.of());
        var json = new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode();
        json.put("username", "999998");
        json.putArray("queryList").add(ATTACK);
        String[] data = {Base64.getEncoder().encodeToString(json.toString().getBytes(StandardCharsets.UTF_8))};
        try (var capture = LogCapture.forLogger(OutcomesDashboardController.class)) {
            newController(OutcomesDashboardController.class, outcomes).refreshIndicators(data, login, response);
            verify(providers).getProvider(login, "999998");
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentType()).startsWith("application/json");
            assertThat(capture.events()).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"local_client", "unknown-source"})
    void shouldKeepImageFailureResponse_withoutLoggingRequestValuesOrExceptionMessages(String source) throws Exception {
        request.setMethod("GET");
        request.setParameter("source", source.equals("unknown-source") ? ATTACK : source);
        request.setParameter("clientId", ATTACK);
        request.setQueryString("source=" + ATTACK + "&clientId=" + ATTACK);
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        request.getSession().setAttribute(SessionConstants.LOGGED_IN_PROVIDER, provider);
        request.setRequestURI(PageServletFixture.CONTEXT_PATH + "/imageRenderingServlet");
        request.setContextPath(PageServletFixture.CONTEXT_PATH);
        request.setServletPath("/imageRenderingServlet");
        try (var capture = LogCapture.forLogger(ImageController.class);
             var pages = PageServletFixture.with(security, ImageController.class,
                     () -> new ImageController(security, null, null))) {
            pages.send(request, response);
            assertThat(response.getStatus()).isEqualTo(source.equals("unknown-source") ? 400 : 404);
            assertThat(capture.events()).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"longTermMedications", "medications", "allergies"})
    void shouldDenyClinicalSectionsOutsideTheProvidersProgramDomain(String handler) {
        request.setParameter("demographicNo", "101");
        org.junit.jupiter.api.Assertions.assertThrows(SecurityException.class,
                () -> clinicalData(handler));
        verifyNoInteractions(prescriptions, allergies);
    }

    @Test
    void shouldRequireConsultationPrivilegeBeforeReturningAnInvalidPatientError() {
        request.setParameter("demographicNo", "invalid");
        when(security.hasPrivilege(login, "_con", "r", (String) null)).thenReturn(false);
        org.junit.jupiter.api.Assertions.assertThrows(SecurityException.class,
                () -> clinicalData("medications"));
        verifyNoInteractions(prescriptions, allergies, notes);
    }
}

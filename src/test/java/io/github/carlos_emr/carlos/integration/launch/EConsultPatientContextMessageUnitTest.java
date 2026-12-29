/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.launch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EConsultController;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsPatientContext;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchRequest;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchResult;
import io.github.carlos_emr.carlos.integration.launch.service.ContextualLaunchService;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * What the user is shown on the way to eConsult, from the chart and after ONE ID: whose eConsult it
 * is, and when it is not opened because Ontario Health's context service does not hold this patient,
 * that this is so and what to do.
 *
 * @since 2026-12-24
 */
@Tag("unit")
@Tag("cms")
@DisplayName("eConsult: the pages before it opens")
class EConsultPatientContextMessageUnitTest {

    private static final String PAGE = "/WEB-INF/jsp/launch/econsultResume.jsp";

    private final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
    private final ContextualLaunchService launchService = mock(ContextualLaunchService.class);
    private final DemographicDao demographicDao = mock(DemographicDao.class);
    private final CaseManagementManager caseManagementManager = mock(CaseManagementManager.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/econsult");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @BeforeEach
    void setUp() {
        when(securityInfoManager.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        when(caseManagementManager.isClientInProgramDomain(anyString(), anyString())).thenReturn(true);
        when(launchService.isEnabled()).thenReturn(true);
        Demographic patient = new Demographic();
        patient.setLastName("FAKE-Gamma");
        patient.setFirstName("FAKE-Pat");
        when(demographicDao.getDemographicById(1001)).thenReturn(patient);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(true), clinician());
        PageRequests.clear();
        PageRequests.request(request);
        PageRequests.response(response);
    }

    @AfterEach
    void tearDown() {
        PageRequests.clear();
    }

    @Test
    @DisplayName("should name what the chart lacks when eConsult is opened from the chart")
    void shouldShowMissingItems_whenChartLacksThem() throws Exception {
        when(launchService.prepareLaunch(any(), any(), any())).thenReturn(
                ContextualLaunchResult.patientContextIncomplete(List.of("HEALTH_CARD_NUMBER", "GENDER")));

        assertThat(openFromChart()).isEqualTo("notLaunched");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getAttribute("econsultErrorCategory")).isEqualTo("PATIENT_CONTEXT_INCOMPLETE");
        assertThat(request.getAttribute("econsultMissingItems")).isEqualTo(List.of("HEALTH_CARD_NUMBER", "GENDER"));
        assertThat(request.getAttribute("econsultResumeLocale")).isNotNull();
    }

    @Test
    @DisplayName("should say that the patient was not confirmed when eConsult is opened from the chart")
    void shouldShowMessage_whenPatientIsNotConfirmed() throws Exception {
        when(launchService.prepareLaunch(any(), any(), any())).thenReturn(
                ContextualLaunchResult.unavailable(ContextualLaunchResult.PATIENT_CONTEXT_NOT_CONFIRMED));

        assertThat(openFromChart()).isEqualTo("notLaunched");

        assertThat(request.getAttribute("econsultErrorCategory")).isEqualTo("PATIENT_CONTEXT_NOT_CONFIRMED");
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("should ask for MFA when eConsult is opened from the chart without it")
    void shouldShowMessage_whenMfaIsMissing() throws Exception {
        when(launchService.prepareLaunch(any(), any(), any())).thenReturn(
                ContextualLaunchResult.unavailable(ContextualLaunchResult.MFA_REQUIRED));

        assertThat(openFromChart()).isEqualTo("notLaunched");

        assertThat(request.getAttribute("econsultErrorCategory")).isEqualTo("NATIVE_MFA_REQUIRED");
        assertThat(Files.readString(Path.of("src/main/webapp" + PAGE)))
                .contains("econsultErrorCategory eq 'NATIVE_MFA_REQUIRED'", "smart.denied.msgMfa");
    }

    @Test
    @DisplayName("should say what is not set up, or missing in the user's record, when eConsult is opened from the chart")
    void shouldShowReason_whenSetupOrUserRecordIsIncomplete() throws Exception {
        when(launchService.prepareLaunch(any(), any(), any()))
                .thenReturn(ContextualLaunchResult.contextServiceNotSetUp("ORIGIN_NOT_ALLOWED"))
                .thenReturn(ContextualLaunchResult.userContextIncomplete(List.of("PRACTITIONER_FAMILY_NAME")));

        assertThat(openFromChart()).isEqualTo("notLaunched");
        assertThat(request.getAttribute("econsultErrorCategory")).isEqualTo("CONTEXT_SERVICE_NOT_SET_UP");
        assertThat(request.getAttribute("econsultMissingItems")).isEqualTo(List.of("ORIGIN_NOT_ALLOWED"));

        assertThat(openFromChart()).isEqualTo("notLaunched");
        assertThat(request.getAttribute("econsultErrorCategory")).isEqualTo("USER_CONTEXT_INCOMPLETE");
        assertThat(request.getAttribute("econsultMissingItems")).isEqualTo(List.of("PRACTITIONER_FAMILY_NAME"));
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("should answer any other launch problem as before")
    void shouldAnswerUnavailable_forOtherProblems() throws Exception {
        when(launchService.prepareLaunch(any(), any(), any())).thenReturn(
                ContextualLaunchResult.unavailable("TARGET_URL_UNCONFIGURED"));

        assertThat(openFromChart()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(503);
    }

    @Test
    @DisplayName("should name what the chart lacks when the launch goes on after ONE ID")
    void shouldShowMissingItems_afterOneId() throws Exception {
        when(launchService.prepareLaunch(any(), any(), any())).thenReturn(
                ContextualLaunchResult.patientContextIncomplete(List.of("BIRTH_DATE")));
        request.setParameter("resumed", "1");
        assertThat(openFromChart()).isEqualTo("continueLaunch");

        request.removeParameter("resumed");
        assertThat(openFromChart()).isEqualTo("notLaunched");

        assertThat(request.getAttribute("econsultMissingItems")).isEqualTo(List.of("BIRTH_DATE"));
        assertThatThePageNamesThePatient("UNAVAILABLE");
    }

    @Test
    @DisplayName("should show whose eConsult opens, and open it only on Continue, when the window comes back from ONE ID")
    void shouldLaunchOnContinue_afterOneId() throws Exception {
        when(launchService.prepareLaunch(any(), any(), any())).thenReturn(ready());
        request.setParameter("resumed", "1");

        assertThat(openFromChart()).isEqualTo("continueLaunch");

        assertThat(response.getRedirectedUrl()).isNull();
        assertThatThePageNamesThePatient("CONTINUE");
        verify(launchService, never()).prepareLaunch(any(), any(), any());

        request.removeParameter("resumed");
        assertThat(openFromChart()).isEqualTo("none");

        assertThat(response.getRedirectedUrl()).isEqualTo("https://otnhub.example.test/launch");
        ArgumentCaptor<ContextualLaunchRequest> launched = ArgumentCaptor.forClass(ContextualLaunchRequest.class);
        verify(launchService).prepareLaunch(any(), any(), launched.capture());
        assertThat(launched.getValue().demographicNo()).isEqualTo(1001);
        assertThat(launched.getValue().encounterId()).isEqualTo("FAKE-e1");
        assertThat(launched.getValue().serviceRequestId()).isEqualTo("FAKE-s1");
    }

    @Test
    @DisplayName("should offer no Continue button when the launch has been switched off meanwhile")
    void shouldAnswerNotFound_whenSwitchedOffMeanwhile() throws Exception {
        when(launchService.isEnabled()).thenReturn(false);
        request.setParameter("resumed", "1");

        assertThat(openFromChart()).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(404);
        verifyNoInteractions(demographicDao);
    }

    @Test
    @DisplayName("should open eConsult at once when no trip to ONE ID was needed")
    void shouldRedirect_whenOpenedFromChart() throws Exception {
        when(launchService.prepareLaunch(any(), any(), any())).thenReturn(ready());

        assertThat(openFromChart()).isEqualTo("none");

        assertThat(response.getRedirectedUrl()).isEqualTo("https://otnhub.example.test/launch");
        verifyNoInteractions(demographicDao);
    }

    @Test
    @DisplayName("should show a page, not redirect, before the window leaves for ONE ID or the organization choice")
    void shouldShowPageWithPatient_beforeOneId() throws Exception {
        when(launchService.prepareLaunch(any(), any(), any()))
                .thenReturn(ContextualLaunchResult.stepUpRequired(OneIdReturnDestination.ECONSULT_RESUME, "GRANT_ABSENT"))
                .thenReturn(ContextualLaunchResult.authorityPending("AUTHORITY_PENDING"));

        assertThat(openFromChart()).isEqualTo("stepUp");
        assertThatThePageNamesThePatient("STEP_UP_REQUIRED");
        assertThat(openFromChart()).isEqualTo("chooseOrganisation");
        assertThatThePageNamesThePatient("AUTHORITY_PENDING");

        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("should not read the name of a patient the user may not see")
    void shouldReadNoName_withoutChartAccess() {
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(false);

        assertThatThrownBy(this::openFromChart).isInstanceOf(SecurityException.class);

        verifyNoInteractions(demographicDao, launchService);
    }

    @Test
    @DisplayName("should have a page and words in every language for both messages")
    void shouldHavePageAndWords_forBothMessages() throws Exception {
        PageRoutes.Route launch = PageRoutes.of("/econsult");
        assertThat(launch.controllerType()).isEqualTo(EConsultController.class);
        assertThat(List.of("notLaunched", "stepUp", "chooseOrganisation", "continueLaunch"))
                .allSatisfy(outcome -> assertThat(launch.page(outcome)).isEqualTo(PAGE));
        assertThat(Files.readString(Path.of("src/main/webapp" + PAGE)))
                .contains("econsultErrorCategory eq 'PATIENT_CONTEXT_INCOMPLETE'",
                        "econsultErrorCategory eq 'PATIENT_CONTEXT_NOT_CONFIRMED'", "econsult-reconnect-form");
        for (String language : List.of("en", "es", "fr", "pl", "pt_BR")) {
            Properties words = words(language);
            assertThat(words).as(language).containsKeys("smart.launch.patient.incomplete",
                    "smart.launch.patient.incomplete.action", "smart.launch.patient.notConfirmed",
                    "smart.launch.patient.label", "smart.launch.organisation.notice", "smart.launch.organisation.btn");
            for (CmsPatientContext.Item item : CmsPatientContext.Item.values()) {
                assertThat(words).as(language).containsKey("smart.launch.patient.item." + item.name());
            }
        }
    }

    private String openFromChart() throws IOException {
        EConsultController action = new EConsultController(securityInfoManager, new SmartFeatureAvailability(() -> "ON"),
                providerOf(launchService), caseManagementManager, demographicDao);
        action.setDemographicNo("1001");
        action.setEncounterId("FAKE-e1");
        action.setServiceRequestId("FAKE-s1");
        return action.execute();
    }

    private void assertThatThePageNamesThePatient(String status) {
        assertThat(request.getAttribute("econsultResumeStatus")).isEqualTo(status);
        assertThat(request.getAttribute("econsultPatientName")).isEqualTo("FAKE-Gamma, FAKE-Pat");
        assertThat(request.getAttribute("econsultDemographicNo")).isEqualTo(1001);
        assertThat(request.getAttribute("econsultEncounterId")).isEqualTo("FAKE-e1");
        assertThat(request.getAttribute("econsultServiceRequestId")).isEqualTo("FAKE-s1");
        assertThat(response.getHeader("X-Frame-Options")).isEqualTo("DENY");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    private static ContextualLaunchResult ready() {
        return ContextualLaunchResult.ready("https://otnhub.example.test/launch", "FAKE-launch",
                Instant.parse("2026-12-25T12:03:00Z"), "FAKE-topic", "FAKE-UAO-001");
    }

    private static Properties words(String language) throws IOException {
        Properties words = new Properties();
        try (Reader reader = Files.newBufferedReader(
                Path.of("src/main/resources/oscarResources_" + language + ".properties"), StandardCharsets.UTF_8)) {
            words.load(reader);
        }
        return words;
    }

    private static LoggedInInfo clinician() {
        Security security = new Security();
        security.setSecurityNo(42);
        security.setProviderNo("999998");
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        LoggedInInfo info = new LoggedInInfo();
        info.setLoggedInSecurity(security);
        info.setLoggedInProvider(provider);
        return info;
    }
}

/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.launch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EConsult2Action;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsPatientContext;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchRequest;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchResult;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchTarget;
import io.github.carlos_emr.carlos.integration.launch.service.ContextualLaunchService;
import io.github.carlos_emr.carlos.integration.launch.web.EConsultResume2Action;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * What the user is told when eConsult is not opened because Ontario Health's context service does
 * not hold this patient: a page that says so and what to do, from the chart and after ONE ID.
 *
 * @since 2026-12-24
 */
@Tag("unit")
@Tag("cms")
@DisplayName("eConsult: the message when the patient could not be set")
class EConsultPatientContextMessageUnitTest {

    private static final String PAGE = "/WEB-INF/jsp/launch/econsultResume.jsp";

    private final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
    private final ContextualLaunchService launchService = mock(ContextualLaunchService.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/econsult");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @BeforeEach
    void setUp() {
        when(securityInfoManager.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(true), clinician());
        ActionContext.of().bind();
        ServletActionContext.setRequest(request);
        ServletActionContext.setResponse(response);
    }

    @AfterEach
    void tearDown() {
        ActionContext.clear();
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
        when(launchService.isEnabled()).thenReturn(true);
        when(launchService.readPendingResumeRequest(any(), any())).thenReturn(Optional.of(new ContextualLaunchRequest(
                ContextualLaunchTarget.OTNHUB_ECONSULT, 1001, null, null, null, "corr-1")));
        when(launchService.prepareLaunch(any(), any(), any())).thenReturn(
                ContextualLaunchResult.patientContextIncomplete(List.of("BIRTH_DATE")));

        assertThat(new EConsultResume2Action(securityInfoManager, launchService).execute()).isEqualTo("success");

        assertThat(request.getAttribute("econsultErrorCategory")).isEqualTo("PATIENT_CONTEXT_INCOMPLETE");
        assertThat(request.getAttribute("econsultMissingItems")).isEqualTo(List.of("BIRTH_DATE"));
    }

    @Test
    @DisplayName("should have a page and words in every language for both messages")
    void shouldHavePageAndWords_forBothMessages() throws Exception {
        assertThat(Files.readString(Path.of("src/main/webapp/WEB-INF/classes/struts-encounter.xml")))
                .contains("<result name=\"notLaunched\">" + PAGE + "</result>");
        assertThat(Files.readString(Path.of("src/main/webapp" + PAGE)))
                .contains("econsultErrorCategory eq 'PATIENT_CONTEXT_INCOMPLETE'",
                        "econsultErrorCategory eq 'PATIENT_CONTEXT_NOT_CONFIRMED'", "econsult-reconnect-form");
        for (String language : List.of("en", "es", "fr", "pl", "pt_BR")) {
            Properties words = words(language);
            assertThat(words).as(language).containsKeys("smart.launch.patient.incomplete",
                    "smart.launch.patient.incomplete.action", "smart.launch.patient.notConfirmed");
            for (CmsPatientContext.Item item : CmsPatientContext.Item.values()) {
                assertThat(words).as(language).containsKey("smart.launch.patient.item." + item.name());
            }
        }
    }

    private String openFromChart() throws IOException {
        EConsult2Action action = new EConsult2Action(securityInfoManager, launchService);
        action.setDemographicNo("1001");
        return action.execute();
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

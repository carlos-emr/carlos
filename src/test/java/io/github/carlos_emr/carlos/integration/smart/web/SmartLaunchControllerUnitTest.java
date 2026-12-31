/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.smart.web;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.service.SmartEhrLaunchService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartEhrLaunchService.IssuedLaunch;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mobile.MobileBrowser;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@DisplayName("Opening a SMART application from a chart")
@Tag("unit")
class SmartLaunchControllerUnitTest {

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final SmartEhrLaunchService launches = mock(SmartEhrLaunchService.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, SmartLaunchController.class,
            () -> new SmartLaunchController(rights, providerOf(launches)), SmartFailures.class);
    private final MockHttpServletRequest request = pages.signedIn("POST", "/smart/launch");
    private final LoggedInInfo staff = LoggedInInfo.getLoggedInInfoFromSession(request);

    /** Everything a launch needs: a signed-in user who proved a second factor to CARLOS, on a secure connection. */
    @BeforeEach
    void signIn() {
        when(rights.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("7"))).thenReturn(true);
        Security login = new Security();
        login.setSecurityNo(42);
        staff.setLoggedInSecurity(login);
        staff.setSession(request.getSession());
        MobileBrowser.recordMfa(staff.getSession(), 42);
        request.setSecure(true);
        request.setParameter("demographicNo", "7");
        answer("https://fake.invalid/fhir/");
    }

    @AfterEach
    void close() {
        pages.close();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "FAKE-client")
    void shouldIssueALaunch_forThePatientOfTheChart(String clientId) throws Exception {
        if (clientId != null) {
            request.setParameter("clientId", clientId);
        }

        MockHttpServletResponse answer = pages.send(request);

        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(answer.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(answer.getContentType()).startsWith("application/json");
        assertThat(new ObjectMapper().readValue(answer.getContentAsString(), Map.class))
                .isEqualTo(Map.of("iss", "https://fake.invalid/fhir", "launch", "FAKE-launch"));
        verify(launches).createEhrLaunch(staff, 7, null, null, null, null, clientId);
    }

    @ParameterizedTest
    @ValueSource(strings = {"insecure", "query string", "no second factor", "ONE ID"})
    @DisplayName("should refuse a browser that may not open an application this way")
    void shouldRefuse_forTheWrongConnectionOrSignIn(String reason) throws Exception {
        switch (reason) {
            case "insecure" -> request.setSecure(false);
            case "query string" -> request.setQueryString("demographicNo=7");
            case "no second factor" -> MobileBrowser.recordMfa(staff.getSession(), 43);
            default -> staff.getSession().setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, "FAKE-handle");
        }

        assertThat(pages.send(request).getStatus()).isEqualTo(403);

        verifyNoInteractions(launches);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "0", "-7", "abc"})
    @DisplayName("should not launch for patient 0, or for the patient of an earlier value")
    void shouldReturnBadRequest_whenNoPatientIsNamed(String demographicNo) throws Exception {
        request.removeParameter("demographicNo");
        if (demographicNo != null) {
            request.setParameter("demographicNo", demographicNo);
        }

        MockHttpServletResponse answer = pages.send(request);

        assertThat(answer.getStatus()).isEqualTo(400);
        assertThat(answer.getForwardedUrl()).isNull();
        verifyNoInteractions(launches);
    }

    @Test
    @DisplayName("should not take a blank application for any application")
    void shouldReturnBadRequest_whenTheApplicationIsBlank() throws Exception {
        request.setParameter("clientId", "   ");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        verifyNoInteractions(launches);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "7")
    void shouldRefuse_withoutTheRightForPatients(String patient) throws Exception {
        when(rights.hasPrivilege(any(), eq("_demographic"), anyString(),
                patient == null ? isNull() : eq(patient))).thenReturn(false);

        assertThat(pages.send(request).getStatus()).isEqualTo(403);

        verifyNoInteractions(launches);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = " ")
    void shouldAnswerUnavailable_whenTheServerHasNoFhirAddress(String issuer) throws Exception {
        answer(issuer);

        assertThat(pages.send(request).getStatus()).isEqualTo(503);
    }

    @Test
    void shouldAnswerWithItsStatus_whenTheServiceRefuses() throws Exception {
        when(launches.createEhrLaunch(any(), anyInt(), any(), any(), any(), any(), any()))
                .thenThrow(new SmartProtocolException(404, "not_found", "FAKE refusal"));

        assertThat(pages.send(request).getStatus()).isEqualTo(404);
    }

    private void answer(String issuer) {
        when(launches.createEhrLaunch(any(), anyInt(), any(), any(), any(), any(), any()))
                .thenReturn(new IssuedLaunch("FAKE-launch", Instant.MAX, issuer));
    }
}

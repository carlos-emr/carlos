/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 */
package io.github.carlos_emr.carlos.providers.gate;


import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Verifies the shared provider gate of the schedule's own pages.
 *
 * <p>The important regression here is unauthenticated direct access: provider routes can reach
 * Struts before the session filter redirects, so the action gate must redirect cleanly instead of
 * allowing JSP execution or throwing from {@code LoggedInInfo} setup.</p>
 */
@Tag("unit")
@DisplayName("Provider landing view gates")
class ProviderLandingViewGateUnitTest {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @Mock private SecurityInfoManager securityInfoManager;
    @Mock private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);

        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        request.setMethod("GET");
        request.getSession(true).setAttribute("user", "999998");

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null))
                .thenReturn(true);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (mockitoCloseable != null) {
            mockitoCloseable.close();
        }
    }

    @Test
    @DisplayName("should allow appointment day rendering after privilege check")
    void shouldAllowAppointmentDayRendering_afterPrivilegeCheck() throws Exception {
        String result = new ViewAppointmentAdminDayController(securityInfoManager).execute(request, response);

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(response.getForwardedUrl()).isNull();
    }

    @Test
    @DisplayName("should not render when appointment privilege is missing")
    void shouldNotRender_whenAppointmentPrivilegeIsMissing() {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_appointment"), eq("r"), isNull()))
                .thenReturn(false);

        ViewAppointmentAdminDayController day = new ViewAppointmentAdminDayController(securityInfoManager);

        assertThatThrownBy(() -> PageRequests.answer(day, securityInfoManager, request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_appointment");
        assertThat(response.getForwardedUrl()).isNull();
    }

    @Test
    @DisplayName("should refuse provider view requests when nobody is signed in")
    void shouldRefuseProviderViewRequests_whenNobodyIsSignedIn() {
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(null);
        ViewAppointmentAdminDayController day = new ViewAppointmentAdminDayController(securityInfoManager);

        assertThatThrownBy(() -> PageRequests.answer(day, securityInfoManager, request, response))
                .isInstanceOf(SecurityException.class);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldAuthorizeOnlyTheStoredEncounterPatient_beforeRendering(boolean print) throws Exception {
        var records = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.EncounterDao.class);
        var encounter = new io.github.carlos_emr.carlos.commn.model.Encounter();
        encounter.setDemographicNo(101);
        when(records.find(41)).thenReturn(encounter);
        request.setParameter("encounter_no", "41");
        request.setParameter("demographic_no", "202");
        try (var spring = mockStatic(io.github.carlos_emr.carlos.utility.SpringUtils.class)) {
            spring.when(() -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                    io.github.carlos_emr.carlos.commn.dao.EncounterDao.class)).thenReturn(records);
            spring.when(() -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                    SecurityInfoManager.class)).thenReturn(securityInfoManager);
            BaseProviderEncounterGateController gate = print ? newController(ViewProviderEncounterPrintController.class)
                    : newController(ViewProviderEncounterSingleController.class);
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_eChart", "r", "101")).thenReturn(true);
            assertThatThrownBy(() -> gate.execute(request, response)).isInstanceOf(SecurityException.class);
            assertThat(request.getAttribute("authorizedEncounter")).isNull();
            when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 101)).thenReturn(true);
            assertThat(gate.execute(request, response)).isEqualTo("success");
            assertThat(request.getAttribute("authorizedEncounter")).isSameAs(encounter);
        }
    }
}

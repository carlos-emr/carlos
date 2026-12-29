/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 */
package io.github.carlos_emr.carlos.providers.gate;

import java.io.IOException;
import java.util.Collections;
import java.util.List;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspacePreferenceResolver;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspacePreferenceResolver.ScheduleWorkspacePreferences;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Level;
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
 * Verifies the shared provider gate used by schedule landing pages.
 *
 * <p>The important regression here is unauthenticated direct access: provider routes can reach
 * Struts before the session filter redirects, so the action gate must redirect cleanly instead of
 * allowing JSP execution or throwing from {@code LoggedInInfo} setup.</p>
 */
@Tag("unit")
@DisplayName("Provider landing view gates")
class ProviderLandingViewGateUnitTest {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @Mock private SecurityInfoManager securityInfoManager;
    @Mock private LoggedInInfo loggedInInfo;
    @Mock private ScheduleWorkspacePreferenceResolver workspacePreferences;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);

        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        request.setMethod("GET");
        request.getSession(true).setAttribute("user", "999998");

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null))
                .thenReturn(true);
        when(workspacePreferences.resolve(any())).thenReturn(new ScheduleWorkspacePreferences(false, true, false));
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
        if (mockitoCloseable != null) {
            mockitoCloseable.close();
        }
    }

    @Test
    @DisplayName("should allow provider control rendering after privilege check")
    void shouldAllowProviderControlRendering_afterPrivilegeCheck() throws Exception {
        String result = new ViewProviderControlController(securityInfoManager, workspacePreferences).execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(response.getForwardedUrl()).isNull();
    }

    @Test
    @DisplayName("should allow appointment day rendering after privilege check")
    void shouldAllowAppointmentDayRendering_afterPrivilegeCheck() throws Exception {
        String result = new ViewAppointmentAdminDayController(securityInfoManager).execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(response.getForwardedUrl()).isNull();
    }

    @Test
    @DisplayName("should return 405 when POST-only provider gate receives GET")
    void shouldReturn405_whenRequirePostSubclassReceivesGet() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "w", null))
                .thenReturn(true);

        String result = new ViewProviderUpdatePasswordController(securityInfoManager).execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getForwardedUrl()).isNull();
    }

    @Test
    @DisplayName("should not render when appointment privilege is missing")
    void shouldNotRender_whenAppointmentPrivilegeIsMissing() {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_appointment"), eq("r"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> new ViewAppointmentAdminDayController(securityInfoManager).execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_appointment");
        assertThat(response.getForwardedUrl()).isNull();
    }

    @Test
    @DisplayName("should render the no-role refusal at the schedule landing for an account without a role")
    void shouldRenderNoRoleRefusal_whenLandingCallerHasNoRole() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null)).thenReturn(false);
        when(securityInfoManager.getRoles(loggedInInfo)).thenReturn(Collections.emptyList());
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("700001");

        try (LogCapture capture = LogCapture.forLogger(ViewProviderControlController.class)) {
            String result = new ViewProviderControlController(securityInfoManager, workspacePreferences).execute();

            assertThat(result).isEqualTo(ViewProviderControlController.NO_SCHEDULE_ACCESS);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
            assertThat(request.getAttribute(ViewProviderControlController.NO_ROLE_ATTRIBUTE)).isEqualTo(true);
            assertThat(capture.events()).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getMessage().getFormattedMessage())
                        .contains("missing required sec object (_appointment)")
                        .contains("no active role assigned");
            });
        }
    }

    @Test
    @DisplayName("should render the schedule-privilege refusal when the account's roles lack schedule access")
    void shouldRenderSchedulePrivilegeRefusal_whenRolesLackScheduleAccess() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null)).thenReturn(false);
        when(securityInfoManager.getRoles(loggedInInfo)).thenReturn(List.of(new Secuserrole()));

        String result = new ViewProviderControlController(securityInfoManager, workspacePreferences).execute();

        assertThat(result).isEqualTo(ViewProviderControlController.NO_SCHEDULE_ACCESS);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(request.getAttribute(ViewProviderControlController.NO_ROLE_ATTRIBUTE)).isEqualTo(false);
    }

    @Test
    @DisplayName("should still refuse when a subclass refusal hook answers with the view result")
    void shouldStillRefuse_whenRefusalHookReturnsSuccess() {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_appointment"), eq("r"), isNull()))
                .thenReturn(false);
        BaseProviderViewGateController leaky = new BaseProviderViewGateController(securityInfoManager) {
            @Override
            protected String getSecurityObject() {
                return "_appointment";
            }

            @Override
            protected String getAccessRight() {
                return "r";
            }

            @Override
            protected String renderPrivilegeDenied(HttpServletRequest req, HttpServletResponse res,
                                                   LoggedInInfo info) {
                return SUCCESS;
            }
        };

        assertThatThrownBy(leaky::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_appointment)");
    }

    @Test
    @DisplayName("should redirect unauthenticated provider view requests before privilege check")
    void shouldRedirectUnauthenticatedProviderViewRequests_beforePrivilegeCheck() throws Exception {
        request.getSession(false).invalidate();

        String result = new ViewProviderControlController(securityInfoManager, workspacePreferences).execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/logoutPage");
    }

    @Test
    @DisplayName("should return none when unauthenticated rejection redirect fails")
    void shouldReturnNone_whenUnauthenticatedRejectionRedirectFails() throws Exception {
        request.getSession(false).invalidate();
        RedirectFailingResponse failingResponse = new RedirectFailingResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(failingResponse);

        try (LogCapture capture = LogCapture.forLogger(BaseProviderViewGateController.class)) {
            String result = new ViewProviderControlController(securityInfoManager, workspacePreferences).execute();

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(failingResponse.getStatus()).isEqualTo(500);
            assertThat(capture.events()).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getMessage().getFormattedMessage())
                        .contains("Unable to reject unauthenticated provider request");
            });
        }
    }

    @Test
    @DisplayName("should not throw when unauthenticated rejection fails after commit")
    void shouldNotThrow_whenUnauthenticatedRejectionFailsAfterCommit() throws Exception {
        request.getSession(false).invalidate();
        CommittedRedirectFailingResponse failingResponse = new CommittedRedirectFailingResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(failingResponse);

        try (LogCapture capture = LogCapture.forLogger(BaseProviderViewGateController.class)) {
            String result = new ViewProviderControlController(securityInfoManager, workspacePreferences).execute();

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(failingResponse.getStatus()).isEqualTo(200);
            assertThat(capture.events()).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(event.getMessage().getFormattedMessage())
                        .contains("after response commit");
            });
        }
    }

    private static final class RedirectFailingResponse extends MockHttpServletResponse {
        @Override
        public void sendRedirect(String url) throws IOException {
            throw new IOException("redirect failed");
        }
    }

    private static final class CommittedRedirectFailingResponse extends MockHttpServletResponse {
        @Override
        public void sendRedirect(String url) throws IOException {
            setCommitted(true);
            throw new IOException("redirect failed after commit");
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldAuthorizeOnlyTheStoredEncounterPatient_beforeRendering(boolean print) throws Exception {
        var records = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.EncounterDao.class);
        var record = new io.github.carlos_emr.carlos.commn.model.Encounter();
        record.setDemographicNo(101);
        when(records.find(41)).thenReturn(record);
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
            assertThatThrownBy(gate::execute).isInstanceOf(SecurityException.class);
            assertThat(request.getAttribute("authorizedEncounter")).isNull();
            when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 101)).thenReturn(true);
            assertThat(gate.execute()).isEqualTo("success");
            assertThat(request.getAttribute("authorizedEncounter")).isSameAs(record);
        }
    }
}

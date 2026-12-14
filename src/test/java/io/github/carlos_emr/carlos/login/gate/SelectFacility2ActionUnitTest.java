/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 */
package io.github.carlos_emr.carlos.login.gate;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.FacilityDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceRequestTokenDao;
import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.model.ServiceRequestToken;
import io.github.carlos_emr.carlos.login.Login2Action;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.webserv.oauth.OAuthAuthorizationSessionState;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit coverage for the authenticated, CSRF-protected facility-selection action.
 */
@Tag("unit")
@Tag("security")
@DisplayName("SelectFacility2Action")
class SelectFacility2ActionUnitTest extends CarlosUnitTestBase {
    private ProviderDao providerDao;
    private FacilityDao facilityDao;
    private ServiceRequestTokenDao serviceRequestTokenDao;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> servletActionContextMock;

    @BeforeEach
    void setUp() {
        providerDao = mock(ProviderDao.class);
        facilityDao = mock(FacilityDao.class);
        serviceRequestTokenDao = mock(ServiceRequestTokenDao.class);
        request = new MockHttpServletRequest("POST", "/select_facility");
        response = new MockHttpServletResponse();
        request.setContextPath("/carlos");
        request.setRequestURI("/carlos/select_facility");
        request.getSession(true).setAttribute("user", "999998");
        request.getSession(false).setAttribute(SessionConstants.LOGGED_IN_PROVIDER, new Provider());
        request.getSession(false).setAttribute(SessionConstants.LOGGED_IN_SECURITY, new Security());

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
    }

    @AfterEach
    void tearDown() {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    @Test
    @DisplayName("should render selector on authenticated GET")
    void shouldRenderSelector_onAuthenticatedGet() throws Exception {
        request.setMethod("GET");

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
    }

    @Test
    @DisplayName("should reject GET when selected facility is present")
    void shouldRejectGet_whenSelectedFacilityIsPresent() throws Exception {
        request.setMethod("GET");
        request.addParameter(Login2Action.SELECTED_FACILITY_ID, "10");

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(providerDao, facilityDao);
    }

    @Test
    @DisplayName("should reject unsupported method")
    void shouldRejectUnsupportedMethod_whenNotGetHeadOrPost() throws Exception {
        request.setMethod("DELETE");

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD, POST");
    }

    @Test
    @DisplayName("should redirect unauthenticated POST to logout page")
    void shouldRedirectUnauthenticatedPost_toLogoutPage() throws Exception {
        request.getSession(false).removeAttribute("user");

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/logoutPage");
        verifyNoInteractions(providerDao, facilityDao);
    }

    @Test
    @DisplayName("should return to selector when selected facility is missing")
    void shouldReturnToSelector_whenSelectedFacilityIsMissing() throws Exception {
        request.addParameter("nextPage", "provider");
        request.getSession(false).setAttribute(SessionConstants.PENDING_FACILITY_SELECTION, Boolean.TRUE);

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/select_facility");
        assertThat(request.getSession(false).getAttribute(SessionConstants.PENDING_FACILITY_SELECTION))
                .isEqualTo(Boolean.TRUE);
        verifyNoInteractions(providerDao, facilityDao);
    }

    @Test
    @DisplayName("should return to selector when selected facility is malformed")
    void shouldReturnToSelector_whenSelectedFacilityIsMalformed() throws Exception {
        request.addParameter(Login2Action.SELECTED_FACILITY_ID, "abc");
        request.addParameter("nextPage", "provider");
        request.getSession(false).setAttribute(SessionConstants.PENDING_FACILITY_SELECTION, Boolean.TRUE);

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/select_facility");
        assertThat(request.getSession(false).getAttribute(SessionConstants.PENDING_FACILITY_SELECTION))
                .isEqualTo(Boolean.TRUE);
        verifyNoInteractions(providerDao, facilityDao);
    }

    @Test
    @DisplayName("should set current facility and return next result")
    void shouldSetCurrentFacilityAndReturnNextResult_whenSelectionIsAuthorized() throws Exception {
        Facility facility = new Facility();
        facility.setId(10);
        request.addParameter(Login2Action.SELECTED_FACILITY_ID, "10");
        request.addParameter("nextPage", "provider");
        request.getSession(false).setAttribute(SessionConstants.PENDING_FACILITY_SELECTION, Boolean.TRUE);
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10, 11));
        when(facilityDao.find(10)).thenReturn(facility);

        String result = action().execute();

        assertThat(result).isEqualTo("provider");
        assertThat(request.getSession(false).getAttribute(SessionConstants.CURRENT_FACILITY))
                .isSameAs(facility);
        assertThat(request.getSession(false).getAttribute(SessionConstants.PENDING_FACILITY_SELECTION)).isNull();
        assertThat(LoggedInInfo.getLoggedInInfoFromSession(request.getSession(false))).isNotNull();
        logActionMock.verify(() -> LogAction.addLog("999998", "log in", "login",
                "facilityId=10", request.getRemoteAddr()));
    }

    @Test
    @DisplayName("should sanitize remote address when writing login audit log")
    void shouldSanitizeRemoteAddress_whenWritingLoginAuditLog() throws Exception {
        Facility facility = new Facility();
        facility.setId(10);
        request.setRemoteAddr("127.0.0.1\r\nforged-login");
        request.addParameter(Login2Action.SELECTED_FACILITY_ID, "10");
        request.addParameter("nextPage", "provider");
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10));
        when(facilityDao.find(10)).thenReturn(facility);

        String result = action().execute();

        assertThat(result).isEqualTo("provider");
        logActionMock.verify(() -> LogAction.addLog("999998", "log in", "login",
                "facilityId=10", "127.0.0.1\\r\\nforged-login"));
    }

    @Test
    @DisplayName("should default to provider when next page is blank")
    void shouldDefaultToProvider_whenNextPageIsBlank() throws Exception {
        Facility facility = new Facility();
        facility.setId(10);
        request.addParameter(Login2Action.SELECTED_FACILITY_ID, "10");
        request.addParameter("nextPage", "");
        request.getSession(false).setAttribute(SessionConstants.PENDING_FACILITY_SELECTION, Boolean.TRUE);
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10, 11));
        when(facilityDao.find(10)).thenReturn(facility);

        String result = action().execute();

        assertThat(result).isEqualTo("provider");
        assertThat(request.getSession(false).getAttribute(SessionConstants.CURRENT_FACILITY))
                .isSameAs(facility);
        assertThat(request.getSession(false).getAttribute(SessionConstants.PENDING_FACILITY_SELECTION)).isNull();
    }

    @Test
    @DisplayName("should reject unauthorized facility")
    void shouldRejectUnauthorizedFacility_whenProviderIsNotAllowed() throws Exception {
        MockHttpSession session = (MockHttpSession) request.getSession(false);
        request.addParameter(Login2Action.SELECTED_FACILITY_ID, "99");
        request.addParameter("nextPage", "provider");
        session.setAttribute(SessionConstants.PENDING_FACILITY_SELECTION, Boolean.TRUE);
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10, 11));

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/logoutPage");
        assertThat(session.isInvalid()).isTrue();
        verify(facilityDao, never()).find(99);
    }

    @Test
    @DisplayName("should reject missing facility record")
    void shouldRejectMissingFacilityRecord_whenAuthorizedFacilityNoLongerExists() throws Exception {
        MockHttpSession session = (MockHttpSession) request.getSession(false);
        request.addParameter(Login2Action.SELECTED_FACILITY_ID, "10");
        request.addParameter("nextPage", "provider");
        session.setAttribute(SessionConstants.PENDING_FACILITY_SELECTION, Boolean.TRUE);
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10, 11));
        when(facilityDao.find(10)).thenReturn(null);

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/logoutPage");
        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    @DisplayName("should return to selector before mutation when next page is invalid")
    void shouldReturnToSelectorBeforeMutation_whenNextPageIsInvalid() throws Exception {
        request.addParameter(Login2Action.SELECTED_FACILITY_ID, "10");
        request.addParameter("nextPage", "https://evil.example");
        request.getSession(false).setAttribute(SessionConstants.PENDING_FACILITY_SELECTION, Boolean.TRUE);

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/select_facility");
        assertThat(request.getSession(false).getAttribute(SessionConstants.CURRENT_FACILITY)).isNull();
        assertThat(request.getSession(false).getAttribute(SessionConstants.PENDING_FACILITY_SELECTION))
                .isEqualTo(Boolean.TRUE);
        verifyNoInteractions(providerDao, facilityDao);
    }

    @Test
    @DisplayName("should sanitize nextPage when rejecting before facility mutation")
    void shouldSanitizeNextPage_whenRejectingBeforeFacilityMutation() throws Exception {
        request.addParameter(Login2Action.SELECTED_FACILITY_ID, "10");
        request.addParameter("nextPage", "provider\r\nforged-next");
        request.getSession(false).setAttribute(SessionConstants.PENDING_FACILITY_SELECTION, Boolean.TRUE);

        try (LogCapture capture = LogCapture.forLogger(SelectFacility2Action.class)) {
            String result = action().execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            String logged = capture.messages().stream()
                    .filter(message -> message.contains("nextPage before facility mutation"))
                    .findFirst()
                    .orElseThrow();
            assertThat(logged).doesNotContain("\r").doesNotContain("\n");
            assertThat(logged).contains("provider\\r\\nforged-next");
        }
    }

    @Test
    @DisplayName("should promote Direct ONE ID browser grant when session carries grant handle and _oneid.use privilege")
    void shouldPromoteDirectOneIdGrant_whenSessionCarriesGrantHandle() throws Exception {
        io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService completionService =
                mock(io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService.class);
        io.github.carlos_emr.carlos.managers.SecurityInfoManager secMgr =
                mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
        when(secMgr.hasPrivilege(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq("_oneid.use"),
                org.mockito.ArgumentMatchers.eq("r"),
                org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
        Facility facility = new Facility();
        facility.setId(10);
        request.addParameter(Login2Action.SELECTED_FACILITY_ID, "10");
        request.addParameter("nextPage", "provider");
        request.getSession(false).setAttribute(SessionConstants.PENDING_FACILITY_SELECTION, Boolean.TRUE);
        request.getSession(false).setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, "grant-handle-1");
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10, 11));
        when(facilityDao.find(10)).thenReturn(facility);
        when(completionService.promotePendingFacilityGrant("grant-handle-1", "999998", 10, request.getRemoteAddr()))
                .thenReturn(true);

        String result = new SelectFacility2Action(providerDao, facilityDao, completionService, secMgr).execute();

        assertThat(result).isEqualTo("provider");
        assertThat(request.getSession(false).getAttribute(SessionConstants.CURRENT_FACILITY)).isSameAs(facility);
        assertThat(request.getSession(false).getAttribute(SessionConstants.PENDING_FACILITY_SELECTION)).isNull();
        verify(completionService).promotePendingFacilityGrant("grant-handle-1", "999998", 10, request.getRemoteAddr());
    }

    @Test
    @DisplayName("should deny promotion and revoke staged grant when _oneid.use privilege was revoked")
    void shouldDenyPromotionAndRevokeGrant_whenOneIdUsePrivilegeMissing() throws Exception {
        io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService completionService =
                mock(io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService.class);
        io.github.carlos_emr.carlos.managers.SecurityInfoManager secMgr =
                mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
        when(secMgr.hasPrivilege(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq("_oneid.use"),
                org.mockito.ArgumentMatchers.eq("r"),
                org.mockito.ArgumentMatchers.isNull())).thenReturn(false);
        Facility facility = new Facility();
        facility.setId(10);
        MockHttpSession session = (MockHttpSession) request.getSession(false);
        request.addParameter(Login2Action.SELECTED_FACILITY_ID, "10");
        request.addParameter("nextPage", "provider");
        session.setAttribute(SessionConstants.PENDING_FACILITY_SELECTION, Boolean.TRUE);
        session.setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, "grant-handle-nopriv");
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10, 11));
        when(facilityDao.find(10)).thenReturn(facility);

        String result = new SelectFacility2Action(providerDao, facilityDao, completionService, secMgr).execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/logoutPage");
        assertThat(session.isInvalid()).isTrue();
        verify(completionService, never()).promotePendingFacilityGrant(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.any());
        verify(completionService).revokePendingFacilityGrantOnFailure(
                "grant-handle-nopriv", "ONEID_PRIVILEGE_REVOKED", request.getRemoteAddr());
    }

    @Test
    @DisplayName("should invalidate session and revoke staged grant when Direct ONE ID grant promotion fails")
    void shouldInvalidateAndRevokeGrant_whenDirectOneIdPromotionFails() throws Exception {
        io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService completionService =
                mock(io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService.class);
        io.github.carlos_emr.carlos.managers.SecurityInfoManager secMgr =
                mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
        when(secMgr.hasPrivilege(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq("_oneid.use"),
                org.mockito.ArgumentMatchers.eq("r"),
                org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
        Facility facility = new Facility();
        facility.setId(10);
        MockHttpSession session = (MockHttpSession) request.getSession(false);
        request.addParameter(Login2Action.SELECTED_FACILITY_ID, "10");
        request.addParameter("nextPage", "provider");
        session.setAttribute(SessionConstants.PENDING_FACILITY_SELECTION, Boolean.TRUE);
        session.setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, "grant-handle-revoked");
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10, 11));
        when(facilityDao.find(10)).thenReturn(facility);
        when(completionService.promotePendingFacilityGrant(
                "grant-handle-revoked", "999998", 10, request.getRemoteAddr())).thenReturn(false);

        String result = new SelectFacility2Action(providerDao, facilityDao, completionService, secMgr).execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/logoutPage");
        assertThat(session.isInvalid()).isTrue();
        verify(completionService).revokePendingFacilityGrantOnFailure(
                "grant-handle-revoked", "GRANT_PROMOTION_FAILED", request.getRemoteAddr());
    }

    @Test
    @DisplayName("should keep pending-facility gate closed with 503 when staged grant cleanup fails")
    void shouldPreserveRetryableHandleWith503_whenStagedGrantCleanupThrows() throws Exception {
        io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService completionService =
                mock(io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService.class);
        MockHttpSession session = (MockHttpSession) request.getSession(false);
        request.addParameter(Login2Action.SELECTED_FACILITY_ID, "99");
        request.addParameter("nextPage", "provider");
        session.setAttribute(SessionConstants.PENDING_FACILITY_SELECTION, Boolean.TRUE);
        session.setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, "grant-handle-dberr");
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10, 11));
        org.mockito.Mockito.doThrow(new IllegalStateException("DB outage"))
                .when(completionService)
                .revokePendingFacilityGrantOnFailure("grant-handle-dberr", "UNAUTHORIZED_FACILITY", request.getRemoteAddr());

        String result = new SelectFacility2Action(providerDao, facilityDao, completionService).execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        assertThat(session.isInvalid()).isFalse();
        assertThat(session.getAttribute(SessionConstants.PENDING_FACILITY_SELECTION)).isEqualTo(Boolean.TRUE);
        assertThat(session.getAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE)).isEqualTo("grant-handle-dberr");
    }

    @Test
    @DisplayName("should revoke staged Direct ONE ID grant when unauthorized facility is selected")
    void shouldRevokeStagedGrant_whenUnauthorizedFacilitySelectedForDirectOneId() throws Exception {
        io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService completionService =
                mock(io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService.class);
        MockHttpSession session = (MockHttpSession) request.getSession(false);
        request.addParameter(Login2Action.SELECTED_FACILITY_ID, "99");
        request.addParameter("nextPage", "provider");
        session.setAttribute(SessionConstants.PENDING_FACILITY_SELECTION, Boolean.TRUE);
        session.setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, "grant-handle-unauth");
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10, 11));

        String result = new SelectFacility2Action(providerDao, facilityDao, completionService).execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/logoutPage");
        assertThat(session.isInvalid()).isTrue();
        verify(completionService).revokePendingFacilityGrantOnFailure(
                "grant-handle-unauth", "UNAUTHORIZED_FACILITY", request.getRemoteAddr());
    }

    @Test
    @DisplayName("should bind the held OAuth request token once a facility is chosen")
    void shouldBindHeldOauthToken_whenFacilityIsChosen() throws Exception {
        Facility facility = new Facility();
        facility.setId(10);
        ServiceRequestToken token = new ServiceRequestToken();
        request.addParameter(Login2Action.SELECTED_FACILITY_ID, "10");
        request.addParameter("nextPage", "provider");
        request.getSession(false).setAttribute(SessionConstants.PENDING_FACILITY_SELECTION, Boolean.TRUE);
        OAuthAuthorizationSessionState.holdTokenForFacilitySelection(request.getSession(false), "requestToken123");
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10, 11));
        when(facilityDao.find(10)).thenReturn(facility);
        when(serviceRequestTokenDao.findByTokenId("requestToken123")).thenReturn(token);

        String result = action().execute();

        assertThat(result).isEqualTo("provider");
        assertThat(token.getProviderNo()).isEqualTo("999998");
        verify(serviceRequestTokenDao).merge(token);
        assertThat(OAuthAuthorizationSessionState.takeTokenHeldForFacilitySelection(request.getSession(false)))
                .isNull();
    }

    @Test
    @DisplayName("should not touch request tokens when no OAuth login is waiting")
    void shouldNotBindAnyToken_whenNoOauthTokenIsHeld() throws Exception {
        Facility facility = new Facility();
        facility.setId(10);
        request.addParameter(Login2Action.SELECTED_FACILITY_ID, "10");
        request.addParameter("nextPage", "provider");
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10, 11));
        when(facilityDao.find(10)).thenReturn(facility);

        action().execute();

        verifyNoInteractions(serviceRequestTokenDao);
    }

    @Test
    @DisplayName("should keep the held OAuth token when the facility choice is refused")
    void shouldKeepHeldOauthToken_whenFacilityIsUnauthorized() throws Exception {
        request.addParameter(Login2Action.SELECTED_FACILITY_ID, "12");
        request.addParameter("nextPage", "provider");
        OAuthAuthorizationSessionState.holdTokenForFacilitySelection(request.getSession(false), "requestToken123");
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10, 11));

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        verifyNoInteractions(serviceRequestTokenDao);
    }

    @Test
    @DisplayName("should answer the consent page with JSON when it asks for an AJAX response")
    void shouldAnswerWithJson_whenAjaxResponseIsRequested() throws Exception {
        Facility facility = new Facility();
        facility.setId(10);
        Provider provider = new Provider();
        provider.setFirstName("Test");
        provider.setLastName("Doctor");
        request.getSession(false).setAttribute("provider", provider);
        request.addParameter(Login2Action.SELECTED_FACILITY_ID, "10");
        request.addParameter("nextPage", "provider");
        request.addParameter("ajaxResponse", "true");
        request.getSession(false).setAttribute(SessionConstants.PENDING_FACILITY_SELECTION, Boolean.TRUE);
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10, 11));
        when(facilityDao.find(10)).thenReturn(facility);

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString())
                .contains("\"success\":true")
                .contains("\"providerNo\":\"999998\"")
                .contains("\"providerName\":\"" + provider.getFormattedName() + "\"");
        assertThat(request.getSession(false).getAttribute(SessionConstants.PENDING_FACILITY_SELECTION)).isNull();
        verify(serviceRequestTokenDao, never()).merge(any());
    }

    @Test
    @DisplayName("should complete the facility choice when the held OAuth request token has since expired")
    void shouldSkipBinding_whenHeldRequestTokenNoLongerExists() throws Exception {
        Facility facility = new Facility();
        facility.setId(10);
        request.addParameter(Login2Action.SELECTED_FACILITY_ID, "10");
        request.addParameter("nextPage", "provider");
        OAuthAuthorizationSessionState.holdTokenForFacilitySelection(request.getSession(false), "expiredToken");
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10, 11));
        when(facilityDao.find(10)).thenReturn(facility);
        when(serviceRequestTokenDao.findByTokenId("expiredToken")).thenReturn(null);

        String result = action().execute();

        assertThat(result).isEqualTo("provider");
        verify(serviceRequestTokenDao, never()).merge(any());
        assertThat(request.getSession(false).getAttribute(SessionConstants.CURRENT_FACILITY)).isSameAs(facility);
    }

    @Test
    @DisplayName("should answer with an empty provider name when the session holds no provider record")
    void shouldAnswerWithEmptyProviderName_whenSessionHasNoProvider() throws Exception {
        Facility facility = new Facility();
        facility.setId(10);
        request.addParameter(Login2Action.SELECTED_FACILITY_ID, "10");
        request.addParameter("ajaxResponse", "true");
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10, 11));
        when(facilityDao.find(10)).thenReturn(facility);

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getContentAsString())
                .contains("\"success\":true")
                .contains("\"providerName\":\"\"")
                .contains("\"providerNo\":\"999998\"");
    }

    private SelectFacility2Action action() {
        return new SelectFacility2Action(providerDao, facilityDao, serviceRequestTokenDao);
    }
}

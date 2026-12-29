/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.DashboardDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.dashboard.display.DisplayDashboardController;
import io.github.carlos_emr.carlos.dashboard.display.DisplayDrilldownController;
import io.github.carlos_emr.carlos.dashboard.display.beans.DashboardBean;
import io.github.carlos_emr.carlos.dashboard.display.beans.DrilldownBean;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class DashboardProviderContextUnitTest extends CarlosUnitTestBase {
    private static final String LOGIN_PROVIDER = "999998";
    private static final String PROVIDER_A = "999991";
    private static final String PROVIDER_B = "999992";

    private DashboardManagerImpl manager;
    private LoggedInInfo actor;
    private SecurityInfoManager security;
    private ProviderDao providerDao;
    private MockHttpServletResponse response;
    private void request(MockHttpServletRequest request) {
        response = new MockHttpServletResponse();
        PageRequests.open(request, response);
    }
    @BeforeEach void prepare() {
        actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn(LOGIN_PROVIDER);
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_dashboardChgUser"), eq(SecurityInfoManager.READ), isNull())).thenReturn(true);
        providerDao = createAndRegisterMock(ProviderDao.class);
        when(providerDao.providerExists(LOGIN_PROVIDER)).thenReturn(true);
        when(providerDao.providerExists(PROVIDER_A)).thenReturn(true);
        when(providerDao.providerExists(PROVIDER_B)).thenReturn(true);
        manager = new DashboardManagerImpl();
        ReflectionTestUtils.setField(manager, "securityInfoManager", security);
        manager.setProviderDao(providerDao);
    }
    @AfterEach void leaveThePageRequest() {
        PageRequests.clear();
    }
    @Test void shouldKeepSelectionWithinEachRequest_whenTwoWindowsShareOneLogin() {
        var a = new MockHttpServletRequest(); var b = new MockHttpServletRequest();
        request(a); manager.setRequestedProviderNo(actor, PROVIDER_A);
        request(b); manager.setRequestedProviderNo(actor, PROVIDER_B);
        request(a); assertEquals(PROVIDER_A, manager.getRequestedProviderNo(actor));
        request(b); assertEquals(PROVIDER_B, manager.getRequestedProviderNo(actor));
    }
    @Test void shouldUseTheWindowsExplicitProvider_afterAnotherWindowChangesProvider() {
        request(new MockHttpServletRequest()); manager.setRequestedProviderNo(actor, PROVIDER_B);
        var followup = new MockHttpServletRequest(); followup.setParameter("dashboardProviderNo", PROVIDER_A);
        request(followup); assertEquals(PROVIDER_A, manager.getRequestedProviderNo(actor));
    }
    @Test void shouldNotInheritSelection_whenNewRequestHasNoProvider() {
        request(new MockHttpServletRequest()); manager.setRequestedProviderNo(actor, PROVIDER_A);
        request(new MockHttpServletRequest()); assertNull(manager.getRequestedProviderNo(actor));
    }
    @Test void shouldIsolateConcurrentWindowSelections_withoutGlobalProviderState() throws Exception {
        var ready = new CyclicBarrier(2);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var a = workers.submit(() -> {
                request(new MockHttpServletRequest());
                try { manager.setRequestedProviderNo(actor, PROVIDER_A); ready.await(10, TimeUnit.SECONDS); return manager.getRequestedProviderNo(actor); }
                finally { PageRequests.clear(); }
            });
            var b = workers.submit(() -> {
                request(new MockHttpServletRequest());
                try { manager.setRequestedProviderNo(actor, PROVIDER_B); ready.await(10, TimeUnit.SECONDS); return manager.getRequestedProviderNo(actor); }
                finally { PageRequests.clear(); }
            });
            assertEquals(PROVIDER_A, a.get(15, TimeUnit.SECONDS));
            assertEquals(PROVIDER_B, b.get(15, TimeUnit.SECONDS));
        }
    }
    @Test void shouldReturnNoSelection_whenActorIsAbsent() {
        request(new MockHttpServletRequest()); assertNull(manager.getRequestedProviderNo(null));
    }
    @Test void shouldKeepExistingNoSelectionBehavior_forAnUnusedRequest() {
        request(new MockHttpServletRequest()); assertNull(manager.getRequestedProviderNo(actor));
    }
    @Test void shouldKeepNoSelectionOutsideAnHttpRequest_withoutRetainingState() {
        PageRequests.clear(); manager.setRequestedProviderNo(actor, PROVIDER_A);
        assertNull(manager.getRequestedProviderNo(actor));
        PageRequests.clear(); manager.setRequestedProviderNo(actor, PROVIDER_B);
        assertNull(manager.getRequestedProviderNo(actor));
    }
    @Test void shouldIgnoreASelectionWithoutAnActor() {
        request(new MockHttpServletRequest()); manager.setRequestedProviderNo(null, PROVIDER_A);
        assertNull(manager.getRequestedProviderNo(actor));
    }
    @ParameterizedTest @NullAndEmptySource
    void shouldIgnoreSelection_whenLoginIdentityIsMissing(String identity) {
        when(actor.getLoggedInProviderNo()).thenReturn(identity); request(new MockHttpServletRequest());
        manager.setRequestedProviderNo(actor, PROVIDER_A); assertNull(manager.getRequestedProviderNo(actor));
    }
    @ParameterizedTest @NullAndEmptySource @ValueSource(strings = {"  "})
    void shouldClearOnlyTheCurrentRequestSelection_whenItsValueIsBlank(String value) {
        var request = new MockHttpServletRequest(); request.setParameter("dashboardProviderNo", PROVIDER_A);
        request(request); manager.setRequestedProviderNo(actor, value); assertNull(manager.getRequestedProviderNo(actor));
    }
    @Test void shouldAllowOwnProvider_withoutPermissionToSwitchProviders() {
        when(security.hasPrivilege(any(), eq("_dashboardChgUser"), eq(SecurityInfoManager.READ), isNull())).thenReturn(false);
        var request = new MockHttpServletRequest(); request.setParameter("dashboardProviderNo", LOGIN_PROVIDER); request(request);
        assertEquals(LOGIN_PROVIDER, manager.getRequestedProviderNo(actor)); verifyNoInteractions(security);
    }
    @ParameterizedTest @ValueSource(booleans = {false, true})
    void shouldRefuseAnotherProvider_whenSwitchPermissionIsAbsentOrRevoked(boolean selectedInRequest) {
        var request = new MockHttpServletRequest(); request(request);
        if (selectedInRequest) manager.setRequestedProviderNo(actor, PROVIDER_A);
        else request.setParameter("dashboardProviderNo", PROVIDER_A);
        when(security.hasPrivilege(any(), eq("_dashboardChgUser"), eq(SecurityInfoManager.READ), isNull())).thenReturn(false);
        assertThrows(SecurityException.class, () -> manager.getRequestedProviderNo(actor));
    }
    @Test void shouldPreferTheRequestSelection_whenItsProviderChooserHasJustChanged() {
        var request = new MockHttpServletRequest(); request.setParameter("dashboardProviderNo", PROVIDER_A); request(request);
        manager.setRequestedProviderNo(actor, PROVIDER_B); assertEquals(PROVIDER_B, manager.getRequestedProviderNo(actor));
    }

    @ParameterizedTest
    @ValueSource(strings = {"' OR '1'='1", "1 UNION SELECT password FROM security--", "1234567", "bad-id", "1; DROP TABLE demographic"})
    void shouldRejectSqlInjectionOrMalformedProviderNo_beforeQueryExecution(String malicious) {
        var request = new MockHttpServletRequest();
        request.setParameter("dashboardProviderNo", malicious);
        request(request);
        assertThrows(IllegalArgumentException.class, () -> manager.getRequestedProviderNo(actor));
        assertThrows(IllegalArgumentException.class, () -> manager.setRequestedProviderNo(actor, malicious));
    }

    @Test
    void shouldRejectUnknownProviderNo_whenProviderDoesNotExist() {
        var request = new MockHttpServletRequest();
        request.setParameter("dashboardProviderNo", "777777");
        request(request);
        assertThrows(IllegalArgumentException.class, () -> manager.getRequestedProviderNo(actor));
    }

    @Test
    void shouldRequireDashboardChgUser_forWildcardProviderScope() {
        var request = new MockHttpServletRequest();
        request.setParameter("dashboardProviderNo", "%");
        request(request);
        assertEquals("%", manager.getRequestedProviderNo(actor));

        when(security.hasPrivilegeReadOnly(actor, "_team_access_privacy", SecurityInfoManager.READ, null)).thenReturn(true);
        var providerDataDao = mock(io.github.carlos_emr.carlos.commn.dao.ProviderDataDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.ProviderDataDao.class, providerDataDao);
        when(providerDataDao.findByProviderTeam(LOGIN_PROVIDER)).thenReturn(java.util.List.of());
        assertThrows(SecurityException.class, () -> manager.getRequestedProviderNo(actor));

        when(security.hasPrivilegeReadOnly(actor, "_team_access_privacy", SecurityInfoManager.READ, null)).thenReturn(false);
        when(security.hasPrivilege(any(), eq("_dashboardChgUser"), eq(SecurityInfoManager.READ), isNull())).thenReturn(false);
        assertThrows(SecurityException.class, () -> manager.getRequestedProviderNo(actor));
    }

    @ParameterizedTest
    @ValueSource(strings = {"default", "blank", "chooser", "followup"})
    void shouldKeepTheHeadingSeparateFromTheQueryOverride_whenOpeningDashboardAndDrilldown(String selection)
            throws Exception {
        String provider = (selection.equals("default") || selection.equals("blank")) ? null : PROVIDER_A;
        Provider loggedInProvider = new Provider();
        loggedInProvider.setProviderNo(LOGIN_PROVIDER);
        when(actor.getLoggedInProvider()).thenReturn(loggedInProvider);
        Provider selectedProvider = new Provider();
        selectedProvider.setProviderNo(PROVIDER_A);
        when(security.hasPrivilege(actor, "_dashboardDisplay", SecurityInfoManager.READ, null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_dashboardDrilldown", SecurityInfoManager.READ, null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_dxresearch", SecurityInfoManager.WRITE, null)).thenReturn(true);
        registerMock(SecurityInfoManager.class, security);
        var providerManager = createAndRegisterMock(ProviderManager2.class);
        when(providerManager.getProvider(actor, PROVIDER_A)).thenReturn(selectedProvider);
        var dashboards = spy(manager);
        registerMock(DashboardManager.class, dashboards);
        doReturn(mock(DashboardBean.class)).when(dashboards).getDashboard(actor, 11);
        if (provider == null) {
            doReturn(mock(DrilldownBean.class)).when(dashboards).getDrilldownData(actor, 22, "null");
        } else {
            doReturn(mock(DrilldownBean.class)).when(dashboards).getDrilldownData(actor, 22, provider, "null");
        }
        var dashboardRequest = new MockHttpServletRequest();
        dashboardRequest.setParameter("dashboardId", "11");
        if (selection.equals("chooser")) {
            dashboardRequest.setParameter("providerNo", provider);
        } else if (selection.equals("blank")) {
            dashboardRequest.setParameter("providerNo", "  ");
        } else if (selection.equals("followup")) {
            dashboardRequest.setParameter("dashboardProviderNo", provider);
        }
        LoggedInInfo.setLoggedInInfoIntoSession(dashboardRequest.getSession(), actor);
        request(dashboardRequest);

        assertEquals("success", newController(DisplayDashboardController.class).execute(dashboardRequest, response));
        Provider heading = provider == null ? loggedInProvider : selectedProvider;
        assertSame(heading, dashboardRequest.getAttribute("preferredProvider"));
        assertEquals(provider, dashboardRequest.getAttribute("dashboardProviderNo"));

        var drilldownRequest = new MockHttpServletRequest();
        drilldownRequest.setSession(dashboardRequest.getSession());
        drilldownRequest.setParameter("indicatorTemplateId", "22");
        String dashboardOverride = (String) dashboardRequest.getAttribute("dashboardProviderNo");
        if (dashboardOverride != null) {
            drilldownRequest.setParameter("dashboardProviderNo", dashboardOverride);
        }
        request(drilldownRequest);

        assertEquals("success", newController(DisplayDrilldownController.class).execute(drilldownRequest, response));
        assertSame(heading, drilldownRequest.getAttribute("preferredProvider"));
        assertEquals(provider, drilldownRequest.getAttribute("dashboardProviderNo"));
        if (provider == null) {
            verify(dashboards).getDrilldownData(actor, 22, "null");
        } else {
            verify(dashboards).getDrilldownData(actor, 22, provider, "null");
        }
    }

    /** The page of a dashboard that is not there used to fail; an empty dashboard would hide the wrong address. */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"0", "4711"})
    void shouldAnswerNotFound_whenDashboardDoesNotExist(String dashboardId) throws Exception {
        when(security.hasPrivilege(actor, "_dashboardDisplay", SecurityInfoManager.READ, null)).thenReturn(true);
        registerMock(SecurityInfoManager.class, security);
        registerMock(ProviderManager2.class, mock(ProviderManager2.class));
        registerMock(DashboardManager.class, manager);
        ReflectionTestUtils.setField(manager, "dashboardDao", mock(DashboardDao.class));
        var request = new MockHttpServletRequest();
        request.setParameter("dashboardId", dashboardId);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        var response = new MockHttpServletResponse();
        PageRequests.open(request, response);
        assertEquals("none", newController(DisplayDashboardController.class).execute(request, response));
        assertEquals(404, response.getStatus());
        assertNull(request.getAttribute("dashboard"));
    }
}

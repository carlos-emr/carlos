/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.provider.web;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.service.ProviderDocumentQueueService;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Every preference write or removal in {@code setProviderStaleDate} / {@code setTicklerPreferences} is reached
 * only from its page's POST, so each one refuses any other method before reading or storing anything. The list
 * comes from the action's own dispatch map: an entry that does not start with "view" must refuse GET, so a new
 * unguarded write fails here.
 */
@Tag("unit")
@DisplayName("Provider preference writes accept only POST")
class ProviderPropertyControllerMethodGuardUnitTest extends CarlosUnitTestBase {
    private UserPropertyDAO properties;
    private ProviderDao providers;
    private ProviderManager2 providerManager;
    private SecurityInfoManager security;
    private LoggedInInfo login;
    private MockedStatic<LoggedInInfo> loggedIn;

    @BeforeEach
    void setUp() {
        properties = mock(UserPropertyDAO.class);
        providers = mock(ProviderDao.class);
        providerManager = mock(ProviderManager2.class);
        security = mock(SecurityInfoManager.class);
        login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("owner");
        registerMock(UserPropertyDAO.class, properties);
        registerMock(ProviderDao.class, providers);
        registerMock(ProviderManager2.class, providerManager);
        registerMock(SecurityInfoManager.class, security);
        loggedIn = mockStatic(LoggedInInfo.class);
        loggedIn.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(login);
    }

    @AfterEach
    void tearDown() {
        if (loggedIn != null) loggedIn.close();
    }

    private ProviderPropertyController actionFor() {
        ProviderPropertyController action = newController(ProviderPropertyController.class);
        action.init();
        return action;
    }

    @SuppressWarnings("unchecked")
    private List<String> writeDispatches() throws Exception {
        ProviderPropertyController action = actionFor();
        Field field = ProviderPropertyController.class.getDeclaredField("methodMap");
        field.setAccessible(true);
        return ((Map<String, ?>) field.get(action)).keySet().stream().filter(name -> !name.startsWith("view")).sorted().toList();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT"})
    @DisplayName("should answer 405 and touch nothing for every write dispatch on a method other than POST")
    void shouldRefuseEveryWriteDispatch_whenNotPost(String httpMethod) throws Exception {
        List<String> dispatches = writeDispatches();
        assertThat(dispatches).containsExactlyInAnyOrder("saveRxProfileView", "saveDefaultDocQueue", "saveOntarioMDId", "saveLabRecallPrefs", "saveLabMacroPrefs",
                        "saveTicklerTaskAssignee", "setOfferFileForOthersPref", "setAllowOthersFileForYouPref");

        SoftAssertions soft = new SoftAssertions();
        for (String dispatch : dispatches) {
            MockHttpServletRequest request = new MockHttpServletRequest(httpMethod, "/setProviderStaleDate");
            request.setParameter("method", dispatch);
            MockHttpServletResponse response = new MockHttpServletResponse();

            String result = actionFor().execute(request, response, PageRequests.messages());

            soft.assertThat(result).as("%s %s result", httpMethod, dispatch).isEqualTo("none");
            soft.assertThat(response.getStatus()).as("%s %s status", httpMethod, dispatch).isEqualTo(405);
            soft.assertThat(response.getHeader("Allow")).as("%s %s Allow", httpMethod, dispatch).isEqualTo("POST");
        }
        soft.assertAll();
        verifyNoInteractions(properties, providers, providerManager, security);
    }

    @Test
    @DisplayName("should still run a write dispatch on POST when _pref w is granted")
    void shouldRunWriteDispatch_onPost() {
        when(security.hasPrivilege(login, "_pref", SecurityInfoManager.WRITE, null)).thenReturn(true);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/setProviderStaleDate");
        request.setParameter("method", "saveOntarioMDId");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(actionFor().execute(request, response, PageRequests.messages())).isEqualTo("gen");

        verify(properties).getProp("owner", io.github.carlos_emr.carlos.commn.model.UserProperty.ONTARIO_MD_USERNAME);
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("should keep the view dispatches open to GET when _pref r is granted")
    void shouldOpenViewDispatch_onGet() {
        when(security.hasPrivilege(login, "_pref", SecurityInfoManager.READ, null)).thenReturn(true);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/setProviderStaleDate");
        request.setParameter("method", "viewOntarioMDId");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(actionFor().execute(request, response, PageRequests.messages())).isNotEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("should refuse GET view dispatch when _pref r is missing")
    void shouldThrowSecurityException_whenPrefReadMissing() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/setProviderStaleDate");
        request.setParameter("method", "viewOntarioMDId");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThatThrownBy(() -> actionFor().execute(request, response, PageRequests.messages()))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_pref)");
        verifyNoInteractions(properties);
    }

    @Test
    @DisplayName("should refuse POST write dispatch when _pref w is missing")
    void shouldThrowSecurityException_whenPrefWriteMissing() {
        when(security.hasPrivilege(login, "_pref", SecurityInfoManager.READ, null)).thenReturn(true);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/setProviderStaleDate");
        request.setParameter("method", "saveOntarioMDId");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThatThrownBy(() -> actionFor().execute(request, response, PageRequests.messages()))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_pref)");
        verifyNoInteractions(properties);
    }

    @Test
    @SuppressWarnings("unchecked")
    @DisplayName("should fail closed without a valid session and bind provider session across every preference handler")
    void shouldRequireValidSession_forEveryPreferenceHandler() throws Exception {
        for (Class<?> behindAHandler : List.of(ProviderDocumentQueueService.class, QueueDao.class, ProviderSiteDao.class)) {
            createAndRegisterMock(behindAHandler);
        }
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/setProviderStaleDate");

        ProviderPropertyController action = actionFor();

        // Missing LoggedInInfo throws SecurityException on direct handler invocation
        loggedIn.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(null);
        assertThatThrownBy(() -> action.viewOntarioMDId(request))
                .isInstanceOf(SecurityException.class)
                .hasMessage("No valid session found");

        // LoggedInInfo with null providerNo also fails closed
        LoggedInInfo nullProviderLogin = mock(LoggedInInfo.class);
        when(nullProviderLogin.getLoggedInProviderNo()).thenReturn(null);
        loggedIn.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(nullProviderLogin);
        assertThatThrownBy(() -> action.viewOntarioMDId(request))
                .isInstanceOf(SecurityException.class)
                .hasMessage("No valid session found");

        // A valid session reaches session lookup on every registered preference handler
        loggedIn.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(login);
        when(security.hasPrivilege(eq(login), anyString(), anyString(), isNull())).thenReturn(true);

        Field field = ProviderPropertyController.class.getDeclaredField("methodMap");
        field.setAccessible(true);
        Map<String, ProviderPropertyController.Handler> dispatches =
                (Map<String, ProviderPropertyController.Handler>) field.get(action);
        // The two lab filing preferences refuse a request without a value before they look at the session.
        request.setParameter("value", "true");
        SoftAssertions reached = new SoftAssertions();
        dispatches.keySet().forEach(name -> {
            loggedIn.clearInvocations();
            try {
                dispatches.get(name).handle(request, new MockHttpServletResponse(), PageRequests.messages());
            } catch (RuntimeException ignored) {
                // Handlers with missing downstream form beans/DAOs still exercise the opening session check.
            }
            reached.assertThatCode(() -> loggedIn.verify(
                    () -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)), atLeastOnce()))
                    .as("session check of %s", name).doesNotThrowAnyException();
        });
        reached.assertAll();
        // Also cover direct public helpers not in methodMap if any
        try {
            action.viewOntarioMDId(request);
        } catch (RuntimeException ignored) {
            // Covered
        }
    }
}

/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.dao.MessageTblDao;
import io.github.carlos_emr.carlos.commn.dao.MsgDemoMapDao;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LogEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
@Tag("security")
@DisplayName("MsgDisplayDemographicMessagesController")
class MsgDisplayDemographicMessagesControllerUnitTest extends CarlosUnitTestBase {

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRejectUnlinkBeforeLoadingOrChangingMessages_whenRequestIsNotPost(String method) throws Exception {
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        MessageTblDao messages = createAndRegisterMock(MessageTblDao.class);
        MsgDemoMapDao mappings = createAndRegisterMock(MsgDemoMapDao.class);
        LoggedInInfo login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(login, "_msg", "r", null)).thenReturn(true);
        when(security.hasPrivilege(login, "_msg", "r", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_demographic", "r", "101")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(login, 101)).thenReturn(true);
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/messenger/DisplayDemographicMessages");
        request.setParameter("demographic_no", "101");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        MsgSessionBean bean = new MsgSessionBean();
        bean.setProviderNo("999998");
        request.getSession().setAttribute("msgSessionBean", bean);
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<CurrentRequest> servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            MsgDisplayDemographicMessagesController action = newController(MsgDisplayDemographicMessagesController.class);
            action.setMessageNo(new String[]{"100"});

            assertThat(action.execute()).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            verifyNoInteractions(messages, mappings);
        }
    }

    @Test
    @DisplayName("should use the stored provider name and session provider number")
    void shouldSanitizeProviderValue_whenCreatingSessionBeanDebugLog() throws Exception {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/demographic/messages");
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.getSession(true).setAttribute("user", "999998\r\nforged-provider");
        request.addParameter("userName", "Untrusted");
        MsgSessionBean draft = new MsgSessionBean();
        draft.setProviderNo("999998");
        draft.setSubject("Unsent");
        draft.setMessage("Draft body");
        request.getSession().setAttribute("msgSessionBean", draft);
        var providers = createAndRegisterMock(io.github.carlos_emr.carlos.managers.ProviderManager2.class);
        var provider = new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setFirstName("Unit");
        provider.setLastName("Test");
        request.addParameter("demographic_no", "123");
        LoggedInInfo login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        when(providers.getProvider(login, "999998")).thenReturn(provider);
        when(securityInfoManager.hasPrivilege(login, "_msg", "r", "123")).thenReturn(true);
        when(securityInfoManager.hasPrivilege(login, "_demographic", "r", "123")).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(login, 123)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_msg"), eq("r"), isNull())).thenReturn(true);

        try (MockedStatic<CurrentRequest> servletActionContext = mockStatic(CurrentRequest.class);
             LogCapture capture = LogCapture.forLogger(MsgDisplayDemographicMessagesController.class)) {
            servletActionContext.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContext.when(CurrentRequest::getResponse).thenReturn(response);

            MsgDisplayDemographicMessagesController action = newController(MsgDisplayDemographicMessagesController.class);

            assertThat(action.execute()).isEqualTo("demoMsg");

            MsgSessionBean stored = (MsgSessionBean) request.getSession().getAttribute("msgSessionBean");
            assertThat(stored).isSameAs(draft);
            assertThat(stored.getMessage()).isEqualTo("Draft body");
            assertThat(stored.getSubject()).isEqualTo("Unsent");
            assertThat(stored.getProviderNo()).isEqualTo("999998");
            assertThat(stored.getUserName()).isEqualTo("Unit Test");
            assertThat(capture.messages()).noneMatch(line -> line.contains("forged-provider"));
        }
    }

    @Test
    @DisplayName("should omit demographic number when rejecting non numeric value")
    void shouldOmitDemographicNumber_whenRejectingNonNumericValue() throws Exception {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/demographic/messages");
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.getSession(true).setAttribute("user", "999998");
        request.addParameter("userName", "Unit Test");
        request.addParameter("demographic_no", "123\r\nforged-demo");
        when(securityInfoManager.hasPrivilege(any(), eq("_msg"), eq("r"), isNull())).thenReturn(true);

        try (MockedStatic<CurrentRequest> servletActionContext = mockStatic(CurrentRequest.class);
             LogCapture capture = LogCapture.forLogger(MsgDisplayDemographicMessagesController.class)) {
            servletActionContext.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContext.when(CurrentRequest::getResponse).thenReturn(response);

            MsgDisplayDemographicMessagesController action = newController(MsgDisplayDemographicMessagesController.class);

            assertThat(action.execute()).isEqualTo("none");
            assertThat(response.getStatus()).isEqualTo(404);

            LogEvent event = capture.events().stream()
                    .filter(e -> e.getMessage().getFormattedMessage().startsWith("Invalid non-numeric demographic_no"))
                    .findFirst()
                    .orElseThrow();
            // A malformed patient number is a client fault: WARN, so the server-log audit does not flag it.
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            String logged = event.getMessage().getFormattedMessage();
            assertThat(logged).doesNotContain("\r").doesNotContain("\n");
            assertThat(logged).doesNotContain("123\r\nforged-demo", "123\\r\\nforged-demo", "forged-demo");
        }
    }

    @Test
    @DisplayName("should answer not found when demographic number is missing")
    void shouldAnswerNotFound_whenDemographicNumberIsMissing() throws Exception {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        ProviderManager2 providerManager = mock(ProviderManager2.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(ProviderManager2.class, providerManager);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/messenger/DisplayDemographicMessages");
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.getSession(true).setAttribute("user", "999998");
        when(securityInfoManager.hasPrivilege(any(), eq("_msg"), eq("r"), isNull())).thenReturn(true);

        try (MockedStatic<CurrentRequest> servletActionContext = mockStatic(CurrentRequest.class)) {
            servletActionContext.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContext.when(CurrentRequest::getResponse).thenReturn(response);

            MsgDisplayDemographicMessagesController action = newController(MsgDisplayDemographicMessagesController.class);

            assertThat(action.execute()).isEqualTo("none");
            assertThat(response.getStatus()).isEqualTo(404);
            verifyNoInteractions(providerManager);
        }
    }

    @Test
    void shouldRollBackEarlierUnlinks_whenTheLastRemovalFails() {
        var login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        var providers = createAndRegisterMock(io.github.carlos_emr.carlos.managers.ProviderManager2.class);
        when(providers.getProvider(login, "999998")).thenReturn(new io.github.carlos_emr.carlos.commn.model.Provider());
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(login, "_msg", "r", (String) null)).thenReturn(true);
        when(security.hasPrivilege(login, "_msg", "w", (String) null)).thenReturn(true);
        var mappings = createAndRegisterMock(MsgDemoMapDao.class);
        var transactions = createAndRegisterMock(org.springframework.transaction.PlatformTransactionManager.class);
        var status = mock(org.springframework.transaction.TransactionStatus.class);
        when(transactions.getTransaction(any())).thenReturn(status);
        var request = new MockHttpServletRequest("POST", "/demographic/messages");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        request.addParameter("demographic_no", "123");
        try (var servlet = mockStatic(CurrentRequest.class); var access = mockStatic(MsgAttachmentAccess.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());
            access.when(() -> MsgAttachmentAccess.canReadChart(login, "123")).thenReturn(true);
            var message = mock(io.github.carlos_emr.carlos.commn.model.MessageTbl.class);
            access.when(() -> MsgAttachmentAccess.find(login, 41)).thenReturn(message);
            access.when(() -> MsgAttachmentAccess.find(login, 42)).thenReturn(message);
            org.mockito.Mockito.doThrow(new IllegalStateException()).when(mappings).remove(42, 123);
            var action = newController(MsgDisplayDemographicMessagesController.class);
            action.setMessageNo(new String[]{"41", "42"});
            org.assertj.core.api.Assertions.assertThatThrownBy(action::execute).isInstanceOf(IllegalStateException.class);
            org.mockito.Mockito.verify(mappings).remove(41, 123);
            org.mockito.Mockito.verify(transactions).rollback(status);
            org.mockito.Mockito.verify(transactions, org.mockito.Mockito.never()).commit(any());
        }
    }

    @Test
    @DisplayName("should show the messages without unlinking any when the selection is empty")
    void shouldShowMessagesWithoutUnlinking_whenSelectionIsEmpty() throws Exception {
        var mappings = createAndRegisterMock(MsgDemoMapDao.class);
        var display = displayRequest("GET", knownProvider());

        assertThat(display.run(new String[0])).isEqualTo("demoMsg");

        verifyNoInteractions(mappings);
    }

    @Test
    @DisplayName("should refuse the page when the session provider has no provider record")
    void shouldRefusePage_whenSessionProviderHasNoRecord() {
        var display = displayRequest("GET", null);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> display.run(null))
                .isInstanceOf(SecurityException.class);
        assertThat(display.request().getSession().getAttribute("msgSessionBean")).isNull();
    }

    @Test
    @DisplayName("should start a new message session when none is stored")
    void shouldStartNewMessageSession_whenNoneIsStored() throws Exception {
        var display = displayRequest("GET", knownProvider());

        assertThat(display.run(null)).isEqualTo("demoMsg");

        MsgSessionBean stored = (MsgSessionBean) display.request().getSession().getAttribute("msgSessionBean");
        assertThat(stored.getProviderNo()).isEqualTo("999998");
        assertThat(stored.getDemographic_no()).isEqualTo("123");
        assertThat(stored.getUserName()).isEqualTo("FAKE-Unit FAKE-Test");
    }

    @Test
    @DisplayName("should not carry another provider's unsent draft into this session")
    void shouldStartNewMessageSession_whenStoredDraftBelongsToAnotherProvider() throws Exception {
        var display = displayRequest("GET", knownProvider());
        MsgSessionBean draft = new MsgSessionBean();
        draft.setProviderNo("111111");
        draft.setMessage("FAKE draft of another provider");
        display.request().getSession().setAttribute("msgSessionBean", draft);

        assertThat(display.run(null)).isEqualTo("demoMsg");

        MsgSessionBean stored = (MsgSessionBean) display.request().getSession().getAttribute("msgSessionBean");
        assertThat(stored).isNotSameAs(draft);
        assertThat(stored.getProviderNo()).isEqualTo("999998");
        assertThat(stored.getMessage()).isNotEqualTo("FAKE draft of another provider");
    }

    private static io.github.carlos_emr.carlos.commn.model.Provider knownProvider() {
        var provider = new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setFirstName("FAKE-Unit");
        provider.setLastName("FAKE-Test");
        return provider;
    }

    /** A logged-in display request for patient 123 whose chart the provider may read. */
    private Display displayRequest(String method, io.github.carlos_emr.carlos.commn.model.Provider provider) {
        LoggedInInfo login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(login, "_msg", "r", (String) null)).thenReturn(true);
        var providers = createAndRegisterMock(ProviderManager2.class);
        when(providers.getProvider(login, "999998")).thenReturn(provider);
        var request = new MockHttpServletRequest(method, "/messenger/DisplayDemographicMessages");
        request.addParameter("demographic_no", "123");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        return new Display(request, login);
    }

    private record Display(MockHttpServletRequest request, LoggedInInfo login) {
        /** Runs the action; it reads the request when it is constructed, so build it inside the mock. */
        String run(String[] selection) throws Exception {
            try (var servlet = mockStatic(CurrentRequest.class); var access = mockStatic(MsgAttachmentAccess.class)) {
                servlet.when(CurrentRequest::getRequest).thenReturn(request);
                servlet.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());
                access.when(() -> MsgAttachmentAccess.canReadChart(login, "123")).thenReturn(true);
                var action = newController(MsgDisplayDemographicMessagesController.class);
                if (selection != null) {
                    action.setMessageNo(selection);
                }
                return action.execute();
            }
        }
    }
}

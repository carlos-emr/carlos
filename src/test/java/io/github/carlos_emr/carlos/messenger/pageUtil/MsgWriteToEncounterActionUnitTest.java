/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link MsgWriteToEncounter2Action} sends the browser from a message to the encounter page for the patient the
 * message is about. Pinned here: the two 401 refusals (no session, no provider in it), the {@code _msg} read
 * refusal, the exact redirect it builds (every value from the request or session URI-encoded, the date of the day,
 * the optional encounter type) and the audit line that goes with it. The encounter page it lands on is not run.
 * All values are made up.
 */
@Tag("unit")
@Tag("messenger")
class MsgWriteToEncounterActionUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> servletContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockedStatic<LogAction> logActionMock;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        request = new MockHttpServletRequest("GET", "/carlos/messenger/WriteToEncounter");
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();

        servletContextMock = mockStatic(ServletActionContext.class);
        servletContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        logActionMock = mockStatic(LogAction.class);
    }

    @AfterEach
    void tearDown() {
        if (logActionMock != null) {
            logActionMock.close();
        }
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletContextMock != null) {
            servletContextMock.close();
        }
    }

    private void grantMessageRead() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_msg", "r", null)).thenReturn(true);
    }

    /** Provider "10001" in the session, as the login puts it. */
    private void signedInProvider() {
        request.getSession().setAttribute("user", "10001");
        request.getSession().setAttribute("userfirstname", "Fake");
        request.getSession().setAttribute("userlastname", "Provider");
    }

    private static String today() {
        LocalDate date = LocalDate.now();
        return date.getYear() + "-" + date.getMonthValue() + "-" + date.getDayOfMonth();
    }

    private void assertNothingWasSentOrLogged() {
        assertThat(response.getRedirectedUrl()).isNull();
        logActionMock.verifyNoInteractions();
    }

    // ---- refusals ------------------------------------------------------------------------------------------

    @Test
    void shouldAnswer401WithoutAskingAboutPrivileges_whenThereIsNoLoggedInSession() throws Exception {
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);
        signedInProvider();
        MsgWriteToEncounter2Action action = new MsgWriteToEncounter2Action(securityInfoManager);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_UNAUTHORIZED);
        verifyNoInteractions(securityInfoManager);
        assertNothingWasSentOrLogged();
    }

    @Test
    void shouldThrowSecurityException_whenMessageReadIsMissing() {
        signedInProvider();
        MsgWriteToEncounter2Action action = new MsgWriteToEncounter2Action(securityInfoManager);

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_msg r)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_msg", "r", null);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertNothingWasSentOrLogged();
    }

    @Test
    void shouldAnswer401_whenTheSessionHoldsNoProvider() throws Exception {
        grantMessageRead();
        request.setParameter("demographic_no", "555");
        MsgWriteToEncounter2Action action = new MsgWriteToEncounter2Action(securityInfoManager);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_UNAUTHORIZED);
        assertNothingWasSentOrLogged();
    }

    // ---- the redirect -------------------------------------------------------------------------------------

    @Test
    void shouldRedirectToTheEncounterPageWithTheRequestAndSessionValues_whenSignedInWithMessageRead() throws Exception {
        grantMessageRead();
        signedInProvider();
        request.setParameter("demographic_no", "555");
        request.setParameter("msgId", "77");
        MsgWriteToEncounter2Action action = new MsgWriteToEncounter2Action(securityInfoManager);
        String before = today();

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        String after = today();
        String url = response.getRedirectedUrl();
        String head = "/carlos/encounter/IncomingEncounter?providerNo=10001&appointmentNo=&demographicNo=555"
                + "&curProviderNo=10001&reason=messenger&userName=Fake%20Provider&curDate=";
        String tail = "&appointmentDate=&startTime=&status=&msgId=77";
        // The date is the day's, unpadded; accept either side of a midnight that falls during the run.
        assertThat(url).startsWith(head).endsWith(tail);
        assertThat(url.substring(head.length(), url.length() - tail.length())).isIn(before, after);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FOUND);
    }

    @Test
    void shouldAddTheEncounterTypeEncoded_whenOneIsSent() throws Exception {
        grantMessageRead();
        signedInProvider();
        request.setParameter("encType", "face to face & more");
        MsgWriteToEncounter2Action action = new MsgWriteToEncounter2Action(securityInfoManager);

        action.execute();

        assertThat(response.getRedirectedUrl()).endsWith("&msgId=&encType=face%20to%20face%20%26%20more");
    }

    @Test
    void shouldLeaveOutTheEncounterType_whenNoneIsSent() throws Exception {
        grantMessageRead();
        signedInProvider();
        MsgWriteToEncounter2Action action = new MsgWriteToEncounter2Action(securityInfoManager);

        action.execute();

        assertThat(response.getRedirectedUrl()).doesNotContain("encType").endsWith("&msgId=");
    }

    @Test
    void shouldSendEmptyValuesAndABlankName_whenTheRequestAndSessionLackThem() throws Exception {
        grantMessageRead();
        request.getSession().setAttribute("user", "10001");
        MsgWriteToEncounter2Action action = new MsgWriteToEncounter2Action(securityInfoManager);

        action.execute();

        assertThat(response.getRedirectedUrl())
                .contains("&demographicNo=&curProviderNo=10001&reason=messenger&userName=%20&curDate=")
                .endsWith("&appointmentDate=&startTime=&status=&msgId=");
    }

    @Test
    void shouldEncodeWhatTheRequestAndSessionCarry_whenTheyHoldReservedCharacters() throws Exception {
        grantMessageRead();
        request.getSession().setAttribute("user", "10 01&x=1");
        request.getSession().setAttribute("userfirstname", "Fa&ke");
        request.getSession().setAttribute("userlastname", "Pro#vider");
        request.setParameter("demographic_no", "5 5&evil=1");
        request.setParameter("msgId", "7/7?");
        MsgWriteToEncounter2Action action = new MsgWriteToEncounter2Action(securityInfoManager);

        action.execute();

        String url = response.getRedirectedUrl();
        assertThat(url)
                .contains("?providerNo=10%2001%26x%3D1&appointmentNo=&demographicNo=5%205%26evil%3D1")
                .contains("&curProviderNo=10%2001%26x%3D1&reason=messenger&userName=Fa%26ke%20Pro%23vider&curDate=")
                .endsWith("&msgId=7%2F7%3F");
        assertThat(url).doesNotContain("evil=1").doesNotContain("x=1&");
    }

    // ---- the audit line -----------------------------------------------------------------------------------

    @Test
    void shouldRecordAnAuditLineForThePatient_whenItRedirects() throws Exception {
        grantMessageRead();
        signedInProvider();
        request.setParameter("demographic_no", "555");
        MsgWriteToEncounter2Action action = new MsgWriteToEncounter2Action(securityInfoManager);

        action.execute();

        logActionMock.verify(() -> LogAction.addLogSynchronous(loggedInInfo, "MsgWriteToEncounter2Action",
                "demographicNo=555"));
        assertThat(response.getRedirectedUrl()).isNotNull();
    }
}

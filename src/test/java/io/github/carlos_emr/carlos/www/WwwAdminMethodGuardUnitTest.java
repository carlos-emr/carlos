/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.www;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dto.ClinicMessageFormDto;
import io.github.carlos_emr.carlos.commn.dto.IssueAdminFormDto;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.commn.model.SystemMessage;
import io.github.carlos_emr.carlos.managers.ClinicMessageManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.services.IssueAdminManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

/**
 * Unit tests verifying POST enforcement, privilege checks, read-path preservation, and authorized
 * POST writes across {@code www} admin actions ({@link IssueAdminController}, {@link ClinicMessageController}).
 *
 * @since 2026-12-04
 */
@Tag("unit")
@Tag("fast")
class WwwAdminMethodGuardUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private IssueAdminManager issueAdminManager;
    private SecRoleDao secRoleDao;
    private ClinicMessageManager clinicMessageManager;
    private SiteDao siteDao;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<CurrentRequest> servletContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        issueAdminManager = createAndRegisterMock(IssueAdminManager.class);
        secRoleDao = createAndRegisterMock(SecRoleDao.class);
        clinicMessageManager = createAndRegisterMock(ClinicMessageManager.class);
        siteDao = createAndRegisterMock(SiteDao.class);

        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)).thenReturn(true);

        request = new MockHttpServletRequest("GET", "/carlos/admin");
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();

        servletContextMock = mockStatic(CurrentRequest.class);
        servletContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletContextMock.when(CurrentRequest::getResponse).thenReturn(response);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletContextMock != null) {
            servletContextMock.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRejectNonPostMutations_acrossAllWwwAdminActions(String httpMethod) {
        request.setMethod(httpMethod);

        IssueAdminController issueAdmin = newController(IssueAdminController.class);
        request.setParameter("method", "save");
        assertThat(issueAdmin.execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");

        response.reset();
        request.setParameter("method", "delete");
        assertThat(issueAdmin.execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);

        ClinicMessageController clinicMessage = newController(ClinicMessageController.class);
        for (String verb : List.of("save", "expire", "delete")) {
            response.reset();
            request.setParameter("method", verb);
            assertThat(clinicMessage.execute()).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }

        verifyNoInteractions(issueAdminManager, clinicMessageManager);
    }

    @Test
    void shouldThrowSecurityExceptionBeforeMethodRefusal_onUnauthorizedClinicMessageSave() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(false);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.systemMessage", "w", null)).thenReturn(false);
        request.setMethod("GET");
        request.setParameter("method", "save");

        ClinicMessageController clinicMessage = newController(ClinicMessageController.class);
        assertThatThrownBy(clinicMessage::execute).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldPreserveGetReadsAndAuthorizedPostMutations_forIssueAndClinicMessageActions() {
        request.setMethod("GET");
        when(issueAdminManager.getIssueAdmins()).thenReturn(List.of());
        SecRole role = new SecRole();
        role.setName("doctor");
        when(secRoleDao.findAll()).thenReturn(List.of(role));
        when(clinicMessageManager.getMessagesForAdmin(loggedInInfo)).thenReturn(List.of());
        when(siteDao.getAllSites()).thenReturn(List.of());

        assertThat(newController(IssueAdminController.class).execute()).isEqualTo("list");
        request.setParameter("method", "edit");
        assertThat(newController(IssueAdminController.class).execute()).isEqualTo("edit");
        request.removeAllParameters();
        assertThat(newController(ClinicMessageController.class).execute()).isEqualTo("list");

        request.setMethod("POST");
        request.removeAllParameters();
        request.setParameter("method", "save");
        IssueAdminFormDto issue = new IssueAdminFormDto();
        issue.setCode("FAKE01");
        issue.setDescription("Custom issue");
        issue.setRole(role.getName());
        IssueAdminController issueAction = new IssueAdminController(registered(IssueAdminManager.class), registered(SecRoleDao.class), registered(SecurityInfoManager.class)) {
            @Override
            public String getText(String aTextName) {
                return aTextName;
            }
        };
        issueAction.setIssueAdmin(issue);
        assertThat(issueAction.execute()).isEqualTo("list");
        verify(issueAdminManager).saveIssueAdmin(argThat(saved ->
                saved != null && "FAKE01".equals(saved.getCode()) && Issue.CUSTOM_ISSUE.equals(saved.getType())
                        && role.getName().equals(saved.getRole())));

        Issue deletable = new Issue();
        deletable.setId(12L);
        deletable.setType(Issue.CUSTOM_ISSUE);
        when(issueAdminManager.getIssueAdmin("12")).thenReturn(deletable);
        request.setParameter("method", "delete");
        request.setParameter("issueAdmin.id", "12");
        assertThat(issueAction.execute()).isEqualTo("list");
        verify(issueAdminManager).removeIssueAdmin("12");

        ClinicMessageFormDto msgForm = new ClinicMessageFormDto();
        msgForm.setMessage("FAKE clinic banner");
        msgForm.setExpiryDate("2099-12-31");
        msgForm.setExpiryTime("23:59");
        SystemMessage persisted = new SystemMessage();
        persisted.setId(55);
        when(clinicMessageManager.saveMessage(eq(loggedInInfo), isNull(), eq("FAKE clinic banner"), isNull(), any(Date.class)))
                .thenReturn(persisted);
        ClinicMessageController msgAction = new ClinicMessageController(registered(ClinicMessageManager.class), registered(SecurityInfoManager.class), registered(SiteDao.class)) {
            @Override
            public String getText(String aTextName) {
                return aTextName;
            }
        };
        org.springframework.test.util.ReflectionTestUtils.setField(msgAction, "clinicMessage", msgForm);
        request.removeAllParameters();
        request.setParameter("method", "save");
        assertThat(msgAction.execute()).isEqualTo("list");
        verify(clinicMessageManager).saveMessage(eq(loggedInInfo), isNull(), eq("FAKE clinic banner"), isNull(), any(Date.class));
    }
}

/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.www;

import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.commn.dao.FacilityDao;
import io.github.carlos_emr.carlos.commn.dao.FacilityMessageDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.dao.SystemMessageDao;
import io.github.carlos_emr.carlos.commn.dto.FacilityMessageFormDto;
import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.commn.model.FacilityMessage;
import io.github.carlos_emr.carlos.commn.model.SystemMessage;
import io.github.carlos_emr.carlos.daos.DefaultIssueDao;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.DefaultIssue;
import io.github.carlos_emr.carlos.services.IssueAdminManager;
import io.github.carlos_emr.carlos.services.OrganizationMessageManager;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests verifying POST enforcement, privilege checks, read-path
 * preservation, and authorized POST saves/deletes across {@code www} admin
 * actions ({@link IssueAdmin2Action}, {@link SystemMessage2Action},
 * {@link OrganizationMessage2Action}, {@link DefaultEncounterIssue2Action}).
 *
 * @since 2026-12-04
 */
@Tag("unit")
@Tag("fast")
class WwwAdminMethodGuardUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private IssueAdminManager issueAdminManager;
    private SecRoleDao secRoleDao;
    private SystemMessageDao systemMessageDao;
    private OrganizationMessageManager orgMsgManager;
    private FacilityDao facilityDao;
    private DefaultIssueDao defaultIssueDao;
    private IssueDAO issueDao;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> servletContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        issueAdminManager = createAndRegisterMock(IssueAdminManager.class);
        secRoleDao = createAndRegisterMock(SecRoleDao.class);
        systemMessageDao = createAndRegisterMock(SystemMessageDao.class);
        orgMsgManager = createAndRegisterMock(OrganizationMessageManager.class);
        facilityDao = createAndRegisterMock(FacilityDao.class);
        createAndRegisterMock(FacilityMessageDao.class);
        createAndRegisterMock(ProgramManager.class);
        createAndRegisterMock(ProgramManager2.class);
        defaultIssueDao = createAndRegisterMock(DefaultIssueDao.class);
        issueDao = createAndRegisterMock(IssueDAO.class);

        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)).thenReturn(true);

        request = new MockHttpServletRequest("GET", "/carlos/admin");
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();

        servletContextMock = mockStatic(ServletActionContext.class);
        servletContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletContextMock.when(ServletActionContext::getResponse).thenReturn(response);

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

        IssueAdmin2Action issueAdmin = new IssueAdmin2Action();
        request.setParameter("method", "save");
        assertThat(issueAdmin.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");

        response.reset();
        request.setParameter("method", "delete");
        assertThat(issueAdmin.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);

        SystemMessage2Action systemMessage = new SystemMessage2Action();
        response.reset();
        request.setParameter("method", "save");
        assertThat(systemMessage.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        response.reset();
        assertThat(systemMessage.save()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);

        OrganizationMessage2Action orgMessage = new OrganizationMessage2Action();
        response.reset();
        request.setParameter("method", "save");
        assertThat(orgMessage.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        response.reset();
        assertThat(orgMessage.save()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);

        DefaultEncounterIssue2Action defaultIssue = new DefaultEncounterIssue2Action();
        response.reset();
        request.setParameter("method", "save");
        assertThat(defaultIssue.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        response.reset();
        request.setParameter("method", "remove");
        assertThat(defaultIssue.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);

        verifyNoInteractions(issueAdminManager, systemMessageDao, orgMsgManager, defaultIssueDao, issueDao);
    }

    @Test
    void shouldThrowSecurityExceptionBeforeMethodRefusal_onUnauthorizedSystemOrOrgMessageSave() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(false);
        request.setMethod("GET");
        request.setParameter("method", "save");

        SystemMessage2Action systemMessage = new SystemMessage2Action();
        OrganizationMessage2Action organizationMessage = new OrganizationMessage2Action();
        DefaultEncounterIssue2Action defaultEncounterIssue = new DefaultEncounterIssue2Action();

        assertThatThrownBy(systemMessage::execute).isInstanceOf(SecurityException.class);
        assertThatThrownBy(organizationMessage::execute).isInstanceOf(SecurityException.class);
        assertThatThrownBy(defaultEncounterIssue::execute).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldPreserveGetReadsAndAuthorizedPostMutations_forIssueAndMessageActions() {
        request.setMethod("GET");
        when(issueAdminManager.getIssueAdmins()).thenReturn(List.of());
        when(secRoleDao.findAll()).thenReturn(List.of());
        when(systemMessageDao.findAll()).thenReturn(List.of());
        when(defaultIssueDao.findAll()).thenReturn(List.of());
        when(orgMsgManager.getMessages()).thenReturn(List.of());

        assertThat(new IssueAdmin2Action().execute()).isEqualTo("list");
        request.setParameter("method", "edit");
        assertThat(new IssueAdmin2Action().execute()).isEqualTo("edit");
        request.removeAllParameters();
        assertThat(new SystemMessage2Action().execute()).isEqualTo("list");
        assertThat(new OrganizationMessage2Action().execute()).isEqualTo("list");
        request.setParameter("method", "editRemove");
        assertThat(new DefaultEncounterIssue2Action().execute()).isEqualTo("editRemove");

        request.setMethod("POST");
        request.removeAllParameters();
        request.setParameter("method", "save");
        io.github.carlos_emr.carlos.commn.dto.IssueAdminFormDto issue =
                new io.github.carlos_emr.carlos.commn.dto.IssueAdminFormDto();
        issue.setCode("FAKE01");
        IssueAdmin2Action issueAction = new IssueAdmin2Action() {
            @Override
            public String getText(String aTextName) {
                return aTextName;
            }
        };
        issueAction.setIssueAdmin(issue);
        assertThat(issueAction.execute()).isEqualTo("list");
        verify(issueAdminManager).saveIssueAdmin(argThat(saved -> saved != null && "FAKE01".equals(saved.getCode())));

        request.setParameter("method", "delete");
        request.setParameter("issueAdmin.id", "12");
        assertThat(issueAction.execute()).isEqualTo("list");
        verify(issueAdminManager).removeIssueAdmin("12");

        SystemMessage msg = new SystemMessage();
        msg.setMessage("FAKE system msg");
        SystemMessage2Action sysAction = new SystemMessage2Action() {
            @Override
            public String getText(String aTextName) {
                return aTextName;
            }
        };
        sysAction.setSystem_message(msg);
        request.setParameter("method", "save");
        assertThat(sysAction.execute()).isEqualTo("list");
        verify(systemMessageDao).persist(msg);

        Facility facility = new Facility();
        facility.setId(5);
        facility.setName("FAKE Clinic");
        request.getSession().setAttribute("currentFacility", facility);
        when(loggedInInfo.getCurrentFacility()).thenReturn(facility);
        when(orgMsgManager.getMessagesByFacilityIdOrNull(5)).thenReturn(List.of());
        FacilityMessageFormDto facMsg = new FacilityMessageFormDto();
        facMsg.setFacilityId(5);
        facMsg.setMessage("FAKE facility msg");
        when(facilityDao.find((Object) Integer.valueOf(5))).thenReturn(facility);
        OrganizationMessage2Action orgAction = new OrganizationMessage2Action() {
            @Override
            public String getText(String aTextName) {
                return aTextName;
            }
        };
        orgAction.setFacility_message(facMsg);
        assertThat(orgAction.execute()).isEqualTo("list");
        verify(orgMsgManager).saveFacilityMessage(argThat(saved ->
                saved != null && Integer.valueOf(5).equals(saved.getFacilityId())));

        Issue matched = new Issue();
        matched.setId(77L);
        DefaultIssue storedDefault = new DefaultIssue();
        storedDefault.setIssueIds("77,88");
        when(issueDao.findIssueByCode(new String[]{"FAKECODE"})).thenReturn(List.of(matched));
        when(defaultIssueDao.getLastestDefaultIssue()).thenReturn(storedDefault);
        request.setParameter("issueNames", "FAKECODE");
        assertThat(new DefaultEncounterIssue2Action().execute()).isEqualTo("list");
        verify(defaultIssueDao).saveDefaultIssue(storedDefault);
        assertThat(storedDefault.getIssueIds()).isEqualTo("77");

        storedDefault.setIssueIds("77,88");
        request.setParameter("method", "remove");
        assertThat(new DefaultEncounterIssue2Action().execute()).isEqualTo("list");
        verify(defaultIssueDao, times(2)).saveDefaultIssue(storedDefault);
        assertThat(storedDefault.getIssueIds()).isEqualTo("88");
    }

    @Test
    void shouldRequireLoggedInSessionAndRenderView_inOrganizationMessageView() {
        OrganizationMessage2Action viewAction = new OrganizationMessage2Action();
        assertThat(viewAction.view()).isEqualTo("view");

        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);
        OrganizationMessage2Action unauthenticatedAction = new OrganizationMessage2Action();
        assertThatThrownBy(unauthenticatedAction::view)
                .isInstanceOf(SecurityException.class)
                .hasMessage("not logged in");
    }
}

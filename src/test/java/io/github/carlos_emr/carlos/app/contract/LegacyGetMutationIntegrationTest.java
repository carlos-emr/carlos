/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app.contract;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.EFormGroupDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.RBTGroupDao;
import io.github.carlos_emr.carlos.commn.dao.SystemMessageDao;
import io.github.carlos_emr.carlos.commn.model.EFormGroup;
import io.github.carlos_emr.carlos.commn.model.SystemMessage;
import io.github.carlos_emr.carlos.eform.actions.AddGroup2Action;
import io.github.carlos_emr.carlos.eform.actions.DeleteGroup2Action;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConEnableReqResp2Action;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.actions.RBTAddGroup2Action;
import io.github.carlos_emr.carlos.report.reportByTemplate.actions.RBTDeleteGroup2Action;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.annotation.Rollback;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * H2 integration tests confirming legacy #3059 mutators preserve database rows on
 * GET and HEAD (HTTP 405) while committing real persistence changes on POST.
 *
 * @since 2026-12-04
 */
@Tag("integration")
@Transactional
@Rollback
class LegacyGetMutationIntegrationTest extends CarlosTestBase {

    @Autowired
    private EFormGroupDao eFormGroupDao;

    @Autowired
    private RBTGroupDao rbtGroupDao;

    @Autowired
    private SystemMessageDao systemMessageDao;

    @Autowired
    private PropertyDao propertyDao;

    @Autowired
    private ConsultationServiceDao consultationServiceDao;

    private SecurityInfoManager permissiveSecurity;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<CurrentRequest> servletContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @BeforeEach
    void setUp() {
        permissiveSecurity = mock(SecurityInfoManager.class);
        when(permissiveSecurity.hasPrivilege(any(LoggedInInfo.class), any(String.class), any(String.class), nullable(String.class)))
                .thenReturn(true);

        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        request = new MockHttpServletRequest("GET", "/carlos");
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

    @Test
    void shouldPreserveEFormGroupRows_onGetAndHeadWhileMutatingOnPost() {
        String groupName = "FAKE-EFG-3059";
        for (String verb : List.of("GET", "HEAD")) {
            response.reset();
            request.setMethod(verb);
            AddGroup2Action add = new AddGroup2Action();
            ReflectionTestUtils.setField(add, "securityInfoManager", permissiveSecurity);
            add.setGroupName(groupName);
            assertThat(add.execute()).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            hibernateTemplate.flush();
            assertThat(eFormGroupDao.getByGroupName(groupName)).isEmpty();
        }

        response.reset();
        request.setMethod("POST");
        AddGroup2Action addPost = new AddGroup2Action();
        ReflectionTestUtils.setField(addPost, "securityInfoManager", permissiveSecurity);
        addPost.setGroupName(groupName);
        assertThat(addPost.execute())
                .isEqualTo("redirect:/eform/efmmanageformgroups?group_view=" + groupName);
        hibernateTemplate.flush();
        List<EFormGroup> created = eFormGroupDao.getByGroupName(groupName);
        assertThat(created).hasSize(1);

        request.setMethod("GET");
        request.setParameter("group_name", groupName);
        DeleteGroup2Action delGet = new DeleteGroup2Action();
        ReflectionTestUtils.setField(delGet, "securityInfoManager", permissiveSecurity);
        assertThat(delGet.execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        hibernateTemplate.flush();
        assertThat(eFormGroupDao.getByGroupName(groupName)).hasSize(1);

        request.setMethod("POST");
        DeleteGroup2Action delPost = new DeleteGroup2Action();
        ReflectionTestUtils.setField(delPost, "securityInfoManager", permissiveSecurity);
        assertThat(delPost.execute()).isEqualTo("redirect:/eform/efmmanageformgroups");
        hibernateTemplate.flush();
        assertThat(eFormGroupDao.getByGroupName(groupName)).isEmpty();
    }

    @Test
    void shouldPreserveRbtGroupRows_onGetAndHeadWhileMutatingOnPost() {
        String groupName = "FAKE-RBT-3059";
        request.setParameter("groupName", groupName);
        for (String verb : List.of("GET", "HEAD")) {
            response.reset();
            request.setMethod(verb);
            RBTAddGroup2Action add = new RBTAddGroup2Action();
            ReflectionTestUtils.setField(add, "securityInfoManager", permissiveSecurity);
            assertThat(add.execute()).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            hibernateTemplate.flush();
            assertThat(rbtGroupDao.getByGroupName(groupName)).isEmpty();
        }

        response.reset();
        request.setMethod("POST");
        RBTAddGroup2Action addPost = new RBTAddGroup2Action();
        ReflectionTestUtils.setField(addPost, "securityInfoManager", permissiveSecurity);
        assertThat(addPost.execute()).isEqualTo(PageSupport.SUCCESS);
        hibernateTemplate.flush();
        assertThat(rbtGroupDao.getByGroupName(groupName)).hasSize(1);

        request.setMethod("GET");
        RBTDeleteGroup2Action delGet = new RBTDeleteGroup2Action();
        ReflectionTestUtils.setField(delGet, "securityInfoManager", permissiveSecurity);
        assertThat(delGet.execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        hibernateTemplate.flush();
        assertThat(rbtGroupDao.getByGroupName(groupName)).hasSize(1);

        request.setMethod("POST");
        RBTDeleteGroup2Action delPost = new RBTDeleteGroup2Action();
        ReflectionTestUtils.setField(delPost, "securityInfoManager", permissiveSecurity);
        assertThat(delPost.execute()).isEqualTo(PageSupport.SUCCESS);
        hibernateTemplate.flush();
        assertThat(rbtGroupDao.getByGroupName(groupName)).isEmpty();
    }

    @Test
    void shouldPreserveSystemMessageRows_onGetWhilePersistingOnPost() {
        int baselineCount = systemMessageDao.findAll().size();
        io.github.carlos_emr.carlos.commn.dto.ClinicMessageFormDto draft =
                new io.github.carlos_emr.carlos.commn.dto.ClinicMessageFormDto();
        draft.setMessage("FAKE-SYSMSG-3059");
        draft.setExpiryDate("2099-12-31");
        draft.setExpiryTime("23:59");

        request.setMethod("GET");
        request.setParameter("method", "save");
        io.github.carlos_emr.carlos.www.ClinicMessage2Action getAction =
                new io.github.carlos_emr.carlos.www.ClinicMessage2Action();
        ReflectionTestUtils.setField(getAction, "securityInfoManager", permissiveSecurity);
        ReflectionTestUtils.setField(getAction, "clinicMessage", draft);
        assertThat(getAction.execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        hibernateTemplate.flush();
        assertThat(systemMessageDao.findAll()).hasSize(baselineCount);

        request.setMethod("POST");
        io.github.carlos_emr.carlos.www.ClinicMessage2Action postAction =
                new io.github.carlos_emr.carlos.www.ClinicMessage2Action() {
                    @Override
                    public String getText(String aTextName) {
                        return aTextName;
                    }
                };
        ReflectionTestUtils.setField(postAction, "securityInfoManager", permissiveSecurity);
        ReflectionTestUtils.setField(postAction, "clinicMessage", draft);
        assertThat(postAction.execute()).isEqualTo("list");
        hibernateTemplate.flush();
        assertThat(systemMessageDao.findAll()).hasSize(baselineCount + 1);
    }

    @Test
    void shouldPreserveConsultFlags_onGetWhileUpdatingOnPost() throws Exception {
        request.setMethod("GET");
        EctConEnableReqResp2Action getAction = new EctConEnableReqResp2Action();
        ReflectionTestUtils.setField(getAction, "securityInfoManager", permissiveSecurity);
        getAction.setConsultRequestEnabled(true);
        getAction.setConsultResponseEnabled(true);
        assertThat(getAction.execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        hibernateTemplate.flush();
        assertThat(propertyDao.findByName(ConsultationManager.CON_REQUEST_ENABLED)).isEmpty();

        request.setMethod("POST");
        EctConEnableReqResp2Action postAction = new EctConEnableReqResp2Action();
        ReflectionTestUtils.setField(postAction, "securityInfoManager", permissiveSecurity);
        postAction.setConsultRequestEnabled(true);
        postAction.setConsultResponseEnabled(true);
        assertThat(postAction.execute()).isEqualTo(PageSupport.SUCCESS);
        hibernateTemplate.flush();
        assertThat(propertyDao.findByName(ConsultationManager.CON_REQUEST_ENABLED))
                .singleElement()
                .satisfies(p -> assertThat(p.getValue()).isEqualTo(ConsultationManager.ENABLED_YES));
        assertThat(consultationServiceDao.findReferringDoctorService(ConsultationServiceDao.WITH_INACTIVE))
                .isNotNull()
                .satisfies(s -> assertThat(s.getActive()).isEqualTo(ConsultationServiceDao.ACTIVE));
    }
}

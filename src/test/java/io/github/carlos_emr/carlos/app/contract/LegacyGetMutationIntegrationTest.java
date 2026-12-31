/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app.contract;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.EFormGroupDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.RBTGroupDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.SystemMessageDao;
import io.github.carlos_emr.carlos.commn.model.EFormGroup;
import io.github.carlos_emr.carlos.commn.model.SystemMessage;
import io.github.carlos_emr.carlos.eform.actions.AddGroupController;
import io.github.carlos_emr.carlos.eform.actions.DeleteGroupController;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.ConsultationDirectoryPersister;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.ConsultationServiceController;
import io.github.carlos_emr.carlos.managers.ClinicMessageManager;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.ConsultationManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.actions.RBTAddGroupController;
import io.github.carlos_emr.carlos.report.reportByTemplate.actions.RBTDeleteGroupController;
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

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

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

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
    }

    @Test
    void shouldPreserveEFormGroupRows_onGetAndHeadWhileMutatingOnPost() throws Exception {
        String groupName = "FAKE-EFG-3059";
        for (String verb : List.of("GET", "HEAD")) {
            response = new MockHttpServletResponse();
            request.setMethod(verb);
            AddGroupController add = newController(AddGroupController.class);
            DeclaredMethods.refuse(add, "execute", request, response);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            hibernateTemplate.flush();
            assertThat(eFormGroupDao.getByGroupName(groupName)).isEmpty();
        }

        response = new MockHttpServletResponse();
        request.setMethod("POST");
        AddGroupController addPost = newController(AddGroupController.class);
        assertThat(addPost.execute(request, groupName))
                .isEqualTo("redirect:/eform/efmmanageformgroups?group_view=" + groupName);
        hibernateTemplate.flush();
        List<EFormGroup> created = eFormGroupDao.getByGroupName(groupName);
        assertThat(created).hasSize(1);

        request.setMethod("GET");
        request.setParameter("group_name", groupName);
        DeleteGroupController delGet = newController(DeleteGroupController.class);
        response = new MockHttpServletResponse();
        DeclaredMethods.refuse(delGet, "execute", request, response);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        hibernateTemplate.flush();
        assertThat(eFormGroupDao.getByGroupName(groupName)).hasSize(1);

        request.setMethod("POST");
        DeleteGroupController delPost = newController(DeleteGroupController.class);
        assertThat(delPost.execute(request)).isEqualTo("redirect:/eform/efmmanageformgroups");
        hibernateTemplate.flush();
        assertThat(eFormGroupDao.getByGroupName(groupName)).isEmpty();
    }

    @Test
    void shouldPreserveRbtGroupRows_onGetAndHeadWhileMutatingOnPost() throws Exception {
        String groupName = "FAKE-RBT-3059";
        request.setParameter("groupName", groupName);
        for (String verb : List.of("GET", "HEAD")) {
            response = new MockHttpServletResponse();
            request.setMethod(verb);
            RBTAddGroupController add = newController(RBTAddGroupController.class);
            DeclaredMethods.refuse(add, "execute", request, response);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            hibernateTemplate.flush();
            assertThat(rbtGroupDao.getByGroupName(groupName)).isEmpty();
        }

        response = new MockHttpServletResponse();
        request.setMethod("POST");
        RBTAddGroupController addPost = newController(RBTAddGroupController.class);
        assertThat(addPost.execute(request)).isEqualTo(PageSupport.SUCCESS);
        hibernateTemplate.flush();
        assertThat(rbtGroupDao.getByGroupName(groupName)).hasSize(1);

        request.setMethod("GET");
        RBTDeleteGroupController delGet = newController(RBTDeleteGroupController.class);
        response = new MockHttpServletResponse();
        DeclaredMethods.refuse(delGet, "execute", request, response);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        hibernateTemplate.flush();
        assertThat(rbtGroupDao.getByGroupName(groupName)).hasSize(1);

        request.setMethod("POST");
        RBTDeleteGroupController delPost = newController(RBTDeleteGroupController.class);
        assertThat(delPost.execute(request)).isEqualTo(PageSupport.SUCCESS);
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
        io.github.carlos_emr.carlos.www.ClinicMessageController getAction =
                newController(io.github.carlos_emr.carlos.www.ClinicMessageController.class, permissiveSecurity);
        ReflectionTestUtils.setField(getAction, "clinicMessage", draft);
        assertThat(getAction.execute(request, response, PageRequests.messageKeys())).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        hibernateTemplate.flush();
        assertThat(systemMessageDao.findAll()).hasSize(baselineCount);

        request.setMethod("POST");
        io.github.carlos_emr.carlos.www.ClinicMessageController postAction =
                new io.github.carlos_emr.carlos.www.ClinicMessageController(registered(ClinicMessageManager.class), permissiveSecurity, registered(SiteDao.class));
        ReflectionTestUtils.setField(postAction, "clinicMessage", draft);
        assertThat(postAction.execute(request, response, PageRequests.messageKeys())).isEqualTo("list");
        hibernateTemplate.flush();
        assertThat(systemMessageDao.findAll()).hasSize(baselineCount + 1);
    }

    @Test
    void shouldPreserveConsultFlags_onGetWhileUpdatingOnPost() throws Exception {
        ConsultationManagerImpl consultations = new ConsultationManagerImpl();
        ReflectionTestUtils.setField(consultations, "propertyDao", propertyDao);
        ReflectionTestUtils.setField(consultations, "serviceDao", consultationServiceDao);
        try (PageServletFixture pages = PageServletFixture.with(permissiveSecurity, ConsultationServiceController.class,
                () -> new ConsultationServiceController(consultationServiceDao, mock(ConsultationDirectoryPersister.class),
                        consultations))) {
            for (String method : List.of("GET", "HEAD", "POST")) {
                MockHttpServletRequest form = pages.request(method, "/encounter/EnableConRequestResponse");
                form.setParameter("consultRequestEnabled", "true");
                form.setParameter("consultResponseEnabled", "true");
                MockHttpServletResponse answer = pages.send(form);
                hibernateTemplate.flush();
                if (!"POST".equals(method)) {
                    assertThat(answer.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                    assertThat(propertyDao.findByName(ConsultationManager.CON_REQUEST_ENABLED)).isEmpty();
                }
            }
        }
        assertThat(propertyDao.findByName(ConsultationManager.CON_REQUEST_ENABLED))
                .singleElement()
                .satisfies(p -> assertThat(p.getValue()).isEqualTo(ConsultationManager.ENABLED_YES));
        assertThat(consultationServiceDao.findReferringDoctorService(ConsultationServiceDao.WITH_INACTIVE))
                .isNotNull()
                .satisfies(s -> assertThat(s.getActive()).isEqualTo(ConsultationServiceDao.ACTIVE));
    }
}

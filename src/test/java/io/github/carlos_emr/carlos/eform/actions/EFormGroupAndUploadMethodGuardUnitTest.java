/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform.actions;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormGroupDao;
import io.github.carlos_emr.carlos.eform.EFormExportZip;
import io.github.carlos_emr.carlos.eform.EFormInstanceService;
import io.github.carlos_emr.carlos.eform.EFormInstanceService.EFormInstanceException;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.eform.upload.HtmlUploadController;
import io.github.carlos_emr.carlos.eform.upload.ImageUploadController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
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
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests verifying POST enforcement, Allow headers, and preserved authorized
 * write and read paths across eForm group, remove, restore, manage, and upload actions.
 *
 * @since 2026-12-04
 */
@Tag("unit")
@Tag("fast")
class EFormGroupAndUploadMethodGuardUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private EFormGroupDao eFormGroupDao;
    private EFormDataDao eFormDataDao;
    private EFormInstanceService instanceService;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<CurrentRequest> servletContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        eFormGroupDao = createAndRegisterMock(EFormGroupDao.class);
        eFormDataDao = createAndRegisterMock(EFormDataDao.class);
        instanceService = createAndRegisterMock(EFormInstanceService.class);
        createAndRegisterMock(EFormDao.class);
        loggedInInfo = mock(LoggedInInfo.class);
        request = new MockHttpServletRequest("POST", "/carlos/eform/action");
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
    void shouldRejectNonPostWithAllowPost_forAllUnconditionalEFormMutators(String httpMethod) throws Exception {
        request.setMethod(httpMethod);
        List<PageSupport> actions = List.of(
                newController(AddGroupController.class),
                newController(AddToGroupController.class),
                newController(DeleteGroupController.class),
                newController(RemoveFromGroupController.class),
                newController(RemEFormController.class),
                newController(HtmlUploadController.class),
                newController(ImageUploadController.class),
                new RestoreEFormController(securityInfoManager));

        for (PageSupport action : actions) {
            response.reset();
            assertThat(action.getClass().getMethod("execute").invoke(action)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(securityInfoManager, eFormGroupDao, eFormDataDao, instanceService);
    }

    @Test
    void shouldExecuteAuthorizedPosts_forEFormGroupAndRemoveActions() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.eform", "w", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eform", "w", null)).thenReturn(true);

        AddGroupController addGroup = newController(AddGroupController.class);
        addGroup.setGroupName("FAKE-GROUP");
        assertThat(addGroup.execute()).isEqualTo("redirect:/eform/efmmanageformgroups?group_view=FAKE-GROUP");
        verify(eFormGroupDao).addActiveFormIfMissing("FAKE-GROUP", 0);

        AddToGroupController addToGroup = newController(AddToGroupController.class);
        addToGroup.setGroupName("FAKE-GROUP");
        addToGroup.setFid("42");
        assertThat(addToGroup.execute()).isEqualTo("redirect:/eform/efmmanageformgroups?group_view=FAKE-GROUP");
        verify(eFormGroupDao).addActiveFormIfMissing("FAKE-GROUP", 42);

        request.setParameter("group_name", "FAKE-GROUP");
        assertThat(newController(DeleteGroupController.class).execute()).isEqualTo("redirect:/eform/efmmanageformgroups");
        verify(eFormGroupDao).deleteByName("FAKE-GROUP");

        request.setParameter("groupName", "FAKE-GROUP");
        request.setParameter("fid", "42");
        assertThat(newController(RemoveFromGroupController.class).execute()).isEqualTo("redirect:/eform/efmmanageformgroups?group_view=FAKE-GROUP");
        verify(eFormGroupDao).deleteByNameAndFormId("FAKE-GROUP", 42);

        request.setParameter("fdid", "99");
        assertThat(newController(RemEFormController.class).execute()).isEqualTo("redirect:/eform/efmpatientformlist");
        verify(instanceService).delete(loggedInInfo, 99);
        verifyNoInteractions(eFormDataDao);
    }

    @Test
    void shouldRefuseInvalidOrStaleDeletes_whenPostingFromTheFormList() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eform", "w", null)).thenReturn(true);
        var action = newController(RemEFormController.class);
        request.setParameter("fdid", "invalid");
        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(eFormDataDao, instanceService);

        doThrow(new EFormInstanceException(EFormInstanceException.Reason.RETIRED))
                .when(instanceService).delete(loggedInInfo, 99);
        request.setParameter("fdid", "99");
        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        verify(instanceService).delete(loggedInInfo, 99);
        verifyNoInteractions(eFormDataDao);
        org.mockito.Mockito.verifyNoMoreInteractions(instanceService);
    }

    @Test
    void shouldThrowSecurityException_whenPostUnauthorizedForRemEForm() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eform", "w", null)).thenReturn(false);
        RemEFormController action = newController(RemEFormController.class);

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_eform)");
        verifyNoInteractions(eFormDataDao, instanceService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRejectNonPost_forManageEFormImportWhileAllowingExport(String httpMethod) throws Exception {
        request.setMethod(httpMethod);
        request.setParameter("method", "importEForm");

        assertThat(newController(ManageEFormController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(securityInfoManager);

        response.reset();
        request.setMethod("GET");
        request.removeAllParameters();
        request.setParameter("fid", "7");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eform", "r", null)).thenReturn(true);

        try (MockedConstruction<EForm> formMock = mockConstruction(EForm.class, (mock, ctx) -> {
            when(mock.getFormName()).thenReturn("FAKE Export");
        });
                MockedConstruction<EFormExportZip> zipMock = mockConstruction(EFormExportZip.class)) {
            assertThat(newController(ManageEFormController.class).execute()).isNull();
            assertThat(formMock.constructed()).hasSize(1);
            assertThat(zipMock.constructed()).hasSize(1);
            verify(zipMock.constructed().get(0)).exportForms(any(), eq(response.getOutputStream()));
        }
    }

    @Test
    void shouldSkipValidationOnGet_andValidateFormNameOnAuthorizedPostForHtmlUpload() {
        request.setMethod("GET");
        HtmlUploadController getAction = newController(HtmlUploadController.class);
        getAction.validate();
        assertThat(getAction.getFieldErrors()).isEmpty();
        verifyNoInteractions(securityInfoManager);

        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.eform", "w", null)).thenReturn(true);
        HtmlUploadController postAction = newController(HtmlUploadController.class);
        postAction.setFormName("");
        postAction.validate();
        assertThat(postAction.getFieldErrors()).containsKey("formName");
    }
}

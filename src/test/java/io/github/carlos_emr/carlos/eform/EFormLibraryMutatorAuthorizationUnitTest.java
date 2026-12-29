/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform;

import java.util.function.Supplier;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.eform.actions.AddGroupController;
import io.github.carlos_emr.carlos.eform.actions.AddToGroupController;
import io.github.carlos_emr.carlos.eform.actions.DelEFormController;
import io.github.carlos_emr.carlos.eform.actions.DelImageController;
import io.github.carlos_emr.carlos.eform.actions.DeleteGroupController;
import io.github.carlos_emr.carlos.eform.actions.HtmlEditController;
import io.github.carlos_emr.carlos.eform.actions.ManageEFormController;
import io.github.carlos_emr.carlos.eform.actions.RemoveFromGroupController;
import io.github.carlos_emr.carlos.eform.actions.RestoreEFormController;
import io.github.carlos_emr.carlos.eform.upload.HtmlUploadController;
import io.github.carlos_emr.carlos.eform.upload.ImageUploadController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class EFormLibraryMutatorAuthorizationUnitTest extends CarlosUnitTestBase {

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final LoggedInInfo login = new LoggedInInfo();

    @FunctionalInterface
    private interface ActionFactory {
        PageSupport create(SecurityInfoManager manager);
    }

    static Stream<Arguments> libraryActions() {
        return Stream.of(
                route("eform/editForm", () -> newController(HtmlEditController.class)),
                route("eform/uploadHtml", () -> newController(HtmlUploadController.class)),
                route("eform/manageEForm", () -> newController(ManageEFormController.class)),
                route("eform/imageUpload", () -> newController(ImageUploadController.class)),
                route("eform/deleteImage", () -> newController(DelImageController.class)),
                Arguments.of("eform/restoreEForm", (ActionFactory) RestoreEFormController::new),
                Arguments.of("eform/delEForm", (ActionFactory) DelEFormController::new),
                route("eform/addGroup", () -> newController(AddGroupController.class)),
                route("eform/addToGroup", () -> newController(AddToGroupController.class)),
                route("eforms/removeFromGroup", () -> newController(RemoveFromGroupController.class)),
                route("eforms/delGroup", () -> newController(DeleteGroupController.class)));
    }

    private static Arguments route(String name, Supplier<PageSupport> action) {
        return Arguments.of(name, (ActionFactory) manager -> action.get());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("libraryActions")
    void shouldRefuseMutator_whenOnlyClinicalWriteHeld(String route, ActionFactory factory) {
        assertRefused(route, () -> PageRequests.call(factory.create(security), "execute"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin.eform", "_admin"})
    void shouldApplyGroupChanges_whenLibraryWriteHeld(String grant) {
        registerMock(SecurityInfoManager.class, security);
        when(security.hasPrivilege(login, grant, SecurityInfoManager.WRITE, null)).thenReturn(true);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/eform/addGroup");
        String groupName = "Synthetic test group";
        request.setParameter("group_name", groupName);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        try (MockedStatic<CurrentRequest> servlet = mockStatic(CurrentRequest.class);
                MockedStatic<EFormUtil> forms = mockStatic(EFormUtil.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());

            AddGroupController add = newController(AddGroupController.class);
            add.setGroupName(groupName);
            assertThat(add.execute()).isEqualTo("redirect:/eform/efmmanageformgroups?group_view=Synthetic+test+group");
            forms.verify(() -> EFormUtil.addEFormToGroup(groupName, "0"));

            AddToGroupController addTemplate = newController(AddToGroupController.class);
            addTemplate.setGroupName(groupName);
            addTemplate.setFid("42");
            assertThat(addTemplate.execute()).isEqualTo("redirect:/eform/efmmanageformgroups?group_view=Synthetic+test+group");
            forms.verify(() -> EFormUtil.addEFormToGroup(groupName, "42"));

            assertThat(newController(DeleteGroupController.class).execute()).isEqualTo("redirect:/eform/efmmanageformgroups");
            forms.verify(() -> EFormUtil.delEFormGroup(groupName));
        }
    }

    @Test
    void shouldRefuseUploadValidation_whenOnlyClinicalWriteHeld() {
        assertRefused("eform/uploadHtml", () -> {
            HtmlUploadController upload = newController(HtmlUploadController.class);
            upload.setFormName("Synthetic template");
            upload.validate();
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin.eform", "_admin"})
    void shouldValidateUpload_whenLibraryWriteHeld(String grant) {
        registerMock(SecurityInfoManager.class, security);
        when(security.hasPrivilege(login, grant, SecurityInfoManager.WRITE, null)).thenReturn(true);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/eform/uploadHtml");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        try (MockedStatic<CurrentRequest> servlet = mockStatic(CurrentRequest.class);
                MockedStatic<EFormUtil> forms = mockStatic(EFormUtil.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());

            HtmlUploadController upload = newController(HtmlUploadController.class);
            upload.setFormName("Synthetic template");
            upload.validate();

            assertThat(upload.getFieldErrors()).containsOnlyKeys("formHtml");
            assertThat(upload.getFieldErrors().get("formHtml")).containsExactly("Form HTML file is required.");
            forms.verify(() -> EFormUtil.formExistsInDB("Synthetic template"));
            forms.verifyNoMoreInteractions();
        }
    }

    private void assertRefused(String route, org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
        registerMock(SecurityInfoManager.class, security);
        when(security.hasPrivilege(login, "_eform", "w", null)).thenReturn(true);
        when(security.hasPrivilege(login, "_admin.eform", "r", null)).thenReturn(true);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/" + route);
        request.setParameter("method", "importEForm");
        request.setParameter("fid", "1");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        try (MockedStatic<CurrentRequest> servlet = mockStatic(CurrentRequest.class);
                MockedStatic<EFormUtil> forms = mockStatic(EFormUtil.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());

            assertThatThrownBy(action).isInstanceOf(SecurityException.class)
                    .hasMessage(EFormLibraryAccess.REFUSAL_MESSAGE);
            forms.verifyNoInteractions();
        }
    }
}

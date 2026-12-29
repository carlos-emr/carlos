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
import io.github.carlos_emr.carlos.eform.actions.AddGroup2Action;
import io.github.carlos_emr.carlos.eform.actions.AddToGroup2Action;
import io.github.carlos_emr.carlos.eform.actions.DelEForm2Action;
import io.github.carlos_emr.carlos.eform.actions.DelImage2Action;
import io.github.carlos_emr.carlos.eform.actions.DeleteGroup2Action;
import io.github.carlos_emr.carlos.eform.actions.HtmlEdit2Action;
import io.github.carlos_emr.carlos.eform.actions.ManageEForm2Action;
import io.github.carlos_emr.carlos.eform.actions.RemoveFromGroup2Action;
import io.github.carlos_emr.carlos.eform.actions.RestoreEForm2Action;
import io.github.carlos_emr.carlos.eform.upload.HtmlUpload2Action;
import io.github.carlos_emr.carlos.eform.upload.ImageUpload2Action;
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
                route("eform/editForm", HtmlEdit2Action::new),
                route("eform/uploadHtml", HtmlUpload2Action::new),
                route("eform/manageEForm", ManageEForm2Action::new),
                route("eform/imageUpload", ImageUpload2Action::new),
                route("eform/deleteImage", DelImage2Action::new),
                Arguments.of("eform/restoreEForm", (ActionFactory) RestoreEForm2Action::new),
                Arguments.of("eform/delEForm", (ActionFactory) DelEForm2Action::new),
                route("eform/addGroup", AddGroup2Action::new),
                route("eform/addToGroup", AddToGroup2Action::new),
                route("eforms/removeFromGroup", RemoveFromGroup2Action::new),
                route("eforms/delGroup", DeleteGroup2Action::new));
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

            AddGroup2Action add = new AddGroup2Action();
            add.setGroupName(groupName);
            assertThat(add.execute()).isEqualTo("redirect:/eform/efmmanageformgroups?group_view=Synthetic+test+group");
            forms.verify(() -> EFormUtil.addEFormToGroup(groupName, "0"));

            AddToGroup2Action addTemplate = new AddToGroup2Action();
            addTemplate.setGroupName(groupName);
            addTemplate.setFid("42");
            assertThat(addTemplate.execute()).isEqualTo("redirect:/eform/efmmanageformgroups?group_view=Synthetic+test+group");
            forms.verify(() -> EFormUtil.addEFormToGroup(groupName, "42"));

            assertThat(new DeleteGroup2Action().execute()).isEqualTo("redirect:/eform/efmmanageformgroups");
            forms.verify(() -> EFormUtil.delEFormGroup(groupName));
        }
    }

    @Test
    void shouldRefuseUploadValidation_whenOnlyClinicalWriteHeld() {
        assertRefused("eform/uploadHtml", () -> {
            HtmlUpload2Action upload = new HtmlUpload2Action();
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

            HtmlUpload2Action upload = new HtmlUpload2Action();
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

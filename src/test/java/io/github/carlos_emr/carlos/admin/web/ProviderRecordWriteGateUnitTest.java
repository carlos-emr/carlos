/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.admin.web;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@Tag("unit")
class ProviderRecordWriteGateUnitTest extends CarlosUnitTestBase {

    private UserAdminTargetValidator targetValidator;

    @BeforeEach
    void registerValidator() {
        targetValidator = createAndRegisterMock(UserAdminTargetValidator.class);
        when(targetValidator.mayAdministerProvider(any(), any())).thenReturn(true);
        when(targetValidator.mayAssignSites(any(), any())).thenReturn(true);
    }

    @Test
    void shouldRefuseProviderWrites_whenOnlyReadAccessIsGranted() {
        authorizeEndpoint("r", "_admin", "_admin.userAdmin");

        MockHttpServletRequest request = request("POST");
        try (var context = mockStatic(ServletActionContext.class)) {
            context.when(ServletActionContext::getRequest).thenReturn(request);
            context.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());

            assertThatThrownBy(new ProviderAddARecord2Action()::execute).isInstanceOf(SecurityException.class);
            assertThatThrownBy(new ProviderUpdate2Action()::execute).isInstanceOf(SecurityException.class);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin", "_admin.userAdmin"})
    void shouldAllowProviderWrites_whenEitherWritePrivilegeIsGranted(String privilege) throws Exception {
        authorizeEndpoint("w", privilege);

        MockHttpServletRequest request = request("POST");
        try (var context = mockStatic(ServletActionContext.class)) {
            context.when(ServletActionContext::getRequest).thenReturn(request);
            context.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());

            assertThat(new ProviderAddARecord2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
            assertThat(new ProviderUpdate2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
        }
    }

    @Test
    void shouldLeaveTheOneIdNoticeForAfterThePage_whenTheProviderUpdatePassesEveryCheck() throws Exception {
        authorizeEndpoint("w", "_admin");
        MockHttpServletRequest request = request("POST");
        request.setParameter("provider_no", "999001");
        createAndRegisterMock(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class);
        try (var context = mockStatic(ServletActionContext.class)) {
            context.when(ServletActionContext::getRequest).thenReturn(request);
            context.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());

            assertThat(new ProviderUpdate2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
        }

        // providerupdate.jsp writes the provider after this; ONE ID is told once it has.
        assertThat(request.getAttribute(OneIdProviderChangeInterceptor.PENDING_ATTRIBUTE))
                .isInstanceOfSatisfying(OneIdProviderChangeInterceptor.PendingChange.class,
                        change -> assertThat(change.providerNo()).isEqualTo("999001"));
    }

    @Test
    void shouldScheduleNoOneIdNotice_whenTheProviderUpdateIsRefused() {
        authorizeEndpoint("r", "_admin", "_admin.userAdmin");
        MockHttpServletRequest request = request("POST");
        request.setParameter("provider_no", "999001");
        createAndRegisterMock(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class);
        try (var context = mockStatic(ServletActionContext.class)) {
            context.when(ServletActionContext::getRequest).thenReturn(request);
            context.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());

            assertThatThrownBy(new ProviderUpdate2Action()::execute).isInstanceOf(SecurityException.class);
        }

        assertThat(request.getAttribute(OneIdProviderChangeInterceptor.PENDING_ATTRIBUTE)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRefuseProviderWrites_whenRequestIsNotPost(String verb) throws Exception {
        authorizeEndpoint("w", "_admin");
        MockHttpServletRequest request = request(verb);
        try (var context = mockStatic(ServletActionContext.class)) {
            context.when(ServletActionContext::getRequest).thenReturn(request);
            for (ActionSupport action : List.of(new ProviderAddARecord2Action(), new ProviderUpdate2Action())) {
                MockHttpServletResponse response = new MockHttpServletResponse();
                context.when(ServletActionContext::getResponse).thenReturn(response);

                assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
                assertThat(response.getStatus()).isEqualTo(405);
                assertThat(response.getHeader("Allow")).isEqualTo("POST");
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"provideraddarecord.jsp", "providerupdate.jsp"})
    void shouldRequireWriteAccess_inTheProviderWriteJsp(String filename) throws Exception {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/admin", filename));
        assertThat(jsp).contains("objectName=\"_admin,_admin.userAdmin\" rights=\"w\"");
    }

    @Test
    void shouldFileBillCentreUnderSavedProviderNumber_whenAddingProvider() throws Exception {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/admin/provideraddarecord.jsp"));
        // With AUTO_GENERATE_PROVIDER_NO the form posts the placeholder "-new-" and the page assigns
        // the number, so the posted value is not the saved one: a row keyed to it was an orphan, and
        // the next auto-numbered add failed on its primary key after the provider had been saved.
        assertThat(jsp).contains("billCenter.updateBillCenter(p.getProviderNo(), request.getParameter(\"billcenter\"));");
        assertThat(jsp).doesNotContainPattern("BillCenter\\([^;]*request\\.getParameter\\(\"provider_no\"\\)");
    }

    private static MockHttpServletRequest request(String method) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod(method);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
        return request;
    }
}

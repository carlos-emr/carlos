/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.security;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.gate.ReportProviderRolesController;
import io.github.carlos_emr.carlos.report.service.ReportProviderRoleService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit") @Tag("security")
class Alpha20RequestAuthorizationUnitTest extends CarlosUnitTestBase {
    MockHttpServletRequest request; MockHttpServletResponse response;
    SecurityInfoManager security; LoggedInInfo user;
    ReportProviderRoleService roles;
    @BeforeEach void prepare() {
        request=new MockHttpServletRequest("POST","/report/ViewReportonbilledvisitprovider");
        response=new MockHttpServletResponse();user=mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(),user);
        security=mock(SecurityInfoManager.class);roles=mock(ReportProviderRoleService.class);
        registerMock(SecurityInfoManager.class,security);registerMock(ReportProviderRoleService.class,roles);
        when(security.hasPrivilege(user,"_report","r",null)).thenReturn(true);
    }
    @ParameterizedTest @ValueSource(strings={"GET","HEAD","PUT","DELETE"})
    void shouldRejectNonPostRoleMutation_beforeService(String method) throws Exception {
        request.setMethod(method);request.setParameter("buttonUpdate","Update");
        assertThat(newController(ReportProviderRolesController.class).execute(request, response)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(405);verifyNoInteractions(roles);
    }
    @Test void shouldKeepReportReadAccess_withoutRoleWriteAccess() throws Exception {
        request.setMethod("GET");assertThat(newController(ReportProviderRolesController.class).execute(request, response)).isEqualTo("success");
        assertThat(request.getAttribute("canManageProviderRoles")).isEqualTo(false);
        verify(roles,never()).update(any(),any(),any());verify(roles,never()).add(any(),any());
    }
    @Test void shouldRejectReportReaderPost_beforeRoleWrite() {
        request.setParameter("buttonUpdate","Update");
        assertThatThrownBy(()->newController(ReportProviderRolesController.class).execute(request, response)).isInstanceOf(SecurityException.class);
        verify(roles,never()).update(any(),any(),any());
    }
    @Test void shouldAllowAuthorizedRoleUpdate() throws Exception {
        when(roles.canManage(user)).thenReturn(true);request.setParameter("buttonUpdate","Update");
        request.setParameter("providerId","999998");request.setParameter("name999998","doctor");
        assertThat(newController(ReportProviderRolesController.class).execute(request, response)).isEqualTo("success");
        verify(roles).update(user,"999998","doctor");
    }
}

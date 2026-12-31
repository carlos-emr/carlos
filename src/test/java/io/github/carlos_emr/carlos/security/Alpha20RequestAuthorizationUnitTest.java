/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.security;

import io.github.carlos_emr.carlos.admin.service.DemographicProviderReassignmentService;
import io.github.carlos_emr.carlos.admin.web.UpdateDemographicProviderController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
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
    DemographicProviderReassignmentService reassignments;
    @BeforeEach void prepare() {
        request=new MockHttpServletRequest("POST","/admin/UpdateDemographicProvider");
        response=new MockHttpServletResponse();user=mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(),user);
        security=mock(SecurityInfoManager.class);
        reassignments=mock(DemographicProviderReassignmentService.class);
        registerMock(SecurityInfoManager.class,security);
        registerMock(DemographicProviderReassignmentService.class,reassignments);
        when(security.hasPrivilege(user,"_admin.misc","r",null)).thenReturn(true);
    }
    @ParameterizedTest @ValueSource(strings={"GET","HEAD","PUT","DELETE"})
    void shouldRejectNonPostReassignment_beforeService(String method) throws Exception {
        request.setMethod(method);request.setParameter("update","UpdateResident");
        assertThat(newController(UpdateDemographicProviderController.class).execute(request, response)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(405);verifyNoInteractions(reassignments);
    }
    @Test void shouldRejectReadOnlyAdministratorPost_beforeReassignment() {
        request.setParameter("update","UpdateMrp");
        assertThatThrownBy(()->newController(UpdateDemographicProviderController.class).execute(request, response)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(reassignments);
    }
    @Test void shouldKeepReadOnlyReassignmentFormAvailable() throws Exception {
        request.setMethod("GET");assertThat(newController(UpdateDemographicProviderController.class).execute(request, response)).isEqualTo("success");
        verifyNoInteractions(reassignments);
    }
    @Test void shouldDispatchAuthorizedReassignment_withCorrectProviderFields() throws Exception {
        when(security.hasPrivilege(user,"_admin.misc","w",null)).thenReturn(true);
        request.setParameter("update","UpdateMrp");request.setParameter("oldcust5","999998");
        request.setParameter("newcust5","999997");request.setParameter("last_name_from","A");request.setParameter("last_name_to","Z");
        when(reassignments.reassign(user,"UpdateMrp","999998","999997","A","Z")).thenReturn(2);
        assertThat(newController(UpdateDemographicProviderController.class).execute(request, response)).isEqualTo("success");
        assertThat(request.getAttribute("reassignedProviderCount")).isEqualTo(2);
    }
}

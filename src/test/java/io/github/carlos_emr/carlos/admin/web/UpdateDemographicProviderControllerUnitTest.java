/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.web;

import io.github.carlos_emr.carlos.admin.service.DemographicProviderReassignmentService;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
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
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests verifying GET/HEAD method guards, privilege gates, and POST
 * reassignment dispatches in {@link UpdateDemographicProviderController}.
 *
 * @since 2026-12-04
 */
@Tag("unit")
@Tag("fast")
class UpdateDemographicProviderControllerUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private DemographicProviderReassignmentService reassignmentService;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<CurrentRequest> servletContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        reassignmentService = createAndRegisterMock(DemographicProviderReassignmentService.class);
        loggedInInfo = mock(LoggedInInfo.class);
        request = new MockHttpServletRequest("GET", "/carlos/admin/UpdateDemographicProvider");
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();

        servletContextMock = mockStatic(CurrentRequest.class);
        servletContextMock.when(CurrentRequest::getRequest).thenAnswer(inv -> request);
        servletContextMock.when(CurrentRequest::getResponse).thenAnswer(inv -> response);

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
    void shouldRenderForm_whenBareGetHasReadPrivilege() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.misc", "r", null)).thenReturn(true);

        String result = newController(UpdateDemographicProviderController.class).execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        verifyNoInteractions(reassignmentService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRejectNonPostWithUpdateParam_byReturningMethodNotAllowed(String httpMethod) throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.misc", "r", null)).thenReturn(true);
        request.setMethod(httpMethod);
        request.setParameter("update", "UpdateMrp");

        String result = newController(UpdateDemographicProviderController.class).execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(reassignmentService);
    }

    @Test
    void shouldThrowSecurityException_whenReadPrivilegeDenied() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.misc", "r", null)).thenReturn(false);
        UpdateDemographicProviderController action = newController(UpdateDemographicProviderController.class);

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.misc)");
    }

    @Test
    void shouldThrowSecurityException_whenPostLacksWritePrivilege() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.misc", "r", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.misc", "w", null)).thenReturn(false);
        request.setMethod("POST");
        request.setParameter("update", "UpdateMrp");
        UpdateDemographicProviderController action = newController(UpdateDemographicProviderController.class);

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.misc w)");
    }

    @ParameterizedTest
    @ValueSource(strings = {"UpdateResident:2", "UpdateNurse:1", "UpdateMidwife:4", "UpdateMrp:5"})
    void shouldReassignProviders_whenPostAuthorizedWithKnownOperation(String operationAndSuffix) throws Exception {
        String[] parts = operationAndSuffix.split(":");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.misc", "r", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.misc", "w", null)).thenReturn(true);
        request.setMethod("POST");
        request.setParameter("update", parts[0]);
        request.setParameter("oldcust" + parts[1], "1001");
        request.setParameter("newcust" + parts[1], "1002");
        request.setParameter("last_name_from", "A");
        request.setParameter("last_name_to", "Z");
        when(reassignmentService.reassign(loggedInInfo, parts[0], "1001", "1002", "A", "Z")).thenReturn(3);

        String result = newController(UpdateDemographicProviderController.class).execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute("reassignedProviderCount")).isEqualTo(3);
        verify(reassignmentService).reassign(loggedInInfo, parts[0], "1001", "1002", "A", "Z");
    }

    @Test
    void shouldReturnBadRequest_whenOperationIsUnknownOrArgumentsInvalid() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.misc", "r", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.misc", "w", null)).thenReturn(true);
        request.setMethod("POST");
        request.setParameter("update", "UnknownOp");

        assertThat(newController(UpdateDemographicProviderController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

        response = new MockHttpServletResponse();
        request.setParameter("update", "UpdateMrp");
        when(reassignmentService.reassign(any(), any(), any(), any(), any(), any()))
                .thenThrow(new IllegalArgumentException("invalid range"));

        assertThat(newController(UpdateDemographicProviderController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
    }
}

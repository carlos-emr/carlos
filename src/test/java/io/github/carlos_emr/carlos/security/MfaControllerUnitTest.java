/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 */
package io.github.carlos_emr.carlos.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Authorization + HTTP-method contract for the MFA-secret reset action. Verifies that the privileged
 * reset cannot be triggered by GET (CSRF-style) and requires security-administration write.
 */
@DisplayName("MfaController authorization")
@Tag("unit")
@Tag("security")
class MfaControllerUnitTest extends CarlosUnitTestBase {

    private SecurityManager securityManager;
    private SecurityInfoManager securityInfoManager;
    private AccountAccessRevocationService accountAccessRevocationService;
    private UserAdminTargetValidator targetValidator;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        securityManager = mock(SecurityManager.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        accountAccessRevocationService = mock(AccountAccessRevocationService.class);
        targetValidator = mock(UserAdminTargetValidator.class);
        loggedInInfo = mock(LoggedInInfo.class);
        registerMock(SecurityManager.class, securityManager);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(AccountAccessRevocationService.class, accountAccessRevocationService);
        when(accountAccessRevocationService.resetMfaAndRevoke(any(), any(), any())).thenReturn(true);
        registerMock(UserAdminTargetValidator.class, targetValidator);
        when(targetValidator.changeStaffLogin(any(), any()))
                .thenAnswer(call -> call.<java.util.function.Supplier<?>>getArgument(1).get());
        when(targetValidator.mayAdministerProvider(any(), any())).thenReturn(true);

        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        request.setParameter("method", "resetMfa");
        request.setParameter("securityId", "42");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
    }

    @Test
    @DisplayName("should reject GET with 405 and not reset MFA")
    void shouldRejectGet_andNotResetMfa() {
        request.setMethod("GET");
        try (MockedStatic<CurrentRequest> sac = mockStatic(CurrentRequest.class)) {
            sac.when(CurrentRequest::getRequest).thenReturn(request);
            sac.when(CurrentRequest::getResponse).thenReturn(response);

            MfaController action = newController(MfaController.class);
            action.execute();

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            verifyNoInteractions(accountAccessRevocationService);
        }
    }

    @Test
    @DisplayName("should throw SecurityException when caller lacks security-admin write")
    void shouldThrowSecurityException_whenNotAdmin() {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(false);
        try (MockedStatic<CurrentRequest> sac = mockStatic(CurrentRequest.class)) {
            sac.when(CurrentRequest::getRequest).thenReturn(request);
            sac.when(CurrentRequest::getResponse).thenReturn(response);

            MfaController action = newController(MfaController.class);

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("missing required sec object (_admin or _admin.userAdmin)");
            verifyNoInteractions(accountAccessRevocationService);
        }
    }

    @Test
    @DisplayName("should reset MFA and revoke active access when POST and caller has security-admin write")
    void shouldResetMfa_whenPostAndAdmin() {
        request.setMethod("POST");
        Security security = mock(Security.class);
        when(security.getProviderNo()).thenReturn("200");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(true);
        when(securityManager.find(any(), any())).thenReturn(security);
        try (MockedStatic<CurrentRequest> sac = mockStatic(CurrentRequest.class)) {
            sac.when(CurrentRequest::getRequest).thenReturn(request);
            sac.when(CurrentRequest::getResponse).thenReturn(response);

            MfaController action = newController(MfaController.class);
            action.execute();

            verify(accountAccessRevocationService).resetMfaAndRevoke(
                    loggedInInfo, security, request.getSession(false));
            verify(accountAccessRevocationService, never()).revokeLogin(any(), any(), any(), any(), any());
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        }
    }

    @Test
    @DisplayName("should answer 409 and change nothing when the login changed after it was loaded")
    void shouldAnswerConflict_whenLoginChangedBeforeReset() {
        request.setMethod("POST");
        Security security = mock(Security.class);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(true);
        when(securityManager.find(any(), any())).thenReturn(security);
        when(accountAccessRevocationService.resetMfaAndRevoke(any(), any(), any())).thenReturn(false);
        try (MockedStatic<CurrentRequest> sac = mockStatic(CurrentRequest.class)) {
            sac.when(CurrentRequest::getRequest).thenReturn(request);
            sac.when(CurrentRequest::getResponse).thenReturn(response);

            newController(MfaController.class).execute();

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        }
    }

    @Test
    @DisplayName("should answer 404 and reset nothing when the login no longer exists")
    void shouldAnswerNotFound_whenLoginIsMissing() {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(true);
        when(securityManager.find(any(), any())).thenReturn(null);
        try (MockedStatic<CurrentRequest> sac = mockStatic(CurrentRequest.class)) {
            sac.when(CurrentRequest::getRequest).thenReturn(request);
            sac.when(CurrentRequest::getResponse).thenReturn(response);

            String result = newController(MfaController.class).execute();

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
            verify(accountAccessRevocationService, never()).resetMfaAndRevoke(any(), any(), any());
            verify(targetValidator, never()).mayAdministerProvider(any(), any());
        }
    }

    @Test
    @DisplayName("should propagate a rolled-back reset instead of reporting success")
    void shouldPropagateFailure_whenResetTransactionFails() {
        request.setMethod("POST");
        Security security = mock(Security.class);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(true);
        when(securityManager.find(any(), any())).thenReturn(security);
        when(accountAccessRevocationService.resetMfaAndRevoke(any(), any(), any()))
                .thenThrow(new IllegalStateException("grant deletion failed"));
        try (MockedStatic<CurrentRequest> sac = mockStatic(CurrentRequest.class)) {
            sac.when(CurrentRequest::getRequest).thenReturn(request);
            sac.when(CurrentRequest::getResponse).thenReturn(response);

            MfaController action = newController(MfaController.class);
            assertThatThrownBy(action::execute).isInstanceOf(IllegalStateException.class);
        }
    }

    @Test
    @DisplayName("should not preserve acting session when admin resets their own MFA")
    void shouldInvalidateOwnSession_whenAdminResetsOwnMfa() {
        request.setMethod("POST");
        request.getSession(true).setAttribute(
                io.github.carlos_emr.carlos.managers.UserSessionManagerImpl.KEY_USER_SECURITY_CODE, 42);
        Security security = mock(Security.class);
        when(security.getProviderNo()).thenReturn("200");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(true);
        when(securityManager.find(any(), any())).thenReturn(security);
        try (MockedStatic<CurrentRequest> sac = mockStatic(CurrentRequest.class)) {
            sac.when(CurrentRequest::getRequest).thenReturn(request);
            sac.when(CurrentRequest::getResponse).thenReturn(response);

            newController(MfaController.class).execute();

            verify(accountAccessRevocationService).resetMfaAndRevoke(loggedInInfo, security, null);

            // Also cover request without an existing HTTP session
            MockHttpServletRequest noSessionReq = new MockHttpServletRequest("POST", "/mfa/resetMfa");
            noSessionReq.setParameter("method", "resetMfa");
            noSessionReq.setParameter("securityId", "42");
            sac.when(CurrentRequest::getRequest).thenReturn(noSessionReq);
            try (MockedStatic<LoggedInInfo> lii = mockStatic(LoggedInInfo.class)) {
                lii.when(() -> LoggedInInfo.getLoggedInInfoFromSession(noSessionReq)).thenReturn(loggedInInfo);
                newController(MfaController.class).execute();
            }
            verify(accountAccessRevocationService, org.mockito.Mockito.times(2))
                    .resetMfaAndRevoke(loggedInInfo, security, null);
        }
    }
}

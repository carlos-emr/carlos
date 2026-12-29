/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingInrCreationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for {@link InrBillingCreateController}. Pins {@code _admin.billing/w}
 * privilege gate, POST-only contract, the demoid-required validation, and
 * that the INR record's creator is the session provider, never the posted
 * {@code doccreator} (#7154 F7).
 *
 * <p>The action wires its dependencies via {@code SpringUtils.getBean} in
 * field initializers; {@link CarlosUnitTestBase} sets up the static mock and
 * exposes {@link CarlosUnitTestBase#registerMock} for the bean registry.
 * Mock beans must be registered <em>before</em> the action is constructed.</p>
 *
 * @since 2026-04-29
 */
@DisplayName("InrBillingCreateController")
@Tag("unit")
@Tag("billing")
class InrBillingCreateControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private BillingInrCreationService mockBillingInrCreationService;
    @Mock private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();
        mockRequest.setMethod("POST");

        // CarlosUnitTestBase sets up the SpringUtils static mock; we just
        // register the beans the action will pull during construction.
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(BillingInrCreationService.class, mockBillingInrCreationService);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    @Test
    void shouldPersistAndReturnSuccess_whenPrivilegeGrantedAndDemoIdValid() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("demoid", "1234");

        InrBillingCreateController action = newController(InrBillingCreateController.class);

        DeclaredRights.check(action, "execute", mockSecurityInfoManager, mockRequest);
        assertThat(action.execute(/*response:mockResponse*/ mockRequest, PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);
        verify(mockBillingInrCreationService).create(any(BillingInrCreationService.Command.class));
        verify(mockSecurityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull());
    }

    @Test
    void shouldThrowSecurityException_whenPrivilegeMissing() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(false);
        mockRequest.setParameter("demoid", "1234");

        InrBillingCreateController action = newController(InrBillingCreateController.class);

        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", mockSecurityInfoManager, mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_admin.billing");
    }

    @Test
    void shouldNotPersist_whenPrivilegeMissing() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(false);
        mockRequest.setParameter("demoid", "1234");

        InrBillingCreateController action = newController(InrBillingCreateController.class);

        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", mockSecurityInfoManager, mockRequest)).isInstanceOf(SecurityException.class);
        verify(mockBillingInrCreationService, never()).create(any(BillingInrCreationService.Command.class));
    }

    @Test
    void shouldReturnError_whenDemoidMissing() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        // No demoid parameter.

        InrBillingCreateController action = newController(InrBillingCreateController.class);

        assertThat(action.execute(/*response:mockResponse*/ mockRequest, PageRequests.messages())).isEqualTo(PageSupport.ERROR);
        verify(mockBillingInrCreationService, never()).create(any(BillingInrCreationService.Command.class));
    }

    @Test
    void shouldReturnError_whenDemoidNotNumeric() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("demoid", "not-a-number");

        InrBillingCreateController action = newController(InrBillingCreateController.class);

        assertThat(action.execute(/*response:mockResponse*/ mockRequest, PageRequests.messages())).isEqualTo(PageSupport.ERROR);
        verify(mockBillingInrCreationService, never()).create(any(BillingInrCreationService.Command.class));
    }

    @Test
    void shouldReturn405_whenNotPost() throws Exception {
        mockRequest.setMethod("GET");

        InrBillingCreateController action = newController(InrBillingCreateController.class);

        DeclaredMethods.refuse(action, "execute", mockRequest, mockResponse);
        assertThat(mockResponse.getStatus()).isEqualTo(405);
        verify(mockBillingInrCreationService, never()).create(any(BillingInrCreationService.Command.class));
    }

    // --- #7154 F7: the creator is the session provider, not a request parameter ---

    private BillingInrCreationService.Command createInr() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        mockRequest.setParameter("demoid", "1234");

        assertThat(newController(InrBillingCreateController.class).execute(/*response:mockResponse*/ mockRequest, PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);

        ArgumentCaptor<BillingInrCreationService.Command> command =
                ArgumentCaptor.forClass(BillingInrCreationService.Command.class);
        verify(mockBillingInrCreationService).create(command.capture());
        return command.getValue();
    }

    @Test
    void shouldRecordTheSessionProviderAsCreator_whenDoccreatorIsPosted() throws Exception {
        mockRequest.setParameter("doccreator", "spoofed");

        assertThat(createInr().creator()).isEqualTo("999998");
    }

    @Test
    void shouldRecordTheSessionProviderAsCreator_whenDoccreatorIsAbsent() throws Exception {
        assertThat(createInr().creator()).isEqualTo("999998");
    }
}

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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingDiagCodeViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.DiagDescriptionUpdateException;
import io.github.carlos_emr.carlos.billings.ca.on.service.DiagCodeDescriptionPersister;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingDiagCodeUpdateViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link BillingDiagUpdateController}. Pins {@code _billing/w}
 * privilege gate and POST-only contract; verifies the assembler's mutation
 * path is not invoked when privilege is denied.
 *
 * @since 2026-04-29
 */
@DisplayName("BillingDiagUpdateController")
@Tag("unit")
@Tag("billing")
class BillingDiagUpdateControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private LoggedInInfo mockLoggedInInfo;
    @Mock private BillingDiagCodeViewModelAssembler mockAssembler;
    @Mock private DiagCodeDescriptionPersister mockPersister;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();
        mockRequest.setMethod("POST");

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    @Test
    void shouldAssembleAndReturnSuccess_whenPrivilegeGranted() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        BillingDiagCodeUpdateViewModel vm = mock(BillingDiagCodeUpdateViewModel.class);
        when(mockPersister.updateDescription(anyString(), any())).thenReturn(true);
        when(mockAssembler.assembleUpdate(false)).thenReturn(vm);

        mockRequest.setParameter("update", "update001");
        mockRequest.setParameter("001", "Acute infection");

        BillingDiagUpdateController action = new BillingDiagUpdateController(
                mockSecurityInfoManager, mockAssembler, mockPersister);

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        assertThat(mockRequest.getAttribute("digUpdateModel")).isSameAs(vm);
        verify(mockSecurityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull());
        verify(mockPersister).updateDescription("update001", "Acute infection");
        verify(mockAssembler).assembleUpdate(false);
    }

    @Test
    void shouldReadPrefixedDescription_whenSearchPageNamesInputWithDescPrefix() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockPersister.updateDescription(anyString(), any())).thenReturn(true);
        when(mockAssembler.assembleUpdate(false)).thenReturn(mock(BillingDiagCodeUpdateViewModel.class));
        mockRequest.setParameter("update", "Update 250");
        mockRequest.setParameter("desc_250", "Diabetes mellitus");

        BillingDiagUpdateController action = new BillingDiagUpdateController(
                mockSecurityInfoManager, mockAssembler, mockPersister);

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        verify(mockPersister).updateDescription("Update 250", "Diabetes mellitus");
    }

    @Test
    void shouldReadFullCodeDescription_whenCodeHasFourCharacters() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockPersister.updateDescription(anyString(), any())).thenReturn(true);
        when(mockAssembler.assembleUpdate(false)).thenReturn(mock(BillingDiagCodeUpdateViewModel.class));
        mockRequest.setParameter("update", "Update 2740");
        mockRequest.setParameter("desc_2740", "Gout");
        mockRequest.setParameter("desc_740", "Unrelated row");

        BillingDiagUpdateController action = new BillingDiagUpdateController(
                mockSecurityInfoManager, mockAssembler, mockPersister);

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        verify(mockPersister).updateDescription("Update 2740", "Gout");
    }

    @Test
    void shouldPreferPrefixedDescription_whenBothPrefixedAndLegacyNamesArePresent() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockPersister.updateDescription(anyString(), any())).thenReturn(true);
        when(mockAssembler.assembleUpdate(false)).thenReturn(mock(BillingDiagCodeUpdateViewModel.class));
        mockRequest.setParameter("update", "Update 250");
        mockRequest.setParameter("desc_250", "New text");
        mockRequest.setParameter("250", "Stale text");

        BillingDiagUpdateController action = new BillingDiagUpdateController(
                mockSecurityInfoManager, mockAssembler, mockPersister);

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        verify(mockPersister).updateDescription("Update 250", "New text");
    }

    @Test
    void shouldThrowSecurityException_whenPrivilegeMissing() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(false);

        BillingDiagUpdateController action = new BillingDiagUpdateController(
                mockSecurityInfoManager, mockAssembler, mockPersister);

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_billing");
    }

    @Test
    void shouldNotInvokeAssembler_whenPrivilegeMissing() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(false);

        BillingDiagUpdateController action = new BillingDiagUpdateController(
                mockSecurityInfoManager, mockAssembler, mockPersister);

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        verify(mockPersister, never()).updateDescription(anyString(), any());
        verify(mockAssembler, never()).assembleUpdate(anyBoolean());
    }

    @Test
    void shouldReturn405AndNotMutate_whenNotPost() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setMethod("GET");

        BillingDiagUpdateController action = new BillingDiagUpdateController(
                mockSecurityInfoManager, mockAssembler, mockPersister);

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(405);
        verify(mockPersister, never()).updateDescription(anyString(), any());
        verify(mockAssembler, never()).assembleUpdate(anyBoolean());
    }

    @Test
    void shouldRenderFailureModel_whenNoDiagnosticRowsUpdated() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        BillingDiagCodeUpdateViewModel vm = mock(BillingDiagCodeUpdateViewModel.class);
        when(mockPersister.updateDescription(anyString(), any())).thenReturn(false);
        when(mockAssembler.assembleUpdate(true)).thenReturn(vm);
        mockRequest.setParameter("update", "update999");
        mockRequest.setParameter("999", "Unknown");

        BillingDiagUpdateController action = new BillingDiagUpdateController(
                mockSecurityInfoManager, mockAssembler, mockPersister);

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        assertThat(mockRequest.getAttribute("digUpdateModel")).isSameAs(vm);
        verify(mockAssembler).assembleUpdate(true);
    }

    @Test
    void shouldPropagateTypedException_whenDiagnosticPersistenceFails() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        DiagDescriptionUpdateException failure =
                new DiagDescriptionUpdateException("001", new RuntimeException("deadlock"));
        when(mockPersister.updateDescription(anyString(), any())).thenThrow(failure);
        mockRequest.setParameter("update", "update001");
        mockRequest.setParameter("001", "Acute infection");

        BillingDiagUpdateController action = new BillingDiagUpdateController(
                mockSecurityInfoManager, mockAssembler, mockPersister);

        assertThatThrownBy(action::execute).isSameAs(failure);
        verify(mockAssembler, never()).assembleUpdate(anyBoolean());
    }
}

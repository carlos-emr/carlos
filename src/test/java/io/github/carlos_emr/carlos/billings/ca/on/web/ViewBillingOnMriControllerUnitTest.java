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


import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnMriViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingDataLoadException;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnMriViewModel;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ViewBillingOnMriController}.
 *
 * <p>The missing-session case intentionally follows the shared browser-page rejection policy before
 * privilege checks run. That keeps login/session regressions separate from billing privilege
 * failures when this view is opened, while avoiding a noisy server-side security
 * exception for simple session loss.</p>
 *
 * @since 2026-05-10
 */
@DisplayName("ViewBillingOnMriController")
@Tag("unit")
@Tag("billing")
class ViewBillingOnMriControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private LoggedInInfo mockLoggedInInfo;

    @Mock
    private BillingOnMriViewModelAssembler mockAssembler;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    private static final BillingOnMriViewModel STUB_MODEL =
            BillingOnMriViewModel.builder().selectedYear("2026").build();

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);

        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();
        mockRequest.setMethod("GET");

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(BillingOnMriViewModelAssembler.class, mockAssembler);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("r"), isNull()))
                .thenReturn(true);
        when(mockAssembler.assemble(any(), any())).thenReturn(STUB_MODEL);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    private ViewBillingOnMriController newAction() {
        return new ViewBillingOnMriController(mockAssembler);
    }

    @Test
    @DisplayName("should return success when assembler succeeds")
    void shouldReturnSuccess_whenAssemblerSucceeds() throws Exception {
        assertThat(newAction().execute(mockRequest)).isEqualTo(PageSupport.SUCCESS);
    }

    @Test
    @DisplayName("should expose model as request attribute")
    void shouldExposeModel_asRequestAttribute() throws Exception {
        newAction().execute(mockRequest);
        assertThat(mockRequest.getAttribute("mriModel")).isSameAs(STUB_MODEL);
    }

    @Test
    @DisplayName("should refuse the page when nobody is signed in")
    void shouldRefuse_whenSessionMissing() throws Exception {
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);

        assertThatThrownBy(() -> PageRequests.answer(newAction(), "execute", mockSecurityInfoManager, mockRequest, mockResponse)).isInstanceOf(SecurityException.class);
        verify(mockSecurityInfoManager, never()).hasPrivilege(any(), any(), any(), any());
    }

    @Test
    @DisplayName("should throw security exception when lacks billing read privilege")
    void shouldThrowSecurityException_whenLacksBillingReadPrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("r"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> DeclaredRights.check(newAction(), "execute", mockSecurityInfoManager, mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_billing");
    }

    @Test
    @DisplayName("should wrap runtime exception as billing data load exception")
    void shouldWrapRuntimeException_asBillingDataLoadException() {
        RuntimeException cause = new NullPointerException("null bill center");
        when(mockAssembler.assemble(any(), any())).thenThrow(cause);

        assertThatThrownBy(() -> newAction().execute(mockRequest))
                .isInstanceOf(BillingDataLoadException.class)
                .hasMessageContaining("OHIP report view model")
                .hasCause(cause);
    }

    @Test
    @DisplayName("should rethrow billing data load exception unchanged")
    void shouldRethrowBillingDataLoadException_unchanged() {
        BillingDataLoadException original = new BillingDataLoadException("disk error");
        when(mockAssembler.assemble(any(), any())).thenThrow(original);

        assertThatThrownBy(() -> newAction().execute(mockRequest))
                .isSameAs(original);
    }
}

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

import io.github.carlos_emr.carlos.billings.ca.on.service.BillingShortcutPg2Service;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Pins the privilege gate, missing-session guard, and POST-only contract on
 * {@link BillingShortcutPg2Save2Action}.
 *
 * <p>The action delegates persistence to {@link BillingShortcutPg2Service}.
 * Without a POST gate a forged GET URL with the form params would drive the
 * persist path, sidestepping CSRFGuard's body-token validation (the default
 * config only fires on non-GET request bodies).
 *
 * @since 2026-04-30
 */
@DisplayName("BillingShortcutPg2Save2Action")
@Tag("unit")
@Tag("billing")
class BillingShortcutPg2Save2ActionUnitTest extends CarlosUnitTestBase {

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;
    private SecurityInfoManager mockSecurityInfoManager;
    private BillingShortcutPg2Service mockService;
    private LoggedInInfo mockLoggedInInfo;
    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @BeforeEach
    void setUp() {
        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();
        mockRequest.setMethod("POST");

        mockSecurityInfoManager = mock(SecurityInfoManager.class);
        mockService = mock(BillingShortcutPg2Service.class);
        mockLoggedInInfo = mock(LoggedInInfo.class);

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(mockResponse);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
    }

    private BillingShortcutPg2Save2Action newAction() {
        return new BillingShortcutPg2Save2Action(mockSecurityInfoManager, mockService);
    }

    @Test
    void shouldThrowSecurityException_whenSessionMissing() {
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);

        assertThatThrownBy(() -> newAction().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing session");
    }

    @Test
    void shouldThrowSecurityException_whenLackingBillingWritePrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> newAction().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_billing");
    }

    @Test
    void shouldReturn405WithAllowHeader_whenInvokedViaGet() throws Exception {
        // The whole point of this test class — a forged GET must not drive
        // the persist path. The HttpMethodGuardFilter blocks at the filter
        // tier for canonical mutator names, but BillingShortcutPg2Save isn't
        // in that list so the action must self-gate.
        mockRequest.setMethod("GET");

        String result = newAction().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
    }

    @Test
    void shouldReturnBackToEdit_whenButtonIsBackToEdit() throws Exception {
        mockRequest.setParameter("button", "Back to Edit");

        assertThat(newAction().execute()).isEqualTo("backToEdit");
    }

    @Test
    void shouldReturnSuccess_whenAuthorizedPostWithoutBackButton() throws Exception {
        // Drives the assembler — happy-path persist + render.
        String result = newAction().execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
    }

    @Test
    void shouldPropagateBVE_whenServiceThrowsValidationException() {
        // BillingValidationException MUST propagate uncaught so the
        // package-level <global-exception-mapping> in struts-billing.xml
        // routes to billingValidationError.jsp. A local catch returning
        // ERROR would hit a non-existent result mapping (Struts has no
        // `error` result on this action) and produce a 500 page.
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        org.mockito.Mockito.when(mockService.assemble(any(HttpServletRequest.class), any(LoggedInInfo.class)))
                .thenThrow(new io.github.carlos_emr.carlos.billings.ca.on.validator
                        .BillingValidationException("missing demographic_no"));

        BillingShortcutPg2Save2Action action = newAction();

        assertThatThrownBy(action::execute)
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator
                        .BillingValidationException.class)
                .hasMessageContaining("missing demographic_no");
    }
}

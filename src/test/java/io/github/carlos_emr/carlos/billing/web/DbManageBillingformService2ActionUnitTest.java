/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 */
package io.github.carlos_emr.carlos.billing.web;

import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFormConfigurationService;
import io.github.carlos_emr.carlos.commn.model.CtlBillingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("DbManageBillingformService2Action transactional replacement")
@Tag("unit")
@Tag("billing")
class DbManageBillingformService2ActionUnitTest extends CarlosUnitTestBase {

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    @DisplayName("should bound validation and transactional billing configuration diagnostics")
    void shouldKeepBillingDiagnosticsPrivate_whenUpdateFails(boolean persistenceFailure) throws Exception {
        request.setParameter("group1", "Fixture Codes");
        request.setParameter("group1_service0", "A007A");
        request.setParameter("group1_service0_order", persistenceFailure ? "1" : "PRIVATE_ORDER_VALUE");
        if (persistenceFailure) org.mockito.Mockito.doThrow(new IllegalStateException("PRIVATE_BILLING_MESSAGE",
                new IllegalArgumentException("PRIVATE_BILLING_CAUSE")))
                .when(billingFormConfigurationService).replaceServiceCodes(eq("42"), any());
        try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(DbManageBillingformService2Action.class)) {
            assertThat(new DbManageBillingformService2Action().execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(persistenceFailure ? 500 : 400);
            // parseServiceOrder wraps the numeric exception; neither its sensitive cause
            // nor its message may be attached to the emitted validation diagnostic.
            assertThat(logs.messages()).anyMatch(message -> message.contains(persistenceFailure ? "IllegalStateException" : "IllegalArgumentException"));
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_");
            assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
            if (!persistenceFailure) verify(billingFormConfigurationService, never()).replaceServiceCodes(any(), any());
        }
    }

    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private SecurityInfoManager securityInfoManager;
    private BillingFormConfigurationService billingFormConfigurationService;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        billingFormConfigurationService = mock(BillingFormConfigurationService.class);
        loggedInInfo = mock(LoggedInInfo.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(BillingFormConfigurationService.class, billingFormConfigurationService);

        request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setContextPath("/carlos");
        request.setParameter("typeid", "42");
        request.setParameter("type", "Family Medicine");
        response = new MockHttpServletResponse();

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    @Test
    @DisplayName("should reject invalid order before transactional replacement")
    void shouldRejectInvalidOrder_beforeTransactionalReplacement() throws Exception {
        request.setParameter("group1", "Common Codes");
        request.setParameter("group1_service0", "A007A");
        request.setParameter("group1_service0_order", "1");
        request.setParameter("group1_service1", "K005A");
        request.setParameter("group1_service1_order", "bad");

        String result = new DbManageBillingformService2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verify(billingFormConfigurationService, never()).replaceServiceCodes(any(), any());
    }

    @Test
    @DisplayName("should delegate complete replacement to transactional service")
    void shouldDelegateCompleteReplacement_toTransactionalService() throws Exception {
        request.setParameter("group1", "Common Codes");
        request.setParameter("group1_service0", "A007A");
        request.setParameter("group1_service0_order", "1");
        request.setParameter("group1_service1", "K005A");
        request.setParameter("group1_service1_order", "2");

        String result = new DbManageBillingformService2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/billing/CA/ON/ManageBillingform");
        verify(billingFormConfigurationService).replaceServiceCodes(eq("42"), any(List.class));
    }

    /** Only surrounding whitespace changes; the form, group and order stay intact. */
    @ParameterizedTest
    @ValueSource(strings = {" A007A", "A007A ", "\t A007A \r\n", "A007A"})
    void shouldTrimServiceCodes_whenReplacingBillingFormRows(String serviceCode) throws Exception {
        request.setParameter("group3", "Common Codes");
        request.setParameter("group3_service19", serviceCode);
        request.setParameter("group3_service19_order", "7");

        new DbManageBillingformService2Action().execute();

        ArgumentCaptor<List<CtlBillingService>> rows = ArgumentCaptor.captor();
        verify(billingFormConfigurationService).replaceServiceCodes(eq("42"), rows.capture());
        assertThat(rows.getValue()).singleElement().satisfies(row -> {
            assertThat(row.getServiceCode()).isEqualTo("A007A");
            assertThat(row.getServiceOrder()).isEqualTo(7);
            assertThat(row.getServiceGroup()).isEqualTo("Group3");
            assertThat(row.getServiceGroupName()).isEqualTo("Common Codes");
        });
        assertThat(response.getStatus()).isEqualTo(302);
    }

    /** Blank codes are ignored before their invalid orders can abort a save. */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t\r\n", "  \t  "})
    void shouldSkipEmptyServiceCodes_whenOrderIsInvalid(String serviceCode) throws Exception {
        if (serviceCode != null) {
            request.setParameter("group1_service0", serviceCode);
        }
        request.setParameter("group1_service0_order", "invalid");

        new DbManageBillingformService2Action().execute();

        ArgumentCaptor<List<CtlBillingService>> rows = ArgumentCaptor.captor();
        verify(billingFormConfigurationService).replaceServiceCodes(eq("42"), rows.capture());
        assertThat(rows.getValue()).isEmpty();
        assertThat(response.getStatus()).isEqualTo(302);
    }
}

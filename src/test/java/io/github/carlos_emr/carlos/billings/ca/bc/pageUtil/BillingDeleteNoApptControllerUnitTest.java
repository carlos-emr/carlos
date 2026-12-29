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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcClaimUnbillService;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcClaimUnbillService.Outcome;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Pins {@code _billing/w} privilege and POST on the BC bill-delete-by-billing-no action, and
 * how it answers each outcome of the locked unbill ({@link BcClaimUnbillService}), which decides
 * from the stored statuses alone (#6880).
 *
 * @since 2026-04-30
 */
@DisplayName("BillingDeleteNoApptController (BC)")
@Tag("unit")
@Tag("billing")
class BillingDeleteNoApptControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private BcClaimUnbillService mockUnbillService;
    @Mock private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;
    private BillingDeleteNoApptController action;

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

        action = new BillingDeleteNoApptController(mockSecurityInfoManager, mockUnbillService);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    @Test
    void shouldThrowSecurityException_whenPrivilegeMissing() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(false);
        mockRequest.setParameter("billCode", "A001");
        mockRequest.setParameter("billing_no", "42");

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_billing)");
        verifyNoInteractions(mockUnbillService);
    }

    @Test
    void shouldRefuseGet_withoutTouchingTheClaim() {
        grantBillingWrite();
        mockRequest.setMethod("GET");
        mockRequest.setParameter("billing_no", "42");

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(405);
        verifyNoInteractions(mockUnbillService);
    }

    @Test
    void shouldReturnSuccess_whenTheClaimIsDeleted() {
        grantBillingWrite();
        when(mockUnbillService.unbillInvoice(42)).thenReturn(Outcome.DELETED);
        mockRequest.setParameter("billCode", "B");
        mockRequest.setParameter("billing_no", "42");

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        verify(mockUnbillService).unbillInvoice(42);
        assertThat(mockRequest.getAttribute("cannotDelete")).isNull();
    }

    @Test
    void shouldReturnCannotDelete_whenTheStoredClaimWasSentOrPaid() {
        grantBillingWrite();
        when(mockUnbillService.unbillInvoice(42)).thenReturn(Outcome.REFUSED_SUBMITTED_OR_SETTLED);
        // A stale page or a hand-built POST says "O"; the stored statuses decide.
        mockRequest.setParameter("billCode", "O");
        mockRequest.setParameter("billing_no", "42");

        assertThat(action.execute()).isEqualTo("cannotDelete");
        assertThat(mockRequest.getAttribute("cannotDelete")).isEqualTo(Boolean.TRUE);
        assertThat(mockRequest.getAttribute("paymentRecorded")).isNull();
    }

    @Test
    void shouldReturnCannotDeleteAndSayWhy_whenALineStillCarriesAPayment() {
        grantBillingWrite();
        when(mockUnbillService.unbillInvoice(42)).thenReturn(Outcome.REFUSED_PAYMENT_RECORDED);
        mockRequest.setParameter("billing_no", "42");

        assertThat(action.execute()).isEqualTo("cannotDelete");
        assertThat(mockRequest.getAttribute("cannotDelete")).isEqualTo(Boolean.TRUE);
        assertThat(mockRequest.getAttribute("paymentRecorded")).isEqualTo(Boolean.TRUE);
    }

    @Test
    void shouldReturnError_whenClaimDoesNotExist() {
        grantBillingWrite();
        when(mockUnbillService.unbillInvoice(42)).thenReturn(Outcome.NOT_FOUND);
        mockRequest.setParameter("billing_no", "42");

        assertThat(action.execute()).isEqualTo(PageSupport.ERROR);
        assertThat(mockRequest.getAttribute("cannotDelete")).isNull();
    }

    @Test
    void shouldReturnError_whenBillingNumberIsNotANumber() {
        grantBillingWrite();
        mockRequest.setParameter("billCode", "O");
        mockRequest.setParameter("billing_no", "FAKE");

        assertThat(action.execute()).isEqualTo(PageSupport.ERROR);
        verifyNoInteractions(mockUnbillService);
    }

    private void grantBillingWrite() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
    }
}

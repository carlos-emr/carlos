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
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnCorrectionViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnCorrectionViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionService;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;

/**
 * Unit tests for {@link AddThirdPartyPaymentController} — the POST-only
 * 3rd-party payment endpoint extracted from the legacy
 * {@code BillingCorrectionController} method-param dispatch.
 *
 * <p>Covers the gate contract: null-session guard, missing-privilege
 * guard, 405 on non-POST methods with {@code Allow: POST} header, and
 * delegation to {@link BillingCorrectionService#addThirdPartyPayment}.</p>
 *
 * @since 2026-04-25
 */
@DisplayName("AddThirdPartyPaymentController")
@Tag("unit")
@Tag("billing")
class AddThirdPartyPaymentControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private LoggedInInfo mockLoggedInInfo;

    @Mock
    private BillingOnCorrectionViewModelAssembler mockAssembler;

    @Mock
    private BillingCorrectionService mockService;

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

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockAssembler.assemble(any(HttpServletRequest.class), any(LoggedInInfo.class)))
                .thenReturn(BillingOnCorrectionViewModel.builder().build());
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    private final BillingOnSaveControllerUnitTest.RecordingTransactionManager transactions =
            new BillingOnSaveControllerUnitTest.RecordingTransactionManager();

    private AddThirdPartyPaymentController newAction() {
        return new AddThirdPartyPaymentController(
                mockSecurityInfoManager, mockAssembler, mockService, transactions);
    }

    /** A payment form for invoice 4242 carrying a token issued for {@code boundTo}. */
    private void paymentFormFor(String boundTo) {
        mockRequest.setParameter("billing_no", "4242");
        mockRequest.setParameter(FormSubmissionGuard.PARAMETER, FormSubmissionGuard.issue(mockRequest.getSession(),
                FormSubmissionGuard.Scope.BILLING_ON_THIRD_PARTY_PAYMENT, boundTo));
    }

    /** The same form posted again, in the same session. */
    private void resend() {
        MockHttpServletRequest repeat = new MockHttpServletRequest();
        repeat.setMethod("POST");
        repeat.setSession(mockRequest.getSession());
        repeat.setParameters(mockRequest.getParameterMap());
        mockRequest = repeat;
        mockResponse = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);
    }

    @Test
    void shouldDelegateToService_whenAuthorisedPost() {
        paymentFormFor("4242");
        when(mockAssembler.assemble(mockRequest, mockLoggedInInfo)).thenAnswer(call -> {
            assertThat(transactions.commits).isEqualTo(1);
            return BillingOnCorrectionViewModel.builder().build();
        });
        when(mockService.addThirdPartyPayment(any(LoggedInInfo.class), any(HttpServletRequest.class)))
                .thenReturn("success");

        String result = newAction().execute();

        assertThat(result).isEqualTo("success");
        verify(mockService).addThirdPartyPayment(eq(mockLoggedInInfo), eq(mockRequest));
        assertThat(mockRequest.getAttribute("correctionModel")).isNotNull();
        assertThat(transactions.commits).isEqualTo(1);
    }

    @Test
    void shouldRecordThePaymentOnce_whenTheSameFormIsPostedTwice() {
        paymentFormFor("4242");
        when(mockService.addThirdPartyPayment(any(LoggedInInfo.class), any(HttpServletRequest.class)))
                .thenReturn("success");

        newAction().execute();
        resend();
        String repeat = newAction().execute();

        // The repeat ends on the same page and records nothing more.
        assertThat(repeat).isEqualTo("success");
        assertThat(mockRequest.getAttribute("correctionModel")).isNotNull();
        verify(mockService, times(1)).addThirdPartyPayment(any(LoggedInInfo.class), any(HttpServletRequest.class));
        assertThat(transactions.commits).isEqualTo(1);
    }

    @Test
    void shouldRefuseWithoutRecording_whenThePostCarriesNoToken() {
        mockRequest.setParameter("billing_no", "4242");

        String result = newAction().execute();

        assertThat(result).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        verify(mockService, never()).addThirdPartyPayment(any(), any());
    }

    @Test
    void shouldRefuseWithoutRecording_whenTheTokenWasIssuedForAnotherInvoice() {
        paymentFormFor("9999");

        String result = newAction().execute();

        assertThat(result).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        verify(mockService, never()).addThirdPartyPayment(any(), any());
    }

    @Test
    void shouldRecordTheCorrectedRetry_whenTheFirstPaymentWasRejected() {
        paymentFormFor("4242");
        when(mockService.addThirdPartyPayment(any(LoggedInInfo.class), any(HttpServletRequest.class)))
                .thenThrow(new BillingValidationException("3rd party payment rejected: amount is missing"))
                .thenReturn("success");

        AddThirdPartyPaymentController first = newAction();
        assertThatThrownBy(first::execute).isInstanceOf(BillingValidationException.class);
        org.mockito.Mockito.verifyNoInteractions(mockAssembler);
        resend();
        String retry = newAction().execute();

        // The rejection rolled back, so the same form may be sent again once corrected.
        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(retry).isEqualTo("success");
        verify(mockService, times(2)).addThirdPartyPayment(any(LoggedInInfo.class), any(HttpServletRequest.class));
    }

    @Test
    void shouldThrowSecurityException_whenSessionMissing() {
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);

        assertThatThrownBy(() -> newAction().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing session");

        verify(mockService, never()).addThirdPartyPayment(any(), any());
    }

    @Test
    void shouldThrowSecurityException_whenLackingBillingWritePrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> newAction().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_billing");

        verify(mockService, never()).addThirdPartyPayment(any(), any());
    }

    @Test
    void shouldReturn405WithAllowHeader_whenNotPost() {
        mockRequest.setMethod("GET");

        String result = newAction().execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        verify(mockService, never()).addThirdPartyPayment(any(), any());
    }

    @Test
    void shouldConfirmOnceAndKeepTheClaim_whenReloadFailsAfterCommit() {
        paymentFormFor("4242");
        when(mockService.addThirdPartyPayment(mockLoggedInInfo, mockRequest)).thenReturn("success");
        when(mockAssembler.assemble(any(HttpServletRequest.class), eq(mockLoggedInInfo)))
                .thenThrow(new IllegalStateException("read unavailable"));
        assertThat(newAction().execute()).isEqualTo("correctionSaved");
        assertThat(mockResponse.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(mockRequest.getAttribute("correctionBillingNo")).isEqualTo(4242);
        resend();
        assertThat(newAction().execute()).isEqualTo("correctionSaved");
        assertThat(transactions.commits).isOne();
        verify(mockService, times(1)).addThirdPartyPayment(eq(mockLoggedInInfo), any(HttpServletRequest.class));
    }
}

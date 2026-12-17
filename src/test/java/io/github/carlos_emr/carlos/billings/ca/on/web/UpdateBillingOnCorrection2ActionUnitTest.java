/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnCorrectionViewModel;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnCorrectionViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRefusedException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRefusedException.Reason;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionService;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.integration.patientportal.payment.PortalPaymentSettlementService;
import org.mockito.InOrder;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.inOrder;

/**
 * Unit tests for {@link UpdateBillingOnCorrection2Action} — the POST-only
 * update endpoint extracted from the legacy {@code BillingCorrection2Action}
 * method-param dispatch.
 *
 * <p>Covers the gate contract: null-session guard, missing-privilege guard,
 * 405 on non-POST methods with {@code Allow: POST} header, view-model
 * stash on the request, and delegation to
 * {@link BillingCorrectionService#updateInvoice}.</p>
 *
 * @since 2026-04-25
 */
@DisplayName("UpdateBillingOnCorrection2Action")
@Tag("unit")
@Tag("billing")
class UpdateBillingOnCorrection2ActionUnitTest extends CarlosUnitTestBase {

    private MockedStatic<ServletActionContext> servletActionContextMock;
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

    @Mock
    private PortalPaymentSettlementService mockPortalSettlement;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);

        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();
        mockRequest.setMethod("POST");

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(mockResponse);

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

    private UpdateBillingOnCorrection2Action newAction() {
        return new UpdateBillingOnCorrection2Action(
                mockSecurityInfoManager, mockAssembler, mockService, mockPortalSettlement);
    }

    @Test
    void shouldSettleThePortalPaymentRequests_afterTheCorrectionIsSaved() {
        // Settling the invoice on the correction page records its balance as a payment: the portal
        // request must close and be reported, as after the payments screen.
        mockRequest.setParameter("xml_billing_no", "4242");
        when(mockService.updateInvoice(any(LoggedInInfo.class), any(HttpServletRequest.class)))
                .thenReturn("submitClose");

        String result = newAction().execute();

        assertThat(result).isEqualTo("submitClose");
        InOrder order = inOrder(mockService, mockPortalSettlement);
        order.verify(mockService).updateInvoice(eq(mockLoggedInInfo), eq(mockRequest));
        order.verify(mockPortalSettlement).afterPaymentSaved(4242);
    }

    @Test
    void shouldKeepTheSavedCorrection_whenThePortalSettleFails() {
        mockRequest.setParameter("xml_billing_no", "4242");
        when(mockService.updateInvoice(any(LoggedInInfo.class), any(HttpServletRequest.class)))
                .thenReturn("closeReload");
        when(mockPortalSettlement.afterPaymentSaved(4242)).thenThrow(new IllegalStateException("portal down"));

        assertThat(newAction().execute()).isEqualTo("closeReload");
    }

    @Test
    void shouldNotSettle_whenTheCorrectionIsRejected() {
        mockRequest.setParameter("xml_billing_no", "4242");
        when(mockService.updateInvoice(any(LoggedInInfo.class), any(HttpServletRequest.class)))
                .thenThrow(new IllegalArgumentException("rejected"));

        assertThatThrownBy(() -> newAction().execute()).isInstanceOf(IllegalArgumentException.class);

        verify(mockPortalSettlement, never()).afterPaymentSaved(anyInt());
    }

    @Test
    void shouldDelegateToServiceAndStashModel_whenAuthorisedPost() {
        when(mockService.updateInvoice(any(LoggedInInfo.class), any(HttpServletRequest.class)))
                .thenReturn("submitClose");

        String result = newAction().execute();

        assertThat(result).isEqualTo("submitClose");
        var committed = org.mockito.Mockito.inOrder(mockService, mockAssembler);
        committed.verify(mockService).updateInvoice(eq(mockLoggedInInfo), eq(mockRequest));
        committed.verify(mockAssembler).assemble(eq(mockRequest), eq(mockLoggedInInfo));
        assertThat(mockRequest.getAttribute("correctionModel")).isNotNull();
    }

    @Test
    void shouldReturnLoadOnly_whenServiceSignalsNoBillPosted() {
        when(mockService.updateInvoice(any(LoggedInInfo.class), any(HttpServletRequest.class)))
                .thenReturn("loadOnly");

        String result = newAction().execute();

        assertThat(result).isEqualTo("loadOnly");
        verify(mockPortalSettlement, never()).afterPaymentSaved(anyInt());
    }

    @Test
    void shouldThrowSecurityException_whenSessionMissing() {
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);

        assertThatThrownBy(() -> newAction().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing session");

        verify(mockService, never()).updateInvoice(any(), any());
    }

    @Test
    void shouldThrowSecurityException_whenLackingBillingWritePrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> newAction().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_billing");

        verify(mockService, never()).updateInvoice(any(), any());
    }

    @Test
    void shouldReturn405WithAllowHeader_whenNotPost() {
        mockRequest.setMethod("GET");

        String result = newAction().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        verify(mockService, never()).updateInvoice(any(), any());
    }

    @ParameterizedTest
    @CsvSource({"ITEM_FEE_UNAVAILABLE,A007A,billing.billingCorrection.refused.itemFeeUnavailable",
            "INCOMPLETE_ROW,1,billing.billingCorrection.refused.incompleteRow"})
    void shouldShowTheRefusalWith409_whenTheServiceRefusesTheCorrection(Reason reason, String argument, String messageKey) {
        mockRequest.setParameter("xml_billing_no", "42");
        when(mockService.updateInvoice(any(LoggedInInfo.class), any(HttpServletRequest.class)))
                .thenThrow(new BillingCorrectionRefusedException(reason, argument));

        String result = newAction().execute();

        assertThat(result).isEqualTo("correctionRefused");
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        org.mockito.Mockito.verifyNoInteractions(mockAssembler, mockPortalSettlement);
        assertThat(mockResponse.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(mockRequest.getAttribute("correctionRefusalKey"))
                .isEqualTo(messageKey);
        assertThat(mockRequest.getAttribute("correctionRefusalArgument")).isEqualTo(argument);
        assertThat(mockRequest.getAttribute("correctionBillingNo")).isEqualTo(42);
    }

    @Test
    void shouldLeaveTheArgumentEmpty_whenTheRefusalNamesNoServiceCode() {
        mockRequest.setParameter("xml_billing_no", "42");
        when(mockService.updateInvoice(any(LoggedInInfo.class), any(HttpServletRequest.class)))
                .thenThrow(new BillingCorrectionRefusedException(Reason.PAID_EXCEEDS_TOTAL, null));

        assertThat(newAction().execute()).isEqualTo("correctionRefused");

        assertThat(mockRequest.getAttribute("correctionRefusalKey"))
                .isEqualTo("billing.billingCorrection.refused.paidExceedsTotal");
        assertThat(mockRequest.getAttribute("correctionRefusalArgument")).isNull();
    }

    @Test
    void shouldAnswer409WithTheStaleRefusal_whenTheSameFormIsPostedTwice() {
        // A second click of Save posts the same rendering again; the service finds the bill
        // changed by the first save (#7154 A18).
        mockRequest.setParameter("xml_billing_no", "42");
        mockRequest.setParameter("correctionVersion", "0".repeat(64));
        when(mockService.updateInvoice(any(LoggedInInfo.class), any(HttpServletRequest.class)))
                .thenReturn("submitClose")
                .thenThrow(new BillingCorrectionRefusedException(Reason.STALE, null));

        assertThat(newAction().execute()).isEqualTo("submitClose");
        String second = newAction().execute();

        assertThat(second).isEqualTo("correctionRefused");
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        verify(mockAssembler).assemble(mockRequest, mockLoggedInInfo);
        verify(mockPortalSettlement).afterPaymentSaved(42);
        assertThat(mockRequest.getAttribute("correctionRefusalKey"))
                .isEqualTo("billing.billingCorrection.refused.stale");
        assertThat(mockRequest.getAttribute("correctionRefusalArgument")).isNull();
    }

    @Test
    void shouldLeaveOtherValidationFailuresToTheGlobalMapping_whenTheServiceRejectsTheCorrection() {
        mockRequest.setParameter("xml_billing_no", "42");
        when(mockService.updateInvoice(any(LoggedInInfo.class), any(HttpServletRequest.class)))
                .thenThrow(new BillingValidationException("x"));

        assertThatThrownBy(() -> newAction().execute())
                .isExactlyInstanceOf(BillingValidationException.class)
                .hasMessage("x");
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(mockRequest.getAttribute("correctionRefusalKey")).isNull();
    }

    @Test
    void shouldOfferReadOnlyReload_whenCommittedCorrectionCannotBeDisplayed() {
        mockRequest.setParameter("xml_billing_no", "4242");
        when(mockService.updateInvoice(mockLoggedInInfo, mockRequest)).thenReturn("submitClose");
        when(mockAssembler.assemble(mockRequest, mockLoggedInInfo)).thenThrow(new IllegalStateException("read failed"));
        assertThat(newAction().execute()).isEqualTo("correctionSaved");
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        assertThat(mockResponse.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(mockRequest.getAttribute("correctionBillingNo")).isEqualTo(4242);
        assertThat(mockRequest.getAttribute("correctionRefusalKey")).isNull();
    }

    @Test
    void shouldNeverConfirmASave_whenTheRequestOnlyLoadsAnInvoice() {
        when(mockService.updateInvoice(mockLoggedInInfo, mockRequest)).thenReturn("loadOnly");
        when(mockAssembler.assemble(mockRequest, mockLoggedInInfo)).thenThrow(new IllegalStateException("read failed"));
        assertThatThrownBy(() -> newAction().execute()).isInstanceOf(IllegalStateException.class);
    }
}

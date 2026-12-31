/**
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
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.billing.CA.ON.util.InvoiceLetterheadResolver;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnCorrectionViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnThirdPartyInvoiceViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionService;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnCorrectionViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyInvoiceViewModel;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
@DisplayName("An invoice to somebody else than OHIP")
class ThirdPartyInvoiceControllerUnitTest extends CarlosUnitTestBase {

    private static final String BILL = "billing/CA/ON/billingONCorrection";

    private final LoggedInInfo user = new LoggedInInfo();
    private final BillingOnThirdPartyInvoiceViewModelAssembler invoice =
            mock(BillingOnThirdPartyInvoiceViewModelAssembler.class);
    private final BillingOnCorrectionViewModelAssembler correction = mock(BillingOnCorrectionViewModelAssembler.class);
    private final BillingCorrectionService bills = mock(BillingCorrectionService.class);
    private final RecordingTransactionManager transactions = new RecordingTransactionManager();
    private final ThirdPartyInvoiceController controller =
            new ThirdPartyInvoiceController(invoice, correction, bills, mock(InvoiceLetterheadResolver.class), transactions);
    private MockHttpServletRequest request = new MockHttpServletRequest();
    private MockHttpServletResponse response = new MockHttpServletResponse();

    @BeforeEach
    void setUp() {
        when(correction.assemble(any(), any())).thenReturn(BillingOnCorrectionViewModel.builder().build());
    }

    /** A payment for invoice 4242, with a token that was issued for another or the same invoice. */
    private void paymentWithTokenFor(String issuedFor) {
        request.setParameter(FormSubmissionGuard.PARAMETER, FormSubmissionGuard.issue(request.getSession(),
                FormSubmissionGuard.Scope.BILLING_ON_THIRD_PARTY_PAYMENT, issuedFor));
    }

    private String addPayment() {
        return controller.addPayment("4242", request, response, user);
    }

    private String addPaymentAgain() {
        MockHttpServletRequest again = new MockHttpServletRequest();
        again.setSession(request.getSession());
        again.setParameters(request.getParameterMap());
        request = again;
        response = new MockHttpServletResponse();
        return addPayment();
    }

    @ParameterizedTest
    @CsvSource({"show,r", "showLogo,r", "addPayment,w"})
    void shouldNeedTheRightForBills_forEveryPage(String handler, String level) {
        DeclaredRights.assertNeeds(controller, handler, level, "_billing");
    }

    @Test
    void shouldShowTheInvoice_withItsModel() {
        BillingOnThirdPartyInvoiceViewModel shown = mock(BillingOnThirdPartyInvoiceViewModel.class);
        when(invoice.assemble(request, user)).thenReturn(shown);
        Model model = new ExtendedModelMap();

        assertThat(controller.show(request, user, model)).isEqualTo("billing/CA/ON/billingON3rdInv");

        assertThat(model.getAttribute("invoiceModel")).isSameAs(shown);
    }

    @Test
    void shouldShowTheBill_afterThePaymentIsCommitted() {
        paymentWithTokenFor("4242");
        when(correction.assemble(request, user)).thenAnswer(call -> {
            assertThat(transactions.commits).isEqualTo(1);
            return BillingOnCorrectionViewModel.builder().build();
        });

        assertThat(addPayment()).isEqualTo(BILL);

        verify(bills).addThirdPartyPayment(user, request);
        assertThat(request.getAttribute("correctionModel")).isNotNull();
    }

    @Test
    void shouldRecordOnePayment_whenTheSameFormIsSentTwice() {
        paymentWithTokenFor("4242");
        addPayment();

        assertThat(addPaymentAgain()).isEqualTo(BILL);

        assertThat(request.getAttribute("correctionModel")).isNotNull();
        verify(bills, times(1)).addThirdPartyPayment(any(), any());
        assertThat(transactions.commits).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRefuseThePayment_withoutATokenForThisInvoice(boolean tokenOfAnotherInvoice) {
        if (tokenOfAnotherInvoice) {
            paymentWithTokenFor("9999");
        }

        assertThat(addPayment()).isEqualTo("common/formSubmissionRefused");

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        verifyNoInteractions(bills);
    }

    @Test
    void shouldTakeTheCorrectedForm_whenTheFirstPaymentWasRejected() {
        paymentWithTokenFor("4242");
        doThrow(new BillingValidationException("3rd party payment rejected: amount is missing")).doNothing()
                .when(bills).addThirdPartyPayment(any(), any());
        assertThatThrownBy(this::addPayment).isInstanceOf(BillingValidationException.class);
        verifyNoInteractions(correction);

        assertThat(addPaymentAgain()).isEqualTo(BILL);

        assertThat(transactions.rollbacks).isEqualTo(1);
        verify(bills, times(2)).addThirdPartyPayment(any(), any());
    }

    @Test
    void shouldConfirmThePayment_whenTheBillCannotBeShownAfterwards() {
        paymentWithTokenFor("4242");
        when(correction.assemble(any(), any())).thenThrow(new IllegalStateException("read unavailable"));

        assertThat(addPayment()).isEqualTo("billing/CA/ON/billingCorrectionSaved");

        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(request.getAttribute("correctionBillingNo")).isEqualTo(4242);
        assertThat(addPaymentAgain()).isEqualTo("billing/CA/ON/billingCorrectionSaved");
        verify(bills, times(1)).addThirdPartyPayment(any(), any());
    }
}

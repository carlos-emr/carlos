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

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnThirdPartyPaymentDetailsViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnThirdPartyPaymentsViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingPaymentDeletionService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingPaymentDeletionService.DeletedPayment;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingPaymentDeletionService.PaymentNotFoundException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingPaymentSaveService;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyPaymentDetailsViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyPaymentsViewModel;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The payments window of a third-party invoice, one payment, a new payment and the removal of one. */
@Tag("unit")
@Tag("billing")
class BillingOnPaymentsControllerUnitTest extends CarlosUnitTestBase {

    private static final String WINDOW = "/billing/CA/ON/billingON3rdPayments";
    private static final String RECORDED = "{\"ret\":0}";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final BillingOnThirdPartyPaymentsViewModelAssembler payments =
            mock(BillingOnThirdPartyPaymentsViewModelAssembler.class);
    private final BillingOnThirdPartyPaymentDetailsViewModelAssembler details =
            mock(BillingOnThirdPartyPaymentDetailsViewModelAssembler.class);
    private final BillingPaymentSaveService recording = mock(BillingPaymentSaveService.class);
    private final BillingPaymentDeletionService deletion = mock(BillingPaymentDeletionService.class);
    private final BillingOnSaveControllerUnitTest.RecordingTransactionManager transactions =
            new BillingOnSaveControllerUnitTest.RecordingTransactionManager();
    private final BillingOnPaymentsController controller =
            new BillingOnPaymentsController(payments, details, recording, deletion, transactions);
    private final PageServletFixture pages =
            PageServletFixture.with(rights, BillingOnPaymentsController.class, () -> controller);

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), any())).thenReturn(true);
        when(payments.assemble(42)).thenReturn(Optional.of(new BillingOnThirdPartyPaymentsViewModel(
                "2026-04-29", 42, List.of(), List.of(), List.of(), "$50.00", "$20.00", false)));
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @Test
    void shouldOpenTheWindow_withATokenForOnePaymentOfThisInvoice() throws Exception {
        MockHttpServletRequest request = request("GET", WINDOW, "billingNo", "42");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/ON/billingON3rdPayments.jsp");

        String token = (String) request.getAttribute("formSubmissionToken");
        assertThat(FormSubmissionGuard.attempt(request.getSession(), token, FormSubmissionGuard.Scope.BILLING_ON_PAYMENT,
                "42", 0).verdict()).isEqualTo(FormSubmissionGuard.Verdict.PROCEED);
    }

    @Test
    void shouldShowOnePayment_ofItsInvoice() throws Exception {
        var amounts = new BillingOnThirdPartyPaymentDetailsViewModel.Amounts("10.00", "0.00", "0.00", "0.00");
        var payment = new BillingOnThirdPartyPaymentDetailsViewModel("2026-04-29", "CASH", amounts, List.of());
        when(details.assemble(7)).thenReturn(Optional.of(payment));
        MockHttpServletRequest request = request("GET", WINDOW + "View", "billPaymentId", "7");

        assertThat(pages.send(request).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/billing/CA/ON/billingON3rdViewPayment.jsp");
        assertThat(request.getAttribute("payment")).isEqualTo(payment);
    }

    @ParameterizedTest
    @CsvSource({"'', billingNo", "View, billPaymentId"})
    void shouldAnswerNotFound_whenTheInvoiceOrPaymentDoesNotExist(String operation, String number) throws Exception {
        assertThat(pages.send(request("GET", WINDOW + operation, number, "999999")).getStatus()).isEqualTo(404);
        assertThat(pages.send(request("GET", WINDOW + operation, number, "one")).getStatus()).isEqualTo(400);
        assertThat(pages.send(request("GET", WINDOW + operation)).getStatus()).isEqualTo(400);
    }

    @ParameterizedTest
    @CsvSource({"GET, ''", "GET, View", "POST, Save", "POST, Delete"})
    void shouldRefuseTheUser_whoMayNotWriteBills(String method, String operation) throws Exception {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), any())).thenReturn(false);
        MockHttpServletRequest request = request(method, WINDOW + operation,
                "billingNo", "42", "billPaymentId", "7", "id", "7");

        assertThat(pages.send(request).getStatus()).isEqualTo(403);

        verifyNoInteractions(payments, details, recording, deletion);
    }

    @Test
    void shouldRecordTheRowsInTheirOrder_whenTheWindowIsSaved() throws Exception {
        MockHttpServletRequest request = request("POST", WINDOW + "Save",
                "billingNo", "42", "paymentDate", "2026-04-29", "paymentType", "007", "status", "S");
        request.addParameter("itemId", "12", "11");
        request.addParameter("sel", "payment", "refund");
        request.addParameter("payment", "10.00", "");
        request.addParameter("discount", "", "1.00");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getContentAsString()).isEqualTo(RECORDED);
        assertThat(response.getContentType()).startsWith("application/json");
        verify(recording).save(new ThirdPartyPaymentForm(42, "2026-04-29", 7, "S", List.of(12, 11),
                List.of("payment", "refund"), List.of("10.00", ""), List.of("", "1.00"), null), "999998");
    }

    @Test
    void shouldRecordThePaymentOnce_whenTheSameWindowIsSavedTwice() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String token = windowFor("42", session);

        assertThat(save(token, session)).isEqualTo(RECORDED);
        assertThat(save(token, session)).as("the repeat ends like the first save").isEqualTo(RECORDED);

        verify(recording, times(1)).save(any(), any());
        assertThat(transactions.commits).isEqualTo(1);
    }

    @Test
    void shouldRecordEverySave_whenTheWindowSendsNoToken() throws Exception {
        MockHttpSession session = new MockHttpSession();

        assertThat(save(null, session)).isEqualTo(RECORDED);
        assertThat(save(null, session)).isEqualTo(RECORDED);

        verify(recording, times(2)).save(any(), any());
    }

    @Test
    void shouldRecordNothing_whenTheWindowWasOpenedForAnotherInvoice() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String reason = LocaleUtils.getMessage(Locale.FRENCH, "global.formSubmission.stale");

        assertThat(save(windowFor("9999", session), session)).contains("\"ret\":1").contains(reason);

        verifyNoInteractions(recording);
    }

    @Test
    void shouldRecordTheCorrectedPayment_afterARefusal() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String token = windowFor("42", session);
        doThrow(new BillingValidationException("FAKE reason")).doNothing().when(recording).save(any(), any());

        assertThat(save(token, session)).isEqualTo("{\"ret\":1,\"reason\":\"FAKE reason\"}");
        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(save(token, session)).isEqualTo(RECORDED);
        assertThat(transactions.commits).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"77, 77", "0, ", ", "})
    void shouldAuditTheRemovalAndShowTheRest_whenAPaymentIsDeleted(Integer patient, String audited) throws Exception {
        when(deletion.deletePayment(9)).thenReturn(new DeletedPayment(42, patient));

        assertThat(pages.send(request("POST", WINDOW + "Delete", "id", "9", "billingNo", "42")).getRedirectedUrl())
                .isEqualTo("/carlos" + WINDOW + "?billingNo=42");

        logActionMock.verify(() -> LogAction.addLogSynchronous(any(LoggedInInfo.class), eq(LogConst.DELETE),
                eq(LogConst.CON_BILLING), eq("42"), eq(audited), eq("paymentId=9")));
    }

    @Test
    void shouldShowTheReasonAboveNothingDeleted_whenTheServiceRefuses() throws Exception {
        when(deletion.deletePayment(9)).thenThrow(new BillingValidationException("FAKE reason"));
        MockHttpServletRequest request = request("POST", WINDOW + "Delete", "id", "9", "billingNo", "42");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/ON/billingON3rdPayments.jsp");

        assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of("FAKE reason"));
        assertThat(request.getAttribute("formSubmissionToken")).isNotNull();
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldShowTheRestWithoutAudit_whenThePaymentIsGoneAlready() throws Exception {
        when(deletion.deletePayment(9)).thenThrow(new PaymentNotFoundException(9));

        assertThat(pages.send(request("POST", WINDOW + "Delete", "id", "9", "billingNo", "42")).getRedirectedUrl())
                .isEqualTo("/carlos" + WINDOW + "?billingNo=42");

        logActionMock.verifyNoInteractions();
    }

    private MockHttpServletRequest request(String method, String address, String... namesAndValues) {
        MockHttpServletRequest request = pages.signedIn(method, address);
        for (int i = 0; i < namesAndValues.length; i += 2) {
            request.addParameter(namesAndValues[i], namesAndValues[i + 1]);
        }
        return request;
    }

    private static String windowFor(String billingNo, MockHttpSession session) {
        return FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.BILLING_ON_PAYMENT, billingNo);
    }

    private String save(String token, MockHttpSession session) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();
        controller.save(new ThirdPartyPaymentForm(42, "2026-04-29", 1, null, List.of(11), List.of("payment"),
                List.of("10.00"), List.of("0.00"), token), mock(LoggedInInfo.class), Locale.FRENCH, request, response);
        return response.getContentAsString();
    }
}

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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.PrivatePaymentController.PaymentViewModel;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcPrivatePaymentService;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcPrivatePaymentService.Outcome;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;

/**
 * "Receive Payment" of a private bill (#4551): only a complete form records a payment, and each window records it once.
 *
 * @since 2026-10-15
 */
@DisplayName("BC Receive Payment")
@Tag("unit")
@Tag("billing")
@Tag("security")
class PrivatePaymentControllerUnitTest {

    private static final String OPEN = "/billing/CA/BC/viewReceivePaymentAction";
    private static final String RECEIVE = "/billing/CA/BC/receivePaymentAction";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final BcPrivatePaymentService payments = mock(BcPrivatePaymentService.class);
    private final Commits commits = new Commits();
    private final ClinicSettings settings = new ClinicSettings().set("billregion", "BC");
    private final PageServletFixture pages = PageServletFixture.with(rights, PrivatePaymentController.class,
            () -> new PrivatePaymentController(payments));
    private final MockHttpSession session = new MockHttpSession();
    private Outcome outcome = Outcome.RECORDED;
    private RuntimeException failure;
    private MockHttpServletRequest request;

    /** Stores nothing, but tells a form whether its payment was committed, as the real transactions do. */
    private static final class Commits extends AbstractPlatformTransactionManager {
        private boolean outcomeLost;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            // Nothing is stored in this test.
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            if (outcomeLost) {
                throw new TransactionSystemException("FAKE connection lost during commit");
            }
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            // Nothing is stored in this test.
        }
    }

    @BeforeEach
    void allow() {
        when(rights.hasPrivilege(any(), eq("_billing"), any(), isNull())).thenReturn(true);
        List<BillingPaymentType> methods = List.of(method(1, "CASH"), method(3, "CHEQUE"));
        when(payments.paymentMethods()).thenReturn(methods);
        when(payments.receive(anyInt(), anyInt(), anyDouble(), any(), any())).thenAnswer(call ->
                new TransactionTemplate(commits).execute(status -> {
                    if (outcome == Outcome.RECORDED) call.getArgument(4, Runnable.class).run();
                    if (failure != null) throw failure;
                    return outcome;
                }));
    }

    @AfterEach
    void close() {
        pages.close();
        settings.close();
    }

    private static BillingPaymentType method(int id, String name) {
        BillingPaymentType method = new BillingPaymentType();
        method.setId(id);
        method.setPaymentType(name);
        return method;
    }

    /** Opens the window for line 77 of bill 55 and returns the mark of its form. */
    private String open() throws Exception {
        send("GET", OPEN, Map.of("lineNo", "77", "billNo", "55"));
        return (String) request.getAttribute("formSubmissionToken");
    }

    private static Map<String, String> payment(String token) {
        return new HashMap<>(Map.of("carlosFormSubmission", token, "billingmasterNo", "77", "billNo", "55",
                "amountReceived", "25.50", "paymentMethod", "3"));
    }

    private static Map<String, String> payment(String token, String name, String value) {
        Map<String, String> payment = payment(token);
        payment.put(name, value);
        return payment;
    }

    private MockHttpServletResponse send(String method, String address, Map<String, String> values) throws Exception {
        request = pages.signedIn(method, address);
        request.setSession(session(request));
        values.forEach(request::setParameter);
        return pages.send(request);
    }

    /** Every request of a test comes from the same signed in user. */
    private MockHttpSession session(MockHttpServletRequest signedIn) {
        MockHttpSession own = (MockHttpSession) signedIn.getSession();
        for (String name : java.util.Collections.list(own.getAttributeNames())) {
            if (session.getAttribute(name) == null) session.setAttribute(name, own.getAttribute(name));
        }
        return session;
    }

    private void verifyPayments(int times, double amount) {
        verify(payments, org.mockito.Mockito.times(times)).receive(eq(55), eq(77), eq(amount), eq("3"), any());
    }

    private void verifyNoPayment() {
        verify(payments, never()).receive(anyInt(), anyInt(), anyDouble(), any(), any());
    }

    private PaymentViewModel shown(MockHttpServletResponse answer) {
        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/receivePayment.jsp");
        return (PaymentViewModel) request.getAttribute("receivePaymentForm");
    }

    private void assertReceived(MockHttpServletResponse answer, String amount) {
        assertThat(shown(answer)).isEqualTo(new PaymentViewModel("55", "77", amount));
        assertThat(request.getAttribute("actionErrors")).asInstanceOf(
                org.assertj.core.api.InstanceOfAssertFactories.LIST).isNullOrEmpty();
    }

    private void assertAskedAgain(MockHttpServletResponse answer, String token, String problem) {
        assertThat(shown(answer).received()).isNull();
        assertThat((List<?>) request.getAttribute("actionErrors")).hasToString("[" + problem + "]");
        assertThat(request.getAttribute("formSubmissionToken")).as("the same form can be sent again").isEqualTo(token);
        assertThat((List<?>) request.getAttribute("paymentMethodList")).hasSize(2);
    }

    @Test
    void shouldAskForAPayment_whenTheWindowIsOpened() throws Exception {
        MockHttpServletResponse answer = send("GET", OPEN, Map.of("lineNo", "77", "billNo", "55"));

        assertThat(shown(answer)).isEqualTo(new PaymentViewModel("55", "77", null));
        assertThat((String) request.getAttribute("formSubmissionToken")).isNotBlank();
        assertThat((List<?>) request.getAttribute("paymentMethodList")).extracting("paymentType")
                .containsExactly("CASH", "CHEQUE");
    }

    @Test
    void shouldRecordThePayment_whenTheFormIsComplete() throws Exception {
        MockHttpServletResponse answer = send("POST", RECEIVE, payment(open()));

        assertReceived(answer, "$25.50");
        verifyPayments(1, 25.50);
    }

    @Test
    void shouldRecordOnePaymentForEachWindow_whenTheAnswerIsReloadedAndAnotherInstalmentFollows() throws Exception {
        String first = open();
        send("POST", RECEIVE, payment(first));
        assertReceived(send("POST", RECEIVE, payment(first)), "$25.50");
        verifyPayments(1, 25.50);

        send("POST", RECEIVE, payment(open()));
        verifyPayments(2, 25.50);
    }

    @ParameterizedTest(name = "{0}={1}")
    @CsvSource({"amountReceived,26", "paymentMethod,1", "amountReceived,''", "paymentMethod,bad", "isRefund,false"})
    void shouldShowWhatWasStored_whenAUsedFormIsSentWithOtherValues(String name, String value) throws Exception {
        String token = open();
        send("POST", RECEIVE, payment(token, "isRefund", "true"));

        assertReceived(send("POST", RECEIVE, payment(token, name, value)), "-$25.50");
        verifyPayments(1, -25.50);
    }

    @Test
    void shouldRefuseAnotherLine_whenTheFormWasOpenedForThisOne() throws Exception {
        String token = open();

        MockHttpServletResponse answer = send("POST", RECEIVE, payment(token, "billingmasterNo", "78"));

        assertThat(answer.getStatus()).isEqualTo(409);
        assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/formSubmissionRefused.jsp");
        verifyNoPayment();
    }

    @Test
    void shouldAskToOpenTheWindowAgain_whenTheFormHasNoMark() throws Exception {
        Map<String, String> unmarked = payment("");
        unmarked.remove(FormSubmissionGuard.PARAMETER);

        assertThat(send("POST", RECEIVE, unmarked).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/common/formSubmissionRefused.jsp");
        verifyNoPayment();
    }

    @Test
    void shouldAcceptTheCorrectedForm_whenTheFirstOneWasRefused() throws Exception {
        String token = open();
        assertAskedAgain(send("POST", RECEIVE, payment(token, "amountReceived", "")), token,
                "Enter an amount such as 25.00 and choose a payment method.");

        assertReceived(send("POST", RECEIVE, payment(token)), "$25.50");
        verifyPayments(1, 25.50);
    }

    @Test
    void shouldAcceptTheFormAgain_whenThePaymentWasRolledBack() throws Exception {
        String token = open();
        failure = new IllegalStateException("FAKE settlement failure");
        assertThat(send("POST", RECEIVE, payment(token)).getStatus()).isEqualTo(500);

        failure = null;
        assertReceived(send("POST", RECEIVE, payment(token)), "$25.50");
        verifyPayments(2, 25.50);
    }

    /** The payment may be stored, so sending the form again must not store another one. */
    @Test
    void shouldNotRepeatThePayment_whenNobodyKnowsWhetherItWasCommitted() throws Exception {
        String token = open();
        commits.outcomeLost = true;
        assertThat(send("POST", RECEIVE, payment(token)).getStatus()).isEqualTo(500);

        commits.outcomeLost = false;
        assertThat(send("POST", RECEIVE, payment(token)).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/common/formSubmissionRefused.jsp");
        assertThat(request.getAttribute("formSubmissionMessageKey")).isEqualTo("global.formSubmission.unconfirmed");
        verifyPayments(1, 25.50);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"BILL_DELETED,'That bill was deleted, so no payment can be received for it.'",
            "NOT_PRIVATE,Payments are received here for private bills only.",
            "NOT_FOUND,That billing line was not found.",
            "LINE_OF_ANOTHER_BILL,That billing line does not belong to the invoice."})
    void shouldSayWhyNothingWasStored_andAcceptTheFormAgain(Outcome refusal, String problem) throws Exception {
        String token = open();
        outcome = refusal;
        assertAskedAgain(send("POST", RECEIVE, payment(token)), token, problem);

        outcome = Outcome.RECORDED;
        assertReceived(send("POST", RECEIVE, payment(token)), "$25.50");
    }

    @ParameterizedTest(name = "amount \"{0}\"")
    @ValueSource(strings = {"", " ", "abc", "-5", "1e3", "12.345", "1234567", "12345", "25 "})
    void shouldStoreNothing_whenTheAmountIsNotMoney(String amount) throws Exception {
        String token = open();

        assertAskedAgain(send("POST", RECEIVE, payment(token, "amountReceived", amount)), token,
                "Enter an amount such as 25.00 and choose a payment method.");
        verifyNoPayment();
    }

    @ParameterizedTest(name = "{0}, refund {1}")
    @CsvSource({"0,false", "0.00,false", "0,true", "9999.99,true"})
    void shouldStoreNothing_whenTheAmountIsOutsideTheLimits(String amount, String refund) throws Exception {
        String token = open();
        Map<String, String> payment = payment(token, "amountReceived", amount);
        payment.put("isRefund", refund);

        assertAskedAgain(send("POST", RECEIVE, payment), token,
                "Enter a payment between 0.01 and 9999.99 (a refund up to 999.99).");
        verifyNoPayment();
    }

    @Test
    void shouldRecordTheLargestPayment_thatTheHistoryHolds() throws Exception {
        assertReceived(send("POST", RECEIVE, payment(open(), "amountReceived", "9999.99")), "$9,999.99");
        verifyPayments(1, 9999.99);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2", "99"})
    void shouldStoreNothing_whenTheMethodIsNotOffered(String method) throws Exception {
        String token = open();

        assertAskedAgain(send("POST", RECEIVE, payment(token, "paymentMethod", method)), token,
                "Choose one of the listed payment methods.");
        verifyNoPayment();
    }

    @ParameterizedTest(name = "line {0}, bill {1}, method {2}")
    @CsvSource({",55,3", "77,x,3", "77,55,", "7 OR 1=1,55,3"})
    void shouldStoreNothing_whenANumberIsMissingOrUnreadable(String line, String bill, String method) throws Exception {
        String token = FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.BILLING_BC_PAYMENT, bill + ":" + line);
        Map<String, String> payment = new HashMap<>();
        payment.put("carlosFormSubmission", token);
        payment.put("billingmasterNo", line);
        payment.put("billNo", bill);
        payment.put("paymentMethod", method);
        payment.put("amountReceived", "5");
        payment.values().removeIf(java.util.Objects::isNull);

        assertAskedAgain(send("POST", RECEIVE, payment), token,
                "Enter an amount such as 25.00 and choose a payment method.");
        verifyNoPayment();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT"})
    void shouldAnswer405_whenThePaymentIsNotPosted(String method) throws Exception {
        MockHttpServletResponse answer = send(method, RECEIVE, payment(open()));

        assertThat(answer.getStatus()).isEqualTo(405);
        assertThat(answer.getHeader("Allow")).isEqualTo("POST");
        verifyNoPayment();
    }

    @Test
    void shouldAnswer403_whenTheUserMayOnlyRead() throws Exception {
        String token = open();
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(false);

        assertThat(send("POST", RECEIVE, payment(token)).getStatus()).isEqualTo(403);
        verifyNoPayment();
    }

    @Test
    void shouldAnswer403_whenTheUserMayOnlyReadAndFormIsInvalid() throws Exception {
        String token = open();
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(false);
        Map<String, String> invalid = payment(token, "amountReceived", "");
        invalid.put("paymentMethod", "bad");

        assertThat(send("POST", RECEIVE, invalid).getStatus()).isEqualTo(403);
        // open() called paymentMethods() once; receive() must return 403 before calling it.
        verify(payments, org.mockito.Mockito.times(1)).paymentMethods();
        verifyNoPayment();
    }

    @Test
    void shouldRecordSmallestPayment_whenAmountIsOneCent() throws Exception {
        assertReceived(send("POST", RECEIVE, payment(open(), "amountReceived", "0.01")), "$0.01");
        verifyPayments(1, 0.01);
    }

    @ParameterizedTest(name = "refund {0}")
    @CsvSource(delimiter = '|', value = {"0.01|-0.01|-$0.01", "999.99|-999.99|-$999.99", "1000|-1000.0|-$1,000.00"})
    void shouldRecordRefund_whenAmountFitsHistoryWidth(String entered, double expected, String formatted)
            throws Exception {
        Map<String, String> refund = payment(open(), "amountReceived", entered);
        refund.put("isRefund", "true");

        assertReceived(send("POST", RECEIVE, refund), formatted);
        verifyPayments(1, expected);
    }

    @Test
    void shouldStoreNothing_whenRefundExceedsHistoryWidth() throws Exception {
        String token = open();
        Map<String, String> refund = payment(token, "amountReceived", "1000.01");
        refund.put("isRefund", "true");

        assertAskedAgain(send("POST", RECEIVE, refund), token,
                "Enter a payment between 0.01 and 9999.99 (a refund up to 999.99).");
        verifyNoPayment();
    }

    @Test
    void shouldReportIncompleteFormBeforeCheckingMethods_whenAmountIsInvalidAndMethodIsUnknown() throws Exception {
        String token = open();
        Map<String, String> values = payment(token, "amountReceived", "abc");
        values.put("paymentMethod", "99");

        assertAskedAgain(send("POST", RECEIVE, values), token,
                "Enter an amount such as 25.00 and choose a payment method.");
        verifyNoPayment();
    }

    @Test
    void shouldReportAmountLimitsBeforeCheckingMethods_whenAmountIsZeroAndMethodIsUnknown() throws Exception {
        String token = open();
        Map<String, String> values = payment(token, "amountReceived", "0");
        values.put("paymentMethod", "99");

        assertAskedAgain(send("POST", RECEIVE, values), token,
                "Enter a payment between 0.01 and 9999.99 (a refund up to 999.99).");
        verifyNoPayment();
    }

    @ParameterizedTest(name = "{0}=1234567890")
    @ValueSource(strings = {"billNo", "billingmasterNo", "paymentMethod"})
    void shouldStoreNothing_whenIdentifierExceedsNineDigits(String fieldName) throws Exception {
        Map<String, String> values = payment("", fieldName, "1234567890");
        String token = FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.BILLING_BC_PAYMENT,
                values.get("billNo") + ":" + values.get("billingmasterNo"));
        values.put(FormSubmissionGuard.PARAMETER, token);

        assertAskedAgain(send("POST", RECEIVE, values), token,
                "Enter an amount such as 25.00 and choose a payment method.");
        verifyNoPayment();
    }

    @ParameterizedTest(name = "{0} with trailing newline")
    @ValueSource(strings = {"amountReceived", "paymentMethod"})
    void shouldStoreNothing_whenAmountOrMethodHasTrailingNewline(String fieldName) throws Exception {
        String token = open();
        String validValue = "amountReceived".equals(fieldName) ? "25.00" : "3";

        assertAskedAgain(send("POST", RECEIVE, payment(token, fieldName, validValue + "\n")), token,
                "Enter an amount such as 25.00 and choose a payment method.");
        verifyNoPayment();
    }
}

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

import java.util.List;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcPrivatePaymentService;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcPrivatePaymentService.Outcome;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

/**
 * BC Receive Payment (#4551): the form must reach receivePayment.jsp through the
 * {@code receivePaymentForm} request attribute, and a payment is recorded only by a
 * well-formed POST, in one transaction, and never on a deleted bill.
 *
 * @since 2026-10-15
 */
@DisplayName("ReceivePaymentController / ViewReceivePaymentController (BC Receive Payment)")
@Tag("unit")
@Tag("billing")
@Tag("security")
class ReceivePaymentControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private BillingPaymentTypeDao mockPaymentTypeDao;
    @Mock private BillingDao mockBillingDao;
    @Mock private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private final RecordingTransactionManager transactions = new RecordingTransactionManager();
    /** The form of the controller that was made last. */
    private ReceivePaymentForm form;

    /** Records the payment instead of reaching the database, and answers as the test sets. */
    private static final class RecordingPayments extends BcPrivatePaymentService {
        int savedInvoice;
        String savedMaster;
        double savedAmount;
        String savedType;
        int saves;
        Outcome outcome = Outcome.RECORDED;
        RuntimeException failure;

        RecordingPayments() {
            super(null, null);
        }

        @Override
        public Outcome receive(int invoiceNo, int lineNo, double amount, String paymentType) {
            saves++;
            savedInvoice = invoiceNo;
            savedMaster = String.valueOf(lineNo);
            savedAmount = amount;
            savedType = paymentType;
            if (failure != null) {
                throw failure;
            }
            return outcome;
        }
    }

    /** The action with its own recording payment service, in the given transactions. */
    private static class RecordingAction extends ReceivePaymentController {
        final RecordingPayments payments;

        RecordingAction(RecordingTransactionManager transactions) {
            this(new RecordingPayments(), transactions);
        }

        private RecordingAction(RecordingPayments payments, RecordingTransactionManager transactions) {
            super(payments, transactions, registered(BillingDao.class));
            this.payments = payments;
        }
    }

    /**
     * Begins, commits and rolls back nothing, but runs Spring's transaction synchronization as a
     * real transaction manager does, so the submission claim learns whether the payment committed.
     */
    private static final class RecordingTransactionManager extends AbstractPlatformTransactionManager {
        private int commits;
        private int rollbacks;
        /** A commit whose outcome is unknown, as when the connection drops during it. */
        private boolean commitOutcomeLost;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            if (commitOutcomeLost) {
                throw new TransactionSystemException("FAKE connection lost during commit");
            }
            commits++;
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            rollbacks++;
        }
    }

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(BillingPaymentTypeDao.class, mockPaymentTypeDao);
        registerMock(BillingDao.class, mockBillingDao);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), any(), isNull()))
                .thenReturn(true);
        givenBill(77, 55, "Pri");
        request.setParameter(FormSubmissionGuard.PARAMETER, FormSubmissionGuard.issue(request.getSession(),
                FormSubmissionGuard.Scope.BILLING_BC_PAYMENT, "55:77"));
        when(mockPaymentTypeDao.findAll()).thenReturn(List.of(
                paymentType(1, "CASH"), paymentType(2, "ELECTRONIC"), paymentType(3, "CHEQUE"),
                paymentType(4, "ELECTRONIC")));
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    private void givenBill(int line, int invoice, String type) {
        givenBill(line, invoice, type, "O", "O");
    }

    private void givenBill(int line, int invoice, String type, String lineStatus, String invoiceStatus) {
        Billingmaster master = new Billingmaster();
        master.setBillingmasterNo(line);
        master.setBillingNo(invoice);
        master.setBillingstatus(lineStatus);
        Billing bill = new Billing();
        bill.setBillingtype(type);
        bill.setStatus(invoiceStatus);
        when(mockBillingDao.findByBillingMasterNo(line)).thenReturn(List.<Object[]>of(new Object[]{master, bill}));
    }

    private static BillingPaymentType paymentType(int id, String name) {
        BillingPaymentType type = new BillingPaymentType();
        type.setId(id);
        type.setPaymentType(name);
        return type;
    }

    private RecordingAction postAction(String master, String bill, String amount, String method) {
        request.setMethod("POST");
        RecordingAction action = new RecordingAction(transactions);
        form = new ReceivePaymentForm();
        form.setBillingmasterNo(master);
        form.setBillNo(bill);
        form.setAmountReceived(amount);
        form.setPaymentMethod(method);
        return action;
    }

    @Test
    @DisplayName("should publish the form with the bill numbers and manual payment methods on the view route")
    void shouldPublishFormAttribute_whenViewRouteOpens() throws Exception {
        request.setMethod("GET");
        request.setParameter("lineNo", "77");
        request.setParameter("billNo", "55");

        ViewReceivePaymentController action = newController(ViewReceivePaymentController.class);
        ReceivePaymentForm actionForm = new ReceivePaymentForm();
        String result = PageRequests.call(action, "execute", request, response, actionForm);

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute("receivePaymentForm")).isSameAs(actionForm);
        assertThat(actionForm.getBillingmasterNo()).isEqualTo("77");
        assertThat(actionForm.getBillNo()).isEqualTo("55");
        // Both ELECTRONIC rows go, including the one that follows another removed row.
        assertThat((List<?>) request.getAttribute("paymentMethodList")).extracting("paymentType")
                .containsExactly("CASH", "CHEQUE");
    }

    @Test
    @DisplayName("should record the payment and mark it received when a valid POST arrives")
    void shouldRecordPayment_whenValidPost() throws Exception {
        RecordingAction action = postAction("77", "55", "25.50", "3");

        String result = PageRequests.call(action, "execute", request, response, form);

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(action.payments.saves).isEqualTo(1);
        assertThat(action.payments.savedMaster).isEqualTo("77");
        assertThat(action.payments.savedAmount).isEqualTo(25.50);
        assertThat(action.payments.savedType).isEqualTo("3");
        assertThat(form.isPaymentReceived()).isTrue();
        assertThat(request.getAttribute("receivePaymentForm")).isSameAs(form);
    }

    private void openPaymentForm() {
        request.setMethod("GET");
        request.setParameter("lineNo", "77");
        request.setParameter("billNo", "55");
        newController(ViewReceivePaymentController.class).execute(request, new ReceivePaymentForm());
        String token = (String) request.getAttribute("formSubmissionToken");
        assertThat(token).isNotBlank();
        request.setParameter(FormSubmissionGuard.PARAMETER, token);
    }

    @Test
    void shouldRecordOnePaymentPerForm_whenConfirmationReloadsAndAnotherInstalmentFollows() throws Exception {
        openPaymentForm();
        RecordingAction first = postAction("77", "55", "25.50", "3");
        ReceivePaymentForm firstForm = form;
        assertThat(first.execute(request, response, firstForm, PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);
        assertThat(first.payments.saves).isOne();
        RecordingAction reload = postAction("77", "55", "25.50", "3");
        ReceivePaymentForm reloadForm = form;
        assertThat(reload.execute(request, response, reloadForm, PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);
        assertThat(reload.payments.saves).isZero();
        assertThat(reloadForm.isPaymentReceived()).isTrue();
        assertThat(reloadForm.getAmountReceived()).isEqualTo(firstForm.getAmountReceived());

        openPaymentForm();
        RecordingAction instalment = postAction("77", "55", "25.50", "3");
        ReceivePaymentForm instalmentForm = form;
        assertThat(instalment.execute(request, response, instalmentForm, PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);
        assertThat(instalment.payments.saves).isOne();
    }

    @Test
    void shouldReturnOriginalReceipt_whenUsedFormReplaysWithChangedOrInvalidFields() throws Exception {
        RecordingAction original = postAction("77", "55", "25.50", "3");
        ReceivePaymentForm originalForm = form;
        originalForm.setIsRefund("true");
        original.execute(request, response, originalForm, PageRequests.messages());
        when(mockBillingDao.findByBillingMasterNo(77)).thenThrow(new IllegalStateException("must not validate again"));
        for (List<String> sent : List.of(List.of("26", "3"), List.of("25.50", "1"), List.of("", "3"),
                List.of("25.50", "bad"))) {
            RecordingAction replay = postAction("77", "55", sent.getFirst(), sent.getLast());
            ReceivePaymentForm replayForm = form;
            PageMessages messages = PageRequests.messages();
            assertThat(replay.execute(request, response, replayForm, messages)).isEqualTo(PageSupport.SUCCESS);
            assertThat(replay.payments.saves).isZero();
            assertThat(replayForm.isPaymentReceived()).isTrue();
            assertThat(replayForm.getAmountReceived()).isEqualTo("-25.5");
            assertThat(replayForm.getPaymentMethod()).isEqualTo("3");
            assertThat(replayForm.getIsRefund()).isEqualTo("true");
            assertThat(!messages.errors().isEmpty()).isFalse();
        }
    }

    @Test
    void shouldRefuseAnotherLine_whenFormWasAlreadyUsed() throws Exception {
        postAction("77", "55", "25.50", "3").execute(request, response, form, PageRequests.messages());
        givenBill(78, 55, "Pri");
        RecordingAction changed = postAction("78", "55", "25.50", "3");
        ReceivePaymentForm changedForm = form;
        assertThat(changed.execute(request, response, changedForm, PageRequests.messages())).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(changed.payments.saves).isZero();
        assertThat(changedForm.isPaymentReceived()).isFalse();
    }

    @Test
    void shouldAcceptCorrectionOnSameForm_whenValidationFailed() throws Exception {
        String token = request.getParameter(FormSubmissionGuard.PARAMETER);
        RecordingAction invalid = postAction("77", "55", "", "3");
        ReceivePaymentForm invalidForm = form;
        invalid.execute(request, response, invalidForm, PageRequests.messages());
        assertThat(invalid.payments.saves).isZero();
        assertThat(request.getAttribute("formSubmissionToken")).isEqualTo(token);
        RecordingAction valid = postAction("77", "55", "25.50", "3");
        ReceivePaymentForm validForm = form;
        valid.execute(request, response, validForm, PageRequests.messages());
        assertThat(valid.payments.saves).isOne();
    }

    @Test
    void shouldRequireReopeningPaymentWindow_whenSubmissionIsMissing() throws Exception {
        request.removeParameter(FormSubmissionGuard.PARAMETER);
        RecordingAction action = postAction("77", "55", "25.50", "3");
        assertThat(action.execute(request, response, form, PageRequests.messages())).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);
        assertThat(action.payments.saves).isZero();
    }

    @Test
    void shouldAllowTheRetry_whenTheSettlementFailsAndThePaymentRollsBack() throws Exception {
        RecordingAction first = postAction("77", "55", "25.50", "3");
        ReceivePaymentForm firstForm = form;
        first.payments.failure = new IllegalStateException("FAKE settlement failure");
        assertThatThrownBy(() -> first.execute(request, response, firstForm, PageRequests.messages())).isInstanceOf(IllegalStateException.class);
        assertThat(first.payments.saves).isOne();
        // The history row rolled back with the settle, so the same form may be sent again.
        assertThat(transactions.rollbacks).isOne();
        assertThat(transactions.commits).isZero();

        RecordingAction retry = postAction("77", "55", "25.50", "3");
        ReceivePaymentForm retryForm = form;
        assertThat(retry.execute(request, response, retryForm, PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);
        assertThat(retry.payments.saves).isOne();
        assertThat(retryForm.isPaymentReceived()).isTrue();
        assertThat(transactions.commits).isOne();
    }

    @Test
    void shouldNotRepeatThePayment_whenTheCommitOutcomeIsUnknown() throws Exception {
        transactions.commitOutcomeLost = true;
        RecordingAction first = postAction("77", "55", "25.50", "3");
        ReceivePaymentForm firstForm = form;
        assertThatThrownBy(() -> first.execute(request, response, firstForm, PageRequests.messages())).isInstanceOf(TransactionSystemException.class);
        assertThat(first.payments.saves).isOne();

        // The payment may have committed, so a repeat of the form must not write it again.
        transactions.commitOutcomeLost = false;
        RecordingAction retry = postAction("77", "55", "25.50", "3");
        ReceivePaymentForm retryForm = form;
        assertThat(retry.execute(request, response, retryForm, PageRequests.messages())).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);
        assertThat(request.getAttribute("formSubmissionMessageKey")).isEqualTo("global.formSubmission.unconfirmed");
        assertThat(retry.payments.saves).isZero();
    }

    @ParameterizedTest(name = "line {0}, invoice {1}")
    @org.junit.jupiter.params.provider.CsvSource({"D,O", "O,D", "D,D", "'D ',O"})
    void shouldRefuseThePayment_whenTheBillWasDeleted(String lineStatus, String invoiceStatus) throws Exception {
        String token = request.getParameter(FormSubmissionGuard.PARAMETER);
        givenBill(77, 55, "Pri", lineStatus, invoiceStatus);
        RecordingAction action = postAction("77", "55", "25.50", "3");
        PageMessages messages = PageRequests.messages();

        assertThat(action.execute(request, response, form, messages)).isEqualTo(PageSupport.SUCCESS);

        assertThat(action.payments.saves).isZero();
        assertThat(form.isPaymentReceived()).isFalse();
        assertThat(messages.errors()).containsExactly("That bill was deleted, so no payment can be received for it.");
        assertThat(request.getAttribute("formSubmissionToken")).isEqualTo(token);
        assertThat(transactions.commits + transactions.rollbacks).isZero();
    }

    @Test
    void shouldRefuseThePaymentAndWriteNothing_whenTheBillIsDeletedWhileWaitingForItsLocks() throws Exception {
        String token = request.getParameter(FormSubmissionGuard.PARAMETER);
        RecordingAction action = postAction("77", "55", "25.50", "3");
        ReceivePaymentForm actionForm = form;
        PageMessages messages = PageRequests.messages();
        action.payments.outcome = Outcome.BILL_DELETED;

        assertThat(action.execute(request, response, actionForm, messages)).isEqualTo(PageSupport.SUCCESS);

        assertThat(action.payments.saves).isOne();
        assertThat(action.payments.savedInvoice).isEqualTo(55);
        assertThat(actionForm.isPaymentReceived()).isFalse();
        assertThat(messages.errors()).containsExactly("That bill was deleted, so no payment can be received for it.");
        assertThat(transactions.rollbacks).isOne();
        assertThat(transactions.commits).isZero();
        // Nothing was written, so the form is offered again rather than marked saved.
        assertThat(request.getAttribute("formSubmissionToken")).isEqualTo(token);
        RecordingAction again = postAction("77", "55", "25.50", "3");
        ReceivePaymentForm againForm = form;
        assertThat(again.execute(request, response, againForm, PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);
        assertThat(again.payments.saves).isOne();
    }

    @Test
    void shouldRefuseThePaymentAndWriteNothing_whenTheBillStopsBeingPrivateWhileWaitingForItsLocks() throws Exception {
        String token = request.getParameter(FormSubmissionGuard.PARAMETER);
        RecordingAction action = postAction("77", "55", "25.50", "3");
        PageMessages messages = PageRequests.messages();
        action.payments.outcome = Outcome.NOT_PRIVATE;

        assertThat(action.execute(request, response, form, messages)).isEqualTo(PageSupport.SUCCESS);

        assertThat(action.payments.saves).isOne();
        assertThat(form.isPaymentReceived()).isFalse();
        assertThat(messages.errors()).containsExactly("Payments are received here for private bills only.");
        assertThat(transactions.rollbacks).isOne();
        assertThat(transactions.commits).isZero();
        assertThat(request.getAttribute("formSubmissionToken")).isEqualTo(token);
    }

    @Test
    void shouldRefuseThePayment_whenTheLineLeavesTheInvoiceWhileWaitingForItsLocks() throws Exception {
        RecordingAction action = postAction("77", "55", "25.50", "3");
        PageMessages messages = PageRequests.messages();
        action.payments.outcome = Outcome.NOT_FOUND;

        assertThat(action.execute(request, response, form, messages)).isEqualTo(PageSupport.SUCCESS);

        assertThat(form.isPaymentReceived()).isFalse();
        assertThat(messages.errors()).containsExactly("That billing line was not found.");
        assertThat(transactions.rollbacks).isOne();
    }

    @Test
    @DisplayName("should record a negative amount when the refund flag is set")
    void shouldRecordNegativeAmount_whenRefund() throws Exception {
        RecordingAction action = postAction("77", "55", "10", "1");
        form.setIsRefund("true");

        action.execute(request, response, form, PageRequests.messages());

        assertThat(action.payments.savedAmount).isEqualTo(-10.0);
        assertThat(form.getAmountReceived()).isEqualTo("-10.0");
    }

    @ParameterizedTest(name = "amount \"{0}\"")
    @ValueSource(strings = {"", " ", "abc", "-5", "1e3", "12.345", "1234567", "12345", "25 ", "0", "0.00"})
    @DisplayName("should re-render the form and save nothing when the amount is not a plain money value")
    void shouldNotSave_whenAmountMalformed(String amount) throws Exception {
        RecordingAction action = postAction("77", "55", amount, "3");
        PageMessages messages = PageRequests.messages();

        String result = action.execute(request, response, form, messages);

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(action.payments.saves).isZero();
        assertThat(form.isPaymentReceived()).isFalse();
        assertThat(!messages.errors().isEmpty()).isTrue();
        assertThat((List<?>) request.getAttribute("paymentMethodList")).isNotEmpty();
    }

    @Test
    @DisplayName("should save nothing when the invoice does not own the billing line")
    void shouldNotSave_whenInvoiceDoesNotOwnLine() throws Exception {
        request.setParameter(FormSubmissionGuard.PARAMETER, FormSubmissionGuard.issue(request.getSession(),
                FormSubmissionGuard.Scope.BILLING_BC_PAYMENT, "56:77"));
        RecordingAction action = postAction("77", "56", "10", "3");
        PageMessages messages = PageRequests.messages();

        action.execute(request, response, form, messages);

        assertThat(action.payments.saves).isZero();
        assertThat(!messages.errors().isEmpty()).isTrue();
    }

    @Test
    @DisplayName("should save nothing when the billing line does not exist")
    void shouldNotSave_whenLineMissing() throws Exception {
        request.setParameter(FormSubmissionGuard.PARAMETER, FormSubmissionGuard.issue(request.getSession(),
                FormSubmissionGuard.Scope.BILLING_BC_PAYMENT, "55:78"));
        RecordingAction action = postAction("78", "55", "10", "3");
        PageMessages messages = PageRequests.messages();

        action.execute(request, response, form, messages);

        assertThat(action.payments.saves).isZero();
        assertThat(form.isPaymentReceived()).isFalse();
        assertThat(!messages.errors().isEmpty()).isTrue();
    }

    @Test
    @DisplayName("should save nothing when the bill is not a private bill")
    void shouldNotSave_whenBillIsNotPrivate() throws Exception {
        givenBill(77, 55, "MSP");
        RecordingAction action = postAction("77", "55", "10", "3");
        PageMessages messages = PageRequests.messages();

        action.execute(request, response, form, messages);

        assertThat(action.payments.saves).isZero();
        assertThat(!messages.errors().isEmpty()).isTrue();
    }

    @Test
    @DisplayName("should save nothing when the method is one the form does not offer")
    void shouldNotSave_whenMethodNotOffered() throws Exception {
        // 2 is ELECTRONIC, 99 does not exist.
        for (String method : List.of("2", "99")) {
            RecordingAction action = postAction("77", "55", "10", method);
            action.execute(request, response, form, PageRequests.messages());
            assertThat(action.payments.saves).isZero();
        }
    }

    @Test
    @DisplayName("should save nothing when a refund would overflow the history amount column")
    void shouldNotSave_whenRefundOverflowsColumn() throws Exception {
        RecordingAction action = postAction("77", "55", "9999.99", "3");
        form.setIsRefund("true");

        action.execute(request, response, form, PageRequests.messages());

        assertThat(action.payments.saves).isZero();
    }

    @Test
    @DisplayName("should record the largest payment the column holds")
    void shouldRecordPayment_whenAmountIsColumnMaximum() throws Exception {
        RecordingAction action = postAction("77", "55", "9999.99", "3");

        action.execute(request, response, form, PageRequests.messages());

        assertThat(action.payments.saves).isEqualTo(1);
        assertThat(action.payments.savedAmount).isEqualTo(9999.99);
    }

    @Test
    @DisplayName("should keep the form showing when a forged paymentReceived accompanies a bad amount")
    void shouldNotShowConfirmation_whenPaymentReceivedForged() throws Exception {
        RecordingAction action = postAction("77", "55", "abc", "3");
        form.setPaymentReceived(true);

        action.execute(request, response, form, PageRequests.messages());

        assertThat(action.payments.saves).isZero();
        assertThat(form.isPaymentReceived()).isFalse();
    }

    @Test
    @DisplayName("should save nothing when the bill line, invoice or method is missing or not numeric")
    void shouldNotSave_whenIdentifiersMalformed() throws Exception {
        for (RecordingAction action : List.of(
                postAction(null, "55", "5", "3"),
                postAction("77", "x", "5", "3"),
                postAction("77", "55", "5", null),
                postAction("7 OR 1=1", "55", "5", "3"))) {
            action.execute(request, response, new ReceivePaymentForm(), PageRequests.messages());
            assertThat(action.payments.saves).isZero();
        }
    }

    @ParameterizedTest(name = "{0} is refused")
    @ValueSource(strings = {"GET", "HEAD", "PUT", "post"})
    @DisplayName("should answer 405 and save nothing for any method other than POST")
    void shouldRefuse_whenMethodIsNotPost(String method) throws Exception {
        RecordingAction action = postAction("77", "55", "25", "3");
        request.setMethod(method);

        DeclaredMethods.refuse(action, "execute", request, response);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        assertThat(action.payments.saves).isZero();
    }

    @Test
    @DisplayName("should throw SecurityException when the user lacks _billing write")
    void shouldThrowSecurityException_whenNotPrivileged() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(false);
        RecordingAction action = postAction("77", "55", "25", "3");

        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", mockSecurityInfoManager, request))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_billing)");
        assertThat(action.payments.saves).isZero();
    }
}

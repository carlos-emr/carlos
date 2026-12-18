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
package io.github.carlos_emr.carlos.integration.patientportal.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnInvoiceTotalsService;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import io.github.carlos_emr.carlos.commn.model.PortalPaymentRequest;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalException;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalPaymentRequestDto;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalPaymentRequestRequest;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalService;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalService.PaymentWithdrawalReceipt;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalService.ReplacedRequest;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalStaffContext;
import io.github.carlos_emr.carlos.integration.patientportal.PortalJobAssertionSigner;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.invocation.Invocation;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A payment saved in CARLOS changes an invoice's balance while a portal request still asks for the
 * old amount (#6430 review F2; Ben, 14 Dec 2026: withdraw and resend). CARLOS itself, with the
 * settlement job key, withdraws the old request and asks for the new balance, through the real
 * {@link PortalPaymentRequestService} and the real totals over actual payment-row values, with an
 * in-memory table and a scripted portal. Synthetic invoices only; no patient data.
 */
@Tag("unit")
@Tag("patient-portal")
class PortalPaymentRequestReplaceScenarioUnitTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T15:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate DUE = LocalDate.parse("2026-12-20");
    private static final int INVOICE = 55;
    private static final int PATIENT = 123;
    private static final String SYSTEM = "-1";
    private static final PatientPortalStaffContext STAFF = new PatientPortalStaffContext("999998", "FAKE Provider",
            Set.of(PatientPortalStaffContext.PERMISSION_PAYMENT_MANAGE));

    // A spy only so a test can read the order of its row locks among the invoice's; it behaves as the table.
    private final PortalPaymentRequestScenarioUnitTest.MemoryDao dao = spy(new PortalPaymentRequestScenarioUnitTest.MemoryDao());
    private final BillingONCHeader1Dao headers = mock(BillingONCHeader1Dao.class);
    private final BillingONPaymentDao payments = mock(BillingONPaymentDao.class);
    private final BillingONExtDao extensions = mock(BillingONExtDao.class);
    private final PatientPortalService portal = mock(PatientPortalService.class);
    private final BillingONCHeader1 invoice = new BillingONCHeader1();
    private final List<BillingONPayment> ledger = new ArrayList<>();
    private final PortalJobAssertionSigner settlementKey = mock(PortalJobAssertionSigner.class);
    private Optional<PortalJobAssertionSigner> key = Optional.of(settlementKey);
    private Duration portalLifetime = Duration.ofDays(90);
    private PortalPaymentRequestService service;

    @BeforeEach
    void setUp() {
        invoice.setDemographicNo(PATIENT);
        invoice.setTotal(new BigDecimal("100.00"));
        invoice.setPayProgram("PAT");
        invoice.setStatus("P");
        when(headers.find(INVOICE)).thenReturn(invoice);
        when(headers.find((Object) Integer.valueOf(INVOICE))).thenReturn(invoice);
        when(headers.findForUpdate(INVOICE)).thenReturn(invoice);
        when(payments.find3rdPartyPaymentsByBillingNoWithExtItems(INVOICE)).thenAnswer(call -> List.copyOf(ledger));
        when(extensions.getAccountVal(INVOICE, BillingONExtDao.KEY_GST)).thenReturn(BigDecimal.ZERO);
        service = serviceAt(CLOCK);
        when(portal.createPaymentRequest(eq(PATIENT), any(), same(STAFF))).thenAnswer(call -> confirmed(call.getArgument(1)));
    }

    /** The service over the same table, invoice and portal, as it runs at another time. */
    private PortalPaymentRequestService serviceAt(Clock clock) {
        return new PortalPaymentRequestService(dao, headers, new BillingOnInvoiceTotalsService(headers, payments),
                extensions, new TransactionTemplate(mock(PlatformTransactionManager.class)), () -> portal, clock,
                () -> key);
    }

    private PatientPortalPaymentRequestDto.Creation confirmed(PatientPortalPaymentRequestRequest wire) {
        return new PatientPortalPaymentRequestDto.Creation(new PatientPortalPaymentRequestDto(100L + dao.rows.size(),
                PATIENT, wire.invoiceRef(), wire.category(), "clinic_instructions", "CAD", wire.amountCents(),
                wire.taxCents(), wire.dueOn(), "sent", "FAKE staff", CLOCK.instant(), CLOCK.instant().plus(portalLifetime), null, null,
                null, null), true);
    }

    private void payment(String paid) {
        BillingONPayment row = new BillingONPayment();
        row.setTotal_payment(new BigDecimal(paid));
        row.setTotal_discount(BigDecimal.ZERO);
        row.setTotal_credit(BigDecimal.ZERO);
        row.setTotal_refund(BigDecimal.ZERO);
        ledger.add(row);
    }

    private PortalPaymentRequest sendRequest() {
        return service.send(STAFF, "999998", PATIENT, INVOICE, "uninsured_service", DUE).request();
    }

    /** What every payment path calls after its commit; the report runs inline here. */
    private void paymentSaved() {
        new PortalPaymentSettlementService(service, () -> true, Runnable::run).afterPaymentSaved(INVOICE);
    }

    /** One pass of the always-on retry, reading the key as it does in production. */
    private void retryPass() {
        new PortalPaymentRetryJob(service, () -> true, () -> false, () -> false).runOnce();
    }

    private void portalWithdrawsAny() {
        when(portal.withdrawPaymentOperation(eq(PATIENT), any(), any(), any(), same(settlementKey)))
                .thenAnswer(call -> new PaymentWithdrawalReceipt(
                        call.getArgument(3) == null ? 1L : call.<Long>getArgument(3), false));
    }

    private void portalCreatesAsJob() {
        when(portal.createPaymentRequestAsJob(eq(PATIENT), any(), any(), same(settlementKey)))
                .thenAnswer(call -> confirmed(call.getArgument(1)));
    }

    private static PatientPortalException portalDown() {
        return PatientPortalException.ofTransportFailure("/payment", new java.io.IOException());
    }

    /** Newest first, as the staff list shows them. */
    private List<PortalPaymentRequest> rows() {
        return dao.findByBillingNo(INVOICE);
    }

    @Test
    void shouldWithdrawTheOldRequestAndAskForTheNewBalance_afterAPartPayment() {
        PortalPaymentRequest old = sendRequest();
        assertThat(old.getAmountCents()).isEqualTo(10000);
        portalWithdrawsAny();
        portalCreatesAsJob();
        payment("60.00");

        paymentSaved();

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.REPLACED);
        assertThat(rows()).hasSize(2);
        PortalPaymentRequest replacement = rows().getFirst();
        assertThat(replacement.getStatus()).isEqualTo(PortalPaymentRequest.OPEN);
        assertThat(replacement.getAmountCents()).isEqualTo(4000);
        assertThat(replacement.getCategory()).isEqualTo(old.getCategory());
        assertThat(replacement.getDueOn()).isEqualTo(DUE);
        assertThat(replacement.getCreatedBy()).isEqualTo(SYSTEM);
        assertThat(replacement.getOperationId()).isNotEqualTo(old.getOperationId());
        assertThat(replacement.getInvoiceRef()).isNotEqualTo(old.getInvoiceRef());
        InOrder order = inOrder(portal);
        order.verify(portal).withdrawPaymentOperation(PATIENT, old.getOperationId(), old.getInvoiceRef(),
                old.getPortalRequestId(), settlementKey);
        // The create names the request the job just withdrew: the only create the portal takes from it.
        order.verify(portal).createPaymentRequestAsJob(eq(PATIENT), any(),
                eq(new ReplacedRequest(old.getOperationId(), old.getInvoiceRef(), old.getPortalRequestId())),
                same(settlementKey));
        // Never as the person who saved the payment.
        verify(portal, never()).withdrawPaymentRequest(anyInt(), anyLong(), any());
    }

    @Test
    void shouldWithdrawWithoutReportingPaid_whenBillToChangedAndTheBalanceCleared() {
        PortalPaymentRequest old = sendRequest();
        assertThat(old.getLastUpdateUser()).isEqualTo("999998");
        BillingONExt billTo = new BillingONExt();
        billTo.setValue("FAKE insurer");
        when(extensions.getBillTo(invoice)).thenReturn(billTo);
        portalWithdrawsAny();
        payment("100.00");

        paymentSaved();

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.REPLACED);
        assertThat(old.getLastUpdateUser()).isEqualTo(SYSTEM);
        assertThat(rows()).containsExactly(old);
        verify(portal).withdrawPaymentOperation(PATIENT, old.getOperationId(), old.getInvoiceRef(),
                old.getPortalRequestId(), settlementKey);
        verify(portal, never()).reportPaidOperation(anyInt(), any(), any(), any(), any());
    }

    @Test
    void shouldRecheckTheBalance_whenAnotherPaymentArrivesAfterSelectingAPendingReplacement() {
        sendRequest();
        portalWithdrawsAny();
        portalCreatesAsJob();
        payment("60.00");
        org.mockito.Mockito.doAnswer(call -> {
            // The row has already been selected. A second payment arrived before the send.
            payment("20.00");
            return call.callRealMethod();
        }).when(dao).findForUpdate(2L);

        paymentSaved();

        assertThat(rows().getFirst().getStatus()).isEqualTo(PortalPaymentRequest.PENDING);
        verify(portal, never()).createPaymentRequestAsJob(anyInt(), any(), any(), any());
    }

    @Test
    void shouldSkipTheSend_whenTheSelectedPendingRowWasClosedBeforeDispatch() {
        sendRequest();
        portalWithdrawsAny();
        portalCreatesAsJob();
        payment("60.00");
        org.mockito.Mockito.doAnswer(call -> {
            PortalPaymentRequest row = (PortalPaymentRequest) call.callRealMethod();
            row.setStatus(PortalPaymentRequest.WITHDRAWN);
            return row;
        }).when(dao).findForUpdate(2L);

        paymentSaved();

        assertThat(rows().getFirst().getStatus()).isEqualTo(PortalPaymentRequest.WITHDRAWN);
        verify(portal, never()).createPaymentRequestAsJob(anyInt(), any(), any(), any());
    }

    @Test
    void shouldUseTheConfirmedPortalLifetime_whenItEndsBeforeTheDueDate() {
        portalLifetime = Duration.ofDays(2);
        PortalPaymentRequest old = sendRequest();
        PortalPaymentRequestService later = serviceAt(Clock.offset(CLOCK, Duration.ofDays(2)));
        payment("60.00");

        later.reconcileUnsettled(0, 100, true, settlementKey);

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.EXPIRED);
        verify(portal, never()).withdrawPaymentOperation(anyInt(), any(), any(), any(), any());
        assertThat(later.send(STAFF, "999998", PATIENT, INVOICE, "uninsured_service", DUE)
                .request().getAmountCents()).isEqualTo(4000);
    }

    @Test
    void shouldSettleNotReplace_whenUnderACentIsLeft() {
        // The portal's minimum is one cent and the ledger works in cents: 0.004 left is paid in full.
        PortalPaymentRequest old = sendRequest();
        portalWithdrawsAny();
        portalCreatesAsJob();
        payment("99.996");

        paymentSaved();

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.PAID);
        verify(portal, never()).withdrawPaymentOperation(anyInt(), any(), any(), any(), any());
        verify(portal, never()).createPaymentRequestAsJob(anyInt(), any(), any(), any());
    }

    @Test
    void shouldOnlyWithdraw_whenTheNewBalanceIsOutsideWhatThePortalTakes() {
        invoice.setTotal(new BigDecimal("99999.00"));
        PortalPaymentRequest old = sendRequest();
        assertThat(old.getAmountCents()).isEqualTo(9_999_900);
        portalWithdrawsAny();
        portalCreatesAsJob();
        // A credit raises the balance to 100,004.00: over the most the portal asks for.
        BillingONPayment credit = new BillingONPayment();
        credit.setTotal_payment(BigDecimal.ZERO);
        credit.setTotal_discount(BigDecimal.ZERO);
        credit.setTotal_credit(new BigDecimal("5.00"));
        credit.setTotal_refund(BigDecimal.ZERO);
        ledger.add(credit);

        paymentSaved();

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.REPLACED);
        assertThat(rows()).containsExactly(old);
        verify(portal, never()).createPaymentRequestAsJob(anyInt(), any(), any(), any());
        // The staff page reads this reason beside the replaced row and says why nothing followed.
        assertThat(service.sendRefusal(PATIENT, INVOICE))
                .contains(PortalPaymentRequestException.Reason.AMOUNT_OUT_OF_RANGE);
    }

    @Test
    void shouldFinishTheWithdrawBeforeAnyNewSend_whenThePortalWasDownAtSave() {
        PortalPaymentRequest old = sendRequest();
        when(portal.withdrawPaymentOperation(eq(PATIENT), any(), any(), any(), same(settlementKey)))
                .thenThrow(portalDown())
                .thenReturn(new PaymentWithdrawalReceipt(old.getPortalRequestId(), false));
        portalCreatesAsJob();
        payment("60.00");

        paymentSaved();

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.REPLACING);
        assertThat(rows()).containsExactly(old);
        verify(portal, never()).createPaymentRequestAsJob(anyInt(), any(), any(), any());
        // Staff cannot race the replacement with a send of their own meanwhile.
        assertThatThrownBy(this::sendRequest).isInstanceOfSatisfying(PortalPaymentRequestException.class,
                refused -> assertThat(refused.reason()).isEqualTo(PortalPaymentRequestException.Reason.REPLACEMENT_PENDING));
        // And the staff screen says so instead of offering a Send that can only be refused.
        assertThat(service.sendRefusal(PATIENT, INVOICE)).contains(PortalPaymentRequestException.Reason.REPLACEMENT_PENDING);

        retryPass();
        assertThat(service.sendRefusal(PATIENT, INVOICE)).as("replaced: the new request is open").isNotEqualTo(
                java.util.Optional.of(PortalPaymentRequestException.Reason.REPLACEMENT_PENDING));

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.REPLACED);
        assertThat(rows().getFirst().getStatus()).isEqualTo(PortalPaymentRequest.OPEN);
        assertThat(rows().getFirst().getAmountCents()).isEqualTo(4000);
        InOrder order = inOrder(portal);
        order.verify(portal, times(2)).withdrawPaymentOperation(eq(PATIENT), eq(old.getOperationId()), any(), any(),
                same(settlementKey));
        order.verify(portal).createPaymentRequestAsJob(eq(PATIENT), any(), any(), same(settlementKey));
    }

    @Test
    void shouldWithdrawNotExpire_whenAReplacingRequestPassesItsDueDateBeforeTheRetry() {
        PortalPaymentRequest old = sendRequest();
        when(portal.withdrawPaymentOperation(eq(PATIENT), any(), any(), any(), same(settlementKey)))
                .thenThrow(portalDown())
                .thenReturn(new PaymentWithdrawalReceipt(old.getPortalRequestId(), false));
        portalCreatesAsJob();
        payment("60.00");
        paymentSaved();
        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.REPLACING);

        // The portal stays down past the old request's due date. Expired here, it would stay open at
        // the portal asking for the old amount: it is still CARLOS's to withdraw.
        PortalPaymentRequestService later = serviceAt(Clock.fixed(Instant.parse("2026-12-21T15:00:00Z"), ZoneOffset.UTC));
        assertThatThrownBy(() -> later.send(STAFF, "999998", PATIENT, INVOICE, "uninsured_service",
                LocalDate.parse("2027-01-20"))).isInstanceOfSatisfying(PortalPaymentRequestException.class,
                        refused -> assertThat(refused.reason()).isEqualTo(PortalPaymentRequestException.Reason.REPLACEMENT_PENDING));
        assertThat(old.getStatus()).as("a staff send leaves it replacing").isEqualTo(PortalPaymentRequest.REPLACING);
        assertThat(rows()).containsExactly(old);

        // The retry, with expiry on, withdraws it at the portal instead of closing it only here.
        new PortalPaymentRetryJob(later, () -> true, () -> true, () -> false).runOnce();

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.REPLACED);
        verify(portal, times(2)).withdrawPaymentOperation(eq(PATIENT), eq(old.getOperationId()), any(), any(),
                same(settlementKey));
        // Its due date passed, so no request for the new balance follows: staff choose a new date.
        assertThat(rows()).containsExactly(old);
        verify(portal, never()).createPaymentRequestAsJob(anyInt(), any(), any(), any());
    }

    @Test
    void shouldLockTheInvoiceBeforeTheRequest_whenRecordingTheWithdraw() {
        PortalPaymentRequest old = sendRequest();
        portalWithdrawsAny();
        portalCreatesAsJob();
        payment("60.00");

        paymentSaved();

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.REPLACED);
        // Once the portal confirmed the withdraw, the invoice is locked before the request, the order
        // send() and the payment save take them in, so two of them never each hold one lock and wait
        // for the other. Read from every call to the invoice table and the request table, in order.
        List<Invocation> calls = Stream.of(portal, headers, dao)
                .flatMap(mock -> mockingDetails(mock).getInvocations().stream())
                .sorted(Comparator.comparingInt(Invocation::getSequenceNumber))
                .toList();
        int withdrawn = calls.stream().map(call -> call.getMethod().getName()).toList()
                .indexOf("withdrawPaymentOperation");
        assertThat(withdrawn).isNotNegative();
        List<String> locks = calls.subList(withdrawn + 1, calls.size()).stream()
                .filter(call -> call.getMethod().getName().equals("findForUpdate")
                        || call.getMock() == headers && call.getMethod().getName().equals("find"))
                .map(call -> (call.getMock() == headers ? "invoice " : "request ") + call.getMethod().getName()
                        + " " + call.getArgument(0))
                .limit(2)
                .toList();
        assertThat(locks).containsExactly("invoice findForUpdate " + INVOICE, "request findForUpdate " + old.getId());
    }

    @Test
    void shouldSendTheReplacementOnTheRetry_whenItsFirstSendFailed() {
        PortalPaymentRequest old = sendRequest();
        portalWithdrawsAny();
        when(portal.createPaymentRequestAsJob(eq(PATIENT), any(), any(), same(settlementKey)))
                .thenThrow(portalDown())
                .thenAnswer(call -> confirmed(call.getArgument(1)));
        payment("60.00");

        paymentSaved();

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.REPLACED);
        PortalPaymentRequest replacement = rows().getFirst();
        assertThat(replacement.getStatus()).isEqualTo(PortalPaymentRequest.PENDING);
        assertThat(replacement.getCreatedBy()).isEqualTo(SYSTEM);

        retryPass();

        assertThat(replacement.getStatus()).isEqualTo(PortalPaymentRequest.OPEN);
        assertThat(rows()).hasSize(2);
        ArgumentCaptor<PatientPortalPaymentRequestRequest> sent = ArgumentCaptor.forClass(PatientPortalPaymentRequestRequest.class);
        verify(portal, times(2)).createPaymentRequestAsJob(eq(PATIENT), sent.capture(),
                eq(new ReplacedRequest(old.getOperationId(), old.getInvoiceRef(), old.getPortalRequestId())),
                same(settlementKey));
        // The same operation both times: the portal answers the retry with the same request.
        assertThat(sent.getAllValues()).extracting(PatientPortalPaymentRequestRequest::operationId)
                .containsOnly(replacement.getOperationId());
    }

    @Test
    void shouldKeepThePaymentAndSendNoReplacement_whenThePortalAlreadyHasItPaid() {
        PortalPaymentRequest old = sendRequest();
        when(portal.withdrawPaymentOperation(eq(PATIENT), any(), any(), any(), same(settlementKey)))
                .thenReturn(new PaymentWithdrawalReceipt(old.getPortalRequestId(), true));
        portalCreatesAsJob();
        payment("60.00");

        paymentSaved();

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.PAID);
        assertThat(old.isPortalSynced()).isTrue();
        assertThat(rows()).containsExactly(old);
        verify(portal, never()).createPaymentRequestAsJob(anyInt(), any(), any(), any());
    }

    @Test
    void shouldLeaveOneOpenRequest_whenASecondSaveReplacesWhileTheFirstWaitsForThePortal() {
        PortalPaymentRequest old = sendRequest();
        portalCreatesAsJob();
        AtomicBoolean nested = new AtomicBoolean();
        when(portal.withdrawPaymentOperation(eq(PATIENT), any(), any(), any(), same(settlementKey))).thenAnswer(call -> {
            // A second payment save (or the retry) runs the whole replace while this withdraw's
            // answer is still on its way back.
            if (nested.compareAndSet(false, true)) {
                service.replaceChangedRequests(settlementKey, INVOICE);
            }
            return new PaymentWithdrawalReceipt(old.getPortalRequestId(), false);
        });
        payment("60.00");

        paymentSaved();

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.REPLACED);
        assertThat(rows()).hasSize(2);
        assertThat(rows().stream().filter(row -> PortalPaymentRequest.OPEN.equals(row.getStatus())
                || PortalPaymentRequest.PENDING.equals(row.getStatus()))).hasSize(1);
        ArgumentCaptor<PatientPortalPaymentRequestRequest> sent = ArgumentCaptor.forClass(PatientPortalPaymentRequestRequest.class);
        verify(portal, org.mockito.Mockito.atLeastOnce()).createPaymentRequestAsJob(eq(PATIENT), sent.capture(),
                any(), same(settlementKey));
        assertThat(sent.getAllValues()).extracting(PatientPortalPaymentRequestRequest::operationId)
                .containsOnly(rows().getFirst().getOperationId());
    }

    @Test
    void shouldKeepTheRequestPaidAndSendNothing_whenTheRestIsPaidWhileItIsBeingWithdrawn() {
        PortalPaymentRequest old = sendRequest();
        portalCreatesAsJob();
        when(portal.withdrawPaymentOperation(eq(PATIENT), any(), any(), any(), same(settlementKey))).thenAnswer(call -> {
            // The patient pays the rest at the same moment: that save clears the balance and closes
            // the request as paid before this withdraw's answer is recorded.
            payment("40.00");
            service.settleLocally(INVOICE);
            return new PaymentWithdrawalReceipt(old.getPortalRequestId(), false);
        });
        payment("60.00");

        paymentSaved();

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.PAID);
        assertThat(rows()).containsExactly(old);
        verify(portal, never()).createPaymentRequestAsJob(anyInt(), any(), any(), any());
    }

    @Test
    void shouldReplace_whenTheRetryFindsAChangedBalanceWhoseAfterSaveStepWasLost() {
        PortalPaymentRequest old = sendRequest();
        portalWithdrawsAny();
        portalCreatesAsJob();
        payment("60.00");

        retryPass();

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.REPLACED);
        assertThat(rows().getFirst().getStatus()).isEqualTo(PortalPaymentRequest.OPEN);
        assertThat(rows().getFirst().getAmountCents()).isEqualTo(4000);
    }

    @Test
    void shouldFlagTheStaleAmountAndRecover_whenTheSettlementKeyReturns() {
        PortalPaymentRequest old = sendRequest();
        key = Optional.empty();
        payment("60.00");

        paymentSaved();
        retryPass();

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.WITHDRAW_NEEDED);
        verify(portal, never()).withdrawPaymentOperation(anyInt(), any(), any(), any(), any());
        verify(portal, never()).createPaymentRequestAsJob(anyInt(), any(), any(), any());
        key = Optional.of(settlementKey);
        portalWithdrawsAny();
        portalCreatesAsJob();
        retryPass();
        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.REPLACED);
        assertThat(rows().getFirst().getAmountCents()).isEqualTo(4000);
    }

    @Test
    void shouldLeaveTheRequestAlone_whenTheBalanceDidNotChange() {
        PortalPaymentRequest old = sendRequest();

        paymentSaved();
        retryPass();

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.OPEN);
        verify(portal, never()).withdrawPaymentOperation(anyInt(), any(), any(), any(), any());
    }

    @Test
    void shouldWithdrawWithoutAskingAgain_whenThePatientNoLongerPaysTheInvoice() {
        PortalPaymentRequest old = sendRequest();
        portalWithdrawsAny();
        portalCreatesAsJob();
        payment("60.00");
        invoice.setPayProgram("HCP");

        paymentSaved();

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.REPLACED);
        assertThat(rows()).containsExactly(old);
        verify(portal, never()).createPaymentRequestAsJob(anyInt(), any(), any(), any());
    }

    @Test
    void shouldWithdrawALateCreate_whenTheFirstWithdrawalMissedIt() {
        when(portal.createPaymentRequest(eq(PATIENT), any(), same(STAFF))).thenThrow(portalDown());
        assertThatThrownBy(this::sendRequest).isInstanceOf(PatientPortalException.class);
        PortalPaymentRequest old = rows().getFirst();
        when(portal.withdrawPaymentOperation(eq(PATIENT), eq(old.getOperationId()), any(), isNull(), same(settlementKey)))
                .thenThrow(PatientPortalException.ofStatus(404, "/payment-withdrawals",
                        PatientPortalService.PAYMENT_REQUEST_NOT_FOUND_DETAIL))
                .thenReturn(new PaymentWithdrawalReceipt(42L, false));
        portalCreatesAsJob();
        payment("60.00");

        paymentSaved();
        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.REPLACING);
        assertThat(old.getWithdrawRetryUntil().toInstant()).isEqualTo(CLOCK.instant().plus(Duration.ofDays(1)));
        retryPass();

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.REPLACED);
        assertThat(old.getPortalRequestId()).isEqualTo(42L);
        assertThat(old.getWithdrawRetryUntil()).isNull();
        assertThat(rows().getFirst().getAmountCents()).isEqualTo(4000);
        verify(portal, times(2)).withdrawPaymentOperation(PATIENT, old.getOperationId(),
                old.getInvoiceRef(), null, settlementKey);
        verify(portal).createPaymentRequest(eq(PATIENT), any(), same(STAFF));
    }

    @Test
    void shouldSendNoReplacement_whenThePortalHoldsNothingForASendWhoseAnswerWasLost() {
        when(portal.createPaymentRequest(eq(PATIENT), any(), same(STAFF))).thenThrow(portalDown());
        assertThatThrownBy(this::sendRequest).isInstanceOf(PatientPortalException.class);
        PortalPaymentRequest old = rows().getFirst();
        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.PENDING);
        assertThat(old.getPortalRequestId()).isNull();
        when(portal.withdrawPaymentOperation(eq(PATIENT), eq(old.getOperationId()), any(), isNull(), same(settlementKey)))
                .thenThrow(PatientPortalException.ofStatus(404, "/payment-withdrawals",
                        PatientPortalService.PAYMENT_REQUEST_NOT_FOUND_DETAIL));
        portalCreatesAsJob();
        payment("60.00");

        paymentSaved();
        retryPass();
        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.REPLACING);
        PortalPaymentRequestService later = serviceAt(Clock.offset(CLOCK, Duration.ofDays(1)));
        later.reconcileUnsettled(0, 100, false, settlementKey);
        later.reconcileUnsettled(0, 100, false, settlementKey);

        // The portal holds no request to replace, and the job may create only a replacement (Ben,
        // 15 Dec 2026): the old send is not replayed as the job, and nothing new is sent for it.
        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.REPLACED);
        assertThat(old.getPortalRequestId()).isNull();
        assertThat(rows()).containsExactly(old);
        verify(portal, never()).createPaymentRequestAsJob(anyInt(), any(), any(), any());
        verify(portal, times(3)).withdrawPaymentOperation(anyInt(), any(), any(), any(), any());
    }

    @Test
    void shouldWithdrawWithoutIncreasingTheRequest_whenARefundRaisesTheBalance() {
        payment("60.00");
        PortalPaymentRequest old = sendRequest();
        assertThat(old.getAmountCents()).isEqualTo(4000);
        portalWithdrawsAny();
        portalCreatesAsJob();
        BillingONPayment refund = new BillingONPayment();
        refund.setTotal_refund(new BigDecimal("15.00"));
        ledger.add(refund);

        paymentSaved();

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.REPLACED);
        assertThat(rows()).containsExactly(old);
        verify(portal).withdrawPaymentOperation(PATIENT, old.getOperationId(), old.getInvoiceRef(),
                old.getPortalRequestId(), settlementKey);
        verify(portal, never()).createPaymentRequestAsJob(anyInt(), any(), any(), any());
    }

    @Test
    void shouldOnlyWithdraw_whenTheBalanceRoseAboveWhatTheOldRequestAsked() {
        PortalPaymentRequest old = sendRequest();
        assertThat(old.getAmountCents()).isEqualTo(10000);
        portalWithdrawsAny();
        portalCreatesAsJob();
        // A credit raises the balance to 105.00: more than the request asked, which the portal does
        // not take from the job. Staff send that one, as a person.
        BillingONPayment credit = new BillingONPayment();
        credit.setTotal_payment(BigDecimal.ZERO);
        credit.setTotal_discount(BigDecimal.ZERO);
        credit.setTotal_credit(new BigDecimal("5.00"));
        credit.setTotal_refund(BigDecimal.ZERO);
        ledger.add(credit);

        paymentSaved();

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.REPLACED);
        assertThat(rows()).containsExactly(old);
        verify(portal).withdrawPaymentOperation(PATIENT, old.getOperationId(), old.getInvoiceRef(),
                old.getPortalRequestId(), settlementKey);
        verify(portal, never()).createPaymentRequestAsJob(anyInt(), any(), any(), any());
    }

    @Test
    void shouldNameTheReplacementItWithdrew_whenASecondPaymentReplacesAReplacement() {
        PortalPaymentRequest old = sendRequest();
        portalWithdrawsAny();
        portalCreatesAsJob();
        payment("60.00");
        paymentSaved();
        PortalPaymentRequest first = rows().getFirst();
        assertThat(first.getStatus()).isEqualTo(PortalPaymentRequest.OPEN);

        payment("10.00");
        paymentSaved();

        PortalPaymentRequest second = rows().getFirst();
        assertThat(first.getStatus()).isEqualTo(PortalPaymentRequest.REPLACED);
        assertThat(second.getAmountCents()).isEqualTo(3000);
        assertThat(second.getStatus()).isEqualTo(PortalPaymentRequest.OPEN);
        InOrder order = inOrder(portal);
        order.verify(portal).createPaymentRequestAsJob(eq(PATIENT), any(),
                eq(new ReplacedRequest(old.getOperationId(), old.getInvoiceRef(), old.getPortalRequestId())),
                same(settlementKey));
        order.verify(portal).createPaymentRequestAsJob(eq(PATIENT), any(),
                eq(new ReplacedRequest(first.getOperationId(), first.getInvoiceRef(), first.getPortalRequestId())),
                same(settlementKey));
    }

    @Test
    void shouldCloseTheReplacementUnsent_whenThePortalRefusesTheRequestItNames() {
        PortalPaymentRequest old = sendRequest();
        portalWithdrawsAny();
        when(portal.createPaymentRequestAsJob(eq(PATIENT), any(), any(), same(settlementKey)))
                .thenThrow(PatientPortalException.ofStatus(404, "/system-payment-requests",
                        PatientPortalService.PAYMENT_REQUEST_NOT_FOUND_DETAIL));
        payment("60.00");

        paymentSaved();
        retryPass();

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.REPLACED);
        PortalPaymentRequest replacement = rows().getFirst();
        assertThat(replacement.getStatus()).isEqualTo(PortalPaymentRequest.WITHDRAWN);
        // Closed at the first refusal, not sent again on the retry.
        verify(portal, times(1)).createPaymentRequestAsJob(anyInt(), any(), any(), any());
    }

    @Test
    void shouldKeepTheReplacementPending_whenThePortalAnswersANotFoundOfAnotherKind() {
        PortalPaymentRequest old = sendRequest();
        portalWithdrawsAny();
        // An older portal with no system route answers its framework's own 404: not the portal saying
        // it refuses the request named, so the replacement waits and is sent again.
        when(portal.createPaymentRequestAsJob(eq(PATIENT), any(), any(), same(settlementKey)))
                .thenThrow(PatientPortalException.ofStatus(404, "/system-payment-requests", "Not Found"));
        payment("60.00");

        paymentSaved();
        retryPass();

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.REPLACED);
        PortalPaymentRequest replacement = rows().getFirst();
        assertThat(replacement.getStatus()).isEqualTo(PortalPaymentRequest.PENDING);
        verify(portal, times(2)).createPaymentRequestAsJob(anyInt(), any(), any(), any());
    }

    @Test
    void shouldCloseTheReplacementUnsent_whenThePortalRefusesItAsNotMatchingTheRequestItNames() {
        PortalPaymentRequest old = sendRequest();
        portalWithdrawsAny();
        // A lasting refusal (more than the request it names asked, other terms, or already replaced):
        // closed at once, as for the uniform not-found, so it is not refused and audited every pass.
        when(portal.createPaymentRequestAsJob(eq(PATIENT), any(), any(), same(settlementKey)))
                .thenThrow(PatientPortalException.ofStatus(409, "/system-payment-requests",
                        PatientPortalService.PAYMENT_REQUEST_REPLACEMENT_MISMATCH_DETAIL));
        payment("60.00");

        paymentSaved();
        retryPass();
        retryPass();

        // Listed as withdrawn beside the replaced request, never as being replaced: staff may send anew.
        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.REPLACED);
        PortalPaymentRequest replacement = rows().getFirst();
        assertThat(replacement.getStatus()).isEqualTo(PortalPaymentRequest.WITHDRAWN);
        assertThat(rows()).noneMatch(row -> PortalPaymentRequest.REPLACING.equals(row.getStatus()));
        verify(portal, times(1)).createPaymentRequestAsJob(anyInt(), any(), any(), any());
    }

    @Test
    void shouldKeepTheReplacementPendingAndLogOnlyKindAndDetail_whenThePortalAnswersAnotherConflict() {
        PortalPaymentRequest old = sendRequest();
        portalWithdrawsAny();
        // Any other conflict is not the portal refusing the request named: the replacement waits and
        // is sent again, and the log line carries the allow-listed detail but nothing of the request.
        PatientPortalException conflict = PatientPortalException.ofStatus(409, "/system-payment-requests",
                PatientPortalService.PAYMENT_REQUEST_OPERATION_CONFLICT_DETAIL);
        when(portal.createPaymentRequestAsJob(eq(PATIENT), any(), any(), same(settlementKey))).thenThrow(conflict);
        payment("60.00");

        List<String> lines;
        try (LogCapture capture = LogCapture.forLogger(PortalPaymentRequestService.class)) {
            paymentSaved();
            retryPass();
            lines = capture.messages().stream().filter(line -> line.contains("was not sent yet")).toList();
        }

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.REPLACED);
        PortalPaymentRequest replacement = rows().getFirst();
        assertThat(replacement.getStatus()).isEqualTo(PortalPaymentRequest.PENDING);
        verify(portal, times(2)).createPaymentRequestAsJob(anyInt(), any(), any(), any());
        assertThat(lines).hasSize(2).allSatisfy(line -> {
            assertThat(line).endsWith("; kind=" + conflict.kind() + ", detail="
                    + PatientPortalService.PAYMENT_REQUEST_OPERATION_CONFLICT_DETAIL);
            // No amount, invoice reference, operation id or patient: the line holds no digit at all.
            assertThat(line).doesNotContainPattern("\\d")
                    .doesNotContain(replacement.getInvoiceRef(), replacement.getOperationId(),
                            old.getInvoiceRef(), old.getOperationId());
        });
    }

    @Test
    void shouldNameTheReplacedRowBeforeThePending_whenALaterReplacedRowFollowsIt() {
        PortalPaymentRequest held = replacedRow(1L, 501L);
        PortalPaymentRequest pending = new PortalPaymentRequest();
        pending.setId(3L);
        pending.setDemographicNo(PATIENT);
        // A row replaced after this pending one was made does not belong to it.
        PortalPaymentRequest later = replacedRow(5L, 505L);

        assertThat(PortalPaymentRequestService.replacedBy(List.of(held, pending, later), pending))
                .isEqualTo(new ReplacedRequest(held.getOperationId(), held.getInvoiceRef(), 501L));
    }

    @Test
    void shouldNameNoRequest_whenTheNewestReplacedRowNeverReachedThePortal() {
        PortalPaymentRequest held = replacedRow(1L, 501L);
        PortalPaymentRequest unheld = replacedRow(2L, null);
        PortalPaymentRequest pending = new PortalPaymentRequest();
        pending.setId(3L);
        pending.setDemographicNo(PATIENT);

        assertThat(PortalPaymentRequestService.replacedBy(List.of(pending, unheld, held), pending)).isNull();
        assertThat(PortalPaymentRequestService.replacedBy(List.of(pending, held), pending))
                .isEqualTo(new ReplacedRequest(held.getOperationId(), held.getInvoiceRef(), 501L));
        PortalPaymentRequest otherPatient = replacedRow(2L, 502L);
        otherPatient.setDemographicNo(PATIENT + 1);
        assertThat(PortalPaymentRequestService.replacedBy(List.of(pending, otherPatient, held), pending))
                .isEqualTo(new ReplacedRequest(held.getOperationId(), held.getInvoiceRef(), 501L));
    }

    private static PortalPaymentRequest replacedRow(long id, Long portalId) {
        PortalPaymentRequest row = new PortalPaymentRequest();
        row.setId(id);
        row.setDemographicNo(PATIENT);
        row.setStatus(PortalPaymentRequest.REPLACED);
        row.setOperationId("FAKE-op-" + id);
        row.setInvoiceRef("FAKE-ref-" + id);
        row.setPortalRequestId(portalId);
        return row;
    }
}

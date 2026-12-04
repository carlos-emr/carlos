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
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnInvoiceTotalsService;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.PortalPaymentRequest;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalException;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalPaymentRequestDto;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalPaymentRequestRequest;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalService;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalStaffContext;
import io.github.carlos_emr.carlos.integration.patientportal.PortalJobAssertionSigner;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The amount is the invoice's, the portal is called after the local row exists, a lost answer is
 * repaired by the same operation, and paying never depends on the portal.
 */
@Tag("unit")
@Tag("patient-portal")
class PortalPaymentRequestServiceUnitTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-27T15:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate DUE = LocalDate.parse("2026-12-20");
    private static final PatientPortalStaffContext STAFF = new PatientPortalStaffContext("999998", "Synthetic Provider",
            Set.of(PatientPortalStaffContext.PERMISSION_PAYMENT_MANAGE));

    private final PortalPaymentRequestDao dao = mock(PortalPaymentRequestDao.class);
    private final BillingONCHeader1Dao headers = mock(BillingONCHeader1Dao.class);
    private final BillingOnInvoiceTotalsService totals = mock(BillingOnInvoiceTotalsService.class);
    private final BillingONExtDao extensions = mock(BillingONExtDao.class);
    private final PatientPortalService portal = mock(PatientPortalService.class);
    private PortalPaymentRequestService service;

    @BeforeEach
    void setUp() {
        service = new PortalPaymentRequestService(dao, headers, totals, extensions,
                new TransactionTemplate(mock(PlatformTransactionManager.class)), () -> portal, CLOCK);
        BillingONCHeader1 header = mock(BillingONCHeader1.class);
        when(header.getDemographicNo()).thenReturn(123);
        when(header.getTotal()).thenReturn(new BigDecimal("45.00"));
        // A patient-billed, open invoice with no stored third-party Bill-To: the patient is the payer.
        when(header.getPayProgram()).thenReturn("PAT");
        when(header.getStatus()).thenReturn("P");
        when(headers.find(55)).thenReturn(header);
        when(headers.findForUpdate(55)).thenReturn(header);
        when(totals.calculateLedgerBalance(55)).thenReturn(new BigDecimal("45.00"));
        when(extensions.getAccountVal(55, BillingONExtDao.KEY_GST)).thenReturn(new BigDecimal("5.18"));
        when(dao.findUnsettledForUpdate(55)).thenReturn(List.of());
        // The database gives a new row its id when it is persisted; the row is then read back by it.
        org.mockito.Mockito.doAnswer(call -> {
            PortalPaymentRequest row = call.getArgument(0);
            row.setId(1L);
            persisted = row;
            return null;
        }).when(dao).persist(any());
        when(dao.findForUpdate(1L)).thenAnswer(call -> persisted);
        when(dao.find(1L)).thenAnswer(call -> persisted);
        // The portal confirms what CARLOS saved; tests of a lost or refused confirm override this.
        when(portal.confirmPaymentRequest(anyInt(), org.mockito.ArgumentMatchers.anyLong(), any()))
                .thenAnswer(call -> portalRequest(call.getArgument(1), "sent"));
    }

    private void unconfirmedOperation() {
        when(portal.lookupPaymentOperation(eq(123), any(), same(STAFF))).thenThrow(PatientPortalException.ofStatus(
                404, "/internal/carlos/patients/%d/payment-requests", PatientPortalService.PAYMENT_REQUEST_NOT_FOUND_DETAIL));
    }

    @Test
    void shouldRetryTheDurablePaidRow_afterDenialLostReplyAndRestart() {
        PortalPaymentRequest row = stored(PortalPaymentRequest.PAID);
        var job = mock(PortalJobAssertionSigner.class);
        when(dao.lastPaidRequestId()).thenReturn(2L);
        when(dao.paidPageAfter(0, 2, PortalPaymentRetryJob.PAGE_SIZE))
                .thenAnswer(ignored -> row.isPortalSynced() ? List.of() : List.of(row));
        when(dao.findForUpdate(row.getId())).thenReturn(row);
        when(portal.reportPaidOperation(123, "op-ref", "inv-ref", null, job))
                .thenThrow(PatientPortalException.ofStatus(403, "/payment-settlements", "permission denied"))
                .thenThrow(PatientPortalException.ofTransportFailure("/payment-settlements", new java.io.IOException()))
                .thenReturn(new PatientPortalService.PaymentSettlementReceipt(23L, true));

        new PortalPaymentRetryJob(service, () -> false, () -> false).runSafely(job);
        new PortalPaymentRetryJob(service, () -> true, () -> true).runSafely(job);
        verify(dao, never()).lastPaidRequestId();
        var first = new PortalPaymentRetryJob(service, () -> true, () -> false);
        first.runSafely(job);
        first.runSafely(job);
        assertThat(row.isPortalSynced()).isFalse();
        assertThat(row.getPortalRequestId()).isNull();
        var restarted = new PortalPaymentRetryJob(service, () -> true, () -> false);
        restarted.runSafely(job);
        restarted.runSafely(job);
        assertThat(row.isPortalSynced()).isTrue();
        assertThat(row.getPortalRequestId()).isEqualTo(23L);
        verify(portal, org.mockito.Mockito.times(3)).reportPaidOperation(123, "op-ref", "inv-ref", null, job);
    }

    @Test
    void shouldLeaveMissingOperationPending_whileReportingTheNextPaidRow() {
        PortalPaymentRequest missing = stored(PortalPaymentRequest.PAID);
        PortalPaymentRequest found = stored(PortalPaymentRequest.PAID);
        found.setId(3L);
        found.setOperationId("second-op");
        found.setPortalRequestId(19L);
        var job = mock(PortalJobAssertionSigner.class);
        when(dao.lastPaidRequestId()).thenReturn(3L);
        when(dao.paidPageAfter(0, 3, PortalPaymentRetryJob.PAGE_SIZE)).thenReturn(List.of(missing, found));
        when(dao.findForUpdate(3L)).thenReturn(found);
        when(portal.reportPaidOperation(123, "op-ref", "inv-ref", null, job))
                .thenThrow(PatientPortalException.ofStatus(404, "/payment-settlements",
                        PatientPortalService.PAYMENT_REQUEST_NOT_FOUND_DETAIL));
        when(portal.reportPaidOperation(123, "second-op", "inv-ref", 19L, job))
                .thenReturn(new PatientPortalService.PaymentSettlementReceipt(19L, true));
        new PortalPaymentRetryJob(service, () -> true, () -> false).runSafely(job);
        assertThat(missing.isPortalSynced()).isFalse();
        assertThat(found.isPortalSynced()).isTrue();
    }

    @Test
    void shouldNotCountAPayment_whenThePortalAnswersWithdrawnForTheSettlementReport() {
        // A withdrawn portal request answers 200 and changes nothing: it must not read as paid.
        PortalPaymentRequest withdrawn = stored(PortalPaymentRequest.PAID);
        var job = mock(PortalJobAssertionSigner.class);
        when(dao.findForUpdate(2L)).thenReturn(withdrawn);
        when(portal.reportPaidOperation(123, "op-ref", "inv-ref", null, job))
                .thenReturn(new PatientPortalService.PaymentSettlementReceipt(31L, false));

        boolean paidAtPortal = service.reportSettlement(withdrawn, job);

        assertThat(paidAtPortal).isFalse();
        // Terminal: the row stops retrying, and stays paid locally (the money was recorded here).
        assertThat(withdrawn.isPortalSynced()).isTrue();
        assertThat(withdrawn.getPortalRequestId()).isEqualTo(31L);
        assertThat(withdrawn.getStatus()).isEqualTo(PortalPaymentRequest.PAID);
    }

    @Test
    void shouldCountAPayment_whenThePortalAnswersPaidForTheSettlementReport() {
        PortalPaymentRequest paid = stored(PortalPaymentRequest.PAID);
        var job = mock(PortalJobAssertionSigner.class);
        when(dao.findForUpdate(2L)).thenReturn(paid);
        when(portal.reportPaidOperation(123, "op-ref", "inv-ref", null, job))
                .thenReturn(new PatientPortalService.PaymentSettlementReceipt(31L, true));

        assertThat(service.reportSettlement(paid, job)).isTrue();
        assertThat(paid.isPortalSynced()).isTrue();
    }

    /** A mocked service whose confirm pass has nothing to do, as the settlement tests assume. */
    private static void nothingToConfirm(PortalPaymentRequestService reports) {
        when(reports.confirmSaved(any(), anyLong(), anyInt()))
                .thenReturn(new PortalPaymentRequestService.ConfirmPass(0, 0, null));
    }

    @Test
    void shouldStillReportSettlements_whenTheConfirmPassFailsOutright() {
        var reports = mock(PortalPaymentRequestService.class);
        var job = mock(PortalJobAssertionSigner.class);
        var paid = stored(PortalPaymentRequest.PAID);
        when(reports.confirmSaved(any(), anyLong(), anyInt()))
                .thenThrow(new IllegalStateException("FAKE database failure for demographic 4242"));
        when(reports.lastPaidRequestId()).thenReturn(paid.getId());
        when(reports.paidPageAfter(0, paid.getId(), PortalPaymentRetryJob.PAGE_SIZE)).thenReturn(List.of(paid));
        when(reports.reportSettlement(paid, job)).thenReturn(true);

        new PortalPaymentRetryJob(reports, () -> true, () -> false).runSafely(job);

        verify(reports).confirmSaved(job, 0L, PortalPaymentRetryJob.PAGE_SIZE);
        verify(reports).reportSettlement(paid, job);
    }

    @Test
    void shouldAdvanceToOtherRows_whenTheFirstReportKeepsFailing() {
        var reports = mock(PortalPaymentRequestService.class);
        var job = mock(PortalJobAssertionSigner.class);
        nothingToConfirm(reports);
        var worker = new PortalPaymentRetryJob(reports, () -> true, () -> false);
        long end = PortalPaymentRetryJob.PAGE_SIZE;
        List<PortalPaymentRequest> initial = java.util.stream.LongStream.rangeClosed(1, end)
                .mapToObj(id -> {
                    var row = stored(PortalPaymentRequest.PAID);
                    row.setId(id);
                    return row;
                }).toList();
        when(reports.lastPaidRequestId()).thenReturn(end, end * 2);
        when(reports.paidPageAfter(0, end, PortalPaymentRetryJob.PAGE_SIZE)).thenReturn(initial);
        when(reports.paidPageAfter(1, end, PortalPaymentRetryJob.PAGE_SIZE))
                .thenReturn(initial.subList(1, initial.size()));
        when(reports.paidPageAfter(0, end * 2, PortalPaymentRetryJob.PAGE_SIZE))
                .thenReturn(List.of(initial.getFirst()));
        org.mockito.Mockito.doThrow(PatientPortalException.ofStatus(500, "/payment-settlements", "temporary"))
                .when(reports).reportSettlement(initial.getFirst(), job);
        worker.runSafely(job);
        worker.runSafely(job);
        worker.runSafely(job);
        verify(reports, org.mockito.Mockito.times(2)).reportSettlement(initial.getFirst(), job);
        verify(reports).reportSettlement(initial.get(1), job);
        verify(reports).reportSettlement(initial.getLast(), job);
        verify(reports).paidPageAfter(1, end, PortalPaymentRetryJob.PAGE_SIZE);
        verify(reports).paidPageAfter(0, end * 2, PortalPaymentRetryJob.PAGE_SIZE);
    }

    @Test
    void shouldRetryMissingRowAfterTwoFullPages_whileNewRowsArrive() {
        var reports = mock(PortalPaymentRequestService.class);
        var job = mock(PortalJobAssertionSigner.class);
        nothingToConfirm(reports);
        var worker = new PortalPaymentRetryJob(reports, () -> true, () -> false);
        int size = PortalPaymentRetryJob.PAGE_SIZE;
        var rows = java.util.stream.LongStream.rangeClosed(1, size * 3L)
                .mapToObj(id -> {
                    var row = stored(PortalPaymentRequest.PAID);
                    row.setId(id);
                    return row;
                }).toList();
        when(reports.lastPaidRequestId()).thenReturn(size * 2L, size * 3L);
        when(reports.paidPageAfter(0, size * 2L, size)).thenReturn(rows.subList(0, size));
        when(reports.paidPageAfter(size, size * 2L, size)).thenReturn(rows.subList(size, size * 2));
        var withNewArrivals = new java.util.ArrayList<PortalPaymentRequest>();
        withNewArrivals.add(rows.getFirst());
        withNewArrivals.addAll(rows.subList(size * 2, size * 3 - 1));
        when(reports.paidPageAfter(0, size * 3L, size)).thenReturn(withNewArrivals);
        org.mockito.Mockito.doThrow(PatientPortalException.ofStatus(404, "/payment-settlements",
                        PatientPortalService.PAYMENT_REQUEST_NOT_FOUND_DETAIL)).doReturn(true)
                .when(reports).reportSettlement(rows.getFirst(), job);
        worker.runSafely(job);
        worker.runSafely(job);
        worker.runSafely(job);
        verify(reports, org.mockito.Mockito.times(2)).reportSettlement(rows.getFirst(), job);
        verify(reports).reportSettlement(rows.get(size * 2 - 1), job);
        verify(reports).reportSettlement(rows.get(size * 2), job);
    }

    @Test
    void shouldAdvanceThenRetry_whenLocalAcknowledgementFails() {
        var job = mock(PortalJobAssertionSigner.class);
        var worker = new PortalPaymentRetryJob(service, () -> true, () -> false);
        var first = stored(PortalPaymentRequest.PAID);
        var second = stored(PortalPaymentRequest.PAID);
        second.setId(3L);
        second.setOperationId("second-op");
        when(dao.lastPaidRequestId()).thenReturn(3L, 2L);
        when(dao.paidPageAfter(0, 3, PortalPaymentRetryJob.PAGE_SIZE)).thenReturn(List.of(first, second));
        when(dao.paidPageAfter(2, 3, PortalPaymentRetryJob.PAGE_SIZE)).thenReturn(List.of(second));
        when(dao.paidPageAfter(0, 2, PortalPaymentRetryJob.PAGE_SIZE)).thenReturn(List.of(first));
        when(portal.reportPaidOperation(123, "op-ref", "inv-ref", null, job))
                .thenReturn(new PatientPortalService.PaymentSettlementReceipt(17L, true));
        when(portal.reportPaidOperation(123, "second-op", "inv-ref", null, job))
                .thenReturn(new PatientPortalService.PaymentSettlementReceipt(18L, true));
        when(dao.findForUpdate(2L)).thenThrow(new IllegalStateException("FAKE unavailable")).thenReturn(first);
        when(dao.findForUpdate(3L)).thenReturn(second);
        worker.runSafely(job);
        assertThat(first.isPortalSynced()).isFalse();
        worker.runSafely(job);
        assertThat(second.isPortalSynced()).isTrue();
        worker.runSafely(job);
        assertThat(first.isPortalSynced()).isTrue();
        assertThat(first.getPortalRequestId()).isEqualTo(17L);
        verify(portal, org.mockito.Mockito.times(2)).reportPaidOperation(123, "op-ref", "inv-ref", null, job);
    }

    private PortalPaymentRequest persisted;

    private PortalPaymentRequest stored(String status) {
        PortalPaymentRequest row = new PortalPaymentRequest();
        row.setId(2L);
        row.setInvoiceRef("inv-ref");
        row.setOperationId("op-ref");
        row.setBillingNo(55);
        row.setDemographicNo(123);
        row.setAmountCents(4500);
        row.setTaxCents(518);
        row.setCategory("uninsured_service");
        row.setDueOn(DUE);
        row.setStatus(status);
        return row;
    }

    private PatientPortalPaymentRequestDto.Creation confirmed(long portalId, boolean created) {
        return new PatientPortalPaymentRequestDto.Creation(portalRequest(portalId, "sent"), created);
    }

    private static PatientPortalPaymentRequestDto portalRequest(long portalId, String state) {
        return new PatientPortalPaymentRequestDto(portalId, 123, "inv-ref",
                "uninsured_service", "clinic_instructions", "CAD", 4500, 518, DUE, state, "FAKE staff",
                CLOCK.instant(), CLOCK.instant(), null, null, null, null);
    }

    @Test
    void shouldSendTheInvoicesBalanceAndGstInWholeCents_andCloseThePendingRowOnConfirmation() {
        when(portal.createPaymentRequest(eq(123), any(), same(STAFF))).thenReturn(confirmed(9, true));

        PortalPaymentRequestService.Sent sent = service.send(STAFF, "999998", 123, 55, "uninsured_service", DUE);

        ArgumentCaptor<PatientPortalPaymentRequestRequest> wire =
                ArgumentCaptor.forClass(PatientPortalPaymentRequestRequest.class);
        verify(portal).createPaymentRequest(eq(123), wire.capture(), same(STAFF));
        assertThat(wire.getValue().amountCents()).isEqualTo(4500);
        assertThat(wire.getValue().taxCents()).isEqualTo(518);
        assertThat(wire.getValue().category()).isEqualTo("uninsured_service");
        assertThat(wire.getValue().dueOn()).isEqualTo(DUE);
        assertThat(wire.getValue().invoiceRef()).isEqualTo(persisted.getInvoiceRef()).matches("[0-9a-f-]{36}");
        assertThat(wire.getValue().operationId()).isEqualTo(persisted.getOperationId()).matches("[0-9a-f-]{36}");
        assertThat(wire.getValue().invoiceRef()).isNotEqualTo(wire.getValue().operationId());
        assertThat(persisted.getStatus()).isEqualTo(PortalPaymentRequest.OPEN);
        assertThat(persisted.getPortalRequestId()).isEqualTo(9L);
        assertThat(persisted.getCreatedBy()).isEqualTo("999998");
        assertThat(sent.created()).isTrue();
    }

    @Test
    void shouldWithdrawALostCreate_bySendingTheSavedOperationOnceMoreAndWithdrawingIt() {
        // The create's answer was lost and the portal holds no copy (Michael's #6430 review, point 4):
        // Withdraw must cancel the saved operation, not send staff back to Send.
        unconfirmedOperation();
        when(portal.createPaymentRequest(eq(123), any(), same(STAFF)))
                .thenThrow(PatientPortalException.ofTransportFailure("/payment-requests", new java.io.IOException()))
                .thenReturn(confirmed(9, true));
        assertThatThrownBy(() -> service.send(STAFF, "999998", 123, 55, "uninsured_service", DUE))
                .isInstanceOf(PatientPortalException.class);
        assertThat(persisted.getStatus()).isEqualTo(PortalPaymentRequest.PENDING);

        service.withdraw(STAFF, 123, 55, 1L);

        // The same operation was sent again (the portal answers a repeat with the original, so a late
        // create cannot produce a second request) and the request it returned was withdrawn.
        verify(portal, org.mockito.Mockito.times(2)).createPaymentRequest(eq(123), any(), same(STAFF));
        verify(portal).withdrawPaymentRequest(123, 9L, STAFF);
        assertThat(persisted.getStatus()).isEqualTo(PortalPaymentRequest.WITHDRAWN);
    }

    @Test
    void shouldWithdrawALostCreate_whenThePortalAlreadyHoldsIt() {
        // The create arrived and only its acknowledgement was lost: the lookup finds it, nothing is re-sent.
        when(portal.createPaymentRequest(eq(123), any(), same(STAFF)))
                .thenThrow(PatientPortalException.ofTransportFailure("/payment-requests", new java.io.IOException()));
        assertThatThrownBy(() -> service.send(STAFF, "999998", 123, 55, "uninsured_service", DUE))
                .isInstanceOf(PatientPortalException.class);
        when(portal.lookupPaymentOperation(eq(123), any(), same(STAFF))).thenReturn(confirmed(9, false).request());

        service.withdraw(STAFF, 123, 55, 1L);

        verify(portal, org.mockito.Mockito.times(1)).createPaymentRequest(eq(123), any(), same(STAFF));
        verify(portal).withdrawPaymentRequest(123, 9L, STAFF);
        assertThat(persisted.getStatus()).isEqualTo(PortalPaymentRequest.WITHDRAWN);
    }

    @Test
    void shouldKeepTheRowPendingAndResendItsOperation_whenTheCreateMeetsAPortalServerError() {
        // A proxy's 504 can follow the portal's commit. The row must stay pending with its operation,
        // so the next Send asks for the same request (the portal answers a repeat with the original)
        // and the patient never gets a second one.
        when(portal.createPaymentRequest(eq(123), any(), same(STAFF)))
                .thenThrow(PatientPortalException.ofStatus(504, "/internal/carlos/patients/%d/payment-requests", null))
                .thenReturn(confirmed(9, false));
        assertThatThrownBy(() -> service.send(STAFF, "999998", 123, 55, "uninsured_service", DUE))
                .isInstanceOfSatisfying(PatientPortalException.class,
                        failure -> assertThat(failure.statusCode()).isEqualTo(504));
        assertThat(persisted.getStatus()).isEqualTo(PortalPaymentRequest.PENDING);
        assertThat(persisted.getPortalRequestId()).isNull();
        String operation = persisted.getOperationId();
        assertThat(operation).isNotBlank();
        when(dao.findUnsettledForUpdate(55)).thenReturn(List.of(persisted));

        service.send(STAFF, "999998", 123, 55, "uninsured_service", DUE);

        ArgumentCaptor<PatientPortalPaymentRequestRequest> wire =
                ArgumentCaptor.forClass(PatientPortalPaymentRequestRequest.class);
        verify(portal, org.mockito.Mockito.times(2)).createPaymentRequest(eq(123), wire.capture(), same(STAFF));
        assertThat(wire.getAllValues()).extracting(PatientPortalPaymentRequestRequest::operationId)
                .containsExactly(operation, operation);
        verify(dao, org.mockito.Mockito.times(1)).persist(any());
        assertThat(persisted.getOperationId()).isEqualTo(operation);
        assertThat(persisted.getPortalRequestId()).isEqualTo(9L);
        assertThat(persisted.getStatus()).isEqualTo(PortalPaymentRequest.OPEN);
    }

    @Test
    void shouldLetStaffIssueARequestForTheNewBalance_afterALostCreateAndAPartialPayment() {
        when(portal.createPaymentRequest(eq(123), any(), same(STAFF)))
                .thenThrow(PatientPortalException.ofTransportFailure("/payment-requests", new java.io.IOException()));
        assertThatThrownBy(() -> service.send(STAFF, "999998", 123, 55, "uninsured_service", DUE))
                .isInstanceOf(PatientPortalException.class);
        // A partial payment: the balance is now 20.00, so Send is refused while the saved operation stays.
        when(totals.calculateLedgerBalance(55)).thenReturn(new BigDecimal("20.00"));
        when(dao.findUnsettledForUpdate(55)).thenReturn(List.of(persisted));
        assertThatThrownBy(() -> service.send(STAFF, "999998", 123, 55, "uninsured_service", DUE))
                .isInstanceOfSatisfying(PortalPaymentRequestException.class, ex -> assertThat(ex.reason())
                        .isEqualTo(PortalPaymentRequestException.Reason.OPEN_REQUEST_DIFFERS));
        // Withdraw now works (the loop is gone) ...
        unconfirmedOperation();
        when(portal.createPaymentRequest(eq(123), any(), same(STAFF))).thenReturn(confirmed(9, true));
        service.withdraw(STAFF, 123, 55, 1L);
        assertThat(persisted.getStatus()).isEqualTo(PortalPaymentRequest.WITHDRAWN);
        // ... and the request for the current balance goes out as a new operation.
        PortalPaymentRequest withdrawn = persisted;
        when(dao.findUnsettledForUpdate(55)).thenReturn(List.of());
        service.send(STAFF, "999998", 123, 55, "uninsured_service", DUE);
        assertThat(persisted.getAmountCents()).isEqualTo(2000);
        assertThat(persisted.getOperationId()).isNotEqualTo(withdrawn.getOperationId());
    }

    @Test
    void shouldReportPaymentAfterLateConfirmation_whenTheInvoiceWasSettledDuringSend() {
        unconfirmedOperation();
        when(portal.createPaymentRequest(eq(123), any(), same(STAFF))).thenAnswer(call -> {
            when(dao.findUnsettledForUpdate(55)).thenReturn(List.of(persisted));
            when(totals.calculateLedgerBalance(55)).thenReturn(BigDecimal.ZERO);
            assertThat(service.settleLocally(55)).isEqualTo(1);
            when(dao.findPaidNotSynced(55)).thenReturn(List.of(persisted));
            assertThat(service.reportPaid(STAFF, 55)).isZero();
            assertThat(persisted.isPortalSynced()).isFalse();
            return confirmed(9, true);
        });
        service.send(STAFF, "999998", 123, 55, "uninsured_service", DUE);
        assertThat(service.reportPaid(STAFF, 55)).isEqualTo(1);
        verify(portal).markPaymentRequestPaid(123, 9L, STAFF);
        assertThat(persisted.getStatus()).isEqualTo(PortalPaymentRequest.PAID);
        assertThat(persisted.isPortalSynced()).isTrue();
    }

    @Test
    void shouldExpireAPendingRequestPastItsDueDate_insteadOfReusingIt() {
        // A request whose due date passed is over: it is not replayed as "already sent" (the old
        // behavior, which the #6430 review found shows staff a request the patient cannot pay).
        PortalPaymentRequest pending = stored("pending");
        LocalDate yesterday = LocalDate.now(CLOCK).minusDays(1);
        pending.setDueOn(yesterday);
        when(dao.findUnsettledForUpdate(55)).thenReturn(List.of(pending));

        assertThatThrownBy(() -> service.send(STAFF, "999998", 123, 55, "uninsured_service", yesterday))
                .isInstanceOfSatisfying(PortalPaymentRequestException.class,
                        ex -> assertThat(ex.reason()).isEqualTo(PortalPaymentRequestException.Reason.DUE_DATE_INVALID));

        assertThat(pending.getStatus()).isEqualTo(PortalPaymentRequest.EXPIRED);
        verify(portal, never()).createPaymentRequest(anyInt(), any(), any());
    }

    @Test
    void shouldSendANewReferenceAndOperation_whenResendingAfterAWithdrawal() {
        when(portal.createPaymentRequest(eq(123), any(), same(STAFF))).thenReturn(confirmed(9, true));
        service.send(STAFF, "999998", 123, 55, "uninsured_service", DUE);
        PortalPaymentRequest first = persisted;
        first.setStatus(PortalPaymentRequest.WITHDRAWN);
        // A withdrawn request is not unsettled: the DAO no longer returns it for reuse.
        when(dao.findUnsettledForUpdate(55)).thenReturn(List.of());

        service.send(STAFF, "999998", 123, 55, "uninsured_service", DUE);

        ArgumentCaptor<PatientPortalPaymentRequestRequest> wire =
                ArgumentCaptor.forClass(PatientPortalPaymentRequestRequest.class);
        verify(portal, org.mockito.Mockito.times(2)).createPaymentRequest(eq(123), wire.capture(), same(STAFF));
        PatientPortalPaymentRequestRequest again = wire.getAllValues().get(1);
        assertThat(persisted).isNotSameAs(first);
        assertThat(again.invoiceRef()).isNotEqualTo(wire.getAllValues().get(0).invoiceRef());
        assertThat(again.operationId()).isNotEqualTo(wire.getAllValues().get(0).operationId());
        assertThat(again.invoiceRef()).isEqualTo(persisted.getInvoiceRef());
    }

    @Test
    void shouldScaleTheTaxToThePartStillOwing_whenTheInvoiceIsPartlyPaid() {
        // 100.00 plus 13.00 GST, 56.50 still owing: the patient is told 6.50 of tax, not the whole 13.00.
        BillingONCHeader1 partlyPaid = mock(BillingONCHeader1.class);
        when(partlyPaid.getDemographicNo()).thenReturn(123);
        when(partlyPaid.getTotal()).thenReturn(new BigDecimal("113.00"));
        when(partlyPaid.getPayProgram()).thenReturn("PAT");
        when(partlyPaid.getStatus()).thenReturn("P");
        when(headers.findForUpdate(57)).thenReturn(partlyPaid);
        when(totals.calculateLedgerBalance(57)).thenReturn(new BigDecimal("56.50"));
        when(extensions.getAccountVal(57, BillingONExtDao.KEY_GST)).thenReturn(new BigDecimal("13.00"));
        when(dao.findUnsettledForUpdate(57)).thenReturn(List.of());
        when(portal.createPaymentRequest(eq(123), any(), same(STAFF))).thenReturn(confirmed(9, true));

        service.send(STAFF, "999998", 123, 57, "other", DUE);

        ArgumentCaptor<PatientPortalPaymentRequestRequest> wire =
                ArgumentCaptor.forClass(PatientPortalPaymentRequestRequest.class);
        verify(portal).createPaymentRequest(eq(123), wire.capture(), same(STAFF));
        assertThat(wire.getValue().amountCents()).isEqualTo(5650);
        assertThat(wire.getValue().taxCents()).isEqualTo(650);
    }

    @ParameterizedTest
    @CsvSource({
            // gst, invoice total, owing, amount cents, expected tax cents
            "13.00, 113.00, 113.00, 11300, 1300",  // nothing paid: the whole GST
            "13.00, 113.00, 56.50, 5650, 650",     // half paid: half the GST
            "13.00, 113.00, 0.01, 1, 0",           // a cent owing carries no tax
            "5.18, 45.00, 45.00, 4500, 518",
            "1.00, 3.00, 1.00, 100, 33",           // 0.333.. rounds to the cent
            "0.05, 1.00, 0.50, 50, 2",             // 0.025 is a tie: half even goes to 2
            "0.15, 1.00, 0.50, 50, 8",             // 0.075 is a tie: half even goes to 8
            "20.00, 10.00, 10.00, 1000, 1000",     // never more tax than the amount holds
            "0.00, 45.00, 45.00, 4500, 0",         // no GST on the invoice
            "13.00, 0.00, 5.00, 500, 0",           // an unknown total claims no tax
    })
    void shouldComputeTheTaxPortionProportionallyAndNeverAboveTheAmount(
            String gst, String total, String owing, long amountCents, long expected) {
        assertThat(PortalPaymentRequestService.taxCentsOf(
                new BigDecimal(gst), new BigDecimal(total), new BigDecimal(owing), amountCents)).isEqualTo(expected);
    }

    @Test
    void shouldClaimNoTax_whenTheGstOrTheTotalIsMissing() {
        assertThat(PortalPaymentRequestService.taxCentsOf(null, new BigDecimal("10"), new BigDecimal("10"), 1000)).isZero();
        assertThat(PortalPaymentRequestService.taxCentsOf(new BigDecimal("1"), null, new BigDecimal("10"), 1000)).isZero();
    }

    @Test
    void shouldLockTheInvoiceBeforeLookingForAnOpenRequest_soTwoSendsQueue() {
        when(portal.createPaymentRequest(eq(123), any(), same(STAFF))).thenReturn(confirmed(9, true));

        service.send(STAFF, "999998", 123, 55, "other", DUE);

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(headers, dao);
        order.verify(headers).findForUpdate(55);
        order.verify(dao).findUnsettledForUpdate(55);
        order.verify(dao).persist(any());
    }

    // --- the portal waits to notify (Ben's decision b on #6430) ----------------------------------

    @Test
    void shouldConfirmOnlyAfterTheCreate_andOpenTheRowOnTheConfirm() {
        when(portal.createPaymentRequest(eq(123), any(), same(STAFF))).thenReturn(confirmed(9, true));

        PortalPaymentRequestService.Sent sent = service.send(STAFF, "999998", 123, 55, "uninsured_service", DUE);

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(portal);
        order.verify(portal).createPaymentRequest(eq(123), any(), same(STAFF));
        order.verify(portal).confirmPaymentRequest(123, 9L, STAFF);
        assertThat(persisted.getStatus()).isEqualTo(PortalPaymentRequest.OPEN);
        assertThat(sent.created()).isTrue();
    }

    @Test
    void shouldKeepTheRowPendingWithItsPortalId_whenTheConfirmIsLost() {
        when(portal.createPaymentRequest(eq(123), any(), same(STAFF))).thenReturn(confirmed(9, true));
        when(portal.confirmPaymentRequest(123, 9L, STAFF))
                .thenThrow(PatientPortalException.ofTransportFailure("/confirm", new java.io.IOException()));

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> service.send(STAFF, "999998", 123, 55, "uninsured_service", DUE))
                .isInstanceOf(PatientPortalException.class);

        // The portal id is committed, so the hourly job or a resend can confirm it.
        assertThat(persisted.getStatus()).isEqualTo(PortalPaymentRequest.PENDING);
        assertThat(persisted.getPortalRequestId()).isEqualTo(9L);
    }

    @Test
    void shouldOpenTheRowOnAResend_afterALostConfirm() {
        PortalPaymentRequest pending = stored(PortalPaymentRequest.PENDING);
        pending.setPortalRequestId(9L);
        when(dao.findUnsettledForUpdate(55)).thenReturn(List.of(pending));
        when(dao.findForUpdate(2L)).thenReturn(pending);
        when(dao.find(2L)).thenReturn(pending);
        when(portal.createPaymentRequest(eq(123), any(), same(STAFF))).thenReturn(confirmed(9, false));

        PortalPaymentRequestService.Sent sent = service.send(STAFF, "999998", 123, 55, "uninsured_service", DUE);

        verify(portal).confirmPaymentRequest(123, 9L, STAFF);
        assertThat(pending.getStatus()).isEqualTo(PortalPaymentRequest.OPEN);
        assertThat(sent.created()).isTrue();
        verify(dao, never()).persist(any());
    }

    @Test
    void shouldNotConfirmAgain_whenTheReplayFindsAnOpenRow() {
        PortalPaymentRequest open = stored(PortalPaymentRequest.OPEN);
        open.setPortalRequestId(9L);
        when(dao.findUnsettledForUpdate(55)).thenReturn(List.of(open));
        when(dao.findForUpdate(2L)).thenReturn(open);
        when(dao.find(2L)).thenReturn(open);
        when(portal.createPaymentRequest(eq(123), any(), same(STAFF))).thenReturn(confirmed(9, false));

        service.send(STAFF, "999998", 123, 55, "uninsured_service", DUE);

        verify(portal, never()).confirmPaymentRequest(anyInt(), org.mockito.ArgumentMatchers.anyLong(), any());
        assertThat(open.getStatus()).isEqualTo(PortalPaymentRequest.OPEN);
    }

    @Test
    void shouldConfirmLostConfirmsInTheWindow_andSkipOnlyCreatesThePortalNeverGot() {
        var job = mock(PortalJobAssertionSigner.class);
        PortalPaymentRequest lost = stored(PortalPaymentRequest.PENDING);
        lost.setPortalRequestId(9L);
        PortalPaymentRequest neverArrived = stored(PortalPaymentRequest.PENDING);
        neverArrived.setId(3L);
        neverArrived.setOperationId("op-ref-3");
        neverArrived.setInvoiceRef("inv-ref-3");
        PortalPaymentRequest closedThere = stored(PortalPaymentRequest.PENDING);
        closedThere.setId(4L);
        closedThere.setOperationId("op-ref-4");
        closedThere.setInvoiceRef("inv-ref-4");
        when(dao.findPendingCreatedBetween(any(), any(), anyLong(), anyInt()))
                .thenReturn(List.of(lost, neverArrived, closedThere));
        when(dao.findForUpdate(2L)).thenReturn(lost);
        when(dao.findForUpdate(4L)).thenReturn(closedThere);
        when(portal.confirmSavedOperation(123, "op-ref", "inv-ref", 9L, job))
                .thenReturn(new PatientPortalService.PaymentConfirmReceipt(9L, "sent"));
        when(portal.confirmSavedOperation(123, "op-ref-3", "inv-ref-3", null, job)).thenThrow(PatientPortalException.ofStatus(
                404, "/payment-confirmations", PatientPortalService.PAYMENT_REQUEST_NOT_FOUND_DETAIL));
        when(portal.confirmSavedOperation(123, "op-ref-4", "inv-ref-4", null, job))
                .thenReturn(new PatientPortalService.PaymentConfirmReceipt(14L, "expired"));

        // A page shorter than the limit ends the pass: the next run starts over.
        assertThat(service.confirmSaved(job, 0, 50))
                .isEqualTo(new PortalPaymentRequestService.ConfirmPass(0, 2, null));

        verify(dao).findPendingCreatedBetween(
                java.util.Date.from(CLOCK.instant().minus(PortalPaymentRequestService.CONFIRM_HORIZON)),
                java.util.Date.from(CLOCK.instant().minus(PortalPaymentRequestService.CONFIRM_GRACE)), 0L, 50);
        assertThat(lost.getStatus()).isEqualTo(PortalPaymentRequest.OPEN);
        assertThat(neverArrived.getStatus()).isEqualTo(PortalPaymentRequest.PENDING);
        assertThat(closedThere.getStatus()).isEqualTo(PortalPaymentRequest.EXPIRED);
        assertThat(closedThere.getPortalRequestId()).isEqualTo(14L);
    }

    @Test
    void shouldStopTheConfirmPass_whenThePortalIsUnavailable() {
        var job = mock(PortalJobAssertionSigner.class);
        PortalPaymentRequest first = stored(PortalPaymentRequest.PENDING);
        PortalPaymentRequest second = stored(PortalPaymentRequest.PENDING);
        second.setId(3L);
        when(dao.findPendingCreatedBetween(any(), any(), anyLong(), anyInt()))
                .thenReturn(List.of(first, second));
        when(portal.confirmSavedOperation(eq(123), any(), any(), any(), same(job)))
                .thenThrow(PatientPortalException.ofStatus(503, "/payment-confirmations", "unavailable"));

        var pass = service.confirmSaved(job, 1, 50);

        // An outage says nothing about the row it met: the next run starts with that row again
        // (from where this one started), so it is not pushed past the portal's window for
        // unconfirmed requests. A per-row refusal is still skipped (the test above).
        assertThat(pass.stopped().statusCode()).isEqualTo(503);
        assertThat(pass.resumeAfterId()).isEqualTo(1L);
        assertThat(pass.answered()).isZero();
        verify(portal, org.mockito.Mockito.times(1)).confirmSavedOperation(eq(123), any(), any(), any(), same(job));
        assertThat(first.getStatus()).isEqualTo(PortalPaymentRequest.PENDING);
    }

    @Test
    void shouldReachANewerLostConfirm_pastAFullPageOfCreatesThePortalNeverGot() {
        // After an outage, staff retries can leave more creates that never arrived than one page holds.
        // They stay pending for a day; the cursor still reaches the lost confirm behind them.
        var job = mock(PortalJobAssertionSigner.class);
        List<PortalPaymentRequest> neverArrived = new java.util.ArrayList<>();
        for (long id = 1; id <= 101; id++) {
            PortalPaymentRequest row = stored(PortalPaymentRequest.PENDING);
            row.setId(id);
            row.setOperationId("op-miss-" + id);
            neverArrived.add(row);
        }
        PortalPaymentRequest lost = stored(PortalPaymentRequest.PENDING);
        lost.setId(102L);
        lost.setPortalRequestId(9L);
        when(dao.findPendingCreatedBetween(any(), any(), anyLong(), anyInt())).thenAnswer(call -> {
            long after = call.getArgument(2);
            int limit = call.getArgument(3);
            List<PortalPaymentRequest> all = new java.util.ArrayList<>(neverArrived);
            all.add(lost);
            return all.stream().filter(row -> row.getId() > after).limit(limit).toList();
        });
        when(dao.findForUpdate(102L)).thenReturn(lost);
        when(portal.confirmSavedOperation(eq(123), org.mockito.ArgumentMatchers.startsWith("op-miss-"), any(), any(),
                same(job))).thenThrow(PatientPortalException.ofStatus(
                        404, "/payment-confirmations", PatientPortalService.PAYMENT_REQUEST_NOT_FOUND_DETAIL));
        when(portal.confirmSavedOperation(123, "op-ref", "inv-ref", 9L, job))
                .thenReturn(new PatientPortalService.PaymentConfirmReceipt(9L, "sent"));

        var first = service.confirmSaved(job, 0, 100);
        assertThat(first).isEqualTo(new PortalPaymentRequestService.ConfirmPass(100, 0, null));
        assertThat(lost.getStatus()).isEqualTo(PortalPaymentRequest.PENDING);

        var second = service.confirmSaved(job, first.resumeAfterId(), 100);
        assertThat(second).isEqualTo(new PortalPaymentRequestService.ConfirmPass(0, 1, null));
        assertThat(lost.getStatus()).isEqualTo(PortalPaymentRequest.OPEN);
    }

    @Test
    void shouldConfirmTheNextRow_whenThePortalRefusesOneRow() {
        // A refusal about one row (#188's confirm race answers 409; a 422 or a contract mismatch is
        // the same) must not stop every row behind it.
        var job = mock(PortalJobAssertionSigner.class);
        PortalPaymentRequest refused = stored(PortalPaymentRequest.PENDING);
        refused.setId(1L);
        refused.setOperationId("op-ref-1");
        PortalPaymentRequest lost = stored(PortalPaymentRequest.PENDING);
        lost.setPortalRequestId(9L);
        when(dao.findPendingCreatedBetween(any(), any(), anyLong(), anyInt())).thenReturn(List.of(refused, lost));
        when(dao.findForUpdate(2L)).thenReturn(lost);
        when(portal.confirmSavedOperation(123, "op-ref-1", "inv-ref", null, job))
                .thenThrow(PatientPortalException.ofStatus(409, "/payment-confirmations", "state_conflict"));
        when(portal.confirmSavedOperation(123, "op-ref", "inv-ref", 9L, job))
                .thenReturn(new PatientPortalService.PaymentConfirmReceipt(9L, "sent"));

        assertThat(service.confirmSaved(job, 0, 50))
                .isEqualTo(new PortalPaymentRequestService.ConfirmPass(0, 1, null));
        assertThat(refused.getStatus()).isEqualTo(PortalPaymentRequest.PENDING);
        assertThat(lost.getStatus()).isEqualTo(PortalPaymentRequest.OPEN);
    }

    @ParameterizedTest
    @CsvSource({"0,TRANSPORT,true", "429,,true", "500,,true", "401,,true", "403,,true", "404,,true",
            "404,PAYMENT_REQUEST_NOT_FOUND,false", "409,,false", "422,,false", "400,,false", "200,MALFORMED,false"})
    void shouldStopThePageOnlyForPortalWideFailures_notForOneRowsRefusal(int status, String marker, boolean wide) {
        PatientPortalException failure = "TRANSPORT".equals(marker)
                ? PatientPortalException.ofTransportFailure("/payment-confirmations", new java.io.IOException("FAKE"))
                : "MALFORMED".equals(marker)
                ? PatientPortalException.ofMalformedResponse(status, "/payment-confirmations",
                        new IllegalStateException("FAKE contract mismatch"))
                : PatientPortalException.ofStatus(status, "/payment-confirmations",
                        "PAYMENT_REQUEST_NOT_FOUND".equals(marker)
                                ? PatientPortalService.PAYMENT_REQUEST_NOT_FOUND_DETAIL : "other");
        assertThat(PortalPaymentRequestService.portalWide(failure)).isEqualTo(wide);
    }

    @Test
    void shouldReturnTheFirstRequestToASecondSend_thatWaitedForTheInvoiceLock() {
        // The second send gets the lock only after the first committed: it now finds the open request.
        PortalPaymentRequest first = stored("open");
        when(dao.findUnsettledForUpdate(55)).thenReturn(List.of(first));
        when(dao.findForUpdate(2L)).thenReturn(first);
        when(dao.find(2L)).thenReturn(first);
        when(portal.createPaymentRequest(eq(123), any(), same(STAFF))).thenReturn(confirmed(9, false));

        PortalPaymentRequestService.Sent second = service.send(STAFF, "999998", 123, 55, "uninsured_service", DUE);

        assertThat(second.request()).isSameAs(first);
        assertThat(second.created()).isFalse();
        verify(dao, never()).persist(any());
    }

    @ParameterizedTest
    @CsvSource({"0.00", "-5.00"})
    void shouldRefuseNothingOwing_beforeCallingThePortal(String owing) {
        when(totals.calculateLedgerBalance(55)).thenReturn(new BigDecimal(owing));

        assertThatThrownBy(() -> service.send(STAFF, "999998", 123, 55, "other", DUE))
                .isInstanceOfSatisfying(PortalPaymentRequestException.class,
                        refused -> assertThat(refused.reason())
                                .isEqualTo(PortalPaymentRequestException.Reason.NOTHING_OWING));
        verify(portal, never()).createPaymentRequest(anyInt(), any(), any());
        verify(dao, never()).persist(any());
    }

    @Test
    void shouldRefuseAnInvoiceThatBelongsToAnotherPatient_beforeCallingThePortal() {
        assertThatThrownBy(() -> service.send(STAFF, "999998", 124, 55, "other", DUE))
                .isInstanceOfSatisfying(PortalPaymentRequestException.class,
                        refused -> assertThat(refused.reason())
                                .isEqualTo(PortalPaymentRequestException.Reason.INVOICE_NOT_FOUND));
        when(headers.findForUpdate(56)).thenReturn(null);
        assertThatThrownBy(() -> service.send(STAFF, "999998", 123, 56, "other", DUE))
                .isInstanceOf(PortalPaymentRequestException.class);
        verify(portal, never()).createPaymentRequest(anyInt(), any(), any());
    }

    @Test
    void shouldRefuseAnAmountThePortalCannotTake() {
        when(totals.calculateLedgerBalance(55)).thenReturn(new BigDecimal("100000.01"));

        assertThatThrownBy(() -> service.send(STAFF, "999998", 123, 55, "other", DUE))
                .isInstanceOfSatisfying(PortalPaymentRequestException.class,
                        refused -> assertThat(refused.reason())
                                .isEqualTo(PortalPaymentRequestException.Reason.AMOUNT_OUT_OF_RANGE));
        verify(portal, never()).createPaymentRequest(anyInt(), any(), any());
    }

    @ParameterizedTest
    @CsvSource({"2026-11-26", "2027-11-28"})
    void shouldRefuseADueDateOutsideTodayToAYearAhead(String due) {
        assertThatThrownBy(() -> service.send(STAFF, "999998", 123, 55, "other", LocalDate.parse(due)))
                .isInstanceOfSatisfying(PortalPaymentRequestException.class,
                        refused -> assertThat(refused.reason())
                                .isEqualTo(PortalPaymentRequestException.Reason.DUE_DATE_INVALID));
        verify(portal, never()).createPaymentRequest(anyInt(), any(), any());
    }

    @Test
    void shouldAcceptTodayAndTheLastAllowedDay() {
        when(portal.createPaymentRequest(eq(123), any(), same(STAFF))).thenReturn(confirmed(9, true));

        service.send(STAFF, "999998", 123, 55, "other", LocalDate.parse("2026-11-27"));
        service.send(STAFF, "999998", 123, 55, "other", LocalDate.parse("2027-11-27"));

        verify(portal, org.mockito.Mockito.times(2)).createPaymentRequest(eq(123), any(), same(STAFF));
    }

    @Test
    void shouldReuseTheOpenRequestOfTheSameValues_andReportItAsNotCreated() {
        PortalPaymentRequest open = stored("open");
        when(dao.findUnsettledForUpdate(55)).thenReturn(List.of(open));
        when(portal.createPaymentRequest(eq(123), any(), same(STAFF))).thenReturn(confirmed(9, false));
        when(dao.findForUpdate(2L)).thenReturn(open);
        when(dao.find(2L)).thenReturn(open);

        PortalPaymentRequestService.Sent sent = service.send(STAFF, "999998", 123, 55, "uninsured_service", DUE);

        assertThat(sent.created()).isFalse();
        verify(dao, never()).persist(any());
        ArgumentCaptor<PatientPortalPaymentRequestRequest> wire =
                ArgumentCaptor.forClass(PatientPortalPaymentRequestRequest.class);
        verify(portal).createPaymentRequest(eq(123), wire.capture(), same(STAFF));
        assertThat(wire.getValue().operationId()).isEqualTo("op-ref");
        assertThat(wire.getValue().invoiceRef()).isEqualTo("inv-ref");
    }

    @Test
    void shouldRefuseASecondRequestWithOtherValues_untilTheFirstIsWithdrawn() {
        when(totals.calculateLedgerBalance(55)).thenReturn(new BigDecimal("40.00"));
        when(dao.findUnsettledForUpdate(55)).thenReturn(List.of(stored("open")));

        assertThatThrownBy(() -> service.send(STAFF, "999998", 123, 55, "uninsured_service", DUE))
                .isInstanceOfSatisfying(PortalPaymentRequestException.class,
                        refused -> assertThat(refused.reason())
                                .isEqualTo(PortalPaymentRequestException.Reason.OPEN_REQUEST_DIFFERS));
        verify(portal, never()).createPaymentRequest(anyInt(), any(), any());
    }

    @Test
    void shouldLeaveNothingBehind_whenThePatientHasNoPortalAccount() {
        PatientPortalException absent = PatientPortalException.ofStatus(404,
                "/internal/carlos/patients/%d/payment-requests", PatientPortalException.ACCOUNT_NOT_FOUND_DETAIL);
        when(portal.createPaymentRequest(eq(123), any(), same(STAFF))).thenThrow(absent);

        assertThatThrownBy(() -> service.send(STAFF, "999998", 123, 55, "other", DUE)).isSameAs(absent);

        assertThat(persisted.getStatus()).isEqualTo(PortalPaymentRequest.WITHDRAWN);
        assertThat(persisted.getPortalRequestId()).isNull();
    }

    @Test
    void shouldKeepThePendingRow_whenThePortalCannotBeReached() {
        PatientPortalException down = PatientPortalException.ofTransportFailure(
                "/internal/carlos/patients/%d/payment-requests", new java.io.IOException("down"));
        when(portal.createPaymentRequest(eq(123), any(), same(STAFF))).thenThrow(down);

        assertThatThrownBy(() -> service.send(STAFF, "999998", 123, 55, "other", DUE)).isSameAs(down);

        // The same operation is sent again on the next try, and the portal answers with the original.
        assertThat(persisted.getStatus()).isEqualTo(PortalPaymentRequest.PENDING);
    }

    @Test
    void shouldWithdrawAtThePortalFirst_thenLocally() {
        PortalPaymentRequest open = stored("open");
        open.setPortalRequestId(9L);
        when(dao.find(4L)).thenReturn(open);
        when(dao.findForUpdate(4L)).thenReturn(open);

        PortalPaymentRequest result = service.withdraw(STAFF, 123, 55, 4);

        verify(portal).withdrawPaymentRequest(123, 9L, STAFF);
        assertThat(result.getStatus()).isEqualTo(PortalPaymentRequest.WITHDRAWN);
    }

    @Test
    void shouldNotWithdrawLocally_whenThePortalRefuses() {
        PortalPaymentRequest open = stored("open");
        open.setPortalRequestId(9L);
        when(dao.find(4L)).thenReturn(open);
        when(portal.withdrawPaymentRequest(123, 9L, STAFF)).thenThrow(PatientPortalException.ofStatus(
                409, "/internal/carlos/payment-requests/%d/withdraw",
                PatientPortalService.PAYMENT_REQUEST_STATE_CONFLICT_DETAIL));

        assertThatThrownBy(() -> service.withdraw(STAFF, 123, 55, 4)).isInstanceOf(PatientPortalException.class);

        assertThat(open.getStatus()).isEqualTo(PortalPaymentRequest.OPEN);
    }

    @Test
    void shouldFindThePortalIdByReference_whenTheConfirmationWasLost() {
        PortalPaymentRequest pending = stored("pending");
        pending.setId(4L);
        when(dao.find(4L)).thenReturn(pending);
        when(dao.findForUpdate(4L)).thenReturn(pending);
        PatientPortalPaymentRequestDto listed = mock(PatientPortalPaymentRequestDto.class);
        when(listed.invoiceRef()).thenReturn("inv-ref");
        when(listed.id()).thenReturn(12L);
        when(portal.lookupPaymentOperation(eq(123), any(), same(STAFF))).thenReturn(listed);

        service.withdraw(STAFF, 123, 55, 4);

        verify(portal).withdrawPaymentRequest(123, 12L, STAFF);
        assertThat(pending.getPortalRequestId()).isEqualTo(12L);
        assertThat(pending.getStatus()).isEqualTo(PortalPaymentRequest.WITHDRAWN);
    }

    @Test
    void shouldKeepTheRequestPending_whenThePortalCannotBeAskedToConfirmItEither() {
        PortalPaymentRequest pending = stored("pending");
        pending.setId(4L);
        when(dao.find(4L)).thenReturn(pending);
        when(dao.findForUpdate(4L)).thenReturn(pending);
        unconfirmedOperation();
        when(portal.createPaymentRequest(eq(123), any(), same(STAFF)))
                .thenThrow(PatientPortalException.ofTransportFailure("/payment-requests", new java.io.IOException()));

        assertThatThrownBy(() -> service.withdraw(STAFF, 123, 55, 4)).isInstanceOf(PatientPortalException.class);

        verify(portal, never()).withdrawPaymentRequest(anyInt(), anyLong(), any());
        assertThat(pending.getStatus()).isEqualTo(PortalPaymentRequest.PENDING);
    }

    @Test
    void shouldAllowReplacementAfterAConfirmedPastDueMiss() {
        PortalPaymentRequest pending = stored("pending");
        when(dao.find(2L)).thenReturn(pending);
        when(dao.findForUpdate(2L)).thenReturn(pending);
        when(portal.lookupPaymentOperation(eq(123), any(), same(STAFF))).thenThrow(PatientPortalException.ofStatus(
                422, "/internal/carlos/patients/%d/payment-requests", PatientPortalService.PAYMENT_REQUEST_PAST_DUE_DETAIL));
        assertThat(service.withdraw(STAFF, 123, 55, 2L).getStatus()).isEqualTo(PortalPaymentRequest.WITHDRAWN);
        verify(portal, never()).withdrawPaymentRequest(anyInt(), anyLong(), any());
        when(portal.createPaymentRequest(eq(123), any(), same(STAFF))).thenReturn(confirmed(11, true));
        assertThat(service.send(STAFF, "999998", 123, 55, "other", DUE).created()).isTrue();
    }

    @Test
    void shouldRefuseToWithdrawAPaidRequest_andNeverTouchThePortal() {
        when(dao.find(4L)).thenReturn(stored("paid"));

        assertThatThrownBy(() -> service.withdraw(STAFF, 123, 55, 4))
                .isInstanceOfSatisfying(PortalPaymentRequestException.class,
                        refused -> assertThat(refused.reason())
                                .isEqualTo(PortalPaymentRequestException.Reason.REQUEST_PAID));
        verify(portal, never()).withdrawPaymentRequest(anyInt(), anyLong(), any());
    }

    @Test
    void shouldTreatARequestOfAnotherInvoiceOrPatientAsNotFound() {
        when(dao.find(4L)).thenReturn(stored("open"));

        assertThatThrownBy(() -> service.withdraw(STAFF, 123, 56, 4)).isInstanceOf(PortalPaymentRequestException.class);
        assertThatThrownBy(() -> service.withdraw(STAFF, 124, 55, 4)).isInstanceOf(PortalPaymentRequestException.class);
        assertThatThrownBy(() -> service.withdraw(STAFF, 123, 55, 5)).isInstanceOf(PortalPaymentRequestException.class);
        verify(portal, never()).withdrawPaymentRequest(anyInt(), anyLong(), any());
    }

    @Test
    void shouldAnswerARepeatedWithdrawalWithoutCallingThePortal() {
        when(dao.find(4L)).thenReturn(stored("withdrawn"));

        assertThat(service.withdraw(STAFF, 123, 55, 4).getStatus()).isEqualTo(PortalPaymentRequest.WITHDRAWN);
        verify(portal, never()).withdrawPaymentRequest(anyInt(), anyLong(), any());
    }

    @Test
    void shouldSettleOnlyWhenTheBalanceIsZeroOrLess() {
        PortalPaymentRequest open = stored("open");
        when(dao.findUnsettledForUpdate(55)).thenReturn(List.of(open));
        when(totals.calculateLedgerBalance(55)).thenReturn(new BigDecimal("0.01"));
        assertThat(service.settleLocally(55)).isZero();
        assertThat(open.getStatus()).isEqualTo(PortalPaymentRequest.OPEN);

        when(totals.calculateLedgerBalance(55)).thenReturn(new BigDecimal("0.00"));
        assertThat(service.settleLocally(55)).isEqualTo(1);
        assertThat(open.getStatus()).isEqualTo(PortalPaymentRequest.PAID);
        assertThat(open.getPaidAt()).isEqualTo(java.util.Date.from(CLOCK.instant()));
        assertThat(open.isPortalSynced()).isFalse();
    }

    @Test
    void shouldSettleAnOverpayment_andDoNothingWhenNothingIsOpen() {
        PortalPaymentRequest open = stored("open");
        when(dao.findUnsettledForUpdate(55)).thenReturn(List.of(open));
        when(totals.calculateLedgerBalance(55)).thenReturn(new BigDecimal("-3.00"));
        assertThat(service.settleLocally(55)).isEqualTo(1);

        when(dao.findUnsettledForUpdate(55)).thenReturn(List.of());
        assertThat(service.settleLocally(55)).isZero();
    }

    @Test
    void shouldReportPaidToThePortalAndMarkItSynced() {
        PortalPaymentRequest paid = stored("paid");
        paid.setPortalRequestId(9L);
        when(dao.findPaidNotSynced(55)).thenReturn(List.of(paid));
        when(dao.findForUpdate(anyLong())).thenReturn(paid);

        assertThat(service.reportPaid(STAFF, 55)).isEqualTo(1);

        verify(portal).markPaymentRequestPaid(123, 9L, STAFF);
        assertThat(paid.isPortalSynced()).isTrue();
    }

    @Test
    void shouldFindThePortalIdByReference_andReportIt_whenThePaidRequestWasNeverConfirmed() {
        // The portal call timed out, so the row never got a portal id; the invoice was then paid.
        PortalPaymentRequest paid = stored("paid");
        paid.setPortalRequestId(null);
        when(dao.findPaidNotSynced(55)).thenReturn(List.of(paid));
        when(dao.findForUpdate(2L)).thenReturn(paid);
        PatientPortalPaymentRequestDto listed = mock(PatientPortalPaymentRequestDto.class);
        when(listed.invoiceRef()).thenReturn("inv-ref");
        when(listed.id()).thenReturn(12L);
        when(portal.lookupPaymentOperation(eq(123), any(), same(STAFF))).thenReturn(listed);

        assertThat(service.reportPaid(STAFF, 55)).isEqualTo(1);

        verify(portal).markPaymentRequestPaid(123, 12L, STAFF);
        assertThat(paid.getPortalRequestId()).isEqualTo(12L);
        assertThat(paid.isPortalSynced()).isTrue();
    }

    @Test
    void shouldKeepSettlementForRetry_whenThePortalMayStillBeProcessingTheSend() {
        PortalPaymentRequest paid = stored("paid");
        paid.setPortalRequestId(null);
        when(dao.findPaidNotSynced(55)).thenReturn(List.of(paid));
        when(dao.findForUpdate(2L)).thenReturn(paid);
        unconfirmedOperation();

        assertThat(service.reportPaid(STAFF, 55)).isEqualTo(0);

        verify(portal, never()).markPaymentRequestPaid(anyInt(), anyLong(), any());
        assertThat(paid.isPortalSynced()).isFalse();
    }

    @Test
    void shouldStopAskingTheRequestIsPaid_whenThePortalRefusesBecauseItWasWithdrawnThere() {
        // Withdrawn at the portal while the payment was being saved: the portal answers 409 for ever.
        PortalPaymentRequest paid = stored("paid");
        paid.setPortalRequestId(9L);
        when(dao.findPaidNotSynced(55)).thenReturn(List.of(paid));
        when(dao.findForUpdate(2L)).thenReturn(paid);
        when(portal.markPaymentRequestPaid(123, 9L, STAFF)).thenThrow(PatientPortalException.ofStatus(
                409, "/internal/carlos/payment-requests/%d/paid",
                PatientPortalService.PAYMENT_REQUEST_STATE_CONFLICT_DETAIL));

        assertThat(service.reportPaid(STAFF, 55)).isZero();

        assertThat(paid.isPortalSynced()).isTrue();
        assertThat(paid.getStatus()).isEqualTo(PortalPaymentRequest.PAID);
    }

    @Test
    void shouldNeverThrow_whenThePortalCannotBeToldAboutAPayment_andLeaveItForARetry() {
        PortalPaymentRequest paid = stored("paid");
        paid.setPortalRequestId(9L);
        when(dao.findPaidNotSynced(55)).thenReturn(List.of(paid));
        when(portal.markPaymentRequestPaid(anyInt(), anyLong(), any())).thenThrow(PatientPortalException.ofTransportFailure(
                "/internal/carlos/payment-requests/%d/paid", new java.io.IOException("down")));

        assertThat(service.reportPaid(STAFF, 55)).isZero();

        assertThat(paid.isPortalSynced()).isFalse();
        assertThat(paid.getStatus()).isEqualTo(PortalPaymentRequest.PAID);
    }

    @Test
    void shouldSendNothing_whenTheCallerHoldsNoPortalPrivilege() {
        assertThat(service.reportPaid(null, 55)).isZero();

        verify(portal, never()).markPaymentRequestPaid(anyInt(), anyLong(), any());
        verify(dao, never()).findPaidNotSynced(anyInt());
    }

    @Test
    void shouldListWithoutSettlingOrReporting() {
        // Listing needs only read privileges: it writes nothing and tells the portal nothing.
        PortalPaymentRequest paid = stored("paid");
        when(dao.findByBillingNo(55)).thenReturn(List.of(paid));

        assertThat(service.listForInvoice(STAFF, 123, 55)).containsExactly(paid);

        verify(dao, never()).findUnsettledForUpdate(anyInt());
        verify(dao, never()).findPaidNotSynced(anyInt());
        verify(portal, never()).markPaymentRequestPaid(anyInt(), anyLong(), any());
    }

    @Test
    void shouldSettleAndReportNothing_whenTheInvoiceIsNotTheSelectedPatients() {
        assertThatThrownBy(() -> service.listForInvoice(STAFF, 124, 55))
                .isInstanceOfSatisfying(PortalPaymentRequestException.class,
                        refused -> assertThat(refused.reason())
                                .isEqualTo(PortalPaymentRequestException.Reason.INVOICE_NOT_FOUND));

        verify(dao, never()).findUnsettledForUpdate(anyInt());
        verify(dao, never()).findPaidNotSynced(anyInt());
        verify(portal, never()).markPaymentRequestPaid(anyInt(), anyLong(), any());
    }

    @ParameterizedTest
    @CsvSource({"45.00,4500", "0.01,1", "100000.00,10000000", "12.345,1235", "12.344,1234"})
    void shouldConvertMoneyToWholeCentsRoundingHalfUp(String money, long cents) {
        assertThat(PortalPaymentRequestService.cents(new BigDecimal(money))).isEqualTo(cents);
    }
}

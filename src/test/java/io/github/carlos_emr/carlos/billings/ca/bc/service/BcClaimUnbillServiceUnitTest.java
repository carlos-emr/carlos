/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingHistoryDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingHistoryDao.PaymentTotals;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcClaimUnbillService.Outcome;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The BC unbill decides from the stored statuses of the invoice and every Teleplan line, read
 * under their locks, and changes nothing when any of them was sent to MSP or paid (#6880), or
 * when a line still carries a payment, as a part-paid private bill does.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("billing")
@DisplayName("BC claim unbill service")
class BcClaimUnbillServiceUnitTest {

    private static final int INVOICE = 4242;
    private static final int SECOND_INVOICE = 4243;
    private static final int APPOINTMENT = 7001;
    private static final String PROVIDER = "999998";

    private final BillingDao billingDao = mock(BillingDao.class);
    private final BillingmasterDAO billingmasterDao = mock(BillingmasterDAO.class);
    private final OscarAppointmentDao appointmentDao = mock(OscarAppointmentDao.class);
    private final AppointmentArchiveDao appointmentArchiveDao = mock(AppointmentArchiveDao.class);
    private final BillingHistoryDao historyDao = mock(BillingHistoryDao.class);
    private final BcClaimUnbillService service = new BcClaimUnbillService(
            billingDao, billingmasterDao, appointmentDao, appointmentArchiveDao, historyDao);

    @Nested
    @DisplayName("by invoice number")
    class ByInvoice {

        @Test
        void shouldDeleteTheInvoiceAndEveryLine_whenNothingWasSent() {
            Billing invoice = invoice(INVOICE, "O");
            Billingmaster first = line(INVOICE, "O");
            Billingmaster second = line(INVOICE, "R");
            when(billingDao.findForUpdate(INVOICE)).thenReturn(invoice);
            when(billingmasterDao.lockClaimLines(INVOICE)).thenReturn(List.of(first, second));

            assertThat(service.unbillInvoice(INVOICE)).isEqualTo(Outcome.DELETED);

            assertThat(invoice.getStatus()).isEqualTo("D");
            assertThat(first.getBillingstatus()).isEqualTo("D");
            assertThat(second.getBillingstatus()).isEqualTo("D");
            // The locked rows are written at commit; update() would wait on this transaction's lock.
            verify(billingmasterDao, never()).update(any(Billingmaster.class));
            verifyNoInteractions(appointmentDao, appointmentArchiveDao);
        }

        @Test
        void shouldLockTheInvoiceBeforeItsLines_forTheTeleplanLockOrder() {
            when(billingDao.findForUpdate(INVOICE)).thenReturn(invoice(INVOICE, "O"));
            when(billingmasterDao.lockClaimLines(INVOICE)).thenReturn(List.of(line(INVOICE, "O")));

            service.unbillInvoice(INVOICE);

            InOrder order = inOrder(billingDao, billingmasterDao);
            order.verify(billingDao).findForUpdate(INVOICE);
            order.verify(billingmasterDao).lockClaimLines(INVOICE);
        }

        @ParameterizedTest(name = "invoice status {0}")
        @ValueSource(strings = {"B", "Z", "S", "E", "C", "A"})
        void shouldChangeNothing_whenTheInvoiceWasSentOrPaid(String status) {
            Billing invoice = invoice(INVOICE, status);
            Billingmaster line = line(INVOICE, "O");
            when(billingDao.findForUpdate(INVOICE)).thenReturn(invoice);
            when(billingmasterDao.lockClaimLines(INVOICE)).thenReturn(List.of(line));

            assertThat(service.unbillInvoice(INVOICE)).isEqualTo(Outcome.REFUSED_SUBMITTED_OR_SETTLED);

            assertThat(invoice.getStatus()).isEqualTo(status);
            assertThat(line.getBillingstatus()).isEqualTo("O");
        }

        @ParameterizedTest(name = "line status {0}")
        @ValueSource(strings = {"B", "Z", "S", "E", "C", "A"})
        void shouldChangeNothing_whenAnyLineWasSentOrPaid(String status) {
            // The remittance moves the lines on and leaves the invoice where submission put it.
            Billing invoice = invoice(INVOICE, "O");
            Billingmaster open = line(INVOICE, "O");
            Billingmaster sent = line(INVOICE, status);
            when(billingDao.findForUpdate(INVOICE)).thenReturn(invoice);
            when(billingmasterDao.lockClaimLines(INVOICE)).thenReturn(List.of(open, sent));

            assertThat(service.unbillInvoice(INVOICE)).isEqualTo(Outcome.REFUSED_SUBMITTED_OR_SETTLED);

            assertThat(invoice.getStatus()).isEqualTo("O");
            assertThat(open.getBillingstatus()).isEqualTo("O");
            assertThat(sent.getBillingstatus()).isEqualTo(status);
        }

        @ParameterizedTest(name = "status {0}")
        @ValueSource(strings = {"R", "O", "D", "F", "X", "W", "H", "N", "P", "T"})
        void shouldDelete_forEachStatusOscar19LeftDeletable(String status) {
            Billing invoice = invoice(INVOICE, status);
            Billingmaster line = line(INVOICE, status);
            when(billingDao.findForUpdate(INVOICE)).thenReturn(invoice);
            when(billingmasterDao.lockClaimLines(INVOICE)).thenReturn(List.of(line));

            assertThat(service.unbillInvoice(INVOICE)).isEqualTo(Outcome.DELETED);

            assertThat(invoice.getStatus()).isEqualTo("D");
            assertThat(line.getBillingstatus()).isEqualTo("D");
        }

        @Test
        void shouldDeleteTheLines_whenTheInvoiceRowIsGone() {
            Billingmaster line = line(INVOICE, "O");
            when(billingmasterDao.lockClaimLines(INVOICE)).thenReturn(List.of(line));

            assertThat(service.unbillInvoice(INVOICE)).isEqualTo(Outcome.DELETED);

            assertThat(line.getBillingstatus()).isEqualTo("D");
        }

        @Test
        void shouldReportNotFound_whenThereIsNeitherInvoiceNorLine() {
            when(billingmasterDao.lockClaimLines(anyInt())).thenReturn(List.of());

            assertThat(service.unbillInvoice(INVOICE)).isEqualTo(Outcome.NOT_FOUND);
        }

        @ParameterizedTest(name = "invoice number {0}")
        @ValueSource(ints = {0, -1})
        void shouldLockNothing_whenTheInvoiceNumberIsNotPositive(int billingNo) {
            // Lines left with invoice number 0 would otherwise be read as one invoice's lines.
            assertThat(service.unbillInvoice(billingNo)).isEqualTo(Outcome.NOT_FOUND);

            verifyNoInteractions(billingDao, billingmasterDao, appointmentDao, appointmentArchiveDao, historyDao);
        }

        @Test
        void shouldChangeNothing_whenAPartPaidPrivateLineStillCarriesItsPayment() {
            // Bill patient until it is paid in full: the statuses alone would let it go.
            Billing invoice = invoice(INVOICE, "P");
            Billingmaster line = line(INVOICE, 501, "P");
            when(billingDao.findForUpdate(INVOICE)).thenReturn(invoice);
            when(billingmasterDao.lockClaimLines(INVOICE)).thenReturn(List.of(line));
            when(historyDao.lockPaymentTotalsByBillingMasterNos(List.of(501)))
                    .thenReturn(Map.of(501, new PaymentTotals(10.0, 10.0)));

            assertThat(service.unbillInvoice(INVOICE)).isEqualTo(Outcome.REFUSED_PAYMENT_RECORDED);

            assertThat(invoice.getStatus()).isEqualTo("P");
            assertThat(line.getBillingstatus()).isEqualTo("P");
        }

        @Test
        void shouldDelete_whenTheOnlyMoneyLeftOnTheLineIsAnAdjustment() {
            // A refunded payment nets to nothing; an internal adjustment is not money received.
            Billing invoice = invoice(INVOICE, "P");
            Billingmaster line = line(INVOICE, 501, "P");
            when(billingDao.findForUpdate(INVOICE)).thenReturn(invoice);
            when(billingmasterDao.lockClaimLines(INVOICE)).thenReturn(List.of(line));
            when(historyDao.lockPaymentTotalsByBillingMasterNos(List.of(501)))
                    .thenReturn(Map.of(501, new PaymentTotals(5.0, 0.0)));

            assertThat(service.unbillInvoice(INVOICE)).isEqualTo(Outcome.DELETED);

            assertThat(invoice.getStatus()).isEqualTo("D");
            assertThat(line.getBillingstatus()).isEqualTo("D");
        }

        @Test
        void shouldChangeNothing_whenAPaymentAmountCannotBeRead() {
            Billing invoice = invoice(INVOICE, "P");
            Billingmaster line = line(INVOICE, 501, "P");
            when(billingDao.findForUpdate(INVOICE)).thenReturn(invoice);
            when(billingmasterDao.lockClaimLines(INVOICE)).thenReturn(List.of(line));
            when(historyDao.lockPaymentTotalsByBillingMasterNos(List.of(501)))
                    .thenReturn(Map.of(501, new PaymentTotals(Double.NaN, Double.NaN)));

            assertThat(service.unbillInvoice(INVOICE)).isEqualTo(Outcome.REFUSED_PAYMENT_RECORDED);

            assertThat(line.getBillingstatus()).isEqualTo("P");
        }

        @Test
        void shouldReadThePaymentsAfterLockingTheLines_forTheReceivePaymentLockOrder() {
            when(billingDao.findForUpdate(INVOICE)).thenReturn(invoice(INVOICE, "P"));
            when(billingmasterDao.lockClaimLines(INVOICE)).thenReturn(List.of(line(INVOICE, 501, "P")));

            service.unbillInvoice(INVOICE);

            InOrder order = inOrder(billingDao, billingmasterDao, historyDao);
            order.verify(billingDao).findForUpdate(INVOICE);
            order.verify(billingmasterDao).lockClaimLines(INVOICE);
            order.verify(historyDao).lockPaymentTotalsByBillingMasterNos(List.of(501));
        }

        @Test
        void shouldNotReadThePayments_whenTheClaimWasSentOrPaid() {
            when(billingDao.findForUpdate(INVOICE)).thenReturn(invoice(INVOICE, "B"));
            when(billingmasterDao.lockClaimLines(INVOICE)).thenReturn(List.of(line(INVOICE, 501, "B")));

            assertThat(service.unbillInvoice(INVOICE)).isEqualTo(Outcome.REFUSED_SUBMITTED_OR_SETTLED);

            verifyNoInteractions(historyDao);
        }
    }

    @Nested
    @DisplayName("by appointment")
    class ByAppointment {

        @Test
        void shouldDeleteEveryInvoiceAndReopenFromTheStoredStatus_whenNothingWasSent() {
            Appointment appointment = appointment("BS");
            Billing open = invoice(INVOICE, "O");
            Billing deleted = invoice(SECOND_INVOICE, "D");
            Billingmaster openLine = line(INVOICE, "O");
            when(appointmentDao.findForUpdate(APPOINTMENT)).thenReturn(appointment);
            when(billingDao.findForUpdateByAppointmentNo(APPOINTMENT)).thenReturn(List.of(open, deleted));
            when(billingmasterDao.lockClaimLines(INVOICE)).thenReturn(List.of(openLine));

            // The schedule drew the appointment before it was signed: the stored status decides.
            assertThat(service.unbillAppointment(APPOINTMENT, "B", PROVIDER)).isEqualTo(Outcome.DELETED);

            assertThat(open.getStatus()).isEqualTo("D");
            assertThat(deleted.getStatus()).isEqualTo("D");
            assertThat(openLine.getBillingstatus()).isEqualTo("D");
            // The invoice deleted before is locked with the others but left as it is, lines and all.
            verify(billingmasterDao, never()).lockClaimLines(SECOND_INVOICE);
            assertThat(appointment.getStatus()).isEqualTo("PS");
            assertThat(appointment.getLastUpdateUser()).isEqualTo(PROVIDER);
            InOrder archiveThenSave = inOrder(appointmentArchiveDao, appointmentDao);
            archiveThenSave.verify(appointmentArchiveDao).archiveAppointment(appointment);
            archiveThenSave.verify(appointmentDao).merge(appointment);
            verify(billingmasterDao, never()).update(any(Billingmaster.class));
        }

        @Test
        void shouldLockTheAppointmentFirst_thenInvoicesThenLines() {
            when(appointmentDao.findForUpdate(APPOINTMENT)).thenReturn(appointment("B"));
            when(billingDao.findForUpdateByAppointmentNo(APPOINTMENT)).thenReturn(List.of(invoice(INVOICE, "O")));
            when(billingmasterDao.lockClaimLines(INVOICE)).thenReturn(List.of(line(INVOICE, "O")));

            service.unbillAppointment(APPOINTMENT, "B", PROVIDER);

            InOrder order = inOrder(appointmentDao, billingDao, billingmasterDao);
            order.verify(appointmentDao).findForUpdate(APPOINTMENT);
            order.verify(billingDao).findForUpdateByAppointmentNo(APPOINTMENT);
            order.verify(billingmasterDao).lockClaimLines(INVOICE);
        }

        @ParameterizedTest(name = "line status {0}")
        @ValueSource(strings = {"B", "Z", "S", "E", "C", "A"})
        void shouldChangeNothing_whenALineOfAnyInvoiceWasSentOrPaid(String status) {
            Appointment appointment = appointment("B");
            Billing first = invoice(INVOICE, "O");
            Billing second = invoice(SECOND_INVOICE, "O");
            Billingmaster firstLine = line(INVOICE, "O");
            Billingmaster secondLine = line(SECOND_INVOICE, status);
            when(appointmentDao.findForUpdate(APPOINTMENT)).thenReturn(appointment);
            when(billingDao.findForUpdateByAppointmentNo(APPOINTMENT)).thenReturn(List.of(first, second));
            when(billingmasterDao.lockClaimLines(INVOICE)).thenReturn(List.of(firstLine));
            when(billingmasterDao.lockClaimLines(SECOND_INVOICE)).thenReturn(List.of(secondLine));

            assertThat(service.unbillAppointment(APPOINTMENT, "B", PROVIDER))
                    .isEqualTo(Outcome.REFUSED_SUBMITTED_OR_SETTLED);

            assertThat(first.getStatus()).isEqualTo("O");
            assertThat(second.getStatus()).isEqualTo("O");
            assertThat(firstLine.getBillingstatus()).isEqualTo("O");
            assertThat(secondLine.getBillingstatus()).isEqualTo(status);
            assertThat(appointment.getStatus()).isEqualTo("B");
            verifyNoInteractions(appointmentArchiveDao);
            verify(appointmentDao, never()).merge(any(Appointment.class));
        }

        @Test
        void shouldChangeNothing_whenAnInvoiceWasSettled() {
            Appointment appointment = appointment("B");
            Billing open = invoice(INVOICE, "O");
            Billing settled = invoice(SECOND_INVOICE, "S");
            when(appointmentDao.findForUpdate(APPOINTMENT)).thenReturn(appointment);
            when(billingDao.findForUpdateByAppointmentNo(APPOINTMENT)).thenReturn(List.of(open, settled));
            when(billingmasterDao.lockClaimLines(anyInt())).thenReturn(List.of());

            assertThat(service.unbillAppointment(APPOINTMENT, "B", PROVIDER))
                    .isEqualTo(Outcome.REFUSED_SUBMITTED_OR_SETTLED);

            assertThat(open.getStatus()).isEqualTo("O");
            assertThat(appointment.getStatus()).isEqualTo("B");
            verifyNoInteractions(appointmentArchiveDao);
        }

        @Test
        void shouldReopenFromThePostedStatus_whenNoneIsStored() {
            Appointment appointment = appointment(null);
            when(appointmentDao.findForUpdate(APPOINTMENT)).thenReturn(appointment);
            when(billingDao.findForUpdateByAppointmentNo(APPOINTMENT)).thenReturn(List.of(invoice(INVOICE, "O")));
            when(billingmasterDao.lockClaimLines(INVOICE)).thenReturn(List.of());

            assertThat(service.unbillAppointment(APPOINTMENT, "BV", PROVIDER)).isEqualTo(Outcome.DELETED);

            assertThat(appointment.getStatus()).isEqualTo("PV");
        }

        @Test
        void shouldReopenWithoutStatus_whenNeitherStoredNorPostedHasOne() {
            // ApptStatusData reads a second character; an empty status must not reach it.
            Appointment appointment = appointment("");
            when(appointmentDao.findForUpdate(APPOINTMENT)).thenReturn(appointment);
            when(billingDao.findForUpdateByAppointmentNo(APPOINTMENT)).thenReturn(List.of(invoice(INVOICE, "O")));
            when(billingmasterDao.lockClaimLines(INVOICE)).thenReturn(List.of());

            assertThat(service.unbillAppointment(APPOINTMENT, " ", PROVIDER)).isEqualTo(Outcome.DELETED);

            assertThat(appointment.getStatus()).isEmpty();
        }

        @Test
        void shouldReopenWithoutStatus_whenNoStatusIsStoredOrPosted() {
            // The unbill action posts no status when its request carries none.
            Appointment appointment = appointment(null);
            when(appointmentDao.findForUpdate(APPOINTMENT)).thenReturn(appointment);
            when(billingDao.findForUpdateByAppointmentNo(APPOINTMENT)).thenReturn(List.of(invoice(INVOICE, "O")));
            when(billingmasterDao.lockClaimLines(INVOICE)).thenReturn(List.of());

            assertThat(service.unbillAppointment(APPOINTMENT, null, PROVIDER)).isEqualTo(Outcome.DELETED);

            assertThat(appointment.getStatus()).isEmpty();
            verify(appointmentDao).merge(appointment);
        }

        @Test
        void shouldDeleteTheInvoices_whenTheAppointmentIsGone() {
            Billing invoice = invoice(INVOICE, "O");
            when(billingDao.findForUpdateByAppointmentNo(APPOINTMENT)).thenReturn(List.of(invoice));
            when(billingmasterDao.lockClaimLines(INVOICE)).thenReturn(List.of());

            assertThat(service.unbillAppointment(APPOINTMENT, "B", PROVIDER)).isEqualTo(Outcome.DELETED);

            assertThat(invoice.getStatus()).isEqualTo("D");
            verifyNoInteractions(appointmentArchiveDao);
        }

        @ParameterizedTest(name = "appointment number {0}")
        @ValueSource(ints = {0, -1})
        void shouldLockNothing_whenTheAppointmentNumberIsNotPositive(int appointmentNo) {
            // Every bill made without an appointment is stored with appointment number 0.
            assertThat(service.unbillAppointment(appointmentNo, "B", PROVIDER)).isEqualTo(Outcome.NOT_FOUND);

            verifyNoInteractions(billingDao, billingmasterDao, appointmentDao, appointmentArchiveDao, historyDao);
        }

        @Test
        void shouldLeaveTheAppointmentBilled_whenALineStillCarriesAPayment() {
            Appointment appointment = appointment("B");
            Billing invoice = invoice(INVOICE, "P");
            Billingmaster line = line(INVOICE, 501, "P");
            when(appointmentDao.findForUpdate(APPOINTMENT)).thenReturn(appointment);
            when(billingDao.findForUpdateByAppointmentNo(APPOINTMENT)).thenReturn(List.of(invoice));
            when(billingmasterDao.lockClaimLines(INVOICE)).thenReturn(List.of(line));
            when(historyDao.lockPaymentTotalsByBillingMasterNos(List.of(501)))
                    .thenReturn(Map.of(501, new PaymentTotals(20.0, 20.0)));

            assertThat(service.unbillAppointment(APPOINTMENT, "B", PROVIDER))
                    .isEqualTo(Outcome.REFUSED_PAYMENT_RECORDED);

            assertThat(invoice.getStatus()).isEqualTo("P");
            assertThat(line.getBillingstatus()).isEqualTo("P");
            assertThat(appointment.getStatus()).isEqualTo("B");
            verifyNoInteractions(appointmentArchiveDao);
            verify(appointmentDao, never()).merge(any(Appointment.class));
        }

        @Test
        void shouldReadThePaymentsOfLinesNotYetDeletedOnly_whenALineOfTheBillWasDeletedBefore() {
            // A line deleted with its payments before this check existed must not keep the rest.
            Appointment appointment = appointment("B");
            Billing open = invoice(INVOICE, "P");
            Billingmaster openLine = line(INVOICE, 501, "P");
            Billingmaster deletedLine = line(INVOICE, 502, "D");
            when(appointmentDao.findForUpdate(APPOINTMENT)).thenReturn(appointment);
            when(billingDao.findForUpdateByAppointmentNo(APPOINTMENT)).thenReturn(List.of(open));
            when(billingmasterDao.lockClaimLines(INVOICE)).thenReturn(List.of(openLine, deletedLine));

            assertThat(service.unbillAppointment(APPOINTMENT, "B", PROVIDER)).isEqualTo(Outcome.DELETED);

            verify(historyDao).lockPaymentTotalsByBillingMasterNos(List.of(501));
            assertThat(openLine.getBillingstatus()).isEqualTo("D");
            assertThat(appointment.getStatus()).isEqualTo("P");
        }

        @Test
        void shouldUnbillTheCurrentBillAndLeaveTheEarlierOne_whenAnEarlierBillWasDeleted() {
            // A bill deleted before keeps whatever MSP or a payment did to its lines afterwards,
            // and never keeps the appointment's current bill: its lines are not even read.
            Appointment appointment = appointment("B");
            Billing deleted = invoice(INVOICE, "D");
            Billing open = invoice(SECOND_INVOICE, "O");
            Billingmaster openLine = line(SECOND_INVOICE, 502, "O");
            when(appointmentDao.findForUpdate(APPOINTMENT)).thenReturn(appointment);
            when(billingDao.findForUpdateByAppointmentNo(APPOINTMENT)).thenReturn(List.of(deleted, open));
            when(billingmasterDao.lockClaimLines(SECOND_INVOICE)).thenReturn(List.of(openLine));

            assertThat(service.unbillAppointment(APPOINTMENT, "B", PROVIDER)).isEqualTo(Outcome.DELETED);

            assertThat(open.getStatus()).isEqualTo("D");
            assertThat(openLine.getBillingstatus()).isEqualTo("D");
            assertThat(deleted.getStatus()).isEqualTo("D");
            verify(billingmasterDao, never()).lockClaimLines(INVOICE);
            verify(historyDao).lockPaymentTotalsByBillingMasterNos(List.of(502));
            assertThat(appointment.getStatus()).isEqualTo("P");
        }

        @Test
        void shouldReopenTheAppointment_whenEveryInvoiceWasDeletedBefore() {
            // OSCAR 19 reopened such an appointment too, as when the billing report's unbill link,
            // which leaves the appointment billed, deleted its only invoice.
            Appointment appointment = appointment("B");
            Billing deleted = invoice(INVOICE, "D");
            when(appointmentDao.findForUpdate(APPOINTMENT)).thenReturn(appointment);
            when(billingDao.findForUpdateByAppointmentNo(APPOINTMENT)).thenReturn(List.of(deleted));

            assertThat(service.unbillAppointment(APPOINTMENT, "B", PROVIDER)).isEqualTo(Outcome.DELETED);

            assertThat(deleted.getStatus()).isEqualTo("D");
            assertThat(appointment.getStatus()).isEqualTo("P");
            verifyNoInteractions(billingmasterDao, historyDao);
            verify(appointmentArchiveDao).archiveAppointment(appointment);
        }

        @Test
        void shouldLeaveTheAppointment_whenItHasNoInvoice() {
            Appointment appointment = appointment("B");
            when(appointmentDao.findForUpdate(APPOINTMENT)).thenReturn(appointment);
            when(billingDao.findForUpdateByAppointmentNo(APPOINTMENT)).thenReturn(List.of());

            assertThat(service.unbillAppointment(APPOINTMENT, "B", PROVIDER)).isEqualTo(Outcome.NOT_FOUND);

            assertThat(appointment.getStatus()).isEqualTo("B");
            verifyNoInteractions(appointmentArchiveDao, billingmasterDao);
        }
    }

    private static Billing invoice(int billingNo, String status) {
        Billing invoice = new Billing();
        ReflectionTestUtils.setField(invoice, "id", billingNo);
        invoice.setStatus(status);
        return invoice;
    }

    private static Billingmaster line(int billingNo, String status) {
        Billingmaster line = new Billingmaster();
        line.setBillingNo(billingNo);
        line.setBillingstatus(status);
        return line;
    }

    private static Billingmaster line(int billingNo, int lineNo, String status) {
        Billingmaster line = line(billingNo, status);
        line.setBillingmasterNo(lineNo);
        return line;
    }

    private static Appointment appointment(String status) {
        Appointment appointment = new Appointment();
        appointment.setId(APPOINTMENT);
        appointment.setStatus(status);
        return appointment;
    }
}

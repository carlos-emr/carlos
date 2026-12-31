/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRecordService.UnbillOutcome;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * A bill that is taken back before it is sent.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("billing")
@DisplayName("Taking an Ontario bill back")
class ClaimUnbillServiceUnitTest {

    private static final String PROVIDER = "999998";
    private static final int APPOINTMENT = 456;
    private static final int PATIENT = 985_562;

    private final BillingCorrectionRecordService claims = mock(BillingCorrectionRecordService.class);
    private final BillingDao olderBills = mock(BillingDao.class);
    private final OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
    private final AppointmentArchiveDao archive = mock(AppointmentArchiveDao.class);
    private final RecordingTransactionManager transactions = new RecordingTransactionManager();
    private final ClaimUnbillService service = proxy(new ClaimUnbillService(claims, olderBills, appointments, archive));
    private String configured;

    /** The service as Spring hands it out, with its transactions. */
    private ClaimUnbillService proxy(ClaimUnbillService target) {
        ProxyFactory factory = new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (ClaimUnbillService) factory.getProxy();
    }

    @BeforeEach
    void rememberTheSetting() {
        configured = CarlosProperties.getInstance().getProperty("isNewONbilling");
        useClaims(true);
    }

    @AfterEach
    void restoreTheSetting() {
        if (configured == null) {
            CarlosProperties.getInstance().remove("isNewONbilling");
        } else {
            CarlosProperties.getInstance().setProperty("isNewONbilling", configured);
        }
    }

    private static void useClaims(boolean claims) {
        CarlosProperties.getInstance().setProperty("isNewONbilling", String.valueOf(claims));
    }

    private static Billing olderBill(String status) {
        Billing bill = new Billing();
        bill.setStatus(status);
        return bill;
    }

    @Nested
    @DisplayName("one bill")
    class OneBill {

        @ParameterizedTest
        @CsvSource({"DELETED, true", "ALREADY_DELETED, true", "REFUSED_BILLED_OR_SETTLED, true", "NOT_FOUND, true",
                "DELETED, false", "ALREADY_DELETED, false", "REFUSED_BILLED_OR_SETTLED, false", "NOT_FOUND, false"})
        void shouldReportWhatBecameOfTheClaim_whateverTheClinicBillsWith(UnbillOutcome outcome, boolean usesClaims) {
            useClaims(usesClaims);
            when(claims.unbillClaimOfPatient(42, PATIENT, PROVIDER)).thenReturn(outcome);

            assertThat(service.unbill(42, PATIENT, PROVIDER)).isEqualTo(outcome);

            assertThat(transactions.commits).isEqualTo(1);
        }

        @Test
        @DisplayName("should leave an older bill alone that has the number of the claim: it can be the bill of another patient")
        void shouldLeaveTheOlderBill_whenItHasTheNumberOfTheClaim() {
            useClaims(false);
            Billing ofAnotherPatient = olderBill("O");
            ofAnotherPatient.setDemographicNo(985_563);
            when(olderBills.findForUpdate(42)).thenReturn(ofAnotherPatient);
            when(claims.unbillClaimOfPatient(42, PATIENT, PROVIDER)).thenReturn(UnbillOutcome.DELETED);

            assertThat(service.unbill(42, PATIENT, PROVIDER)).isEqualTo(UnbillOutcome.DELETED);

            assertThat(ofAnotherPatient.getStatus()).isEqualTo("O");
            verifyNoInteractions(olderBills);
            verify(claims).unbillClaimOfPatient(42, PATIENT, PROVIDER);
        }
    }

    @Nested
    @DisplayName("the bills of an appointment")
    class BillsOfAnAppointment {

        private final Appointment appointment = new Appointment();

        @BeforeEach
        void storeTheAppointment() {
            when(appointments.findForUpdate(APPOINTMENT)).thenReturn(appointment);
            when(claims.unbillAppointmentClaims(APPOINTMENT, PROVIDER)).thenReturn(UnbillOutcome.DELETED);
        }

        private void assertAppointmentLeftAsItWas() {
            verifyNoInteractions(archive);
            verify(appointments, never()).merge(any(Appointment.class));
        }

        @ParameterizedTest
        @ValueSource(strings = {"REFUSED_BILLED_OR_SETTLED", "NOT_FOUND"})
        void shouldLeaveTheAppointmentBilled_whenNoClaimWasDeleted(String outcome) {
            when(claims.unbillAppointmentClaims(APPOINTMENT, PROVIDER)).thenReturn(UnbillOutcome.valueOf(outcome));

            assertThat(service.unbillAppointment(APPOINTMENT, "B", PROVIDER)).isEqualTo(UnbillOutcome.valueOf(outcome));

            assertAppointmentLeftAsItWas();
        }

        @Test
        void shouldReopenTheAppointment_whenItsClaimsWereDeleted() {
            assertThat(service.unbillAppointment(APPOINTMENT, "B", PROVIDER)).isEqualTo(UnbillOutcome.DELETED);

            verify(archive).archiveAppointment(appointment);
            verify(appointments).merge(appointment);
            assertThat(appointment.getLastUpdateUser()).isEqualTo(PROVIDER);
            // No status is stored, so the one on the page counts.
            assertThat(appointment.getStatus()).isEqualTo("P");
            assertThat(transactions.commits).isEqualTo(1);
        }

        @Test
        void shouldLockTheAppointment_beforeItReadsAnyBill() {
            service.unbillAppointment(APPOINTMENT, "B", PROVIDER);

            // The save of a bill takes this lock before it stores a claim.
            InOrder order = inOrder(appointments, olderBills, claims);
            order.verify(appointments).findForUpdate(APPOINTMENT);
            order.verify(olderBills).findForUpdateByAppointmentNo(APPOINTMENT);
            order.verify(claims).unbillAppointmentClaims(APPOINTMENT, PROVIDER);
            order.verify(appointments).merge(any(Appointment.class));
            verify(appointments, never()).find(anyInt());
        }

        @Test
        void shouldReopenFromTheStoredStatus_whenThePageShowedAnOlderOne() {
            appointment.setStatus("BS");

            service.unbillAppointment(APPOINTMENT, "B", PROVIDER);

            assertThat(appointment.getStatus()).isEqualTo("PS");
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " "})
        void shouldLeaveNoStatus_whenTheStoredOneIsBlank(String stored) {
            appointment.setStatus(stored);

            assertThat(service.unbillAppointment(APPOINTMENT, "BS", PROVIDER)).isEqualTo(UnbillOutcome.DELETED);

            // What a page showed earlier may not mark the visit signed or verified.
            assertThat(appointment.getStatus()).isEmpty();
        }

        @Test
        void shouldRollTheDeletedClaimsBack_whenTheAppointmentCannotBeReopened() {
            doThrow(new IllegalStateException("FAKE failure")).when(appointments).merge(appointment);

            assertThatThrownBy(() -> service.unbillAppointment(APPOINTMENT, "B", PROVIDER))
                    .isInstanceOf(IllegalStateException.class);

            assertThat(transactions.rollbacks).isEqualTo(1);
            assertThat(transactions.commits).isZero();
        }

        @ParameterizedTest
        @ValueSource(strings = {"B", "S"})
        void shouldRefuseBeforeAnyClaimIsDeleted_whenAnOlderBillIsBilledOrSettled(String status) {
            when(olderBills.findForUpdateByAppointmentNo(APPOINTMENT)).thenReturn(List.of(olderBill(status), olderBill("O")));

            assertThat(service.unbillAppointment(APPOINTMENT, "B", PROVIDER))
                    .isEqualTo(UnbillOutcome.REFUSED_BILLED_OR_SETTLED);

            verify(claims, never()).unbillAppointmentClaims(anyInt(), anyString());
            assertAppointmentLeftAsItWas();
        }

        @Test
        void shouldDeleteTheOlderBillAndReopenTheAppointment_whenTheClinicBillsThatWay() {
            useClaims(false);
            Billing bill = olderBill("A");
            when(olderBills.findForUpdateByAppointmentNo(APPOINTMENT)).thenReturn(List.of(bill));
            when(claims.unbillAppointmentClaims(APPOINTMENT, PROVIDER)).thenReturn(UnbillOutcome.NOT_FOUND);

            assertThat(service.unbillAppointment(APPOINTMENT, "B", PROVIDER)).isEqualTo(UnbillOutcome.DELETED);

            assertThat(bill.getStatus()).isEqualTo("D");
            verify(olderBills).merge(bill);
            verify(archive).archiveAppointment(appointment);
            verify(appointments).merge(appointment);
        }

        @Test
        @DisplayName("should take the claim back with the older bill: \"B\" saves a claim whatever the clinic bills with")
        void shouldTakeTheClaimBack_whenTheOlderBillWasDeletedAndTheVisitBilledAgain() {
            useClaims(false);
            when(olderBills.findForUpdateByAppointmentNo(APPOINTMENT)).thenReturn(List.of(olderBill("D")));
            when(claims.unbillAppointmentClaims(APPOINTMENT, PROVIDER)).thenReturn(UnbillOutcome.DELETED);

            assertThat(service.unbillAppointment(APPOINTMENT, "B", PROVIDER)).isEqualTo(UnbillOutcome.DELETED);

            verify(claims).unbillAppointmentClaims(APPOINTMENT, PROVIDER);
            verify(appointments).merge(appointment);
        }

        @Test
        void shouldLeaveTheOlderBillAndTheAppointment_whenTheClaimWasSent() {
            useClaims(false);
            Billing bill = olderBill("O");
            when(olderBills.findForUpdateByAppointmentNo(APPOINTMENT)).thenReturn(List.of(bill));
            when(claims.unbillAppointmentClaims(APPOINTMENT, PROVIDER)).thenReturn(UnbillOutcome.REFUSED_BILLED_OR_SETTLED);

            assertThat(service.unbillAppointment(APPOINTMENT, "B", PROVIDER)).isEqualTo(UnbillOutcome.REFUSED_BILLED_OR_SETTLED);

            assertThat(bill.getStatus()).isEqualTo("O");
            assertAppointmentLeftAsItWas();
        }

        @Test
        void shouldTakeTheClaimBack_whenThereIsNoOlderBill() {
            useClaims(false);
            when(olderBills.findForUpdateByAppointmentNo(APPOINTMENT)).thenReturn(List.of());
            when(claims.unbillAppointmentClaims(APPOINTMENT, PROVIDER)).thenReturn(UnbillOutcome.DELETED);

            assertThat(service.unbillAppointment(APPOINTMENT, "B", PROVIDER)).isEqualTo(UnbillOutcome.DELETED);

            verify(appointments).merge(appointment);
        }

        @Test
        @DisplayName("should delete every older bill of the appointment, because it is no longer billed afterwards")
        void shouldDeleteEveryOlderBill_whenTheAppointmentHasSeveral() {
            useClaims(false);
            Billing first = olderBill("O");
            Billing deleted = olderBill("D");
            Billing last = olderBill("O");
            when(olderBills.findForUpdateByAppointmentNo(APPOINTMENT)).thenReturn(List.of(first, deleted, last));

            assertThat(service.unbillAppointment(APPOINTMENT, "B", PROVIDER)).isEqualTo(UnbillOutcome.DELETED);

            assertThat(List.of(first, last)).extracting(Billing::getStatus).containsOnly("D");
            verify(olderBills).merge(first);
            verify(olderBills).merge(last);
            verify(olderBills, never()).merge(deleted);
        }

        @Test
        @DisplayName("should reopen an appointment that is billed although its older bills are deleted: the page says that the bill is removed")
        void shouldReopenTheAppointment_whenItsOlderBillsAreDeletedAlready() {
            useClaims(false);
            Billing deleted = olderBill("D");
            when(olderBills.findForUpdateByAppointmentNo(APPOINTMENT)).thenReturn(List.of(deleted));

            assertThat(service.unbillAppointment(APPOINTMENT, "B", PROVIDER)).isEqualTo(UnbillOutcome.DELETED);

            verify(olderBills, never()).merge(deleted);
            verify(archive).archiveAppointment(appointment);
            verify(appointments).merge(appointment);
        }

        @Test
        void shouldLeaveTheAppointmentAsItIs_whenItHasNoOlderBill() {
            useClaims(false);
            when(olderBills.findForUpdateByAppointmentNo(APPOINTMENT)).thenReturn(List.of());
            when(claims.unbillAppointmentClaims(APPOINTMENT, PROVIDER)).thenReturn(UnbillOutcome.NOT_FOUND);

            assertThat(service.unbillAppointment(APPOINTMENT, "t", PROVIDER)).isEqualTo(UnbillOutcome.NOT_FOUND);

            assertAppointmentLeftAsItWas();
        }

        @ParameterizedTest
        @DisplayName("should leave the bills that belong to no appointment, which are stored with the number 0")
        @ValueSource(ints = {0, -1})
        void shouldLeaveBillsWithoutAnAppointment_whenTheNumberIsNotPositive(int appointmentNo) {
            for (boolean usesClaims : new boolean[] {true, false}) {
                useClaims(usesClaims);

                assertThat(service.unbillAppointment(appointmentNo, "B", PROVIDER)).isEqualTo(UnbillOutcome.NOT_FOUND);
            }

            verifyNoInteractions(claims, olderBills, appointments, archive);
        }

        @Test
        void shouldDeleteTheClaims_whenTheAppointmentIsGone() {
            when(appointments.findForUpdate(APPOINTMENT)).thenReturn(null);

            assertThat(service.unbillAppointment(APPOINTMENT, "B", PROVIDER)).isEqualTo(UnbillOutcome.DELETED);

            assertAppointmentLeftAsItWas();
        }
    }
}

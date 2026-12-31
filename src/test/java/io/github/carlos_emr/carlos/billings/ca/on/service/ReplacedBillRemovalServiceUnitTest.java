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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRecordService.UnbillOutcome;
import io.github.carlos_emr.carlos.billings.ca.on.service.ReplacedBillRemovalService.Outcome;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Which bill goes when a new one replaces it, and which bill stays.
 *
 * @since 2026-04-30
 */
@DisplayName("Removal of the bill that a new one replaces")
@Tag("unit")
@Tag("billing")
class ReplacedBillRemovalServiceUnitTest {

    private final BillingDao olderBills = mock(BillingDao.class);
    private final BillingCorrectionRecordService claims = mock(BillingCorrectionRecordService.class);

    @ParameterizedTest
    @DisplayName("a bill that the form names is a claim, whatever the clinic bills with: an older bill with its number stays")
    @CsvSource({"true, DELETED, GONE", "true, ALREADY_DELETED, GONE", "true, REFUSED_BILLED_OR_SETTLED, REFUSED",
            "true, NOT_FOUND, FAILED", "false, DELETED, GONE", "false, ALREADY_DELETED, GONE",
            "false, REFUSED_BILLED_OR_SETTLED, REFUSED", "false, NOT_FOUND, FAILED"})
    void shouldTakeTheClaim_whenTheFormNamesABill(String ontarioBilling, UnbillOutcome claim, Outcome outcome) {
        Billing ofAnotherPatient = legacyBill(42, "O");
        when(olderBills.findForUpdate(42)).thenReturn(ofAnotherPatient);
        when(claims.unbillClaim(42, "999")).thenReturn(claim);

        assertThat(remove(ontarioBilling, "42", "880")).isEqualTo(outcome);

        verify(claims).unbillClaim(42, "999");
        verify(ofAnotherPatient, never()).setStatus(any());
        verifyNoInteractions(olderBills);
    }

    @Test
    @DisplayName("a new bill's empty old-bill fields leave nothing to replace, not a refusal")
    void shouldRemoveNothing_whenNoBillIsNamed() {
        // What billingON.jsp posts for a bill with no predecessor: both hidden fields present and empty.
        assertThat(removeClaim("", null)).isEqualTo(Outcome.GONE);
        verify(olderBills, never()).merge(any());
        verify(claims, never()).deleteBilling(any(), any(), any());
    }

    @Test
    @DisplayName("older bills: an appointment with no earlier bill and an empty status also has nothing to replace")
    void shouldRemoveNothing_whenTheAppointmentHasNoOlderBill() {
        when(olderBills.findForUpdateByAppointmentNo(880)).thenReturn(List.of());

        assertThat(removeOlderBill("880")).isEqualTo(Outcome.GONE);
        verify(olderBills, never()).merge(any());
    }

    @ParameterizedTest
    @DisplayName("older bills: an earlier bill that is billed or settled still blocks the replacement")
    @ValueSource(strings = {"B", "B001", "S"})
    void shouldRefuse_whenTheOlderBillOfTheAppointmentIsBilled(String status) {
        Billing billed = legacyBill(42, status);
        when(olderBills.findForUpdateByAppointmentNo(880)).thenReturn(List.of(billed));

        assertThat(removeOlderBill("880")).isEqualTo(Outcome.REFUSED);
        verify(olderBills, never()).merge(any());
    }

    @Test
    @DisplayName("older bills: a bill made without an appointment does not replace the last such bill")
    void shouldLeaveLegacyBillsAlone_whenTheBillHasNoAppointment() {
        Billing earlier = legacyBill(42, "O");
        when(olderBills.findForUpdateByAppointmentNo(0)).thenReturn(List.of(earlier));
        when(olderBills.findForUpdate(42)).thenReturn(earlier);

        assertThat(removeOlderBill("0")).isEqualTo(Outcome.GONE);
        verify(olderBills, never()).findForUpdateByAppointmentNo(anyInt());
        verify(olderBills, never()).merge(any());
    }

    @Test
    @DisplayName("new billing: a bill made without an appointment replaces no claim, whatever legacy bills exist")
    void shouldReplaceNoClaim_whenANewBillHasNoAppointment() {
        // A migrated legacy bill made without an appointment, whose id is also a claim's id.
        Billing legacy = legacyBill(42, "O");
        when(olderBills.findForUpdateByAppointmentNo(0)).thenReturn(List.of(legacy));
        when(claims.deleteBilling(anyString(), anyString(), anyString())).thenReturn(true);
        when(claims.unbillClaim(anyInt(), anyString())).thenReturn(UnbillOutcome.DELETED);

        assertThat(removeClaim("", "0")).isEqualTo(Outcome.GONE);
        verify(olderBills, never()).findForUpdateByAppointmentNo(anyInt());
        verify(claims, never()).deleteBilling(any(), any(), any());
        verify(claims, never()).unbillClaim(anyInt(), any());
    }

    @Test
    @DisplayName("new billing: an appointment's legacy bill is not taken for a claim to replace")
    void shouldReplaceNoClaim_whenOnlyALegacyBillHasTheAppointment() {
        Billing legacy = legacyBill(42, "O");
        when(olderBills.findForUpdateByAppointmentNo(880)).thenReturn(List.of(legacy));
        when(claims.deleteBilling(anyString(), anyString(), anyString())).thenReturn(true);
        when(claims.unbillClaim(anyInt(), anyString())).thenReturn(UnbillOutcome.DELETED);

        assertThat(removeClaim("", "880")).isEqualTo(Outcome.GONE);
        verify(claims, never()).deleteBilling(any(), any(), any());
        verify(claims, never()).unbillClaim(anyInt(), any());
    }

    @Test
    @DisplayName("new billing: the claim the form names is deleted through the locked unbill")
    void shouldUnbillTheNamedClaim_whenItIsOpen() {
        when(claims.unbillClaim(42, "999")).thenReturn(UnbillOutcome.DELETED);

        assertThat(removeClaim("42", null)).isEqualTo(Outcome.GONE);
        verify(claims).unbillClaim(42, "999");
    }

    @Test
    @DisplayName("new billing: a claim settled since the form was opened is not replaced")
    void shouldRefuseToReplace_whenTheNamedClaimIsSettled() {
        when(claims.deleteBilling(anyString(), anyString(), anyString())).thenReturn(true);
        when(claims.unbillClaim(42, "999")).thenReturn(UnbillOutcome.REFUSED_BILLED_OR_SETTLED);

        assertThat(removeClaim("42", null)).isEqualTo(Outcome.REFUSED);
        verify(claims, never()).deleteBilling(any(), any(), any());
    }

    @Test
    @DisplayName("new billing: a claim already deleted, as read under the lock, leaves nothing to replace")
    void shouldRemoveNothing_whenTheNamedClaimIsAlreadyDeleted() {
        when(claims.unbillClaim(42, "999")).thenReturn(UnbillOutcome.ALREADY_DELETED);

        assertThat(removeClaim("42", null)).isEqualTo(Outcome.GONE);
        verify(claims).unbillClaim(42, "999");
        verify(claims, never()).getBillingNoStatusByBillNo(any());
        verify(claims, never()).deleteBilling(any(), any(), any());
    }

    @Test
    @DisplayName("new billing: a form naming no stored claim is an error, not a crash")
    void shouldFail_whenTheNamedClaimDoesNotExist() {
        when(claims.unbillClaim(42, "999")).thenReturn(UnbillOutcome.NOT_FOUND);

        assertThat(removeClaim("42", null)).isEqualTo(Outcome.FAILED);
        verify(claims, never()).deleteBilling(any(), any(), any());
    }

    @Test
    @DisplayName("new billing: a non-numeric claim number is an error and unbills nothing")
    void shouldFail_whenTheNumberOfTheClaimIsNoNumber() {
        assertThat(removeClaim("4x2", null)).isEqualTo(Outcome.FAILED);
        verify(claims, never()).unbillClaim(anyInt(), any());
    }

    @Test
    @DisplayName("older bills: an appointment's earlier bill with no stored status is not replaced")
    void shouldRefuse_whenTheOlderBillOfTheAppointmentHasNoStatus() {
        Billing unknown = legacyBill(42, null);
        when(olderBills.findForUpdateByAppointmentNo(880)).thenReturn(List.of(unknown));

        assertThat(removeOlderBill("880")).isEqualTo(Outcome.REFUSED);
        verify(olderBills, never()).merge(any());
    }

    @Test
    void shouldDeleteTheLastOlderBillOfTheAppointment_whenTheFormNamesNone() {
        Billing earlier = legacyBill(41, "S");
        Billing last = new Billing();
        last.setStatus("O");
        when(olderBills.findForUpdateByAppointmentNo(880)).thenReturn(List.of(earlier, last));

        assertThat(removeOlderBill("880")).isEqualTo(Outcome.GONE);

        assertThat(last.getStatus()).isEqualTo("D");
        verify(olderBills).merge(last);
    }

    private Outcome removeClaim(String claimNo, String appointmentNo) {
        return remove("true", claimNo, appointmentNo);
    }

    /** Without the Ontario billing, for a form that names no bill. */
    private Outcome removeOlderBill(String appointmentNo) {
        return remove("false", "", appointmentNo);
    }

    private Outcome remove(String ontarioBilling, String claimNo, String appointmentNo) {
        CarlosProperties settings = mock(CarlosProperties.class);
        when(settings.getProperty("isNewONbilling", "")).thenReturn(ontarioBilling);
        try (MockedStatic<CarlosProperties> clinic = mockStatic(CarlosProperties.class)) {
            clinic.when(CarlosProperties::getInstance).thenReturn(settings);
            return new ReplacedBillRemovalService(olderBills, claims).remove(claimNo, appointmentNo, "999");
        }
    }

    private static Billing legacyBill(int id, String status) {
        Billing bill = mock(Billing.class);
        when(bill.getId()).thenReturn(id);
        when(bill.getStatus()).thenReturn(status);
        return bill;
    }
}

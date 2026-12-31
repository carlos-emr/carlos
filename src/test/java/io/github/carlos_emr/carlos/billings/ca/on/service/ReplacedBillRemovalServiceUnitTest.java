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

    @Test
    @DisplayName("older bills: a posted billed status refuses the replacement")
    void shouldRefuse_whenTheOlderBillWasShownAsBilled() {
        assertThat(removeOlderBill("42", "B001", null)).isEqualTo(Outcome.REFUSED);
        verify(olderBills, never()).merge(any());
    }

    @Test
    @DisplayName("new billing: a stale posted billed status does not decide; the stored status does")
    void shouldUnbillTheNamedClaim_whenOnlyThePostedStatusIsBilled() {
        when(claims.unbillClaim(42, "999")).thenReturn(UnbillOutcome.DELETED);

        assertThat(removeClaim("42", "B", null)).isEqualTo(Outcome.GONE);
        verify(claims).unbillClaim(42, "999");
    }

    @Test
    @DisplayName("a new bill's empty old-bill fields leave nothing to replace, not a refusal")
    void shouldRemoveNothing_whenNoBillIsNamed() {
        // What billingON.jsp posts for a bill with no predecessor: both hidden fields present and empty.
        assertThat(removeClaim("", "", null)).isEqualTo(Outcome.GONE);
        verify(olderBills, never()).merge(any());
        verify(claims, never()).deleteBilling(any(), any(), any());
    }

    @Test
    @DisplayName("older bills: an appointment with no earlier bill and an empty status also has nothing to replace")
    void shouldRemoveNothing_whenTheAppointmentHasNoOlderBill() {
        when(olderBills.findForUpdateByAppointmentNo(880)).thenReturn(List.of());

        assertThat(removeOlderBill("", "", "880")).isEqualTo(Outcome.GONE);
        verify(olderBills, never()).merge(any());
    }

    @Test
    @DisplayName("older bills: an earlier bill that has already been billed still blocks the replacement")
    void shouldRefuse_whenTheOlderBillOfTheAppointmentIsBilled() {
        Billing billed = legacyBill(42, "B");
        when(olderBills.findForUpdateByAppointmentNo(880)).thenReturn(List.of(billed));

        assertThat(removeOlderBill("", "", "880")).isEqualTo(Outcome.REFUSED);
        verify(olderBills, never()).merge(any());
    }

    @Test
    @DisplayName("older bills: a bill made without an appointment does not replace the last such bill")
    void shouldLeaveLegacyBillsAlone_whenTheBillHasNoAppointment() {
        Billing earlier = legacyBill(42, "O");
        when(olderBills.findForUpdateByAppointmentNo(0)).thenReturn(List.of(earlier));
        when(olderBills.findForUpdate(42)).thenReturn(earlier);

        assertThat(removeOlderBill("", "", "0")).isEqualTo(Outcome.GONE);
        verify(olderBills, never()).findForUpdateByAppointmentNo(anyInt());
        verify(olderBills, never()).merge(any());
    }

    @Test
    @DisplayName("older bills: a settled bill named by the form is not replaced")
    void shouldRefuseToReplace_whenTheLegacyBillIsSettled() {
        Billing settled = legacyBill(42, "S");
        when(olderBills.findForUpdate(42)).thenReturn(settled);

        assertThat(removeOlderBill("42", "O", null)).isEqualTo(Outcome.REFUSED);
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

        assertThat(removeClaim("", "", "0")).isEqualTo(Outcome.GONE);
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

        assertThat(removeClaim("", "", "880")).isEqualTo(Outcome.GONE);
        verify(claims, never()).deleteBilling(any(), any(), any());
        verify(claims, never()).unbillClaim(anyInt(), any());
    }

    @Test
    @DisplayName("new billing: the claim the form names is deleted through the locked unbill")
    void shouldUnbillTheNamedClaim_whenItIsOpen() {
        when(claims.unbillClaim(42, "999")).thenReturn(UnbillOutcome.DELETED);

        assertThat(removeClaim("42", "O", null)).isEqualTo(Outcome.GONE);
        verify(claims).unbillClaim(42, "999");
    }

    @Test
    @DisplayName("new billing: a claim settled since the form was opened is not replaced")
    void shouldRefuseToReplace_whenTheNamedClaimIsSettled() {
        when(claims.deleteBilling(anyString(), anyString(), anyString())).thenReturn(true);
        when(claims.unbillClaim(42, "999")).thenReturn(UnbillOutcome.REFUSED_BILLED_OR_SETTLED);

        assertThat(removeClaim("42", "O", null)).isEqualTo(Outcome.REFUSED);
        verify(claims, never()).deleteBilling(any(), any(), any());
    }

    @Test
    @DisplayName("new billing: a claim already deleted, as read under the lock, leaves nothing to replace")
    void shouldRemoveNothing_whenTheNamedClaimIsAlreadyDeleted() {
        when(claims.unbillClaim(42, "999")).thenReturn(UnbillOutcome.ALREADY_DELETED);

        assertThat(removeClaim("42", "O", null)).isEqualTo(Outcome.GONE);
        verify(claims).unbillClaim(42, "999");
        verify(claims, never()).getBillingNoStatusByBillNo(any());
        verify(claims, never()).deleteBilling(any(), any(), any());
    }

    @Test
    @DisplayName("new billing: a form naming no stored claim is an error, not a crash")
    void shouldFail_whenTheNamedClaimDoesNotExist() {
        when(claims.unbillClaim(42, "999")).thenReturn(UnbillOutcome.NOT_FOUND);

        assertThat(removeClaim("42", "O", null)).isEqualTo(Outcome.FAILED);
        verify(claims, never()).deleteBilling(any(), any(), any());
    }

    @Test
    @DisplayName("new billing: a non-numeric claim number is an error and unbills nothing")
    void shouldFail_whenTheNumberOfTheClaimIsNoNumber() {
        assertThat(removeClaim("4x2", "O", null)).isEqualTo(Outcome.FAILED);
        verify(claims, never()).unbillClaim(anyInt(), any());
    }

    @Test
    @DisplayName("older bills: a named bill posted with an empty status is not replaced")
    void shouldRefuse_whenTheOlderBillWasShownWithoutAStatus() {
        assertThat(removeOlderBill("42", "", null)).isEqualTo(Outcome.REFUSED);
        verify(olderBills, never()).findForUpdate(anyInt());
        verify(olderBills, never()).merge(any());
    }

    @Test
    @DisplayName("older bills: an appointment's earlier bill with no stored status is not replaced")
    void shouldRefuse_whenTheOlderBillOfTheAppointmentHasNoStatus() {
        Billing unknown = legacyBill(42, null);
        when(olderBills.findForUpdateByAppointmentNo(880)).thenReturn(List.of(unknown));

        assertThat(removeOlderBill("", "", "880")).isEqualTo(Outcome.REFUSED);
        verify(olderBills, never()).merge(any());
    }

    @Test
    @DisplayName("older bills: a form naming no stored bill is an error and deletes nothing")
    void shouldFail_whenTheOlderBillDoesNotExist() {
        when(olderBills.findForUpdate(42)).thenReturn(null);

        assertThat(removeOlderBill("42", "O", null)).isEqualTo(Outcome.FAILED);
        verify(olderBills, never()).merge(any());
    }

    @Test
    @DisplayName("older bills: a non-numeric bill number is an error and deletes nothing")
    void shouldFail_whenTheNumberOfTheOlderBillIsNoNumber() {
        assertThat(removeOlderBill("4x2", "O", null)).isEqualTo(Outcome.FAILED);
        verify(olderBills, never()).findForUpdate(anyInt());
        verify(olderBills, never()).merge(any());
    }

    @Test
    void shouldDeleteTheOlderBill_whichTheFormNames() {
        Billing open = new Billing();
        open.setStatus("O");
        when(olderBills.findForUpdate(42)).thenReturn(open);

        assertThat(removeOlderBill("42", "O", "880")).isEqualTo(Outcome.GONE);

        assertThat(open.getStatus()).isEqualTo("D");
        verify(olderBills).merge(open);
    }

    @Test
    void shouldDeleteTheLastOlderBillOfTheAppointment_whenTheFormNamesNone() {
        Billing earlier = legacyBill(41, "S");
        Billing last = new Billing();
        last.setStatus("O");
        when(olderBills.findForUpdateByAppointmentNo(880)).thenReturn(List.of(earlier, last));

        assertThat(removeOlderBill("", "", "880")).isEqualTo(Outcome.GONE);

        assertThat(last.getStatus()).isEqualTo("D");
        verify(olderBills).merge(last);
    }

    private Outcome removeClaim(String billNo, String shownStatus, String appointmentNo) {
        return remove("true", billNo, shownStatus, appointmentNo);
    }

    private Outcome removeOlderBill(String billNo, String shownStatus, String appointmentNo) {
        return remove("false", billNo, shownStatus, appointmentNo);
    }

    private Outcome remove(String ontarioBilling, String billNo, String shownStatus, String appointmentNo) {
        CarlosProperties settings = mock(CarlosProperties.class);
        when(settings.getProperty("isNewONbilling", "")).thenReturn(ontarioBilling);
        try (MockedStatic<CarlosProperties> clinic = mockStatic(CarlosProperties.class)) {
            clinic.when(CarlosProperties::getInstance).thenReturn(settings);
            return new ReplacedBillRemovalService(olderBills, claims).remove(billNo, shownStatus, appointmentNo, "999");
        }
    }

    private static Billing legacyBill(int id, String status) {
        Billing bill = mock(Billing.class);
        when(bill.getId()).thenReturn(id);
        when(bill.getStatus()).thenReturn(status);
        return bill;
    }
}

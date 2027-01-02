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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRecordService.UnbillOutcome;
import io.github.carlos_emr.carlos.billings.ca.on.service.ReplacedBillRemovalService.Outcome;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Which claim goes when a new bill replaces it, and which claim stays.
 *
 * @since 2026-04-30
 */
@DisplayName("Removal of the bill that a new one replaces")
@Tag("unit")
@Tag("billing")
class ReplacedBillRemovalServiceUnitTest {

    private final BillingCorrectionRecordService claims = mock(BillingCorrectionRecordService.class);
    private final ReplacedBillRemovalService service = new ReplacedBillRemovalService(claims);

    @ParameterizedTest
    @DisplayName("a bill that the form names is unbilled as a claim")
    @CsvSource({"DELETED, GONE", "ALREADY_DELETED, GONE", "REFUSED_BILLED_OR_SETTLED, REFUSED", "NOT_FOUND, FAILED"})
    void shouldTakeTheClaim_whenTheFormNamesABill(UnbillOutcome claim, Outcome outcome) {
        when(claims.unbillClaim(42, "999")).thenReturn(claim);

        assertThat(service.remove("42", "880", "999")).isEqualTo(outcome);

        verify(claims).unbillClaim(42, "999");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"null"})
    @DisplayName("a new bill with no replaced claim number leaves nothing to replace")
    void shouldRemoveNothing_whenNoBillIsNamed(String claimNo) {
        assertThat(service.remove(claimNo, "880", "999")).isEqualTo(Outcome.GONE);
        verify(claims, never()).deleteBilling(any(), any(), any());
        verify(claims, never()).unbillClaim(anyInt(), any());
    }

    @Test
    @DisplayName("a bill made without an appointment replaces no claim")
    void shouldReplaceNoClaim_whenANewBillHasNoAppointment() {
        when(claims.deleteBilling(anyString(), anyString(), anyString())).thenReturn(true);
        when(claims.unbillClaim(anyInt(), anyString())).thenReturn(UnbillOutcome.DELETED);

        assertThat(service.remove("", "0", "999")).isEqualTo(Outcome.GONE);
        verify(claims, never()).deleteBilling(any(), any(), any());
        verify(claims, never()).unbillClaim(anyInt(), any());
    }

    @Test
    @DisplayName("the claim the form names is deleted through the locked unbill")
    void shouldUnbillTheNamedClaim_whenItIsOpen() {
        when(claims.unbillClaim(42, "999")).thenReturn(UnbillOutcome.DELETED);

        assertThat(service.remove("42", null, "999")).isEqualTo(Outcome.GONE);
        verify(claims).unbillClaim(42, "999");
    }

    @Test
    @DisplayName("a claim settled since the form was opened is not replaced")
    void shouldRefuseToReplace_whenTheNamedClaimIsSettled() {
        when(claims.deleteBilling(anyString(), anyString(), anyString())).thenReturn(true);
        when(claims.unbillClaim(42, "999")).thenReturn(UnbillOutcome.REFUSED_BILLED_OR_SETTLED);

        assertThat(service.remove("42", null, "999")).isEqualTo(Outcome.REFUSED);
        verify(claims, never()).deleteBilling(any(), any(), any());
    }

    @Test
    @DisplayName("a claim already deleted, as read under the lock, leaves nothing to replace")
    void shouldRemoveNothing_whenTheNamedClaimIsAlreadyDeleted() {
        when(claims.unbillClaim(42, "999")).thenReturn(UnbillOutcome.ALREADY_DELETED);

        assertThat(service.remove("42", null, "999")).isEqualTo(Outcome.GONE);
        verify(claims).unbillClaim(42, "999");
        verify(claims, never()).getBillingNoStatusByBillNo(any());
        verify(claims, never()).deleteBilling(any(), any(), any());
    }

    @Test
    @DisplayName("a form naming no stored claim is an error, not a crash")
    void shouldFail_whenTheNamedClaimDoesNotExist() {
        when(claims.unbillClaim(42, "999")).thenReturn(UnbillOutcome.NOT_FOUND);

        assertThat(service.remove("42", null, "999")).isEqualTo(Outcome.FAILED);
        verify(claims, never()).deleteBilling(any(), any(), any());
    }

    @Test
    @DisplayName("a non-numeric claim number is an error and unbills nothing")
    void shouldFail_whenTheNumberOfTheClaimIsNoNumber() {
        assertThat(service.remove("4x2", null, "999")).isEqualTo(Outcome.FAILED);
        verify(claims, never()).unbillClaim(anyInt(), any());
    }
}

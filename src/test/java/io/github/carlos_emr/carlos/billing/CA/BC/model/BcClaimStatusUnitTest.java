/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billing.CA.BC.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Which stored BC claim statuses an unbill refuses (#6880): every status that means MSP has the
 * claim or the claim was paid, and none of the open, refused or private-bill ones. And which one
 * means the claim was deleted, so that no payment is recorded on it.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("billing")
@DisplayName("BC claim status: sent or paid")
class BcClaimStatusUnitTest {

    @ParameterizedTest(name = "{0} is sent or paid")
    @ValueSource(strings = {
            BcBillingConstants.SUBMITTED,
            BcBillingConstants.HELD,
            BcBillingConstants.SETTLED,
            BcBillingConstants.PAIDWITHEXP,
            BcBillingConstants.DATACENTERCHANGED,
            BcBillingConstants.PAIDPRIVATE})
    void shouldLockTheClaim_forEachSentOrPaidStatus(String status) {
        assertThat(BcClaimStatus.isSubmittedOrSettled(status)).isTrue();
    }

    @ParameterizedTest(name = "{0} stays deletable")
    @ValueSource(strings = {
            BcBillingConstants.REJECTED,
            BcBillingConstants.NOTSUBMITTED,
            BcBillingConstants.DELETED,
            BcBillingConstants.REFUSED,
            BcBillingConstants.BADDEBT,
            BcBillingConstants.WCB,
            BcBillingConstants.CAPITATED,
            BcBillingConstants.DONOTBILL,
            BcBillingConstants.BILLPATIENT,
            BcBillingConstants.COLLECTION})
    void shouldLeaveTheClaimDeletable_forEachOpenOrUnpaidStatus(String status) {
        assertThat(BcClaimStatus.isSubmittedOrSettled(status)).isFalse();
    }

    @ParameterizedTest(name = "[{0}] stays deletable")
    @NullAndEmptySource
    @ValueSource(strings = {" ", "b", "s", "BS", "FAKE"})
    void shouldLeaveTheClaimDeletable_forMissingOrUnknownStatus(String status) {
        assertThat(BcClaimStatus.isSubmittedOrSettled(status)).isFalse();
    }

    @Test
    void shouldLockTheClaim_whenTheStoredStatusIsPadded() {
        // A CHAR column read through another driver may keep its padding.
        assertThat(BcClaimStatus.isSubmittedOrSettled("S ")).isTrue();
        assertThat(BcClaimStatus.isSubmittedOrSettled(" B")).isTrue();
    }

    @ParameterizedTest(name = "[{0}] is deleted")
    @ValueSource(strings = {BcBillingConstants.DELETED, "D ", " D"})
    void shouldReadTheClaimAsDeleted_forTheDeletedStatus(String status) {
        assertThat(BcClaimStatus.isDeleted(status)).isTrue();
    }

    @ParameterizedTest(name = "[{0}] is not deleted")
    @NullAndEmptySource
    @ValueSource(strings = {" ", "d", "DS", BcBillingConstants.NOTSUBMITTED, BcBillingConstants.PAIDPRIVATE,
            BcBillingConstants.BILLPATIENT})
    void shouldNotReadTheClaimAsDeleted_forAnyOtherStatus(String status) {
        assertThat(BcClaimStatus.isDeleted(status)).isFalse();
    }
}

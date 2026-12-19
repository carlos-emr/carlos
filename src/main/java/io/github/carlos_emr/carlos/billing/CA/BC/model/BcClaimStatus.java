/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billing.CA.BC.model;

import java.util.Set;

/**
 * Which stored BC claim statuses mean the claim was sent to its payer or paid, so that it may no
 * longer be unbilled, and which means it was deleted, so that no payment may be recorded on it.
 *
 * <p>BC keeps a status on the invoice ({@code billing.status}) and on each of its Teleplan lines
 * ({@code billingmaster.billingstatus}), and the lines move on past submitted (B) and settled
 * (S): the remittance marks a line held by MSP (Z) or paid with an explanation (E), a line can
 * carry a data centre change (C), and a private bill paid in full settles as paid private (A,
 * {@code MSPReconcile.settleIfBalanced}). Each of these is the BC form of "billed or settled",
 * which an unbill must refuse (#6880): deleting such a claim would drop a payment, or a claim MSP
 * still has, from the clinic's books. Open, rejected, refused, deleted and the other private-bill
 * statuses stay deletable, as they were in OSCAR 19.</p>
 *
 * @since 2026-12-19
 */
public final class BcClaimStatus {

    private static final Set<String> SUBMITTED_OR_SETTLED = Set.of(
            BcBillingConstants.SUBMITTED,
            BcBillingConstants.HELD,
            BcBillingConstants.SETTLED,
            BcBillingConstants.PAIDWITHEXP,
            BcBillingConstants.DATACENTERCHANGED,
            BcBillingConstants.PAIDPRIVATE);

    private BcClaimStatus() {
    }

    /**
     * Whether a BC invoice or claim line with this stored status was sent to its payer or paid.
     *
     * @param status the stored status of an invoice or a Teleplan line; {@code null} and unknown
     *        codes are not locked
     * @return {@code true} when the claim may no longer be unbilled
     */
    public static boolean isSubmittedOrSettled(String status) {
        return status != null && SUBMITTED_OR_SETTLED.contains(status.trim());
    }

    /**
     * Whether a BC invoice or claim line with this stored status was deleted (unbilled), so that
     * no payment may be recorded on it.
     *
     * @param status the stored status of an invoice or a Teleplan line; {@code null} is not deleted
     * @return {@code true} for the deleted status
     */
    public static boolean isDeleted(String status) {
        return status != null && BcBillingConstants.DELETED.equals(status.trim());
    }
}

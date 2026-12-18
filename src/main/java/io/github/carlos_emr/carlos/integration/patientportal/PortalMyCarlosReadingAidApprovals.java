/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
package io.github.carlos_emr.carlos.integration.patientportal;

/**
 * Whether a clinician's approval still stands for a reading aid, asked every time the aid's row is
 * staged, claimed and about to be uploaded (carlos-portal delivery contract, "Reading aids"; the
 * maintainer's answers 2 and 3).
 *
 * <p>An aid is a summary shown to a patient under the clinic's name. Staging checks the approval once,
 * but a row stays staged for up to its seven-day lifetime, with retries, and an approval can be
 * withdrawn or superseded (a newer review, an edited summary) in that time. So the outbox asks again at
 * the two points where a row can still be stopped: when it claims the row (a failure fences it) and
 * right before the HTTP call (a failure fences it, and nothing is uploaded). A refusal never touches
 * the original: an original's own checks do not ask.
 *
 * <p><b>No implementation is wired yet.</b> The approval store (the reading-aid approvals the planner's
 * {@code Approvals} interface describes) does not exist in this tree, and {@link
 * PortalMyCarlosPairDispatchPolicy} is an unwired sketch that holds every managed aid. Until a real
 * implementation is supplied by the PR that wires the aid, the outbox is built with {@link #closed()},
 * which refuses every aid, so an aid can neither be staged nor sent: the seam fails closed.
 */
@FunctionalInterface
interface PortalMyCarlosReadingAidApprovals {
    /**
     * @param aid the aid's own snapshot (patient, device, signer, the hash of the aid JSON, the original's delivery id)
     * @param original the snapshot of the original it reads: its document hash and raw source document
     * @return true only when a clinician approval exists for exactly this patient, this original document
     *     (by hash) and this summary, and has not been withdrawn or superseded; any doubt is false.
     *     An implementation should answer false rather than throw. If it throws anyway, the outbox treats
     *     the aid as not approved: it fences the aid at claim and before the upload and refuses it at
     *     staging (never the original), and logs only the exception's class name, so a failing approval
     *     store can neither send an aid nor leave its row retrying until it expires.
     */
    boolean stillApproved(PortalMyCarlosDeliverySnapshot aid, PortalMyCarlosDeliverySnapshot original);

    /** The approvals used until the store is wired: nothing is approved. */
    static PortalMyCarlosReadingAidApprovals closed() {
        return (aid, original) -> false;
    }
}

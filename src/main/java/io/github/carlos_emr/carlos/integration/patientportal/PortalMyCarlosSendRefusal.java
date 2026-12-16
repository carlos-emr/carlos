/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import java.util.List;

/**
 * Whether a signed refusal of a patient's answer also closes the upload request it answered (issue #282;
 * the contract's point 8 of the request window, "A refused answer closes the request on both sides").
 *
 * <p>The portal's request is already submitted when the message completes and never reopens, so CARLOS
 * closes its own request row as {@code answer_refused} in the same transaction as the signed
 * {@code refused}. It does so only for an authenticated answer: the device's signature verified, the
 * signed {@code request_ref} names an open request CARLOS issued for this recipient, and the reason is
 * on the contract's list. Every other refusal leaves the request as it is. A refusal decided before the
 * signature verified proves nothing about the patient, and the portal holds every open
 * {@code request_ref}, so closing on one would let a dishonest portal put a false "the patient's answer
 * was refused" into the clinic's records. A reason not on the list, including any added later, leaves
 * the request.
 *
 * @since 2026-12-16
 */
final class PortalMyCarlosSendRefusal {
    /** The contract's {@code refusals_that_close_the_request}, in its order. */
    static final List<String> CLOSE_THE_REQUEST = List.of("expired", "too_large", "type_not_allowed",
            "active_content", "scan_rejected", "scan_unavailable", "chain_mismatch", "hash_mismatch",
            "request_limit_exceeded");

    private PortalMyCarlosSendRefusal() {}

    /**
     * @param stage how far opening got; {@link PortalMyCarlosSendOpener.Stage#authenticated()} says the
     *     device's signature verified
     * @param signedReason the refusal reason CARLOS signs
     * @param namesAnOpenRequestOfThisRecipient the signed {@code request_ref} names a request CARLOS issued
     *     for this patient and recipient, which is still open
     * @return whether the request is closed as {@code answer_refused} with the signed refusal
     */
    static boolean closesRequest(PortalMyCarlosSendOpener.Stage stage, String signedReason,
            boolean namesAnOpenRequestOfThisRecipient) {
        return stage.authenticated() && namesAnOpenRequestOfThisRecipient && CLOSE_THE_REQUEST.contains(signedReason);
    }
}

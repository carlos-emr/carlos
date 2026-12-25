/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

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
    /** The refusal for damage in transit: the portal's record or the sealing is at fault. */
    private static final String HASH_MISMATCH = "hash_mismatch";
    /** The refusal for something signed that this contract version does not accept. */
    private static final String UNSUPPORTED_VERSION = "unsupported_version";

    /** The contract's {@code refusals_that_close_the_request}, in its order. */
    static final List<String> CLOSE_THE_REQUEST = List.of("expired", "too_large", "type_not_allowed",
            "active_content", "scan_rejected", "scan_unavailable", "chain_mismatch", HASH_MISMATCH,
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

    /**
     * The fixed refusal reasons each stage keeps under its own name. Every other check reason at that stage
     * becomes {@link #OTHERWISE}'s answer.
     */
    private static final Map<PortalMyCarlosSendOpener.Stage, Set<String>> KEPT = Map.of(
            PortalMyCarlosSendOpener.Stage.OUTER,
            Set.of(UNSUPPORTED_VERSION, "expired", "too_large", "request_required", "clinic_mismatch"),
            PortalMyCarlosSendOpener.Stage.OPENING, Set.of("key_revoked"),
            PortalMyCarlosSendOpener.Stage.SIGNATURE, Set.of("device_not_accepted", "bad_signature"),
            PortalMyCarlosSendOpener.Stage.ENVELOPE,
            Set.of(UNSUPPORTED_VERSION, "type_not_allowed", "too_large", "request_required"),
            PortalMyCarlosSendOpener.Stage.PAIR, Set.of(),
            PortalMyCarlosSendOpener.Stage.REQUEST, Set.of("no_such_request", "request_closed", "request_required",
                    "request_limit_exceeded", "duplicate_message"),
            PortalMyCarlosSendOpener.Stage.CONTENT,
            Set.of("chain_mismatch", HASH_MISMATCH, "type_not_allowed", "active_content"));

    /**
     * What any other check reason at each stage is signed as:
     * <ul>
     *   <li>the portal's record, or the sealing, is at fault: transit damage ({@code hash_mismatch});</li>
     *   <li>the device signed something this version does not accept: {@code unsupported_version};</li>
     *   <li>the portal's record and the signed envelope disagree: {@code chain_mismatch}.</li>
     * </ul>
     * The request stage has no "otherwise": its reasons are the request rule's own.
     */
    private static final Map<PortalMyCarlosSendOpener.Stage, String> OTHERWISE = Map.of(
            PortalMyCarlosSendOpener.Stage.OUTER, HASH_MISMATCH,
            PortalMyCarlosSendOpener.Stage.OPENING, HASH_MISMATCH,
            PortalMyCarlosSendOpener.Stage.SIGNATURE, "bad_signature",
            PortalMyCarlosSendOpener.Stage.ENVELOPE, UNSUPPORTED_VERSION,
            PortalMyCarlosSendOpener.Stage.PAIR, "chain_mismatch",
            PortalMyCarlosSendOpener.Stage.CONTENT, HASH_MISMATCH);

    /**
     * The one place a check's detailed reason becomes the fixed reason CARLOS signs. The table is the 1e
     * proposal, awaiting the maintainers' choice; a different choice changes {@link #KEPT} and
     * {@link #OTHERWISE} only. An outer record with too many attachments is signed as {@code too_large}.
     *
     * @throws IllegalArgumentException for {@link PortalMyCarlosSendOpener.Stage#OPENED} (nothing was
     *     refused) or a request-stage reason the request rule does not give
     */
    static String signedReason(PortalMyCarlosSendOpener.Stage stage, String checkReason) {
        Objects.requireNonNull(checkReason, "checkReason");
        if (stage == PortalMyCarlosSendOpener.Stage.OPENED) {
            throw new IllegalArgumentException("an opened message has no refusal");
        }
        if (KEPT.get(stage).contains(checkReason)) {
            return checkReason;
        }
        if (stage == PortalMyCarlosSendOpener.Stage.OUTER && "too_many_attachments".equals(checkReason)) {
            return "too_large";
        }
        String otherwise = OTHERWISE.get(stage);
        if (otherwise == null) {
            throw new IllegalArgumentException("the request rule gives no such reason");
        }
        return otherwise;
    }
}

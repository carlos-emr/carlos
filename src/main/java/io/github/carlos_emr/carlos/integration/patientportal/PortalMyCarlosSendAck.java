/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * The clinic's signed acknowledgement of a message a patient sent through myCarlos (issue #282; the
 * contract's "The acknowledgement"): the only thing that lets the app say a message was collected,
 * filed, refused or recalled, rather than taking the portal's word for it.
 *
 * <p>{@link #check} is the app's own rule set for an acknowledgement, from the shared fixture's
 * {@code ack_cases}; {@link #compose} runs it before signing, so CARLOS never signs an acknowledgement
 * the app would refuse. The {@code scan} field is not an input: it follows from the state and reason
 * ({@link #scanFor}), so a "filed" can only ever say "clean".
 *
 * <p>ES256 signatures are randomised: the caller stores the compact form this returns and re-issues
 * those exact bytes on a repeat, never signing again.
 *
 * @since 2026-12-15
 */
final class PortalMyCarlosSendAck {
    static final String TYPE = "mycarlos-send-ack";
    static final int MAX_BYTES = 4096;

    static final String COLLECTED = "collected";
    static final String FILED = "filed";
    static final String REFUSED = "refused";
    static final String RECALLED = "recalled";
    static final String RECALL_REFUSED = "recall_refused";
    static final Set<String> STATES = Set.of(COLLECTED, FILED, REFUSED, RECALLED, RECALL_REFUSED);

    static final String SCAN_REJECTED = "scan_rejected";
    /** The reasons a {@code refused} may give. */
    static final Set<String> REFUSAL_REASONS = Set.of("unsupported_version", "bad_signature", "device_not_accepted",
            "clinic_mismatch", "expired", "too_large", "type_not_allowed", "active_content", SCAN_REJECTED,
            "scan_unavailable", "chain_mismatch", "hash_mismatch", "duplicate_message", "owner_group_missing",
            "not_enabled", "key_revoked", "no_such_request", "request_closed", "request_required",
            "request_limit_exceeded");
    /** The reasons a {@code recall_refused} may give. */
    static final Set<String> RECALL_REFUSAL_REASONS = Set.of("recall_too_late", "recall_unknown_message");

    /** The ack's field for the attachment chain's head. */
    private static final String CHAIN_HEAD = "chain_head";
    /** The ack's field for a refusal's reason. */
    private static final String REASON = "reason";

    private static final Set<String> FIELDS = Set.of("v", "typ", "message_id", "clinic_id", "recipient_id",
            "device_key_id", CHAIN_HEAD, "state", REASON, "scan", "ref", "at", "kid");
    private static final Pattern ID_TEXT = Pattern.compile(PortalMyCarlosSendContract.ID_TEXT_REGEX);
    private static final Pattern REF = Pattern.compile(PortalMyCarlosSendContract.OPAQUE_REF_REGEX);
    private static final Pattern HEAD = Pattern.compile("[0-9a-f]{64}");
    /** A random (version 4) UUID in lowercase, as every message and attachment id is. */
    static final Pattern UUID4 = Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}");

    /**
     * What an acknowledgement says, before the clinic key's id and the scan are added.
     *
     * @param chainHead the message head (lowercase hex) of the message it is about
     * @param reason {@code null} except for {@code refused} and {@code recall_refused}
     * @param ref the random handle from {@link #newRef}
     * @param at Unix seconds
     */
    record Facts(UUID messageId, String clinicId, String recipientId, String deviceKeyId, String chainHead,
            String state, String reason, String ref, long at) {
        Facts {
            Objects.requireNonNull(messageId, "messageId");
        }

        @Override
        public String toString() {
            return "AckFacts[" + state + "]";
        }
    }

    private PortalMyCarlosSendAck() {}

    /** A new {@code ref}: 128 random bits as 22 characters of base64url, meaning nothing to anyone. */
    static String newRef(SecureRandom random) {
        byte[] bits = new byte[16];
        random.nextBytes(bits);
        return PortalMyCarlosSendJson.base64Url(bits);
    }

    /** {@code "clean"} on a filed, {@code "rejected"} on a scan_rejected refusal, else {@code null}. */
    static String scanFor(String state, String reason) {
        if (FILED.equals(state)) {
            return "clean";
        }
        return REFUSED.equals(state) && SCAN_REJECTED.equals(reason) ? "rejected" : null;
    }

    /** The acknowledgement's fields, signed by the key named {@code kid}. */
    static Map<String, Object> claims(Facts facts, String kid) {
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("v", 1L);
        claims.put("typ", TYPE);
        claims.put("message_id", facts.messageId().toString());
        claims.put("clinic_id", facts.clinicId());
        claims.put("recipient_id", facts.recipientId());
        claims.put("device_key_id", facts.deviceKeyId());
        claims.put(CHAIN_HEAD, facts.chainHead());
        claims.put("state", facts.state());
        claims.put(REASON, facts.reason());
        claims.put("scan", scanFor(facts.state(), facts.reason()));
        claims.put("ref", facts.ref());
        claims.put("at", facts.at());
        claims.put("kid", kid);
        return claims;
    }

    /**
     * Signs an acknowledgement with the clinic key.
     *
     * @return the compact signed form, ASCII; store it and re-issue these bytes on any repeat
     * @throws IllegalArgumentException if the app would refuse it (the reason is the message)
     * @throws IllegalStateException if the clinic signing key is unavailable
     */
    static String compose(PortalMyCarlosSendCompactComposer signer, Facts facts) {
        Map<String, Object> claims = claims(facts, signer.kid());
        String refused = check(claims);
        if (refused != null) {
            throw new IllegalArgumentException(refused);
        }
        return signer.compact(PortalMyCarlosSendContract.SignedObject.ACK, claims);
    }

    /**
     * The app's check of an acknowledgement, after its signature and canonical bytes verified.
     *
     * @return {@code null} when it is acceptable, else the contract's reason
     */
    static String check(Object value) {
        if (!(value instanceof Map<?, ?> object)) {
            return "not_object";
        }
        if (object.containsKey("v") && !Long.valueOf(1L).equals(integer(object.get("v")))) {
            return "unsupported_version";
        }
        if (!object.keySet().equals(FIELDS)) {
            return "unknown_or_missing_field";
        }
        if (overCeiling(object)) {
            return "object_too_large";
        }
        // From here the order is the shared reference checker's (send_contract_reference.check_ack),
        // so an acknowledgement with two faults gets the same reason on every side.
        Object state = object.get("state");
        if (!TYPE.equals(object.get("typ")) || !(state instanceof String) || !STATES.contains(state)) {
            return "bad_type";
        }
        Object reason = object.get(REASON);
        boolean needsReason = REFUSED.equals(state) || RECALL_REFUSED.equals(state);
        if (needsReason != (reason != null)) {
            return "reason_mismatch";
        }
        Set<String> allowed = REFUSED.equals(state) ? REFUSAL_REASONS : RECALL_REFUSAL_REASONS;
        if (needsReason && !(reason instanceof String text && allowed.contains(text))) {
            return "bad_reason";
        }
        if (!Objects.equals(object.get("scan"), scanFor((String) state, needsReason ? (String) reason : null))) {
            return "scan_mismatch";
        }
        if (!(object.get("message_id") instanceof String id) || !UUID4.matcher(id).matches()) {
            return "bad_id";
        }
        for (String field : new String[] {"clinic_id", "recipient_id", "device_key_id", "kid"}) {
            if (!(object.get(field) instanceof String text) || !ID_TEXT.matcher(text).matches()) {
                return "bad_id";
            }
        }
        if (!(object.get("ref") instanceof String ref) || !REF.matcher(ref).matches()) {
            return "bad_ref";
        }
        if (!(object.get(CHAIN_HEAD) instanceof String head) || !HEAD.matcher(head).matches()) {
            return "bad_hash";
        }
        if (integer(object.get("at")) == null) {
            return "bad_number";
        }
        return null;
    }

    private static Long integer(Object value) {
        if (!(value instanceof Long || value instanceof Integer)) {
            return null;
        }
        long number = ((Number) value).longValue();
        return number >= 0 && number <= PortalMyCarlosSendJson.MAX_SAFE_INTEGER ? number : null;
    }

    private static boolean overCeiling(Map<?, ?> object) {
        try {
            return PortalMyCarlosSendJson.canonical(object).length > MAX_BYTES;
        } catch (PortalMyCarlosSendJson.NotCanonicalValueException noCanonicalForm) {
            return true;
        }
    }
}

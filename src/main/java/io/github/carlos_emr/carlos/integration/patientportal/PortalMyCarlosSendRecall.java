/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Signature;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A patient's signed recall of a message they sent through myCarlos (issue #282; the contract's
 * "Recall"): the device asks the clinic not to file a message it has not filed yet.
 *
 * <p>CARLOS verifies the compact form against the device the message itself came from (the device's
 * Ed25519 signature over the recall domain, then canonical I-JSON), checks the fields, and then binds
 * it: every identifying field must equal the message's own, so a recall cannot reach another message,
 * another clinic or another patient, nor come from another of the patient's devices. {@link #check} and
 * {@link #checkBinding} follow the shared reference checker ({@code check_recall},
 * {@code check_recall_binding}) rule for rule and in its order.
 *
 * @since 2026-12-15
 */
final class PortalMyCarlosSendRecall {
    static final String TYPE = "mycarlos-send-recall";
    static final int MAX_BYTES = 1024;

    private static final Set<String> FIELDS = Set.of("at", "chain_head", "clinic_id", "device_key_id", "message_id",
            "recipient_id", "typ", "v");
    private static final String[] BOUND_FIELDS = {"message_id", "chain_head", "clinic_id", "recipient_id",
        "device_key_id"};
    private static final Pattern ID_TEXT = Pattern.compile(PortalMyCarlosSendContract.ID_TEXT_REGEX);
    private static final Pattern HEX64 = Pattern.compile("[0-9a-f]{64}");

    /** The outcome of verifying a signed recall: the parsed recall, or the contract's reason. */
    record Verified(Map<?, ?> recall, String refused) {
        @Override
        public String toString() {
            return refused == null ? "Recall[verified]" : "Recall[refused " + refused + "]";
        }
    }

    private PortalMyCarlosSendRecall() {}

    /**
     * Verifies a recall's compact signed form in the contract's order: canonical base64url halves, the
     * device's Ed25519 signature over the recall domain, canonical I-JSON, then {@link #check}. The
     * binding to the message is {@link #checkBinding}, once the caller has the message's outer record.
     *
     * @param deviceEd25519 the 32-byte Ed25519 public key of the device the message came from
     */
    static Verified verify(byte[] compact, byte[] deviceEd25519) {
        String text = new String(Objects.requireNonNull(compact, "compact"), StandardCharsets.US_ASCII);
        int dot = text.indexOf('.');
        if (dot < 0 || dot != text.lastIndexOf('.')) {
            return new Verified(null, "not_base64url");
        }
        byte[] payload = PortalMyCarlosSendJson.base64UrlDecode(text.substring(0, dot));
        byte[] signature = PortalMyCarlosSendJson.base64UrlDecode(text.substring(dot + 1));
        if (payload == null || signature == null) {
            return new Verified(null, "not_base64url");
        }
        if (!signatureVerifies(payload, signature, deviceEd25519)) {
            return new Verified(null, "bad_signature");
        }
        PortalMyCarlosSendJson.Parsed parsed = PortalMyCarlosSendJson.parseCanonical(payload);
        if (parsed.refused() != null) {
            return new Verified(null, parsed.refused());
        }
        String refused = check(parsed.value());
        return refused == null ? new Verified((Map<?, ?>) parsed.value(), null) : new Verified(null, refused);
    }

    private static boolean signatureVerifies(byte[] payload, byte[] signature, byte[] deviceEd25519) {
        if (signature.length != 64) {
            return false;
        }
        try {
            Signature check = Signature.getInstance("Ed25519");
            check.initVerify(PortalMyCarlosDeviceApprovalCrypto.ed25519PublicKey(deviceEd25519));
            check.update(PortalMyCarlosSendContract.SignedObject.RECALL.signingInput(payload));
            return check.verify(signature);
        } catch (GeneralSecurityException | RuntimeException e) {
            return false;
        }
    }

    /**
     * The field rules of a recall whose signature and canonical bytes already verified.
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
        if (!TYPE.equals(object.get("typ"))) {
            return "bad_type";
        }
        if (!(object.get("message_id") instanceof String id) || !PortalMyCarlosSendAck.UUID4.matcher(id).matches()) {
            return "bad_id";
        }
        for (String field : new String[] {"clinic_id", "recipient_id", "device_key_id"}) {
            if (!(object.get(field) instanceof String text) || !ID_TEXT.matcher(text).matches()) {
                return "bad_id";
            }
        }
        if (!(object.get("chain_head") instanceof String head) || !HEX64.matcher(head).matches()) {
            return "bad_hash";
        }
        if (integer(object.get("at")) == null) {
            return "bad_number";
        }
        return null;
    }

    /**
     * That a verified recall is about this message: each identifying field equal to the message's outer
     * record (so the recall's device is the message's device).
     *
     * @return {@code null} when bound, else {@code recall_<field>} for the first field that differs
     */
    static String checkBinding(Map<?, ?> recall, Map<?, ?> outer) {
        for (String field : BOUND_FIELDS) {
            if (!Objects.equals(recall.get(field), outer.get(field))) {
                return "recall_" + field;
            }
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

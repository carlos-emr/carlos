/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Signature;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The envelope of a message a patient sent through myCarlos (issue #282; the contract's "The envelope"),
 * as CARLOS checks it after opening: the device's signature first, then the canonical bytes, then the
 * field rules, then that it describes the same message as the outer record the portal held.
 *
 * <p>{@link #check} and {@link #checkPair} follow the shared reference checker
 * ({@code send_contract_reference.check_envelope} and {@code check_pair}) rule for rule and in the same
 * order, so an envelope with two faults gets the same reason everywhere. The reasons are the contract's.
 *
 * <p>The envelope is the only place the patient's words and file names are; nothing here logs.
 *
 * @since 2026-12-15
 */
final class PortalMyCarlosSendEnvelope {
    static final String TYPE = "mycarlos-send-envelope";
    static final int BODY_MAX_BYTES = 8192;
    static final int NAME_MAX_CHARS = 120;
    static final long LIFETIME_MAX_SECONDS = 7L * 86_400;
    static final long CHUNK_PLAIN_MAX = 4L * 1024 * 1024;
    static final int MANIFEST_MAX_BYTES = 16 * 1024;
    static final int AEAD_TAG = 16;

    private static final Set<String> FIELDS = Set.of("attachments", "body", "clinic_id", "conversation_id",
            "created_at", "device_key_id", "expires_at", "in_reply_to", "message_id", "recipient_id", "request_ref",
            "typ", "v");
    /** An attachment's field for its number of sealed chunks. */
    private static final String CHUNK_COUNT = "chunk_count";
    /** The PDF media type: allowed in every phase, and the only type a clinic-signed copy may have. */
    private static final String PDF = "application/pdf";
    private static final Set<String> ATTACHMENT_FIELDS = Set.of("attachment_id", "chain_head", CHUNK_COUNT,
            "chunk_size", "media_type", "name", "provenance", "sha256", "size");
    private static final Pattern ID_TEXT = Pattern.compile(PortalMyCarlosSendContract.ID_TEXT_REGEX);
    private static final Pattern OPAQUE_REF = Pattern.compile(PortalMyCarlosSendContract.OPAQUE_REF_REGEX);
    private static final Pattern HEX64 = Pattern.compile("[0-9a-f]{64}");
    private static final Pattern MANIFEST = Pattern.compile("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+");

    /** What the clinic can take: its phase's sizes and types. */
    record Phase(long attachmentMaxBytes, long messageMaxBytes, Set<String> mediaTypes) {
        Phase {
            mediaTypes = Set.copyOf(mediaTypes);
        }
    }

    static final Phase PHASE1 = new Phase(20L * 1024 * 1024, 64L * 1024 * 1024,
            Set.of(PDF, "image/jpeg", "image/png", "image/heic"));
    static final Phase PHASE2_VIDEO = new Phase(512L * 1024 * 1024, 1024L * 1024 * 1024,
            Set.of(PDF, "image/jpeg", "image/png", "image/heic", "video/mp4", "video/quicktime",
                    "video/webm"));

    /** The outcome of verifying a signed envelope: the parsed envelope, or the contract's reason. */
    record Verified(Map<?, ?> envelope, String refused) {
        @Override
        public String toString() {
            return refused == null ? "Envelope[verified]" : "Envelope[refused " + refused + "]";
        }
    }

    private PortalMyCarlosSendEnvelope() {}

    /**
     * Verifies an opened envelope's compact signed form in the contract's check order: the two halves
     * are canonical base64url, the device's Ed25519 signature verifies over the envelope domain, the
     * payload is I-JSON in its own canonical form, then {@link #check}.
     *
     * @param compact the opened plaintext, ASCII
     * @param deviceEd25519 the accepted device's 32-byte Ed25519 public key, from CARLOS's own table
     */
    static Verified verify(byte[] compact, byte[] deviceEd25519, Phase working, boolean anytime) {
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
        String refused = check(parsed.value(), working, anytime);
        return refused == null ? new Verified((Map<?, ?>) parsed.value(), null) : new Verified(null, refused);
    }

    private static boolean signatureVerifies(byte[] payload, byte[] signature, byte[] deviceEd25519) {
        if (signature.length != 64) {
            return false;
        }
        try {
            Signature check = Signature.getInstance("Ed25519");
            check.initVerify(PortalMyCarlosDeviceApprovalCrypto.ed25519PublicKey(deviceEd25519));
            check.update(PortalMyCarlosSendContract.SignedObject.ENVELOPE.signingInput(payload));
            return check.verify(signature);
        } catch (GeneralSecurityException | RuntimeException e) {
            return false;
        }
    }

    /**
     * The field rules of an envelope whose signature and canonical bytes already verified.
     *
     * @return {@code null} when it is acceptable, else the contract's reason
     */
    static String check(Object value, Phase working, boolean anytime) {
        if (!(value instanceof Map<?, ?> object)) {
            return "not_object";
        }
        if (object.containsKey("v") && !Long.valueOf(1L).equals(integer(object.get("v")))) {
            return "unsupported_version";
        }
        if (!object.keySet().equals(FIELDS)) {
            return "unknown_or_missing_field";
        }
        if (!TYPE.equals(object.get("typ"))) {
            return "bad_type";
        }
        for (String field : new String[] {"message_id", "conversation_id"}) {
            if (!uuid4(object.get(field))) {
                return "bad_id";
            }
        }
        // v1 has no replies (in_reply_to is null), so every message starts its own conversation.
        if (!object.get("conversation_id").equals(object.get("message_id"))) {
            return "bad_conversation";
        }
        for (String field : new String[] {"clinic_id", "recipient_id", "device_key_id"}) {
            if (!(object.get(field) instanceof String id) || !ID_TEXT.matcher(id).matches()) {
                return "bad_id";
            }
        }
        Object ref = object.get("request_ref");
        if (ref == null) {
            if (!anytime) {
                return "request_required";
            }
        } else if (!(ref instanceof String text) || !OPAQUE_REF.matcher(text).matches()) {
            return "bad_ref";
        }
        if (object.get("in_reply_to") != null) {
            return "reply_not_supported";
        }
        Long created = integer(object.get("created_at"));
        Long expires = integer(object.get("expires_at"));
        if (created == null || expires == null) {
            return "bad_number";
        }
        if (expires <= created) {
            return "bad_lifetime";
        }
        if (expires - created > LIFETIME_MAX_SECONDS) {
            return "lifetime_too_long";
        }
        if (!(object.get("body") instanceof String body) || body.getBytes(StandardCharsets.UTF_8).length > BODY_MAX_BYTES) {
            return "body_too_long";
        }
        String reason = PortalMyCarlosSendJson.checkText(body, false);
        if (reason != null) {
            return "body_" + reason;
        }
        if (!(object.get("attachments") instanceof List<?> items) || items.size() > PortalMyCarlosSendContract.ATTACHMENTS_MAX) {
            return "too_many_attachments";
        }
        if (PortalMyCarlosSendJson.isBlank(body) && items.isEmpty()) {
            return "empty_message";
        }
        Set<Object> seen = new HashSet<>();
        long total = 0;
        for (Object entry : items) {
            if (!(entry instanceof Map<?, ?> item) || !item.keySet().equals(ATTACHMENT_FIELDS)) {
                return "unknown_or_missing_field";
            }
            if (!uuid4(item.get("attachment_id"))) {
                return "bad_id";
            }
            if (!seen.add(item.get("attachment_id"))) {
                return "duplicate_attachment_id";
            }
            if (!(item.get("name") instanceof String name) || PortalMyCarlosSendJson.codePoints(name) < 1
                    || PortalMyCarlosSendJson.codePoints(name) > NAME_MAX_CHARS || name.indexOf('/') >= 0
                    || name.indexOf('\\') >= 0 || name.indexOf(':') >= 0 || name.indexOf('\0') >= 0
                    || ".".equals(name) || "..".equals(name)) {
                return "bad_name";
            }
            reason = PortalMyCarlosSendJson.checkText(name, true);
            if (reason != null) {
                return "name_" + reason;
            }
            if (!(item.get("media_type") instanceof String type) || !working.mediaTypes().contains(type)) {
                return "type_not_allowed";
            }
            Long size = integer(item.get("size"));
            if (size == null || size < 1 || size > working.attachmentMaxBytes()) {
                return "too_large";
            }
            total += size;
            if (!hex64(item.get("sha256")) || !hex64(item.get("chain_head"))) {
                return "bad_hash";
            }
            if (!Long.valueOf(CHUNK_PLAIN_MAX).equals(integer(item.get("chunk_size")))) {
                return "bad_chunk_size";
            }
            Long count = integer(item.get(CHUNK_COUNT));
            if (count == null || count != (size + CHUNK_PLAIN_MAX - 1) / CHUNK_PLAIN_MAX) {
                return "bad_chunk_count";
            }
            reason = checkProvenance(item.get("provenance"), type);
            if (reason != null) {
                return reason;
            }
        }
        if (total > working.messageMaxBytes()) {
            return "too_large";
        }
        return null;
    }

    private static String checkProvenance(Object value, String mediaType) {
        if (!(value instanceof Map<?, ?> provenance)) {
            return "bad_provenance";
        }
        Object kind = provenance.get("kind");
        if ("patient-original".equals(kind)) {
            return provenance.keySet().equals(Set.of("kind")) ? null : "bad_provenance";
        }
        if (!"clinic-signed-copy".equals(kind)) {
            return "bad_provenance";
        }
        if (!provenance.keySet().equals(Set.of("kind", "delivery_id", "manifest"))) {
            return "bad_provenance";
        }
        if (!uuid4(provenance.get("delivery_id"))) {
            return "bad_id";
        }
        if (!(provenance.get("manifest") instanceof String manifest)
                || manifest.getBytes(StandardCharsets.UTF_8).length > MANIFEST_MAX_BYTES
                || !MANIFEST.matcher(manifest).matches()) {
            return "bad_manifest";
        }
        // A clinic-signed copy goes back as the clinic's own signed PDF; nothing else carries a manifest.
        return PDF.equals(mediaType) ? null : "type_not_allowed";
    }

    /**
     * That the signed envelope and the outer record the portal held describe the same message. The
     * envelope's chain heads are the ones that count: the caller compares them with its own recompute.
     *
     * @return {@code null} when they agree, else the contract's {@code pair_*} reason
     */
    static String checkPair(Map<?, ?> outer, Map<?, ?> envelope) {
        if (!Objects.equals(outer.get("message_id"), envelope.get("message_id"))) {
            return "pair_message";
        }
        for (String field : new String[] {"clinic_id", "recipient_id", "device_key_id", "created_at", "expires_at",
            "request_ref"}) {
            if (!Objects.equals(outer.get(field), envelope.get(field))) {
                return "pair_" + field;
            }
        }
        List<?> described = (List<?>) envelope.get("attachments");
        if (!Objects.equals(integer(outer.get("attachment_count")), (long) described.size())) {
            return "pair_attachment_count";
        }
        if (!(outer.get("attachments") instanceof List<?> visible) || visible.size() != described.size()) {
            return "pair_attachment";
        }
        for (int i = 0; i < visible.size(); i++) {
            Map<?, ?> seen = (Map<?, ?>) visible.get(i);
            Map<?, ?> said = (Map<?, ?>) described.get(i);
            Long plain = integer(said.get("size"));
            if (!Objects.equals(seen.get("attachment_id"), said.get("attachment_id"))
                    || !Objects.equals(seen.get("chain_head"), said.get("chain_head"))
                    || !Objects.equals(integer(seen.get(CHUNK_COUNT)), integer(said.get(CHUNK_COUNT)))
                    || plain == null || !Objects.equals(integer(seen.get("size")), sealedSize(plain))) {
                return "pair_attachment";
            }
        }
        return null;
    }

    /** The sealed bytes of {@code size} plaintext bytes in 4 MiB chunks: each chunk and its tag. */
    static long sealedSize(long size) {
        long chunks = (size + CHUNK_PLAIN_MAX - 1) / CHUNK_PLAIN_MAX;
        return size + chunks * AEAD_TAG;
    }

    private static boolean uuid4(Object value) {
        return value instanceof String text && PortalMyCarlosSendAck.UUID4.matcher(text).matches();
    }

    private static boolean hex64(Object value) {
        return value instanceof String text && HEX64.matcher(text).matches();
    }

    private static Long integer(Object value) {
        if (!(value instanceof Long || value instanceof Integer)) {
            return null;
        }
        long number = ((Number) value).longValue();
        return number >= 0 && number <= PortalMyCarlosSendJson.MAX_SAFE_INTEGER ? number : null;
    }
}

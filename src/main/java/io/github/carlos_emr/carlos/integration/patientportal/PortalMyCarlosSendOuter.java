/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The outer record of a message a patient sent through myCarlos (issue #282; the contract's "The outer
 * record"): what the portal could see and held, and what CARLOS checks first when it claims the message,
 * before it opens anything.
 *
 * <p>{@link #check} follows the shared reference checker ({@code send_contract_reference.check_outer}
 * and {@code check_times}) rule for rule and in the same order, so a record with two faults gets the same
 * reason everywhere. The outer record holds no message text: only ids, sizes, hashes and times.
 *
 * @since 2026-12-16
 */
final class PortalMyCarlosSendOuter {
    static final String TYPE = "mycarlos-send-outer";
    static final int MAX_BYTES = 16 * 1024;
    static final int SEALED_KEY_BYTES = 80;
    static final int ENVELOPE_SEALED_MAX = 256 * 1024;
    /**
     * The smallest possible sealed envelope: the compact signed form of the smallest valid envelope (no
     * attachments, a one character body) plus the tag. The reference derives it; the fixture publishes it.
     */
    static final long ENVELOPE_SEALED_MIN = 661;
    static final int CHUNKS_PER_ATTACHMENT_MAX = 128;

    /** The outer record's declared number of attachments; also the refusal when the list disagrees with it. */
    private static final String ATTACHMENT_COUNT = "attachment_count";
    /** The outer record's declared sealed size of the whole message. */
    private static final String TOTAL_SIZE = "total_size";

    private static final Set<String> FIELDS = Set.of(ATTACHMENT_COUNT, "attachments", "chain_head", "chunk_total",
            "clinic_id", "created_at", "device_key_id", "envelope_sha256", "envelope_size", "expires_at", "kind",
            "message_id", "recipient_id", "request_ref", "sealed_key", "sealed_key_kid", TOTAL_SIZE, "typ", "v");
    private static final Set<String> ATTACHMENT_FIELDS = Set.of("attachment_id", "chain_head", "chunk_count", "index",
            "size");
    private static final Pattern ID_TEXT = Pattern.compile(PortalMyCarlosSendContract.ID_TEXT_REGEX);
    private static final Pattern OPAQUE_REF = Pattern.compile(PortalMyCarlosSendContract.OPAQUE_REF_REGEX);
    private static final Pattern HEX64 = Pattern.compile("[0-9a-f]{64}");

    private PortalMyCarlosSendOuter() {}

    /**
     * The lifetime rules with a clock: created no further ahead than the skew allowance, no longer-lived
     * than the longest lifetime, and not yet expired.
     *
     * @return {@code null} when acceptable, else the contract's reason
     */
    static String checkTimes(Object createdAt, Object expiresAt, Object now) {
        Long created = integer(createdAt);
        Long expires = integer(expiresAt);
        Long clock = integer(now);
        if (created == null || expires == null || clock == null) {
            return "bad_number";
        }
        if (expires <= created) {
            return "bad_lifetime";
        }
        if (expires - created > PortalMyCarlosSendEnvelope.LIFETIME_MAX_SECONDS) {
            return "lifetime_too_long";
        }
        if (created > clock + PortalMyCarlosSendContract.CREATED_SKEW_SECONDS) {
            return "bad_time";
        }
        if (expires <= clock) {
            return "expired";
        }
        return null;
    }

    /**
     * The outer record's rules.
     *
     * @param now Unix seconds, or {@code null} to check the lifetime without a clock
     * @param anytime whether the clinic takes a message that answers no request
     * @return {@code null} when it is acceptable, else the contract's reason
     */
    static String check(Object value, PortalMyCarlosSendEnvelope.Phase working, Long now, boolean anytime) {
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
        Object kind = object.get("kind");
        if (!TYPE.equals(object.get("typ")) || !("message".equals(kind) || "documents".equals(kind))) {
            return "bad_type";
        }
        if (!(object.get("message_id") instanceof String id) || !PortalMyCarlosSendAck.UUID4.matcher(id).matches()) {
            return "bad_id";
        }
        for (String field : new String[] {"clinic_id", "recipient_id", "device_key_id", "sealed_key_kid"}) {
            if (!(object.get(field) instanceof String text) || !ID_TEXT.matcher(text).matches()) {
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
        for (String field : new String[] {"chain_head", "envelope_sha256"}) {
            if (!hex64(object.get(field))) {
                return "bad_hash";
            }
        }
        byte[] sealedKey = object.get("sealed_key") instanceof String text
                ? PortalMyCarlosSendJson.base64UrlDecode(text) : null;
        if (sealedKey == null || sealedKey.length != SEALED_KEY_BYTES) {
            return "bad_sealed_key";
        }
        for (String field : new String[] {"created_at", "expires_at", "envelope_size", TOTAL_SIZE, "chunk_total"}) {
            if (integer(object.get(field)) == null) {
                return "bad_number";
            }
        }
        long created = integer(object.get("created_at"));
        long expires = integer(object.get("expires_at"));
        if (now != null) {
            String reason = checkTimes(created, expires, now);
            if (reason != null) {
                return reason;
            }
        } else {
            if (expires <= created) {
                return "bad_lifetime";
            }
            if (expires - created > PortalMyCarlosSendEnvelope.LIFETIME_MAX_SECONDS) {
                return "lifetime_too_long";
            }
        }
        long envelopeSize = integer(object.get("envelope_size"));
        if (envelopeSize < ENVELOPE_SEALED_MIN || envelopeSize > ENVELOPE_SEALED_MAX) {
            return "envelope_size";
        }
        Long declaredCount = integer(object.get(ATTACHMENT_COUNT));
        if (declaredCount == null) {
            return "bad_number";
        }
        if (!(object.get("attachments") instanceof List<?> items) || items.size() != declaredCount) {
            return ATTACHMENT_COUNT;
        }
        if (items.size() > PortalMyCarlosSendContract.ATTACHMENTS_MAX) {
            return "too_many_attachments";
        }
        if ("message".equals(kind) != items.isEmpty()) {
            return "kind_mismatch";
        }
        long chunks = 0;
        long size = envelopeSize;
        Set<Object> seen = new HashSet<>();
        long sealedChunk = PortalMyCarlosSendEnvelope.CHUNK_PLAIN_MAX + PortalMyCarlosSendEnvelope.AEAD_TAG;
        for (int position = 0; position < items.size(); position++) {
            if (!(items.get(position) instanceof Map<?, ?> item) || !item.keySet().equals(ATTACHMENT_FIELDS)) {
                return "unknown_or_missing_field";
            }
            Long index = integer(item.get("index"));
            if (index == null) {
                return "bad_number";
            }
            if (index != position) {
                return "attachment_order";
            }
            if (!(item.get("attachment_id") instanceof String attachmentId)
                    || !PortalMyCarlosSendAck.UUID4.matcher(attachmentId).matches()) {
                return "bad_id";
            }
            if (!seen.add(attachmentId)) {
                return "duplicate_attachment_id";
            }
            if (!hex64(item.get("chain_head"))) {
                return "bad_hash";
            }
            Long count = integer(item.get("chunk_count"));
            if (count == null || count < 1 || count > CHUNKS_PER_ATTACHMENT_MAX) {
                return "bad_chunk_count";
            }
            Long sealed = integer(item.get("size"));
            if (sealed == null) {
                return "bad_size";
            }
            // Every chunk but the last is full: the sealed size is bounded on both sides by the count.
            if (sealed < (count - 1) * sealedChunk + PortalMyCarlosSendEnvelope.AEAD_TAG + 1
                    || sealed > count * sealedChunk) {
                return "bad_size";
            }
            if (sealed > working.attachmentMaxBytes() + count * PortalMyCarlosSendEnvelope.AEAD_TAG) {
                return "too_large";
            }
            chunks += count;
            size += sealed;
        }
        if (chunks != integer(object.get("chunk_total")) || size != integer(object.get(TOTAL_SIZE))) {
            return "totals_mismatch";
        }
        if (integer(object.get(TOTAL_SIZE)) > working.messageMaxBytes() + ENVELOPE_SEALED_MAX) {
            return "too_large";
        }
        return null;
    }

    private static boolean hex64(Object value) {
        return value instanceof String text && HEX64.matcher(text).matches();
    }

    /** An integer in 0..2^53-1, never a boolean or a fraction (the reference's {@code is_int}). */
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

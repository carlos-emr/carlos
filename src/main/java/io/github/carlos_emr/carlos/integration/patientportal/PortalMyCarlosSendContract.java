/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.integration.patientportal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The field rules of the two {@code mycarlos-send/1} objects CARLOS signs when it asks a patient to
 * send something: the clinic inbox key statement and the upload request.
 *
 * <p>These are the checks the patient's app runs on what it receives. CARLOS runs the same checks
 * on its own object before it signs, so it never signs something the app would refuse. Each method
 * returns {@code null} to accept or the contract's reason; the shared fixture lists the answers and
 * the tests run every case.
 *
 * <p>The limits are the contract's, repeated here as constants because a signed format does not
 * read them from configuration; the fixture test compares them with the fixture's own.
 *
 * @since 2026-12-15
 */
final class PortalMyCarlosSendContract {
    static final long VERSION = 1;
    static final String INBOX_KEY_TYPE = "mycarlos-send-inbox-key";
    static final String REQUEST_TYPE = "mycarlos-send-request";
    /** A revoked inbox key statement's {@code status}. */
    static final String REVOKED = "revoked";
    private static final String CLINIC_ID = "clinic_id";
    private static final String RECIPIENT_ID = "recipient_id";
    private static final String KID = "kid";

    static final int INBOX_KEY_STATEMENT_MAX_BYTES = 2048;
    static final long INBOX_KEY_VALIDITY_MAX_SECONDS = 30L * 86_400;
    static final int REQUEST_MAX_BYTES = 2048;
    static final long REQUEST_LIFETIME_MAX_SECONDS = 30L * 86_400;
    static final long REQUEST_LIFETIME_DEFAULT_SECONDS = 7L * 86_400;
    static final int REQUEST_WORDS_MAX_BYTES = 512;
    static final int REQUEST_PROVIDER_MAX_CHARS = 120;
    static final int REQUEST_MAX_FILES_DEFAULT = 3;
    static final int ATTACHMENTS_MAX = 10;
    /** The contract's {@code ref_chars}: an opaque reference (a request reference) is exactly this long. */
    static final int REF_CHARS = 22;
    /** The contract's {@code id_chars_max}: a clinic, recipient or key id is 1 to this many characters. */
    static final int ID_CHARS_MAX = 128;
    /** An id's text: the contract's id characters, 1 to {@link #ID_CHARS_MAX} of them. */
    static final String ID_TEXT_REGEX = "[A-Za-z0-9_.:-]{1," + ID_CHARS_MAX + "}";
    /** An opaque reference's text: exactly {@link #REF_CHARS} base64url characters. */
    static final String OPAQUE_REF_REGEX = "[A-Za-z0-9_-]{" + REF_CHARS + "}";
    static final long CREATED_SKEW_SECONDS = 300;
    /** Phase 1's message limit: the most plaintext bytes one request may allow. */
    static final long PHASE1_MESSAGE_MAX_BYTES = 64L * 1024 * 1024;

    /** HPKE {@code info} of a request copy: its own, so it never opens as a delivery copy. */
    static final byte[] REQUEST_SEAL_INFO = ascii("carlos-emr/mycarlos-send/v1 request");
    private static final byte[] REQUEST_AAD_DOMAIN = ascii("mycarlos-send/1 request");

    private static final Set<String> INBOX_KEY_FIELDS = Set.of(CLINIC_ID, KID, "not_after", "not_before",
            "public_key", "serial", "signer_kid", "status", "typ", "v");
    private static final Set<String> REQUEST_FIELDS = Set.of(CLINIC_ID, "created_at", "expires_at", KID,
            "max_bytes", "max_files", "need", "provider", RECIPIENT_ID, "request_ref", "typ", "v", "why");
    // matches() anchors both ends. The reference's "$" also lets a trailing line feed through; that
    // is its slip, not the contract, and no fixture case depends on it.
    private static final Pattern ID_TEXT = Pattern.compile(ID_TEXT_REGEX);
    private static final Pattern OPAQUE_REF = Pattern.compile(OPAQUE_REF_REGEX);

    private PortalMyCarlosSendContract() {}

    /** What a signature covers: never the base64 text, never the payload alone. */
    enum SignedObject {
        INBOX_KEY("mycarlos-send/1 inbox-key-signature"),
        REQUEST("mycarlos-send/1 request-signature"),
        /** The patient device's signature over what it sent. The clinic verifies it, never makes it. */
        ENVELOPE("mycarlos-send/1 envelope-signature"),
        /** The clinic's acknowledgement of a send: collected, filed, refused, recalled. */
        ACK("mycarlos-send/1 ack-signature"),
        /** The patient device's signature over a recall. The clinic verifies it, never makes it. */
        RECALL("mycarlos-send/1 recall-signature");

        private final byte[] domain;

        SignedObject(String domain) {
            this.domain = ascii(domain);
        }

        /** {@code frame(domain, canonical payload)}: the exact bytes to sign or verify. */
        byte[] signingInput(byte[] canonicalPayload) {
            return PortalMyCarlosSendJson.frame(domain, canonicalPayload);
        }
    }

    /**
     * What an app has kept for one clinic link: the highest serial it accepted, the key that serial
     * named, and every key it has seen revoked.
     */
    record KnownInboxKeys(long serial, String kid, Collection<String> revokedKids) {}

    /** The inbox key's id: the unpadded base64url SHA-256 of the 32-byte public key. */
    static String inboxKeyKid(byte[] publicKey) {
        try {
            return PortalMyCarlosSendJson.base64Url(MessageDigest.getInstance("SHA-256").digest(publicKey));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }

    /** The AAD of one request copy's seal: the ids the portal routes by, so it cannot move a copy. */
    static byte[] requestSealAad(String requestRef, String recipientId, String deviceKeyId) {
        return PortalMyCarlosSendJson.frame(REQUEST_AAD_DOMAIN, requestRef.getBytes(StandardCharsets.UTF_8),
                recipientId.getBytes(StandardCharsets.UTF_8), deviceKeyId.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * The app's check of an inbox key statement, after its signature and canonical bytes verified.
     *
     * @param value the parsed statement
     * @param now Unix seconds
     * @param linkClinicId the clinic the link belongs to
     * @param known what the app kept for the link, or {@code null} for a first statement
     * @return {@code null} when the app may seal to the key, else the contract's reason
     */
    static String checkInboxKey(Object value, long now, String linkClinicId, KnownInboxKeys known) {
        if (!(value instanceof Map<?, ?> object)) {
            return "not_object";
        }
        if (object.containsKey("v") && !versionOk(object)) {
            return "unsupported_version";
        }
        if (!object.keySet().equals(INBOX_KEY_FIELDS)) {
            return "unknown_or_missing_field";
        }
        if (overCeiling(object, INBOX_KEY_STATEMENT_MAX_BYTES)) {
            return "object_too_large";
        }
        Object status = object.get("status");
        if (!INBOX_KEY_TYPE.equals(object.get("typ")) || !("active".equals(status) || REVOKED.equals(status))) {
            return "bad_type";
        }
        for (String field : new String[] {CLINIC_ID, KID, "signer_kid"}) {
            if (!isIdText(object.get(field))) {
                return "bad_id";
            }
        }
        byte[] publicKey = object.get("public_key") instanceof String text
                ? PortalMyCarlosSendJson.base64UrlDecode(text) : null;
        if (publicKey == null || publicKey.length != 32) {
            return "bad_public_key";
        }
        if (!inboxKeyKid(publicKey).equals(object.get(KID))) {
            return "kid_mismatch";
        }
        if (!object.get(CLINIC_ID).equals(linkClinicId)) {
            return "clinic_mismatch";
        }
        Long serial = integer(object.get("serial"));
        if (serial == null || serial < 1) {
            return "bad_serial";
        }
        if (known != null) {
            if (serial < known.serial()) {
                return "serial_rollback";
            }
            if ("active".equals(status) && known.revokedKids().contains(object.get(KID))) {
                return "revoked_wins";
            }
            if (serial == known.serial() && !object.get(KID).equals(known.kid())) {
                return "serial_reused";
            }
        }
        Long notBefore = integer(object.get("not_before"));
        Long notAfter = integer(object.get("not_after"));
        if (notBefore == null || notAfter == null) {
            return "bad_number";
        }
        if (notAfter <= notBefore) {
            return "bad_validity";
        }
        if (notAfter - notBefore > INBOX_KEY_VALIDITY_MAX_SECONDS) {
            return "validity_too_long";
        }
        if (REVOKED.equals(status)) {
            return REVOKED;
        }
        if (now < notBefore) {
            return "not_yet_valid";
        }
        if (now >= notAfter) {
            return "expired";
        }
        return null;
    }

    /**
     * The app's check of an upload request, after it opened the copy and the signature verified.
     *
     * @param value the parsed request
     * @param now Unix seconds, or {@code null} to leave the clock rules out
     * @param linkClinicId the clinic the link belongs to
     * @param linkRecipientId the link's recipient id
     * @param messageMaxBytes the working phase's message limit
     * @return {@code null} when the app would show the request, else the contract's reason
     */
    static String checkRequest(Object value, Long now, String linkClinicId, String linkRecipientId,
            long messageMaxBytes) {
        if (!(value instanceof Map<?, ?> object)) {
            return "not_object";
        }
        if (object.containsKey("v") && !versionOk(object)) {
            return "unsupported_version";
        }
        if (!object.keySet().equals(REQUEST_FIELDS)) {
            return "unknown_or_missing_field";
        }
        if (overCeiling(object, REQUEST_MAX_BYTES)) {
            return "object_too_large";
        }
        if (!REQUEST_TYPE.equals(object.get("typ"))) {
            return "bad_type";
        }
        if (!(object.get("request_ref") instanceof String ref) || !OPAQUE_REF.matcher(ref).matches()) {
            return "bad_ref";
        }
        for (String field : new String[] {CLINIC_ID, RECIPIENT_ID, KID}) {
            if (!isIdText(object.get(field))) {
                return "bad_id";
            }
        }
        if (!object.get(CLINIC_ID).equals(linkClinicId)) {
            return "clinic_mismatch";
        }
        if (!object.get(RECIPIENT_ID).equals(linkRecipientId)) {
            return "recipient_mismatch";
        }
        if (!(object.get("provider") instanceof String provider) || provider.isEmpty()
                || PortalMyCarlosSendJson.codePoints(provider) > REQUEST_PROVIDER_MAX_CHARS) {
            return "bad_provider";
        }
        String reason = PortalMyCarlosSendJson.checkText(provider, true);
        if (reason != null) {
            return "provider_" + reason;
        }
        for (String field : new String[] {"need", "why"}) {
            if (!(object.get(field) instanceof String words) || PortalMyCarlosSendJson.isBlank(words)) {
                return field + "_empty";
            }
            if (words.getBytes(StandardCharsets.UTF_8).length > REQUEST_WORDS_MAX_BYTES) {
                return field + "_too_long";
            }
            reason = PortalMyCarlosSendJson.checkText(words, false);
            if (reason != null) {
                return field + "_" + reason;
            }
        }
        Long createdAt = integer(object.get("created_at"));
        Long expiresAt = integer(object.get("expires_at"));
        if (createdAt == null || expiresAt == null) {
            return "bad_number";
        }
        if (expiresAt <= createdAt) {
            return "bad_lifetime";
        }
        if (expiresAt - createdAt > REQUEST_LIFETIME_MAX_SECONDS) {
            return "lifetime_too_long";
        }
        Long maxFiles = integer(object.get("max_files"));
        if (maxFiles == null || maxFiles < 1 || maxFiles > ATTACHMENTS_MAX) {
            return "bad_limit";
        }
        Long maxBytes = integer(object.get("max_bytes"));
        if (maxBytes == null || maxBytes < 1 || maxBytes > messageMaxBytes) {
            return "bad_limit";
        }
        if (now != null) {
            if (createdAt > now + CREATED_SKEW_SECONDS) {
                return "bad_time";
            }
            if (expiresAt <= now) {
                return "expired";
            }
        }
        return null;
    }

    /** {@code v} is exactly the integer 1: not true, not 1.0, not "1", not null. */
    private static boolean versionOk(Map<?, ?> object) {
        Long version = integer(object.get("v"));
        return version != null && version == VERSION;
    }

    /** An integer in 0..2^53-1, or {@code null} for anything else (a boolean and text included). */
    private static Long integer(Object value) {
        if (!(value instanceof Long || value instanceof Integer)) {
            return null;
        }
        long number = ((Number) value).longValue();
        return number >= 0 && number <= PortalMyCarlosSendJson.MAX_SAFE_INTEGER ? number : null;
    }

    private static boolean isIdText(Object value) {
        return value instanceof String text && ID_TEXT.matcher(text).matches();
    }

    /** A signed object's ceiling counts its canonical bytes, before any field rule. */
    private static boolean overCeiling(Map<?, ?> object, int limit) {
        try {
            return PortalMyCarlosSendJson.canonical(object).length > limit;
        } catch (PortalMyCarlosSendJson.NotCanonicalValueException noCanonicalForm) {
            // Only a value built in memory can get here (a parsed one is already canonical); it
            // cannot be signed either way.
            return true;
        }
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }
}

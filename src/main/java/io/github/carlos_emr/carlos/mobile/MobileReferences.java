/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.utility.EncryptionUtils;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.Base64;

/**
 * Key-versioned, authenticated, encrypted references and SQL keyset cursors.
 * Packs {@code [version=0x01, kidLength, kidBytes..., ciphertext...]} inside the Base64URL
 * payload so the wire format stays strictly URL-safe {@code [A-Za-z0-9_-]{48,512}} while
 * preserving key-rotation metadata. No appointment or patient numbers appear in request paths.
 */
final class MobileReferences {
    private static final byte VERSION_1 = 0x01;
    private static final String DEFAULT_KEY_ID = "k1";

    private MobileReferences() {}

    record Link(int visit, int patient) {}

    /** Decoded SQL keyset pagination boundary, bound to grant, query and clinic day window. */
    record Keyset(LocalDate date, LocalTime start, int id) {}

    static String reference(String type, String grant, int visit, int patient) {
        return reference(type, grant, visit, patient, DEFAULT_KEY_ID);
    }

    static String reference(String type, String grant, int visit, int patient, String keyId) {
        return seal("mobile-v1:" + type + ":" + grant + ":" + visit + ":" + patient, keyId);
    }

    static Link visit(String type, String grant, String reference) {
        String[] fields = open(reference, 404).split(":", -1);
        if (fields.length != 5 || !"mobile-v1".equals(fields[0]) || !type.equals(fields[1])
                || !MobileProof.matches(grant, fields[2])) throw new MobileError(404, "not_found");
        try {
            return new Link(Integer.parseInt(fields[3]), Integer.parseInt(fields[4]));
        } catch (NumberFormatException bad) {
            throw new MobileError(404, "not_found");
        }
    }

    static String keysetCursor(String grant, String query, LocalDate window, LocalDate boundaryDate,
                               LocalTime boundaryStart, int boundaryId) {
        return keysetCursor(grant, query, window, boundaryDate, boundaryStart, boundaryId, DEFAULT_KEY_ID);
    }

    static String keysetCursor(String grant, String query, LocalDate window, LocalDate boundaryDate,
                               LocalTime boundaryStart, int boundaryId, String keyId) {
        String payload = "mobile-ks|" + grant + "|" + MobileProof.digest(query) + "|" + window
                + "|" + boundaryDate + "|" + boundaryStart + "|" + boundaryId;
        return seal(payload, keyId);
    }

    static Keyset openKeyset(String cursor, String grant, String query, LocalDate window) {
        if (cursor == null) return null;
        String[] fields = open(cursor, 400).split("\\|", -1);
        if (fields.length != 7 || !"mobile-ks".equals(fields[0])
                || !MobileProof.matches(grant, fields[1])
                || !MobileProof.matches(MobileProof.digest(query), fields[2])) {
            throw new MobileError(400, "invalid_cursor");
        }
        if (!MobileProof.matches(window.toString(), fields[3])) {
            throw new MobileError(409, "snapshot_changed");
        }
        try {
            return new Keyset(LocalDate.parse(fields[4]), LocalTime.parse(fields[5]), Integer.parseInt(fields[6]));
        } catch (RuntimeException invalid) {
            throw new MobileError(400, "invalid_cursor");
        }
    }

    /** Extracts the key version identifier stamped in a v1 envelope, or {@code null} for legacy payloads. */
    static String keyIdOf(String ref) {
        if (ref == null || !ref.matches("[A-Za-z0-9_-]{48,512}")) return null;
        try {
            byte[] raw = Base64.getUrlDecoder().decode(ref);
            if (raw.length > 3 && raw[0] == VERSION_1) {
                int kidLen = raw[1] & 0xFF;
                if (kidLen >= 1 && kidLen <= 16 && raw.length > 2 + kidLen) {
                    String kid = new String(raw, 2, kidLen, StandardCharsets.US_ASCII);
                    if (kid.matches("[A-Za-z0-9_-]{1,16}")) return kid;
                }
            }
        } catch (IllegalArgumentException ignored) {
            return null;
        }
        return null;
    }

    private static String seal(String value, String keyId) {
        String kid = keyId != null && keyId.matches("[A-Za-z0-9_-]{1,16}") ? keyId : DEFAULT_KEY_ID;
        byte[] kidBytes = kid.getBytes(StandardCharsets.US_ASCII);
        try {
            byte[] encrypted = EncryptionUtils.encrypt(value.getBytes(StandardCharsets.UTF_8));
            byte[] envelope = new byte[2 + kidBytes.length + encrypted.length];
            envelope[0] = VERSION_1;
            envelope[1] = (byte) kidBytes.length;
            System.arraycopy(kidBytes, 0, envelope, 2, kidBytes.length);
            System.arraycopy(encrypted, 0, envelope, 2 + kidBytes.length, encrypted.length);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(envelope);
        } catch (Exception e) {
            throw new MobileError(503, "reference_service_unavailable");
        }
    }

    private static String open(String ref, int status) {
        try {
            if (ref == null || !ref.matches("[A-Za-z0-9_-]{48,512}")) throw new IllegalArgumentException();
            byte[] raw = Base64.getUrlDecoder().decode(ref);
            byte[] ciphertext = raw;
            if (raw.length > 3 && raw[0] == VERSION_1) {
                int kidLen = raw[1] & 0xFF;
                if (kidLen >= 1 && kidLen <= 16 && raw.length > 2 + kidLen) {
                    String kid = new String(raw, 2, kidLen, StandardCharsets.US_ASCII);
                    if (kid.matches("[A-Za-z0-9_-]{1,16}")) {
                        ciphertext = Arrays.copyOfRange(raw, 2 + kidLen, raw.length);
                    }
                }
            }
            return new String(EncryptionUtils.decrypt(ciphertext), StandardCharsets.UTF_8);
        } catch (IllegalStateException unavailable) {
            throw new MobileError(503, "reference_service_unavailable");
        } catch (Exception e) {
            throw new MobileError(status, status == 404 ? "not_found" : "invalid_cursor");
        }
    }
}

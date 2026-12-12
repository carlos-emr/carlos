/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Authenticated, encrypted references. No appointment or patient numbers appear in request paths. */
final class MobileReferences {
    private MobileReferences() {}

    record Link(int visit, int patient) {}

    static String reference(String type, String grant, int visit, int patient) {
        return seal("mobile-v1:" + type + ":" + grant + ":" + visit + ":" + patient);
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

    static String cursor(String grant, String query, String snapshot, int offset) {
        return seal("mobile-page:" + grant + ":" + MobileProof.digest(query) + ":" + snapshot + ":" + offset);
    }

    static int offset(String cursor, String grant, String query, String snapshot) {
        if (cursor == null) return 0;
        String[] fields = open(cursor, 400).split(":", -1);
        if (fields.length != 5 || !"mobile-page".equals(fields[0]) || !MobileProof.matches(grant, fields[1])
                || !MobileProof.matches(MobileProof.digest(query), fields[2]) || !fields[4].matches("[0-9]{1,7}")) {
            throw new MobileError(400, "invalid_cursor");
        }
        if (!MobileProof.matches(fields[3], snapshot)) throw new MobileError(409, "snapshot_changed");
        return Integer.parseInt(fields[4]);
    }

    private static String seal(String value) {
        try {
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(EncryptionUtils.encrypt(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new MobileError(503, "reference_service_unavailable");
        }
    }

    private static String open(String ref, int status) {
        try {
            if (!ref.matches("[A-Za-z0-9_-]{48,512}")) throw new IllegalArgumentException();
            byte[] bytes = Base64.getUrlDecoder().decode(ref);
            return new String(EncryptionUtils.decrypt(bytes), StandardCharsets.UTF_8);
        } catch (IllegalStateException unavailable) {
            throw new MobileError(503, "reference_service_unavailable");
        } catch (Exception e) {
            throw new MobileError(status, status == 404 ? "not_found" : "invalid_cursor");
        }
    }
}

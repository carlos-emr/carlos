/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;

/**
 * What a saved new-consultation form records with its {@link FormSubmissionGuard} claim, so that a
 * repeat of the same form ends as the first save did.
 *
 * @param requestId the stored consultation request
 * @param digest the {@linkplain #digest content} that was saved; the content itself is not kept
 * @param signatureNotApplied whether that save warned that the signature was left out
 */
record ConsultationCreateSubmission(String requestId, String digest, boolean signatureNotApplied) {

    /** Not part of the referral: the two tokens, and which of the submit buttons was pressed. */
    private static final Set<String> NOT_CONTENT = Set.of(FormSubmissionGuard.PARAMETER, "CSRF-TOKEN", "submission");

    /** @return the text for {@link FormSubmissionGuard.Claim#saved} */
    String result() {
        return requestId + ":" + digest + ":" + signatureNotApplied;
    }

    static ConsultationCreateSubmission parse(String result) {
        String[] parts = result.split(":");
        return new ConsultationCreateSubmission(parts[0], parts[1], Boolean.parseBoolean(parts[2]));
    }

    /** @return a SHA-256 over the posted fields; two posts of one form are the same referral exactly when it is equal */
    static String digest(Map<String, String[]> posted) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            new TreeMap<>(posted).forEach((name, values) -> {
                if (NOT_CONTENT.contains(name)) return;
                update(digest, name);
                digest.update(ByteBuffer.allocate(4).putInt(values.length).array());
                for (String value : values) update(digest, value);
            });
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required by every Java runtime", impossible);
        }
    }

    /** Length-prefixed, so text moved from one field to the next is a different referral. */
    private static void update(MessageDigest digest, String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        digest.update(ByteBuffer.allocate(4).putInt(bytes.length).array());
        digest.update(bytes);
    }
}

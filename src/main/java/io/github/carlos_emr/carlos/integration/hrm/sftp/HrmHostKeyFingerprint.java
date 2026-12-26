/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.hrm.sftp;

import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Reads the SHA-256 fingerprint of a hospital report server's key in the forms in which tools print it.
 *
 * <p>The settings page and the connection both read fingerprints here, so whatever can be saved can also
 * match a server.</p>
 */
public final class HrmHostKeyFingerprint {

    private static final String PREFIX = "SHA256:";
    private static final int SHA256_BYTES = 32;
    private static final Pattern HEX = Pattern.compile("[0-9a-fA-F]{64}|[0-9a-fA-F]{2}(?::[0-9a-fA-F]{2}){31}");

    private HrmHostKeyFingerprint() {
    }

    /**
     * Accepts {@code SHA256:} followed by Base64, with or without padding, and 64 hexadecimal digits, with or
     * without colons and prefix.
     *
     * @param entered a fingerprint as an administrator typed or pasted it, may be {@code null}
     * @return the form {@code ssh-keygen} prints, or empty when this is not a whole SHA-256 fingerprint
     */
    public static Optional<String> canonical(String entered) {
        if (entered == null) {
            return Optional.empty();
        }
        String value = entered.trim();
        boolean prefixed = value.regionMatches(true, 0, PREFIX, 0, PREFIX.length());
        if (prefixed) {
            value = value.substring(PREFIX.length());
        }
        byte[] digest;
        if (HEX.matcher(value).matches()) {
            digest = HexFormat.of().parseHex(value.replace(":", ""));
        } else if (prefixed) {
            try {
                digest = Base64.getDecoder().decode(value);
            } catch (IllegalArgumentException notBase64) {
                return Optional.empty();
            }
        } else {
            return Optional.empty();
        }
        return digest.length == SHA256_BYTES ? Optional.of(of(digest)) : Optional.empty();
    }

    /**
     * @param digest a SHA-256 digest
     * @return the form {@code ssh-keygen} prints
     */
    static String of(byte[] digest) {
        return PREFIX + Base64.getEncoder().withoutPadding().encodeToString(digest);
    }
}

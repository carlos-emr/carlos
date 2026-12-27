/*
 * Copyright (c) 2026 CARLOS EMR Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.Misc;
import io.github.carlos_emr.carlos.managers.SecurityManager;

/** New PINs use the same salted BCrypt encoder as login passwords. */
public final class PinCredentials {
    // BCrypt accepts at most 72 bytes. A distinct tag prevents an ordinary
    // PIN from being interpreted as the pre-hash of a longer UTF-8 value.
    private static final String LONG_PIN = "{pin-sha384}";
    private static final String BCRYPT = "{bcrypt}";

    private PinCredentials() { }

    private static String digest(String raw) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-384").digest(raw.getBytes(StandardCharsets.UTF_8));
            return java.util.Base64.getEncoder().encodeToString(bytes);
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-384 unavailable", impossible);
        }
    }

    public static boolean isHashed(String stored) {
        return stored != null && (stored.startsWith(BCRYPT) || stored.startsWith(LONG_PIN + BCRYPT));
    }

    /** Match the login form's four to six ASCII digits. */
    public static boolean validForLogin(String raw) {
        return raw != null && raw.matches("[0-9]{4,6}");
    }

    /** Never set a credential the login form cannot submit. Empty clears the admin control. */
    public static String encodeNew(SecurityManager manager, String raw) {
        if (raw != null && !raw.isEmpty() && !validForLogin(raw)) {
            throw new IllegalArgumentException("PIN must contain four to six digits");
        }
        return encode(manager, raw);
    }

    /** Preserve an omitted or explicitly cleared PIN. */
    public static String encode(SecurityManager manager, String raw) {
        if (raw == null || raw.isEmpty()) {
            return raw;
        }
        if (raw.getBytes(StandardCharsets.UTF_8).length > 72) {
            return LONG_PIN + manager.encodePassword(digest(raw));
        }
        return manager.encodePassword(raw);
    }

    /** Reports whether {@link #matches} evaluates one BCrypt hash for these inputs. */
    public static boolean usesBcrypt(String raw, String stored) {
        if (raw == null || raw.length() < 3 || stored == null || stored.isEmpty()) {
            return false;
        }
        if (stored.startsWith(LONG_PIN + BCRYPT)) {
            return true;
        }
        return isHashed(stored) && raw.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    /** The old installation setting is used only for records without a BCrypt marker. */
    @SuppressWarnings("deprecation")
    public static boolean matches(SecurityManager manager, String raw, String stored) {
        if (raw == null || raw.length() < 3 || stored == null || stored.isEmpty()) {
            return false;
        }
        if (stored.startsWith(LONG_PIN + BCRYPT)) {
            return manager.matchesPassword(digest(raw), stored.substring(LONG_PIN.length()));
        }
        if (isHashed(stored)) {
            return raw.getBytes(StandardCharsets.UTF_8).length <= 72 && manager.matchesPassword(raw, stored);
        }
        String candidate = CarlosProperties.getInstance().isPINEncripted() ? Misc.encryptPIN(raw) : raw;
        return MessageDigest.isEqual(candidate.getBytes(StandardCharsets.UTF_8), stored.getBytes(StandardCharsets.UTF_8));
    }
}

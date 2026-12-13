/*
 * Copyright (c) 2026 CARLOS EMR Contributors.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.Misc;
import io.github.carlos_emr.carlos.managers.SecurityManager;

/** New PINs use the same salted BCrypt encoder as login passwords. */
public final class PinCredentials {
    private PinCredentials() { }

    public static boolean isHashed(String stored) {
        return stored != null && stored.startsWith("{bcrypt}");
    }

    /** Preserve an omitted or explicitly cleared PIN. */
    public static String encode(SecurityManager manager, String raw) {
        if (raw == null || raw.isEmpty()) {
            return raw;
        }
        if (raw.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("PIN exceeds BCrypt input limit");
        }
        return manager.encodePassword(raw);
    }

    /** The old installation setting is used only for records without a BCrypt marker. */
    @SuppressWarnings("deprecation")
    public static boolean matches(SecurityManager manager, String raw, String stored) {
        if (raw == null || raw.length() < 3 || stored == null || stored.isEmpty()) {
            return false;
        }
        if (isHashed(stored)) {
            return raw.getBytes(StandardCharsets.UTF_8).length <= 72 && manager.matchesPassword(raw, stored);
        }
        String candidate = CarlosProperties.getInstance().isPINEncripted() ? Misc.encryptPIN(raw) : raw;
        return MessageDigest.isEqual(candidate.getBytes(StandardCharsets.UTF_8), stored.getBytes(StandardCharsets.UTF_8));
    }
}

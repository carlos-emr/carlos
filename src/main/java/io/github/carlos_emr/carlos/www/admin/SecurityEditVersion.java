/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.www.admin;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Date;
import java.util.HexFormat;

import io.github.carlos_emr.carlos.commn.model.Security;

/**
 * A version of a login ({@code security} row) that carries no credential.
 *
 * <p>On this line its live use is {@link #forPasswordReset}: a forced password reset challenge is
 * bound to the login as it was when the challenge was issued, and {@code Login2Action},
 * {@code SecurityManager}, {@code SecurityDaoImpl} and {@code AccountAccessRevocationService}
 * refuse to complete it once that binding has changed.</p>
 *
 * <p>This is not the version the Security Records edit form posts. That form
 * ({@code securityupdatesecurity.jsp}) carries
 * {@link io.github.carlos_emr.carlos.admin.web.SecurityEditVersion}, which
 * {@code admin.web.SecurityUpdate2Action} compares with the row it has locked before it writes
 * anything. {@value #PARAMETER}, {@link #isPresent} and {@link #matches} belong to the release
 * line's edit flow and have no caller here; they are kept so forward merges from that line keep
 * applying to this class.</p>
 *
 * <p>{@link #of} is a SHA-256 over the login's user name, provider number, expiry flag and date,
 * both lock flags, Force password reset, the MFA switch, and the row's three change times
 * ({@code lastUpdateDate}, {@code passwordUpdateDate}, {@code pinUpdateDate}). The times alone are
 * not enough: they are stored to the second, so two changes within one second would look the
 * same. The password hash, the PIN, the MFA secret and the ONE ID values never enter it.
 * {@link #forPasswordReset} adds the stored password hash, so a password changed by any other
 * route also ends a pending reset challenge, even within the same second.</p>
 *
 * @since 2026-11-13
 */
public final class SecurityEditVersion {

    /** The request parameter, and hidden edit-form field, that carries the version. */
    public static final String PARAMETER = "securityVersion";

    private SecurityEditVersion() { }

    /**
     * @param version the posted {@value #PARAMETER} value
     * @return whether the form carried a version to compare
     */
    public static boolean isPresent(String version) {
        return version != null && !version.isBlank();
    }

    /**
     * Whether a posted version names the stored row as it is now.
     *
     * @param version the posted {@value #PARAMETER} value; must be {@linkplain #isPresent present}
     * @param security the row as currently stored
     * @return {@code true} when the form was rendered from the row as it is now
     */
    public static boolean matches(String version, Security security) {
        return isPresent(version) && version.trim().equals(of(security));
    }

    /**
     * Computes the version of a login as stored.
     *
     * @param security the {@code security} row
     * @return an opaque 64-character token that changes whenever a value the edit form shows or
     *         writes, or one of the row's change times, changes; it carries no credential
     */
    public static String of(Security security) {
        String state = String.join("\u0000",
                text(security.getUserName()),
                text(security.getProviderNo()),
                String.valueOf(security.getBExpireset()),
                millis(security.getDateExpiredate()),
                String.valueOf(security.getBLocallockset()),
                String.valueOf(security.getBRemotelockset()),
                String.valueOf(security.isForcePasswordReset()),
                Boolean.toString(security.isUsingMfa()),
                millis(security.getLastUpdateDate()),
                millis(security.getPasswordUpdateDate()),
                millis(security.getPinUpdateDate()));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(state.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required by every Java runtime", impossible);
        }
    }

    /** Binds a server-side reset challenge to the exact stored password as well as the login state. */
    public static String forPasswordReset(Security security) {
        return org.apache.commons.codec.digest.DigestUtils.sha256Hex(of(security) + "\u0000" + security.getPassword());
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    private static String millis(Date date) {
        return date == null ? "" : Long.toString(date.getTime());
    }
}

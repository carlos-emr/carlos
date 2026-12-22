/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.smart.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Cryptographic token generation, SHA-256 digesting, salted PBKDF2-HMAC-SHA256 secret hashing,
 * and constant-time equality utilities for SMART-on-FHIR v2.0.
 *
 * @since 2026-12-21
 */
public final class SmartSecretHasher {

    private static final String PBKDF2_PREFIX = "pbkdf2_sha256$";
    private static final String PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256";
    private static final int PBKDF2_ITERATIONS = 210_000;
    private static final int PBKDF2_SALT_BYTES = 16;
    private static final int PBKDF2_KEY_BITS = 256;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final HexFormat LOWER_HEX = HexFormat.of();

    private SmartSecretHasher() {
    }

    /**
     * Generates a high-entropy URL-safe unpadded Base64 opaque token (256 bits -> 43 chars).
     *
     * @return String URL-safe random token
     */
    public static String generateOpaqueToken() {
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    /**
     * Computes lowercase hexadecimal SHA-256 of UTF-8 input.
     *
     * @param input String raw token or identifier
     * @return String 64-char lowercase hex SHA-256
     */
    public static String sha256Hex(String input) {
        if (input == null) {
            throw new IllegalArgumentException("input must not be null");
        }
        return LOWER_HEX.formatHex(sha256Bytes(input.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * Computes raw 32-byte SHA-256 digest.
     *
     * @param input byte[] input bytes
     * @return byte[] 32-byte digest
     */
    public static byte[] sha256Bytes(byte[] input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(input);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    /**
     * Constant-time UTF-8 string comparison using {@link MessageDigest#isEqual(byte[], byte[])}.
     *
     * @param expected String expected secret or digest
     * @param actual   String candidate secret or digest
     * @return boolean {@code true} when both are non-null and byte-identical
     */
    public static boolean constantTimeEquals(String expected, String actual) {
        if (expected == null || actual == null) {
            return false;
        }
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Hashes a confidential client secret using salted PBKDF2-HMAC-SHA256 (210,000 iterations).
     *
     * @param rawSecret String raw client secret (minimum 16 characters)
     * @return String encoded hash string {@code pbkdf2_sha256$<iter>$<saltB64>$<hashB64>}
     */
    public static String hashClientSecret(String rawSecret) {
        if (rawSecret == null || rawSecret.length() < 16) {
            throw new IllegalArgumentException("Client secret must be at least 16 characters");
        }
        byte[] salt = new byte[PBKDF2_SALT_BYTES];
        RANDOM.nextBytes(salt);
        byte[] derived = pbkdf2(rawSecret.toCharArray(), salt, PBKDF2_ITERATIONS, PBKDF2_KEY_BITS);
        try {
            return PBKDF2_PREFIX + PBKDF2_ITERATIONS + "$"
                    + Base64.getEncoder().encodeToString(salt) + "$"
                    + Base64.getEncoder().encodeToString(derived);
        } finally {
            Arrays.fill(derived, (byte) 0);
        }
    }

    /**
     * Verifies a candidate confidential client secret in constant time against a stored salted
     * PBKDF2 hash.
     *
     * @param rawSecret  String candidate client secret
     * @param storedHash String persisted {@code pbkdf2_sha256$...} hash
     * @return boolean {@code true} only when the secret matches
     */
    public static boolean verifyClientSecret(String rawSecret, String storedHash) {
        if (rawSecret == null || rawSecret.isEmpty() || storedHash == null || !storedHash.startsWith(PBKDF2_PREFIX)) {
            return false;
        }
        String[] parts = storedHash.split("\\$");
        if (parts.length != 4) {
            return false;
        }
        try {
            int iterations = Integer.parseInt(parts[1]);
            if (iterations < 10_000 || iterations > 2_000_000) {
                return false;
            }
            byte[] salt = Base64.getDecoder().decode(parts[2]);
            byte[] expected = Base64.getDecoder().decode(parts[3]);
            byte[] actual = pbkdf2(rawSecret.toCharArray(), salt, iterations, expected.length * 8);
            try {
                return MessageDigest.isEqual(expected, actual);
            } finally {
                Arrays.fill(actual, (byte) 0);
            }
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static byte[] pbkdf2(char[] secret, byte[] salt, int iterations, int keyBits) {
        PBEKeySpec spec = new PBEKeySpec(secret, salt, iterations, keyBits);
        try {
            return SecretKeyFactory.getInstance(PBKDF2_ALGORITHM).generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PBKDF2 derivation failed", e);
        } finally {
            spec.clearPassword();
            Arrays.fill(secret, '\0');
        }
    }
}

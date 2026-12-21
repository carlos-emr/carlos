/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.oneid.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;

/**
 * Pure RFC 5869 HKDF-SHA256 derivation helper isolating the {@code {ONEID1}} fallback key domain
 * from CARLOS's legacy {@code {ENC}} key usage of {@code encryption.util.secret.key}.
 *
 * @since 2026-12-05
 */
public final class OneIdKeyDerivation {

    private static final int SHA256_BLOCK_BYTES = 64;
    private static final byte[] HKDF_SALT =
            "CARLOS-ONEID1-HKDF-SHA256-SALT-v1".getBytes(StandardCharsets.UTF_8);
    private static final byte[] HKDF_INFO_KEY_1 =
            "CARLOS-ONEID1-ENVELOPE-AES256-KEY-1".getBytes(StandardCharsets.UTF_8);

    private OneIdKeyDerivation() {
    }

    /**
     * Derives a 32-byte AES-256 key (key id {@code 1}) from the configured application secret key
     * using HKDF-SHA256 (RFC 5869 extract-then-expand).
     *
     * @param applicationSecretKey String raw value of {@code encryption.util.secret.key}
     * @return byte[] 32-byte derived AES-256 key material
     * @throws OneIdEnvelopeException if the secret key is blank or SHA-256 fails
     */
    public static byte[] deriveDefaultKey1(String applicationSecretKey) {
        if (applicationSecretKey == null || applicationSecretKey.isBlank()) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.KEY_UNAVAILABLE,
                    "Application secret key is missing; cannot derive ONE ID envelope key");
        }
        byte[] ikm = applicationSecretKey.trim().getBytes(StandardCharsets.UTF_8);
        try {
            return hkdfSha256(HKDF_SALT, ikm, HKDF_INFO_KEY_1, OneIdKeyring.KEY_BYTES);
        } finally {
            Arrays.fill(ikm, (byte) 0);
        }
    }

    /**
     * Executes RFC 5869 HKDF-SHA256 for output lengths up to 32 bytes (single expand block).
     *
     * @param salt   byte[] public domain-separation salt (RFC 5869 §3.1)
     * @param ikm    byte[] input keying material
     * @param info   byte[] context/application info label
     * @param length int requested output length in bytes (1..32)
     * @return byte[] derived key bytes
     * @throws OneIdEnvelopeException if length is out of range or SHA-256 fails
     */
    static byte[] hkdfSha256(byte[] salt, byte[] ikm, byte[] info, int length) {
        if (length <= 0 || length > 32) {
            throw new IllegalArgumentException("HKDF single-block length must be between 1 and 32 bytes");
        }
        byte[] prk = null;
        byte[] t1 = null;
        byte[] expandInput = Arrays.copyOf(info, info.length + 1);
        expandInput[info.length] = 0x01;
        try {
            prk = hmacSha256(salt, ikm);
            t1 = hmacSha256(prk, expandInput);
            return Arrays.copyOf(t1, length);
        } catch (GeneralSecurityException e) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.ENCRYPTION_FAILED,
                    "HKDF-SHA256 derivation failed for ONE ID envelope key",
                    e);
        } finally {
            Arrays.fill(expandInput, (byte) 0);
            if (prk != null) {
                Arrays.fill(prk, (byte) 0);
            }
            if (t1 != null) {
                Arrays.fill(t1, (byte) 0);
            }
        }
    }

    private static byte[] hmacSha256(byte[] key, byte[] message) throws GeneralSecurityException {
        MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        byte[] keyBlock = new byte[SHA256_BLOCK_BYTES];
        byte[] oKeyPad = new byte[SHA256_BLOCK_BYTES];
        byte[] iKeyPad = new byte[SHA256_BLOCK_BYTES];
        byte[] innerHash = null;
        try {
            byte[] normalizedKey = key.length > SHA256_BLOCK_BYTES ? sha256.digest(key) : key;
            System.arraycopy(normalizedKey, 0, keyBlock, 0, normalizedKey.length);
            for (int i = 0; i < SHA256_BLOCK_BYTES; i++) {
                oKeyPad[i] = (byte) (keyBlock[i] ^ 0x5c);
                iKeyPad[i] = (byte) (keyBlock[i] ^ 0x36);
            }
            sha256.reset();
            sha256.update(iKeyPad);
            sha256.update(message);
            innerHash = sha256.digest();

            sha256.reset();
            sha256.update(oKeyPad);
            sha256.update(innerHash);
            return sha256.digest();
        } finally {
            Arrays.fill(keyBlock, (byte) 0);
            Arrays.fill(oKeyPad, (byte) 0);
            Arrays.fill(iKeyPad, (byte) 0);
            if (innerHash != null) {
                Arrays.fill(innerHash, (byte) 0);
            }
        }
    }
}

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
package io.github.carlos_emr.carlos.integration.oneid.crypto;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;

/**
 * Pure RFC 5869 HKDF-SHA256 derivation helper isolating the {@code {ONEID1}} fallback key domain
 * from CARLOS's legacy {@code {ENC}} key usage of {@code encryption.util.secret.key}.
 *
 * @since 2026-12-05
 */
public final class OneIdKeyDerivation {

    private static final String HMAC_SHA256 = "HmacSHA256";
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
     * @throws OneIdEnvelopeException if the secret key is blank or JCE HMAC-SHA256 fails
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
     * @param salt   byte[] domain-separation salt
     * @param ikm    byte[] input keying material
     * @param info   byte[] context/application info label
     * @param length int requested output length in bytes (1..32)
     * @return byte[] derived key bytes
     * @throws OneIdEnvelopeException if length is out of range or HMAC fails
     */
    static byte[] hkdfSha256(byte[] salt, byte[] ikm, byte[] info, int length) {
        if (length <= 0 || length > 32) {
            throw new IllegalArgumentException("HKDF single-block length must be between 1 and 32 bytes");
        }
        byte[] prk = null;
        byte[] t1 = null;
        try {
            Mac extractMac = Mac.getInstance(HMAC_SHA256);
            extractMac.init(new SecretKeySpec(salt, HMAC_SHA256));
            prk = extractMac.doFinal(ikm);

            Mac expandMac = Mac.getInstance(HMAC_SHA256);
            expandMac.init(new SecretKeySpec(prk, HMAC_SHA256));
            expandMac.update(info);
            expandMac.update((byte) 0x01);
            t1 = expandMac.doFinal();
            return Arrays.copyOf(t1, length);
        } catch (GeneralSecurityException e) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.ENCRYPTION_FAILED,
                    "HKDF-SHA256 derivation failed for ONE ID envelope key",
                    e);
        } finally {
            if (prk != null) {
                Arrays.fill(prk, (byte) 0);
            }
            if (t1 != null) {
                Arrays.fill(t1, (byte) 0);
            }
        }
    }
}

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
package io.github.carlos_emr.carlos.integration.hrm.crypto;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmReportEncoding;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmDecryptionException.FailureReason;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.regex.Pattern;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/**
 * Clean-room OntarioMD HRM inbound payload decryptor implementing the external provincial
 * wire specification: 128-bit AES in ECB mode with PKCS#5/PKCS#7 padding
 * ({@code AES/ECB/PKCS5Padding}) using an OntarioMD-issued 32-character hexadecimal key.
 *
 * <p>ECB mode is used exclusively to decrypt inbound OntarioMD HRM SFTP payloads as
 * mandated by the provincial specification. All CARLOS-internal secret storage at rest uses
 * authenticated AES-GCM via {@link io.github.carlos_emr.carlos.utility.EncryptionUtils}.</p>
 *
 * @since 2026-12-20
 */
public class HrmPayloadDecryptor {

    /** Default maximum encrypted and decrypted HRM report size (25 MiB). */
    public static final int DEFAULT_MAX_PAYLOAD_BYTES = 25 * 1024 * 1024;

    /** Minimum operator-configurable maximum file size (1 MiB). */
    public static final int MIN_MAX_PAYLOAD_BYTES = 1 * 1024 * 1024;

    /** Maximum operator-configurable maximum file size (25 MiB). */
    public static final int MAX_MAX_PAYLOAD_BYTES = 25 * 1024 * 1024;

    /** Required AES-128 block size in bytes. */
    public static final int AES_BLOCK_SIZE_BYTES = 16;

    /** Required hexadecimal key length for AES-128 (32 hex chars = 16 bytes). */
    public static final int REQUIRED_HEX_KEY_LENGTH = 32;

    private static final String ONTARIOMD_WIRE_TRANSFORMATION = "AES/ECB/PKCS5Padding";
    private static final Pattern HEX_KEY_PATTERN = Pattern.compile("^[0-9a-fA-F]{32}$");

    /**
     * Validates whether {@code hexKey} is a well-formed 32-character hexadecimal AES-128 key.
     *
     * @param hexKey String candidate hexadecimal key (may be {@code null})
     * @return boolean {@code true} iff trimmed {@code hexKey} has exactly 32 hex digits
     */
    public static boolean isValidHexKey(String hexKey) {
        if (hexKey == null) {
            return false;
        }
        return HEX_KEY_PATTERN.matcher(hexKey.trim()).matches();
    }

    /**
     * A decrypted report.
     *
     * @param xml           byte[] its XML in UTF-8
     * @param convertedFrom String the encoding it was converted from, or {@code null} when it was sent in UTF-8
     */
    @SuppressFBWarnings(
            value = {"EI_EXPOSE_REP", "EI_EXPOSE_REP2"},
            justification = "Hands up to 25 MiB from one method to its only caller; a copy would double that")
    // Not copied: the array goes from one method to its only caller, and a report can have 25 MiB.
    public record DecryptedReport(byte[] xml, String convertedFrom) { // NOSONAR java:S6218 - goes from one method to its only caller, never compared or printed
    }

    /**
     * Decrypts an OntarioMD HRM encrypted payload using the default 25 MiB size limit.
     *
     * @param ciphertext byte[] raw AES-128-ECB ciphertext downloaded from HRM SFTP
     * @param hexKey     String 32-character hexadecimal AES-128 key
     * @return byte[] validated UTF-8 plaintext XML bytes
     * @throws HrmDecryptionException if key validation, ciphertext framing, decryption, size bounds, or UTF-8 validation fails
     */
    public byte[] decrypt(byte[] ciphertext, String hexKey) throws HrmDecryptionException {
        return decrypt(ciphertext, hexKey, DEFAULT_MAX_PAYLOAD_BYTES);
    }

    /**
     * Decrypts an OntarioMD HRM encrypted payload with an explicit upper byte-size cap.
     *
     * @param ciphertext      byte[] raw AES-128-ECB ciphertext
     * @param hexKey          String 32-character hexadecimal AES-128 key
     * @param maxPayloadBytes int positive upper bound in bytes for both ciphertext and plaintext
     * @return byte[] validated UTF-8 plaintext XML bytes
     * @throws HrmDecryptionException if any fail-closed validation or cryptographic step fails
     */
    public byte[] decrypt(byte[] ciphertext, String hexKey, int maxPayloadBytes) throws HrmDecryptionException {
        return decrypt(ciphertext, hexKey, maxPayloadBytes, null);
    }

    /**
     * Decrypts an OntarioMD HRM encrypted payload and tells which encoding it was sent in.
     *
     * @param ciphertext      byte[] raw AES-128-ECB ciphertext
     * @param hexKey          String 32-character hexadecimal AES-128 key
     * @param maxPayloadBytes int positive upper bound in bytes for both ciphertext and plaintext
     * @return DecryptedReport validated UTF-8 plaintext XML bytes and their former encoding
     * @throws HrmDecryptionException if any fail-closed validation or cryptographic step fails
     */
    public DecryptedReport decryptReport(byte[] ciphertext, String hexKey, int maxPayloadBytes)
            throws HrmDecryptionException {
        String[] convertedFromOut = new String[1];
        byte[] xml = decrypt(ciphertext, hexKey, maxPayloadBytes, convertedFromOut);
        return new DecryptedReport(xml, convertedFromOut[0]);
    }

    // ECB_MODE, CIPHER_INTEGRITY: the sender chooses this cipher, and it has no authentication tag that could be checked.
    @SuppressFBWarnings(
            value = {"ECB_MODE", "CIPHER_INTEGRITY"},
            justification = "AES/ECB/PKCS5Padding is mandated exclusively by the external OntarioMD HRM SFTP wire specification for inbound files; internal storage uses EncryptionUtils AES-GCM")
    private byte[] decrypt(
            byte[] ciphertext, String hexKey, int maxPayloadBytes, String[] convertedFromOut)
            throws HrmDecryptionException {
        int effectiveLimit = maxPayloadBytes > 0 ? maxPayloadBytes : DEFAULT_MAX_PAYLOAD_BYTES;
        if (hexKey == null || hexKey.isBlank()) {
            throw new HrmDecryptionException(FailureReason.MISSING_KEY, "HRM decryption key is missing");
        }
        String trimmedKey = hexKey.trim();
        if (!HEX_KEY_PATTERN.matcher(trimmedKey).matches()) {
            throw new HrmDecryptionException(
                    FailureReason.INVALID_KEY_FORMAT,
                    "HRM decryption key must be a 32-character hexadecimal string");
        }
        if (ciphertext == null || ciphertext.length == 0) {
            throw new HrmDecryptionException(FailureReason.EMPTY_CIPHERTEXT, "HRM encrypted payload is empty");
        }
        if (ciphertext.length > effectiveLimit) {
            throw new HrmDecryptionException(
                    FailureReason.PAYLOAD_TOO_LARGE,
                    "HRM encrypted payload exceeds maximum permitted size");
        }
        if (ciphertext.length % AES_BLOCK_SIZE_BYTES != 0) {
            throw new HrmDecryptionException(
                    FailureReason.INVALID_BLOCK_LENGTH,
                    "HRM encrypted payload length is not a multiple of the 16-byte AES block size");
        }

        byte[] keyBytes = decodeHex16(trimmedKey);
        try {
            SecretKeySpec keySpec = new SecretKeySpec(keyBytes, "AES");
            // nosemgrep: java.lang.security.audit.crypto.use-of-aes-ecb.use-of-aes-ecb -- mandated by OntarioMD HRM SFTP wire protocol; internal secret storage uses AES-GCM via EncryptionUtils
            Cipher cipher = Cipher.getInstance(ONTARIOMD_WIRE_TRANSFORMATION); // NOSONAR java:S5542 OntarioMD HRM wire protocol mandates AES-128-ECB
            cipher.init(Cipher.DECRYPT_MODE, keySpec);
            byte[] plaintext = cipher.doFinal(ciphertext);
            if (plaintext == null || plaintext.length == 0) {
                throw new HrmDecryptionException(
                        FailureReason.DECRYPTION_FAILED,
                        "HRM decrypted payload is empty");
            }
            if (plaintext.length > effectiveLimit) {
                throw new HrmDecryptionException(
                        FailureReason.PAYLOAD_TOO_LARGE,
                        "HRM decrypted payload exceeds maximum permitted size");
            }
            DecryptedReport report = toUtf8Xml(plaintext);
            if (report.xml().length > effectiveLimit) {
                throw new HrmDecryptionException(
                        FailureReason.PAYLOAD_TOO_LARGE,
                        "HRM decrypted payload exceeds maximum permitted size");
            }
            if (convertedFromOut != null && convertedFromOut.length > 0) {
                convertedFromOut[0] = report.convertedFrom();
            }
            return report.xml();
        } catch (HrmDecryptionException e) {
            throw e;
        } catch (GeneralSecurityException e) {
            throw new HrmDecryptionException(
                    FailureReason.DECRYPTION_FAILED,
                    "HRM AES payload decryption failed",
                    e);
        } finally {
            Arrays.fill(keyBytes, (byte) 0);
        }
    }

    private static byte[] decodeHex16(String hex32) {
        byte[] out = new byte[AES_BLOCK_SIZE_BYTES];
        for (int i = 0; i < AES_BLOCK_SIZE_BYTES; i++) {
            int high = Character.digit(hex32.charAt(i * 2), 16);
            int low = Character.digit(hex32.charAt(i * 2 + 1), 16);
            out[i] = (byte) ((high << 4) | low);
        }
        return out;
    }

    /**
     * UTF-8 is taken as it is. Bytes in another encoding are converted only when they read as XML text, so the
     * garbage that a wrong key can produce is refused.
     */
    private static DecryptedReport toUtf8Xml(byte[] bytes) throws HrmDecryptionException {
        Charset encoding = HrmReportEncoding.detect(bytes).orElse(null);
        boolean utf8 = StandardCharsets.UTF_8.equals(encoding);
        if (encoding == null || (!utf8 && !isXmlText(new String(bytes, encoding)))) {
            throw new HrmDecryptionException(
                    FailureReason.INVALID_UTF8,
                    "HRM decrypted payload is neither UTF-8 nor XML in another known encoding");
        }
        return new DecryptedReport(HrmReportEncoding.toUtf8(bytes, encoding), utf8 ? null : encoding.name());
    }

    private static boolean isXmlText(String text) {
        return text.stripLeading().startsWith("<")
                && text.chars().noneMatch(c -> (c < 0x20 && c != '\t' && c != '\r' && c != '\n') || c == 0x7F);
    }
}

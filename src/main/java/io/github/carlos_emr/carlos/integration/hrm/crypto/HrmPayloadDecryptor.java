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
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmDecryptionException.FailureReason;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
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

    /** Maximum operator-configurable maximum file size (25 MiB, aligned with HrmXmlReader and ReadHRMFile). */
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
    @SuppressFBWarnings(
            value = "ECB_MODE",
            justification = "AES/ECB/PKCS5Padding is mandated exclusively by the external OntarioMD HRM SFTP wire specification for inbound files; internal storage uses EncryptionUtils AES-GCM")
    public byte[] decrypt(byte[] ciphertext, String hexKey, int maxPayloadBytes) throws HrmDecryptionException {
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
            byte[] normalizedUtf8 = normalizeUtf8OrIsoLatinXml(plaintext);
            if (normalizedUtf8.length > effectiveLimit) {
                throw new HrmDecryptionException(
                        FailureReason.PAYLOAD_TOO_LARGE,
                        "HRM decrypted payload exceeds maximum permitted size");
            }
            return normalizedUtf8;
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
     * Accepts strict UTF-8 payloads directly, and falls back to ISO-8859-1 transcoding ONLY when
     * the bytes form a valid XML document (starts with {@code <?xml} or {@code <} after optional
     * whitespace and contains no illegal XML 1.0 C0 control characters), so Ontario hospitals that
     * emit accented French/Latin-1 reports succeed while wrong-key garbage fails closed.
     */
    private static byte[] normalizeUtf8OrIsoLatinXml(byte[] bytes) throws HrmDecryptionException {
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            decoder.decode(ByteBuffer.wrap(bytes));
            return bytes;
        } catch (CharacterCodingException utf8Error) {
            if (!isValidIsoLatinXmlCandidate(bytes)) {
                throw new HrmDecryptionException(
                        FailureReason.INVALID_UTF8,
                        "HRM decrypted payload is not valid UTF-8 or ISO-8859-1 XML",
                        utf8Error);
            }
            String decoded = new String(bytes, StandardCharsets.ISO_8859_1);
            String rewritten = decoded.replaceFirst(
                    "(?i)(<\\?xml[^>]*encoding\\s*=\\s*[\"'])(?:ISO-8859-1|LATIN1|WINDOWS-1252)([\"'])",
                    "$1UTF-8$2");
            return rewritten.getBytes(StandardCharsets.UTF_8);
        }
    }

    private static boolean isValidIsoLatinXmlCandidate(byte[] bytes) {
        int start = 0;
        while (start < bytes.length
                && (bytes[start] == ' ' || bytes[start] == '\t' || bytes[start] == '\r' || bytes[start] == '\n')) {
            start++;
        }
        if (start >= bytes.length || bytes[start] != '<') {
            return false;
        }
        for (int i = 0; i < bytes.length; i++) {
            int b = bytes[i] & 0xFF;
            if ((b < 0x20 && b != '\t' && b != '\r' && b != '\n') || b == 0x7F) {
                return false;
            }
        }
        return true;
    }
}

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

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;

/**
 * Contextual authenticated encryption envelope ({@code {ONEID1}}) for all encrypted ONE ID and
 * ONE Access Provider Gateway database fields.
 *
 * <h2>Serialized Format</h2>
 * <p>Every ciphertext is stored as {@code "{ONEID1}" + Base64(binaryEnvelope)}, where
 * {@code binaryEnvelope} has layout:</p>
 * <pre>
 * offset  bytes  field
 *      0      8  magic: 89 4F 4E 45 49 44 31 0A ("\x89ONEID1\n")
 *      8      1  format version: 0x01
 *      9      1  algorithm: 0x01 (AES-256-GCM, 96-bit nonce, 128-bit tag)
 *     10      4  keyId: big-endian positive signed 32-bit int
 *     14     12  nonce: fresh CSPRNG 96-bit IV
 *     26      c  ciphertext of (4-byte big-endian innerContextLen || innerContext || plaintextUtf8)
 *   26+c     16  GCM authentication tag
 * </pre>
 *
 * <p>The AES-GCM associated authenticated data (AAD) covers the full 26-byte envelope header
 * concatenated with {@link OneIdCryptoContext#encodeCanonical()}. After tag verification, the
 * decrypted inner context header is additionally compared in constant time against the expected
 * context. Unmarked plaintext, blank inputs, legacy {@code {ENC}} strings, swapped rows/columns,
 * unknown key ids, and corrupted tags all fail closed with {@link OneIdEnvelopeException}.</p>
 *
 * @since 2026-12-05
 */
public final class OneIdEnvelopeCipher {

    /** Stored string marker distinguishing contextual ONE ID envelopes from legacy {@code {ENC}}. */
    public static final String PREFIX = "{ONEID1}";

    private static final byte[] MAGIC = {
            (byte) 0x89, 'O', 'N', 'E', 'I', 'D', '1', '\n'
    };
    private static final byte FORMAT_VERSION_1 = 0x01;
    private static final byte ALGORITHM_AES_256_GCM = 0x01;
    private static final int VERSION_OFFSET = MAGIC.length;
    private static final int ALGORITHM_OFFSET = VERSION_OFFSET + 1;
    private static final int KEY_ID_OFFSET = ALGORITHM_OFFSET + 1;
    private static final int NONCE_OFFSET = KEY_ID_OFFSET + Integer.BYTES;
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BYTES = 16;

    /** Fixed binary header size before ciphertext begins. */
    public static final int HEADER_BYTES = NONCE_OFFSET + NONCE_BYTES;

    /** Minimum binary envelope size (header + 4-byte inner context length + 16-byte GCM tag). */
    public static final int MIN_BINARY_ENVELOPE_BYTES = HEADER_BYTES + Integer.BYTES + TAG_BYTES;

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final OneIdKeyring keyring;

    /**
     * Creates a cipher bound to the supplied immutable {@link OneIdKeyring}.
     *
     * @param keyring OneIdKeyring numbered AES-256 keyring
     */
    public OneIdEnvelopeCipher(OneIdKeyring keyring) {
        this.keyring = Objects.requireNonNull(keyring, "keyring");
    }

    /**
     * Encrypts UTF-8 plaintext into a {@code {ONEID1}} contextual authenticated envelope using the
     * keyring's current active key.
     *
     * @param context   OneIdCryptoContext immutable row/column binding context
     * @param plaintext String UTF-8 plaintext to protect (must not be null)
     * @return String {@code {ONEID1}}-prefixed Base64 envelope
     * @throws OneIdEnvelopeException if inputs are invalid or encryption fails
     */
    public String seal(OneIdCryptoContext context, String plaintext) {
        Objects.requireNonNull(context, "context");
        if (plaintext == null) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.MALFORMED,
                    "ONE ID plaintext to encrypt must not be null");
        }
        byte[] plaintextBytes = plaintext.getBytes(StandardCharsets.UTF_8);
        try {
            return sealBytes(context, plaintextBytes);
        } finally {
            Arrays.fill(plaintextBytes, (byte) 0);
        }
    }

    /**
     * Encrypts raw bytes into a {@code {ONEID1}} contextual authenticated envelope.
     *
     * @param context        OneIdCryptoContext immutable row/column binding context
     * @param plaintextBytes byte[] raw plaintext bytes
     * @return String {@code {ONEID1}}-prefixed Base64 envelope
     * @throws OneIdEnvelopeException if inputs are invalid or encryption fails
     */
    public String sealBytes(OneIdCryptoContext context, byte[] plaintextBytes) {
        Objects.requireNonNull(context, "context");
        if (plaintextBytes == null) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.MALFORMED,
                    "ONE ID plaintext bytes must not be null");
        }
        byte[] ctxBytes = context.encodeCanonical();
        byte[] nonce = new byte[NONCE_BYTES];
        RANDOM.nextBytes(nonce);

        byte[] header = buildHeader(keyring.currentKeyId(), nonce);
        byte[] innerPayload = new byte[Integer.BYTES + ctxBytes.length + plaintextBytes.length];
        ByteBuffer.wrap(innerPayload)
                .putInt(ctxBytes.length)
                .put(ctxBytes)
                .put(plaintextBytes);

        byte[] aad = buildAssociatedData(header, ctxBytes);
        byte[] envelope = new byte[HEADER_BYTES + innerPayload.length + TAG_BYTES];
        System.arraycopy(header, 0, envelope, 0, HEADER_BYTES);

        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, keyring.currentKey(), new GCMParameterSpec(TAG_BYTES * 8, nonce));
            cipher.updateAAD(aad);
            cipher.doFinal(innerPayload, 0, innerPayload.length, envelope, HEADER_BYTES);
            return PREFIX + Base64.getEncoder().encodeToString(envelope);
        } catch (GeneralSecurityException e) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.ENCRYPTION_FAILED,
                    "Failed to encrypt ONE ID contextual envelope",
                    e);
        } finally {
            Arrays.fill(innerPayload, (byte) 0);
        }
    }

    /**
     * Authenticates and decrypts a {@code {ONEID1}} envelope to a UTF-8 string.
     *
     * @param context  OneIdCryptoContext expected row/column binding context
     * @param envelope String stored {@code {ONEID1}} ciphertext string
     * @return String authenticated UTF-8 plaintext
     * @throws OneIdEnvelopeException if envelope is blank, unmarked, malformed, uses an unknown
     *                                key, fails GCM authentication, or mismatches {@code context}
     */
    public String open(OneIdCryptoContext context, String envelope) {
        byte[] bytes = openBytes(context, envelope);
        try {
            return new String(bytes, StandardCharsets.UTF_8);
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    /**
     * Authenticates and decrypts a {@code {ONEID1}} envelope to raw bytes.
     *
     * @param context  OneIdCryptoContext expected row/column binding context
     * @param envelope String stored {@code {ONEID1}} ciphertext string
     * @return byte[] authenticated plaintext bytes
     * @throws OneIdEnvelopeException on any validation, key, authentication, or context failure
     */
    public byte[] openBytes(OneIdCryptoContext context, String envelope) {
        Objects.requireNonNull(context, "context");
        if (envelope == null || envelope.isBlank()) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.MALFORMED,
                    "ONE ID ciphertext envelope must not be blank");
        }
        if (!envelope.startsWith(PREFIX)) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.LEGACY_OR_UNMARKED,
                    "Stored ONE ID value lacks mandatory {ONEID1} envelope prefix");
        }

        byte[] raw = decodeEnvelopeBytes(envelope);
        int keyId = validateHeaderAndExtractKeyId(raw);
        List<SecretKey> keys = keyring.keysToRead(keyId);
        if (keys.isEmpty()) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.KEY_UNAVAILABLE,
                    "ONE ID envelope references unknown key id " + keyId);
        }

        byte[] header = Arrays.copyOfRange(raw, 0, HEADER_BYTES);
        byte[] expectedCtx = context.encodeCanonical();
        byte[] aad = buildAssociatedData(header, expectedCtx);

        byte[] innerPayload = null;
        try {
            for (Iterator<SecretKey> candidates = keys.iterator(); innerPayload == null; ) {
                SecretKey key = candidates.next();
                try {
                    innerPayload = decrypt(key, raw, aad);
                } catch (AEADBadTagException e) {
                    if (!candidates.hasNext()) {
                        throw e;
                    }
                }
            }
        } catch (AEADBadTagException e) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.AUTHENTICATION_FAILED,
                    "ONE ID envelope failed AES-GCM authentication",
                    e);
        } catch (GeneralSecurityException e) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.AUTHENTICATION_FAILED,
                    "ONE ID envelope decryption failed",
                    e);
        }

        try {
            if (innerPayload.length < Integer.BYTES) {
                throw new OneIdEnvelopeException(
                        OneIdEnvelopeException.Reason.MALFORMED,
                        "Decrypted ONE ID inner payload is truncated");
            }
            int innerCtxLen = ByteBuffer.wrap(innerPayload, 0, Integer.BYTES).getInt();
            if (innerCtxLen <= 0 || innerCtxLen > innerPayload.length - Integer.BYTES) {
                throw new OneIdEnvelopeException(
                        OneIdEnvelopeException.Reason.MALFORMED,
                        "Decrypted ONE ID inner context length is invalid");
            }
            byte[] actualCtx = Arrays.copyOfRange(innerPayload, Integer.BYTES, Integer.BYTES + innerCtxLen);
            if (!MessageDigest.isEqual(actualCtx, expectedCtx)) {
                throw new OneIdEnvelopeException(
                        OneIdEnvelopeException.Reason.CONTEXT_MISMATCH,
                        "Decrypted ONE ID inner context does not match expected row/column binding");
            }
            return Arrays.copyOfRange(innerPayload, Integer.BYTES + innerCtxLen, innerPayload.length);
        } finally {
            Arrays.fill(innerPayload, (byte) 0);
        }
    }

    private static byte[] decrypt(SecretKey key, byte[] raw, byte[] aad) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(
                Cipher.DECRYPT_MODE,
                key,
                new GCMParameterSpec(TAG_BYTES * 8, raw, NONCE_OFFSET, NONCE_BYTES));
        cipher.updateAAD(aad);
        return cipher.doFinal(raw, HEADER_BYTES, raw.length - HEADER_BYTES);
    }

    /**
     * Checks whether a stored string is structurally well-formed as a {@code {ONEID1}} envelope
     * without requiring the decryption key (used by startup key-loss census probes).
     *
     * @param value String candidate stored column value
     * @return boolean {@code true} if the value has the {@code {ONEID1}} marker and a valid v1 header
     */
    public static boolean isWellFormedCiphertext(String value) {
        if (value == null || !value.startsWith(PREFIX)) {
            return false;
        }
        String b64 = value.substring(PREFIX.length());
        if (b64.isEmpty()) {
            return false;
        }
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(b64);
        } catch (IllegalArgumentException e) {
            return false;
        }
        if (raw.length < MIN_BINARY_ENVELOPE_BYTES) {
            return false;
        }
        if (!Arrays.equals(raw, 0, MAGIC.length, MAGIC, 0, MAGIC.length)) {
            return false;
        }
        if (raw[VERSION_OFFSET] != FORMAT_VERSION_1 || raw[ALGORITHM_OFFSET] != ALGORITHM_AES_256_GCM) {
            return false;
        }
        int keyId = ByteBuffer.wrap(raw, KEY_ID_OFFSET, Integer.BYTES).getInt();
        return keyId > 0;
    }

    /**
     * Reads the positive key id from a well-formed {@code {ONEID1}} envelope without decrypting.
     *
     * @param envelope String stored {@code {ONEID1}} envelope
     * @return int positive key id recorded in the envelope header
     * @throws OneIdEnvelopeException if the envelope is malformed
     */
    public static int readKeyId(String envelope) {
        if (envelope == null || !envelope.startsWith(PREFIX)) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.LEGACY_OR_UNMARKED,
                    "Stored ONE ID value lacks mandatory {ONEID1} envelope prefix");
        }
        return validateHeaderAndExtractKeyId(decodeEnvelopeBytes(envelope));
    }

    private static byte[] decodeEnvelopeBytes(String envelope) {
        String encoded = envelope.substring(PREFIX.length());
        if (encoded.isEmpty()) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.MALFORMED,
                    "ONE ID envelope payload is empty");
        }
        try {
            return Base64.getDecoder().decode(encoded);
        } catch (IllegalArgumentException e) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.MALFORMED,
                    "ONE ID envelope Base64 encoding is invalid",
                    e);
        }
    }

    private static int validateHeaderAndExtractKeyId(byte[] raw) {
        if (raw.length < MIN_BINARY_ENVELOPE_BYTES) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.MALFORMED,
                    "ONE ID binary envelope is truncated");
        }
        if (!Arrays.equals(raw, 0, MAGIC.length, MAGIC, 0, MAGIC.length)) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.MALFORMED,
                    "ONE ID envelope magic header does not match");
        }
        if (raw[VERSION_OFFSET] != FORMAT_VERSION_1) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.MALFORMED,
                    "Unsupported ONE ID envelope format version: " + raw[VERSION_OFFSET]);
        }
        if (raw[ALGORITHM_OFFSET] != ALGORITHM_AES_256_GCM) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.MALFORMED,
                    "Unsupported ONE ID envelope algorithm id: " + raw[ALGORITHM_OFFSET]);
        }
        int keyId = ByteBuffer.wrap(raw, KEY_ID_OFFSET, Integer.BYTES).getInt();
        if (keyId <= 0) {
            throw new OneIdEnvelopeException(
                    OneIdEnvelopeException.Reason.MALFORMED,
                    "ONE ID envelope key id must be positive");
        }
        return keyId;
    }

    private static byte[] buildHeader(int keyId, byte[] nonce) {
        byte[] header = new byte[HEADER_BYTES];
        ByteBuffer.wrap(header)
                .put(MAGIC)
                .put(FORMAT_VERSION_1)
                .put(ALGORITHM_AES_256_GCM)
                .putInt(keyId)
                .put(nonce);
        return header;
    }

    private static byte[] buildAssociatedData(byte[] header, byte[] encodedContext) {
        byte[] aad = new byte[header.length + encodedContext.length];
        System.arraycopy(header, 0, aad, 0, header.length);
        System.arraycopy(encodedContext, 0, aad, header.length, encodedContext.length);
        return aad;
    }
}

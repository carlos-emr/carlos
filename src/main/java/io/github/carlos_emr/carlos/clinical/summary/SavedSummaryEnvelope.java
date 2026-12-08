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
package io.github.carlos_emr.carlos.clinical.summary;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Objects;
import java.util.regex.Pattern;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * AES-256-GCM sealing of one saved-summary column.
 *
 * <p>A sealed value is {@code version (1 byte) | key id (4 bytes, big-endian) | IV (12 bytes) | ciphertext and
 * 16-byte tag}. The associated data binds the value to its row id, its patient, every field of its
 * {@link DocumentSummaryKey} (document, source SHA-256, pipeline, prompt, model and notice language) and its column. A
 * sealed value copied to another row, patient, document, document version or column, or left under an edited
 * pipeline, prompt, model or language, fails the tag check when opened: an edited row can never pass as a current
 * summary.</p>
 *
 * <p>Failures say what failed, never a byte of the value or the key.</p>
 *
 * @since 2026-12-03
 */
public final class SavedSummaryEnvelope {
    /** The two sealed columns of a saved summary. */
    public enum Column {
        DRAFT("sealed_draft"), REVIEWED("sealed_reviewed");

        private final String columnName;

        Column(String columnName) { this.columnName = columnName; }

        /** @return the database column this value is stored in, which is also bound into the tag */
        public String columnName() { return columnName; }
    }

    static final byte VERSION = 1;
    private static final String AAD_LABEL = "carlos.saved-summary.v1";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int HEADER_BYTES = 1 + 4 + IV_BYTES;
    private static final Pattern SUMMARY_ID = Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final SecureRandom RANDOM = new SecureRandom();

    private SavedSummaryEnvelope() {
    }

    /**
     * Seals {@code plaintext} with the keyring's current key.
     *
     * @param summaryId the row's random id (a lower-case UUID)
     * @param key what the row is current for
     * @param demographicNo the patient the row belongs to
     * @throws IllegalArgumentException when an identifier is malformed
     */
    public static byte[] seal(SavedSummaryKeyring keyring, String summaryId, DocumentSummaryKey key, int demographicNo,
            Column column, byte[] plaintext) {
        byte[] associated = associatedData(summaryId, key, demographicNo, column);
        byte[] iv = new byte[IV_BYTES];
        RANDOM.nextBytes(iv);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, keyring.currentKey(), new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(associated);
            byte[] sealed = cipher.doFinal(plaintext);
            return ByteBuffer.allocate(HEADER_BYTES + sealed.length).put(VERSION).putInt(keyring.currentKeyId())
                    .put(iv).put(sealed).array();
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("A saved summary could not be sealed", failure);
        }
    }

    /**
     * Opens a value sealed by {@link #seal} for the same row, key, patient and column.
     *
     * @return the plaintext
     * @throws IllegalArgumentException when the value is malformed, names a key this keyring lacks, or fails the tag
     *     check (tampered, or sealed for another row, key, patient or column)
     */
    public static byte[] open(SavedSummaryKeyring keyring, String summaryId, DocumentSummaryKey key, int demographicNo,
            Column column, byte[] sealed) {
        byte[] associated = associatedData(summaryId, key, demographicNo, column);
        if (sealed == null || sealed.length < HEADER_BYTES + TAG_BITS / 8 || sealed[0] != VERSION) {
            throw new IllegalArgumentException("The saved summary is not a sealed value this build reads");
        }
        ByteBuffer buffer = ByteBuffer.wrap(sealed);
        buffer.get();
        int keyId = buffer.getInt();
        SecretKey secret = keyring.key(keyId).orElseThrow(
                () -> new IllegalArgumentException("The saved summary is sealed with key " + keyId + ", which the keyring lacks"));
        byte[] iv = new byte[IV_BYTES];
        buffer.get(iv);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, secret, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(associated);
            return cipher.doFinal(sealed, HEADER_BYTES, sealed.length - HEADER_BYTES);
        } catch (javax.crypto.AEADBadTagException tampered) {
            throw new IllegalArgumentException("The saved summary failed its integrity check");
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("A saved summary could not be opened", failure);
        }
    }

    /** @return the key id a sealed value names, for re-sealing after a rotation; never opens the value */
    public static int keyIdOf(byte[] sealed) {
        if (sealed == null || sealed.length < HEADER_BYTES || sealed[0] != VERSION) {
            throw new IllegalArgumentException("The saved summary is not a sealed value this build reads");
        }
        return ByteBuffer.wrap(sealed, 1, 4).getInt();
    }

    /**
     * The associated data: a label, then each bound value as a 4-byte length and its UTF-8 bytes, so no choice of
     * values (a model identity may hold any character) can make two different rows produce the same bytes.
     */
    static byte[] associatedData(String summaryId, DocumentSummaryKey key, int demographicNo, Column column) {
        if (summaryId == null || !SUMMARY_ID.matcher(summaryId).matches()) {
            throw new IllegalArgumentException("A saved summary id is not a lower-case UUID");
        }
        Objects.requireNonNull(key, "key");
        if (demographicNo <= 0) throw new IllegalArgumentException("A patient number is not positive");
        Objects.requireNonNull(column, "column");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (String value : new String[] {AAD_LABEL, summaryId, Integer.toString(demographicNo),
                Integer.toString(key.documentNo()), key.sourceSha256(), key.pipelineVersion(), key.promptVersion(),
                key.modelIdentity(), key.noticeLanguage(), column.columnName()}) {
            byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            out.writeBytes(ByteBuffer.allocate(4).putInt(bytes.length).array());
            out.writeBytes(bytes);
        }
        return out.toByteArray();
    }
}

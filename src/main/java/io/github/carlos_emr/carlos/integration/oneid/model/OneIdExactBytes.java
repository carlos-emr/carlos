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
package io.github.carlos_emr.carlos.integration.oneid.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;

/**
 * Byte-exact UTF-8 conversion and constant-time equality operations for {@code VARBINARY}
 * identity identifiers ({@code deployment_id}, {@code issuer_exact}, {@code subject_exact},
 * {@code broker_sid_exact}, {@code jti_exact}, {@code uao_upi_exact}).
 *
 * <p>Preserves exact case and trailing ASCII spaces against MariaDB {@code PAD SPACE}
 * collation normalization and pairs database lookups with post-lookup constant-time comparison.</p>
 *
 * @since 2026-12-05
 */
public final class OneIdExactBytes {

    private OneIdExactBytes() {
    }

    /**
     * Encodes a UTF-8 string to exact bytes (returning {@code null} for {@code null}).
     *
     * @param value String input value
     * @return byte[] UTF-8 byte sequence, or {@code null}
     */
    public static byte[] toUtf8Bytes(String value) {
        return value == null ? null : value.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Decodes exact UTF-8 bytes back to a string (returning {@code null} for {@code null}).
     *
     * @param bytes byte[] UTF-8 byte sequence
     * @return String decoded value, or {@code null}
     */
    public static String fromUtf8Bytes(byte[] bytes) {
        return bytes == null ? null : new String(bytes, StandardCharsets.UTF_8);
    }

    /**
     * Returns a defensive copy of a byte array (or {@code null} when input is {@code null}).
     *
     * @param bytes byte[] source array
     * @return byte[] defensive copy, or {@code null}
     */
    public static byte[] copy(byte[] bytes) {
        return bytes == null ? null : Arrays.copyOf(bytes, bytes.length);
    }

    /**
     * Performs constant-time byte-exact equality check between two byte arrays.
     *
     * @param left  byte[] first byte array
     * @param right byte[] second byte array
     * @return boolean {@code true} only when both arrays are non-null and byte-for-byte identical
     */
    public static boolean constantTimeEquals(byte[] left, byte[] right) {
        return left != null && right != null && MessageDigest.isEqual(left, right);
    }

    /**
     * Performs constant-time byte-exact UTF-8 equality check between a stored byte array and string.
     *
     * @param stored   byte[] stored {@code VARBINARY} value
     * @param expected String expected UTF-8 identifier
     * @return boolean {@code true} only when both are non-null and UTF-8 bytes match identically
     */
    public static boolean constantTimeEquals(byte[] stored, String expected) {
        if (stored == null || expected == null) {
            return false;
        }
        return MessageDigest.isEqual(stored, expected.getBytes(StandardCharsets.UTF_8));
    }
}

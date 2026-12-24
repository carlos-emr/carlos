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

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/**
 * Immutable row- and column-binding context authenticated inside every {@code {ONEID1}} envelope.
 *
 * <p>Every field is length-prefixed in {@link #encodeCanonical()} so no two distinct context tuples
 * can ever serialize to the same associated authenticated data (AAD) or inner verification header.</p>
 *
 * @param deploymentId server-owned deployment identifier
 * @param tableName    physical {@code oneid_*} table name
 * @param ownerScopeId stable row or owner scope identifier (for example {@code "singleton"},
 *                     {@code "security:42"}, or {@code "attempt:100"})
 * @param fieldName    physical column or logical secret field name
 * @param purpose      stable cryptographic purpose tag (for example {@code "pkce_verifier"})
 * @since 2026-12-05
 */
public record OneIdCryptoContext(
        String deploymentId,
        String tableName,
        String ownerScopeId,
        String fieldName,
        String purpose) {

    private static final byte[] CONTEXT_DOMAIN_TAG = "ONEID1-CTX\0".getBytes(StandardCharsets.UTF_8);

    /**
     * Validates that every context component is non-null and non-blank.
     */
    public OneIdCryptoContext {
        deploymentId = requireNonBlank(deploymentId, "deploymentId");
        tableName = requireNonBlank(tableName, "tableName");
        ownerScopeId = requireNonBlank(ownerScopeId, "ownerScopeId");
        fieldName = requireNonBlank(fieldName, "fieldName");
        purpose = requireNonBlank(purpose, "purpose");
    }

    /**
     * Produces a canonical, unambiguous, length-prefixed UTF-8 byte sequence representing this context.
     *
     * @return byte[] canonical encoded context bytes
     */
    public byte[] encodeCanonical() {
        byte[] depBytes = deploymentId.getBytes(StandardCharsets.UTF_8);
        byte[] tableBytes = tableName.getBytes(StandardCharsets.UTF_8);
        byte[] ownerBytes = ownerScopeId.getBytes(StandardCharsets.UTF_8);
        byte[] fieldBytes = fieldName.getBytes(StandardCharsets.UTF_8);
        byte[] purposeBytes = purpose.getBytes(StandardCharsets.UTF_8);

        int total = CONTEXT_DOMAIN_TAG.length
                + Integer.BYTES + depBytes.length
                + Integer.BYTES + tableBytes.length
                + Integer.BYTES + ownerBytes.length
                + Integer.BYTES + fieldBytes.length
                + Integer.BYTES + purposeBytes.length;

        ByteBuffer buf = ByteBuffer.allocate(total);
        buf.put(CONTEXT_DOMAIN_TAG);
        putLengthPrefixed(buf, depBytes);
        putLengthPrefixed(buf, tableBytes);
        putLengthPrefixed(buf, ownerBytes);
        putLengthPrefixed(buf, fieldBytes);
        putLengthPrefixed(buf, purposeBytes);
        return buf.array();
    }

    private static void putLengthPrefixed(ByteBuffer buf, byte[] value) {
        buf.putInt(value.length);
        buf.put(value);
    }

    private static String requireNonBlank(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("ONE ID crypto context field must not be blank: " + name);
        }
        return value;
    }
}

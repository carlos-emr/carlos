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
package io.github.carlos_emr.carlos.integration.cms.support;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

/**
 * The {@code id} of a resource CARLOS sends to CMS. Every sample in the CMS guide gives its
 * resources one, and a {@code Patient-close} must describe the same patient as the
 * {@code Patient-open} before it, so an id is the same each time it is made from the same
 * values. It is a digest, so no CARLOS record number, provider number or patient number is
 * sent in readable form.
 *
 * @since 2026-12-08
 */
public final class CmsResourceIds {

    /** Hex characters kept from the digest: 128 bits, well inside FHIR's 64-character limit. */
    static final int LENGTH = 32;

    private CmsResourceIds() {
    }

    /**
     * @param kind  String what the id is for, for example {@code practitioner}
     * @param value String the value it stands for, for example a provider number
     * @return String an id of 32 lower-case hex characters, the same for the same kind and value
     */
    public static String of(String kind, String value) {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(value, "value");
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(("carlos-cms|" + kind + "|" + value).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, LENGTH);
        } catch (NoSuchAlgorithmException impossible) {
            // Every Java platform is required to provide SHA-256.
            throw new IllegalStateException("SHA-256 is not available", impossible);
        }
    }
}

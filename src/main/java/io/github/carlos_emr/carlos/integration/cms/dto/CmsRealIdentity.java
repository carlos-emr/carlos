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
package io.github.carlos_emr.carlos.integration.cms.dto;

import io.github.carlos_emr.carlos.integration.cms.support.CmsIdentifierSystems;

/**
 * What a user's ONE ID {@code rid} values say about them, and so which identifier, if any, the
 * Practitioner resource carries. The viewlet refuses a practitioner whose identifier differs from
 * the token's {@code rid} ({@code PCOI_CORE_VALIDATION_01}), and the profile says not to populate
 * one for unregulated staff.
 *
 * @param kind   Kind what the values say
 * @param system String the identifier system; {@code null} unless the kind carries an identifier
 * @param value  String the licence number or UPI; {@code null} unless the kind carries an identifier
 * @since 2026-12-08
 */
public record CmsRealIdentity(Kind kind, String system, String value) {

    /** What the {@code rid} values say. */
    public enum Kind {
        /** A licence or registration number with a regulated health college. */
        LICENCE,
        /** The user's UPI in the provincial provider registry. */
        REGISTRY_ID,
        /** {@code URP}: the user is not a regulated provider. */
        NOT_REGULATED,
        /** A value that names an authority this release does not know, or cannot be read. */
        UNRECOGNISED,
        /** No value at all. */
        ABSENT
    }

    /** An identifier kind needs both parts; the others carry neither. */
    public CmsRealIdentity {
        if (kind == null) {
            throw new IllegalArgumentException("kind");
        }
        boolean carries = kind == Kind.LICENCE || kind == Kind.REGISTRY_ID;
        if (carries && (system == null || system.isBlank() || value == null || value.isBlank())) {
            throw new IllegalArgumentException("an identifier needs its system and value");
        }
        if (!carries) {
            system = null;
            value = null;
        }
    }

    /**
     * @param kind Kind one of the kinds that carry no identifier
     * @return CmsRealIdentity an identity without an identifier
     */
    public static CmsRealIdentity without(Kind kind) {
        return new CmsRealIdentity(kind, null, null);
    }

    /**
     * @return boolean whether the Practitioner resource carries an identifier
     */
    public boolean hasIdentifier() {
        return kind == Kind.LICENCE || kind == Kind.REGISTRY_ID;
    }

    /**
     * @return String the identifier type code ({@code LN} or {@code RRI}), or {@code null}
     */
    public String typeCode() {
        return switch (kind) {
            case LICENCE -> CmsIdentifierSystems.TYPE_LICENCE_NUMBER;
            case REGISTRY_ID -> CmsIdentifierSystems.TYPE_REGISTRY_ID;
            default -> null;
        };
    }

    /** A licence number is not secret, but it identifies a person: it is not printed. */
    @Override
    public String toString() {
        return "CmsRealIdentity[kind=" + kind + ", system=" + system + "]";
    }
}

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
package io.github.carlos_emr.carlos.integration.dhdr.dto;

/**
 * Where a DHDR search is sent: the origin and path built from the ONE ID toolbar's FHIR issuer
 * and the configured endpoint value (DHDR01.02), or the reason no usable target could be built.
 *
 * @param origin  String the canonical {@code https} origin, or {@code null} when unusable
 * @param path    String the absolute path of the search, or {@code null} when unusable
 * @param problem Problem why no target could be built, or {@code null} when usable
 * @since 2026-12-08
 */
public record DhdrEndpoint(String origin, String path, Problem problem) {

    /** Why a target could not be built. Each is something an administrator must fix. */
    public enum Problem {
        /** The ONE ID toolbar holds no value under the configured FHIR issuer key. */
        ISSUER_MISSING,
        /** The toolbar's FHIR issuer is not a plain {@code https} address. */
        ISSUER_INVALID,
        /** The issuer's origin is not in the server's {@code oneid.gateway.allowedOrigins}. */
        ORIGIN_NOT_ALLOWED,
        /** No endpoint value is configured. */
        ENDPOINT_VALUE_MISSING,
        /** The configured endpoint value is not a plain relative path. */
        ENDPOINT_VALUE_INVALID
    }

    /**
     * @param origin String the canonical {@code https} origin
     * @param path   String the absolute path of the search
     * @return DhdrEndpoint a usable target
     */
    public static DhdrEndpoint of(String origin, String path) {
        return new DhdrEndpoint(origin, path, null);
    }

    /**
     * @param problem Problem why no target could be built
     * @return DhdrEndpoint an unusable target
     */
    public static DhdrEndpoint unusable(Problem problem) {
        return new DhdrEndpoint(null, null, problem);
    }

    /**
     * @return boolean whether a search can be sent to this target
     */
    public boolean isUsable() {
        return problem == null;
    }
}

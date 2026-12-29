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
package io.github.carlos_emr.carlos.integration.pcoi;

import java.util.Objects;

/**
 * Toolbar key contract required to resolve a PCOI consent viewlet launch URL from ONE ID launch
 * parameters. Shared across Ontario provincial integrations (DHDR, OLIS).
 *
 * @since 2026-12-20
 */
public interface PcoiViewletSettings {

    /** Default ONE ID toolbar key carrying the PCOI viewlet HTTPS address. */
    String DEFAULT_PCOI_TOOLBAR_KEY = "PCOI_url";

    /** Default ONE ID toolbar key carrying the FHIR issuer URL. */
    String DEFAULT_FHIR_ISSUER_TOOLBAR_KEY = "FHIR_iss";

    /**
     * Returns the ONE ID toolbar key containing the PCOI consent viewlet URL.
     *
     * @return String PCOI toolbar key
     */
    String pcoiToolbarKey();

    /**
     * Returns the ONE ID toolbar key containing the FHIR issuer URL.
     *
     * @return String FHIR issuer toolbar key
     */
    String fhirIssuerToolbarKey();

    /**
     * Creates an immutable {@link PcoiViewletSettings} value with non-blank toolbar keys.
     *
     * @param pcoiToolbarKey       String toolbar key for the PCOI viewlet URL
     * @param fhirIssuerToolbarKey String toolbar key for the FHIR issuer URL
     * @return PcoiViewletSettings immutable settings value
     */
    static PcoiViewletSettings of(String pcoiToolbarKey, String fhirIssuerToolbarKey) {
        return new SimplePcoiViewletSettings(
                normalizeOrDefault(pcoiToolbarKey, DEFAULT_PCOI_TOOLBAR_KEY),
                normalizeOrDefault(fhirIssuerToolbarKey, DEFAULT_FHIR_ISSUER_TOOLBAR_KEY));
    }

    private static String normalizeOrDefault(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        return value.trim();
    }

    /** Immutable record backing {@link #of(String, String)}. */
    record SimplePcoiViewletSettings(String pcoiToolbarKey, String fhirIssuerToolbarKey)
            implements PcoiViewletSettings {
        public SimplePcoiViewletSettings {
            Objects.requireNonNull(pcoiToolbarKey, "pcoiToolbarKey");
            Objects.requireNonNull(fhirIssuerToolbarKey, "fhirIssuerToolbarKey");
        }
    }
}

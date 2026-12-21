/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.commn.model.enumerator;

import java.util.Locale;
import java.util.Optional;

/**
 * Clean-room enumeration of canonical {@code consultationRequestExt.key_val} keys linking
 * OSCAR 19 / CARLOS consultation requests to external eReferral and FHIR ServiceRequest records.
 *
 * @since 2026-12-21
 */
public enum ConsultationRequestExtKey {

    /** External eReferral specialist / clinician display identifier. */
    EREFERRAL_DOCTOR("ereferral_doctor"),

    /** External eReferral reference identifier (Ocean / Ontario eReferral). */
    EREFERRAL_REF("ereferral_ref"),

    /** External eReferral target service label. */
    EREFERRAL_SERVICE("ereferral_service"),

    /** Additive Ontario Health FHIR R4 ServiceRequest canonical identifier. */
    FHIR_SERVICE_REQUEST_ID("fhir_service_request_id");

    private final String key;

    ConsultationRequestExtKey(String key) {
        this.key = key;
    }

    /**
     * Returns the persisted {@code consultationRequestExt.key_val} string.
     *
     * @return String extension key string
     */
    public String getKey() {
        return key;
    }

    /**
     * Resolves an extension key string using strict {@link Locale#ROOT} comparison.
     *
     * @param raw String candidate key value
     * @return Optional&lt;ConsultationRequestExtKey&gt; matching enum constant
     */
    public static Optional<ConsultationRequestExtKey> fromKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (ConsultationRequestExtKey candidate : values()) {
            if (candidate.key.equals(normalized)) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }
}

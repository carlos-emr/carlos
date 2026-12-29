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
package io.github.carlos_emr.carlos.integration.launch.dto;

import java.util.Locale;

/**
 * Supported OntarioMD Contextual Launch target workflows.
 *
 * @since 2026-12-21
 */
@edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
        value = "IMPROPER_UNICODE",
        justification = "ASCII launch target identifier normalization using Locale.ROOT")
public enum ContextualLaunchTarget {

    /** Ontario Telemedicine Network (OTNhub) eConsult Contextual Launch. */
    OTNHUB_ECONSULT("otnhub-econsult"),

    /** Ontario eReferral SMART-on-FHIR EHR launch target. */
    SMART_EREFERRAL("smart-ereferral");

    private final String code;

    ContextualLaunchTarget(String code) {
        this.code = code;
    }

    /**
     * Returns the stable wire identifier for this launch target.
     *
     * @return String wire code
     */
    public String getCode() {
        return code;
    }

    /**
     * Parses a target code strictly using {@link Locale#ROOT}, defaulting to {@link #OTNHUB_ECONSULT}.
     *
     * @param raw String candidate target identifier
     * @return ContextualLaunchTarget resolved target
     */
    public static ContextualLaunchTarget parseOrDefault(String raw) {
        if (raw == null || raw.isBlank()) {
            return OTNHUB_ECONSULT;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (ContextualLaunchTarget target : values()) {
            if (target.code.equals(normalized)
                    || target.name().toLowerCase(Locale.ROOT).equals(normalized)) {
                return target;
            }
        }
        return OTNHUB_ECONSULT;
    }
}

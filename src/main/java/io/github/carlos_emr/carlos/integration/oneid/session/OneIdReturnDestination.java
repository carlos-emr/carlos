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
package io.github.carlos_emr.carlos.integration.oneid.session;

import java.util.Locale;

/**
 * Closed server-side enumeration of permitted local post-flow return destinations for Ontario ONE
 * ID transactions. Raw caller-supplied URLs are never stored or forwarded as query parameters,
 * eliminating open-redirect vectors across all launch, callback, and recovery paths.
 *
 * @since 2026-12-05
 */
public enum OneIdReturnDestination {

    /** Canonical clinician schedule router. */
    PROVIDER_HOME("/provider/providercontrol"),

    /** Clinician ONE ID self-service account management page. */
    PROVIDER_ONEID_ACCOUNT("/provider/oneIdAccount"),

    /** Direct ONE ID Login pre-auth local proof and AUA challenge page. */
    ONEID_DIRECT_CHALLENGE("/oneId/directChallenge"),

    /** Under Authority Of (UAO) selection picker page. */
    ONEID_UAO_SELECT("/oneId/uaoSelect"),

    /** Explicit Confirm/Cancel linking page. */
    ONEID_LINK_CONFIRM("/oneId/linkConfirm"),

    /** Localized read-only failure and recovery status page. */
    ONEID_STATUS("/oneId/status"),

    /** Multi-facility selector route. */
    SELECT_FACILITY("/select_facility"),

    /**
     * Return to a Digital Health Drug Repository search after a ONE ID reconnect. The route reads
     * the patient and the search period from the session, never from this redirect.
     */
    DHDR_RESUME("/dhdr/resume"),

    /** Return to an OLIS patient search after a ONE ID reconnect. */
    OLIS_RESUME("/olis/resume"),

    /** Return to an eConsult/eReferral launch after a ONE ID reconnect. */
    ECONSULT_RESUME("/econsult/resume"),

    /** Public CARLOS login entrypoint. */
    INDEX("/index");

    private final String applicationPath;

    OneIdReturnDestination(String applicationPath) {
        this.applicationPath = applicationPath;
    }

    /**
     * Returns the fixed context-relative application path for this destination.
     *
     * @return String context-relative application path starting with {@code '/'}
     */
    public String getApplicationPath() {
        return applicationPath;
    }

    /**
     * Builds the full same-origin redirect path prefixed with {@code contextPath}.
     *
     * @param contextPath String servlet context path (may be empty or null)
     * @return String same-origin path
     */
    public String resolvePath(String contextPath) {
        String prefix = (contextPath == null || "/".equals(contextPath)) ? "" : contextPath;
        return prefix + applicationPath;
    }

    /**
     * Parses a persisted or submitted enum identifier strictly, falling back to {@code defaultValue}
     * if null, blank, or unrecognized.
     *
     * @param raw          String candidate enum identifier
     * @param defaultValue OneIdReturnDestination safe fallback destination
     * @return OneIdReturnDestination validated destination
     */
    public static OneIdReturnDestination parseOrDefault(String raw, OneIdReturnDestination defaultValue) {
        if (raw == null || raw.isBlank()) {
            return defaultValue;
        }
        try {
            return OneIdReturnDestination.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return defaultValue;
        }
    }
}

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
package io.github.carlos_emr.carlos.integration.oneid.protocol;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Allowlisted Ontario Health ONE ID OIDC (§7.1–7.3) and standard OAuth 2.0 error catalog mapper.
 *
 * <p>Never reflects untrusted broker {@code error_description} strings into browser responses or
 * logs; every recognized error code maps strictly to a CARLOS i18n message key, and any unrecognized
 * value collapses to a generic localized failure message.</p>
 *
 * @since 2026-12-05
 */
public final class OneIdErrorCatalog {

    /** Generic fallback i18n key for unknown or untrusted error codes. */
    public static final String GENERIC_ERROR_KEY = "oneid.error.generic";

    private static final Pattern UAO_RANGE = Pattern.compile("^UAO-0(0[1-9]|1[0-9]|20)$");
    private static final Pattern CSV_C_RANGE = Pattern.compile("^CSV-0(0[4-9]|1[0-9])C$");
    private static final Pattern CSV_I_RANGE = Pattern.compile("^CSV-0(0[3-9]|[1-3][0-9]|40)I$");

    private static final Map<String, String> EXACT_CATALOG;

    static {
        Map<String, String> map = new LinkedHashMap<>();
        // Standard OAuth 2.0 / OIDC error codes
        map.put("access_denied", "oneid.error.accessDenied");
        map.put("invalid_request", "oneid.error.invalidRequest");
        map.put("unauthorized_client", "oneid.error.unauthorizedClient");
        map.put("unsupported_response_type", "oneid.error.unsupportedResponseType");
        map.put("invalid_scope", "oneid.error.invalidScope");
        map.put("server_error", "oneid.error.brokerUnavailable");
        map.put("temporarily_unavailable", "oneid.error.brokerUnavailable");
        // Ontario Health CSV-A family (§7.1)
        map.put("CSV-001", "oneid.error.accountIssue");
        map.put("CSV-002", "oneid.error.accountIssue");
        map.put("CSV-006A", "oneid.error.accountIssue");
        map.put("CSV-011A", "oneid.error.authorizationDeclined");
        map.put("CSV-012A", "oneid.error.authorizationDeclined");
        map.put("CSV-014A", "oneid.error.authorizationDeclined");
        map.put("CSV-019A", "oneid.error.brokerUnavailable");
        EXACT_CATALOG = Collections.unmodifiableMap(map);
    }

    /**
     * Resolved catalog entry safe for localized UI rendering and audit storage.
     *
     * @param allowlistedCode String allowlisted canonical code, or {@code null} if unrecognized
     * @param messageKey      String CARLOS resource bundle key
     */
    public record MappedError(String allowlistedCode, String messageKey) {
    }

    private OneIdErrorCatalog() {
    }

    /**
     * Maps a raw OIDC/Ontario broker {@code error} value to a safe localized message key.
     *
     * @param rawErrorCode String raw {@code error} parameter from callback or token endpoint
     * @return MappedError allowlisted code (or null) paired with CARLOS i18n key
     */
    public static MappedError mapBrokerError(String rawErrorCode) {
        if (rawErrorCode == null || rawErrorCode.isBlank()) {
            return new MappedError(null, GENERIC_ERROR_KEY);
        }
        String trimmed = rawErrorCode.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (EXACT_CATALOG.containsKey(lower)) {
            return new MappedError(lower, EXACT_CATALOG.get(lower));
        }
        String upper = trimmed.toUpperCase(Locale.ROOT);
        if (EXACT_CATALOG.containsKey(upper)) {
            return new MappedError(upper, EXACT_CATALOG.get(upper));
        }
        if (UAO_RANGE.matcher(upper).matches()) {
            return new MappedError(upper, "oneid.error.uaoUnavailable");
        }
        if (CSV_C_RANGE.matcher(upper).matches()) {
            return new MappedError(upper, "oneid.error.configurationError");
        }
        if (CSV_I_RANGE.matcher(upper).matches()) {
            return new MappedError(upper, "oneid.error.brokerUnavailable");
        }
        return new MappedError(null, GENERIC_ERROR_KEY);
    }
}

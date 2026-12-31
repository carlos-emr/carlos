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
package io.github.carlos_emr.carlos.integration.smart.web;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The form that registers a SMART application or changes its registration.
 *
 * @param redirectUris the addresses the application may send a user back to, on lines of their own or between commas
 * @since 2026-12-29
 */
public record SmartClientForm(String clientId, String displayName, String authMethod, String clientSecret,
        String jwksUri, String jwksJson, String redirectUris, String allowedScopes) {

    List<String> redirectAddresses() {
        return redirectUris == null ? List.of()
                : Arrays.stream(redirectUris.split("[\\r\\n,]+")).map(String::trim).filter(uri -> !uri.isEmpty()).toList();
    }

    /** The entries for the next try. The secret and the key set are not among them: a page never shows them again. */
    Map<String, String> entriesToShowAgain() {
        Map<String, String> entries = new HashMap<>();
        entries.put("clientId", clientId);
        entries.put("displayName", displayName);
        entries.put("authMethod", authMethod);
        entries.put("jwksUri", jwksUri);
        entries.put("redirectUris", redirectUris);
        entries.put("allowedScopes", allowedScopes);
        return entries;
    }

    /** Names no value: the form carries the secret of an application. */
    @Override
    public String toString() {
        return "SmartClientForm";
    }
}

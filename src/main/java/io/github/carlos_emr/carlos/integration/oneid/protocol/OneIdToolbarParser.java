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

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;

import java.util.Base64;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reads the {@code toolbar} member of a ONE ID token response into its entries.
 *
 * <p>The toolbar is Base64-encoded JSON, returned when the {@code toolbar} scope was granted. It
 * tells the client where the provincial services are (the gateway's FHIR address, the consent
 * viewlet, the context management hub). Ontario Health's documents show two layouts, and both
 * are read:</p>
 * <ul>
 *   <li>the ONE Access developer guide's flat object, one member per address:
 *       {@code {"hub.url": "...", "pcoi_url": "...", "FHIR_iss": "..."}};</li>
 *   <li>the OIDC specification's wrapper around a list of services:
 *       {@code {"toolbar": [{"service": "...", "id": "..."}]}}, read as service name to id.</li>
 * </ul>
 *
 * <p><strong>Nothing here fails a sign-in.</strong> The member is optional, and what it holds is
 * needed only when a provincial service is used. A toolbar that cannot be read yields no entries
 * and one warning that names the reason, never the content.</p>
 *
 * <p><strong>Nothing here is trusted as an address.</strong> An entry is kept when it is text of
 * a sane length without control characters. Whether a value may be called or opened is decided
 * where it is used, against the server-owned allowlists.</p>
 *
 * @since 2026-12-08
 */
public final class OneIdToolbarParser {

    private static final Logger logger = MiscUtils.getLogger();

    /** Longest toolbar text read; a longer one is ignored. */
    static final int MAX_TOOLBAR_CHARS = 16 * 1024;

    /** Most entries kept; further ones are ignored. */
    static final int MAX_ENTRIES = 64;

    /** Longest entry key kept. */
    static final int MAX_KEY_CHARS = 128;

    /** Longest entry value kept. */
    static final int MAX_VALUE_CHARS = 2048;

    private static final String WRAPPER_MEMBER = "toolbar";

    private OneIdToolbarParser() {
    }

    /**
     * Reads the toolbar member of a token response.
     *
     * @param toolbarMember JsonNode the response's {@code toolbar} member; may be {@code null}
     * @return Map&lt;String, String&gt; the entries in the order received; empty when the member
     *         is absent or cannot be read
     */
    public static Map<String, String> parse(JsonNode toolbarMember) {
        if (toolbarMember == null || toolbarMember.isNull()) {
            return Map.of();
        }
        JsonNode root;
        if (toolbarMember.isObject()) {
            root = toolbarMember;
        } else if (toolbarMember.isTextual()) {
            root = decode(toolbarMember.asText());
        } else {
            logger.warn("ONE ID token response toolbar ignored: UNEXPECTED_JSON_TYPE");
            return Map.of();
        }
        if (root == null) {
            return Map.of();
        }
        Map<String, String> entries = new LinkedHashMap<>();
        collectFlat(root, entries);
        JsonNode wrapped = root.get(WRAPPER_MEMBER);
        if (wrapped != null && wrapped.isObject()) {
            collectFlat(wrapped, entries);
        } else if (wrapped != null && wrapped.isArray()) {
            collectServiceList(wrapped, entries);
        }
        if (entries.isEmpty()) {
            logger.warn("ONE ID token response toolbar ignored: NO_USABLE_ENTRY");
        }
        return entries;
    }

    /**
     * Returns a value fit to keep: trimmed text of a sane length without control characters.
     *
     * @param raw String a value from the token response; may be {@code null}
     * @return String the trimmed value, or {@code null} when it is not fit to keep
     */
    public static String cleanValue(String raw) {
        return clean(raw, MAX_VALUE_CHARS);
    }

    private static JsonNode decode(String text) {
        String compact = text.strip();
        if (compact.isEmpty()) {
            return null;
        }
        if (compact.length() > MAX_TOOLBAR_CHARS) {
            logger.warn("ONE ID token response toolbar ignored: TOO_LONG");
            return null;
        }
        byte[] json = base64Decode(compact);
        if (json == null) {
            logger.warn("ONE ID token response toolbar ignored: NOT_BASE64");
            return null;
        }
        try {
            return OneIdStrictJsonReader.parseStrictObject(json, MAX_TOOLBAR_CHARS);
        } catch (IllegalArgumentException e) {
            logger.warn("ONE ID token response toolbar ignored: NOT_A_JSON_OBJECT");
            return null;
        }
    }

    private static byte[] base64Decode(String compact) {
        try {
            return Base64.getDecoder().decode(compact);
        } catch (IllegalArgumentException notStandard) {
            try {
                return Base64.getUrlDecoder().decode(compact);
            } catch (IllegalArgumentException notUrlSafe) {
                return null;
            }
        }
    }

    private static void collectFlat(JsonNode object, Map<String, String> entries) {
        Iterator<Map.Entry<String, JsonNode>> members = object.fields();
        while (members.hasNext()) {
            Map.Entry<String, JsonNode> member = members.next();
            if (member.getValue().isTextual()) {
                keep(member.getKey(), member.getValue().asText(), entries);
            }
        }
    }

    private static void collectServiceList(JsonNode list, Map<String, String> entries) {
        for (JsonNode service : list) {
            JsonNode name = service.get("service");
            JsonNode id = service.get("id");
            if (name != null && name.isTextual() && id != null && id.isTextual()) {
                keep(name.asText(), id.asText(), entries);
            }
        }
    }

    private static void keep(String rawKey, String rawValue, Map<String, String> entries) {
        String key = clean(rawKey, MAX_KEY_CHARS);
        String value = clean(rawValue, MAX_VALUE_CHARS);
        if (key == null || value == null || entries.size() >= MAX_ENTRIES) {
            return;
        }
        // The first value for a key stands: a flat member is not replaced by a list entry.
        entries.putIfAbsent(key, value);
    }

    private static String clean(String raw, int maxChars) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.strip();
        if (trimmed.isEmpty() || trimmed.length() > maxChars) {
            return null;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isISOControl(trimmed.charAt(i))) {
                return null;
            }
        }
        return trimmed;
    }
}

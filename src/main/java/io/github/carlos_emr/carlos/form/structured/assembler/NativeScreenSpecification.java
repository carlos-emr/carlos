/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.structured.assembler;

import com.fasterxml.jackson.core.JsonPointer;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.StringJoiner;
import java.util.regex.Pattern;

/** Resolves optional screen aids against the localized definition, never against patient values. */
public final class NativeScreenSpecification {
    private static final String INDEX = "(?:0|[1-9][0-9]{0,4})";
    private static final Pattern DISPLAY_TEXT = Pattern.compile("/pages/" + INDEX + "(?:/items/" + INDEX + "){1,48}");
    private static final Pattern SPACES = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final int MAX_FIELDS = 10_000;
    private static final int MAX_NAME = 2_048;

    private NativeScreenSpecification() {}

    /**
     * Project only the accessible names and advisory textarea counters needed by the browser.
     * The same projection validates the untranslated package during admission. Counter hints
     * neither restrict historical values nor replace the server's field length checks.
     */
    public static Map<String, Object> project(JsonNode screen, JsonNode localizedDisplay) {
        if (screen == null || screen.isMissingNode()) return Map.of();
        var names = screen.path("accessibleNames");
        var counters = screen.path("textCounters");
        var version = screen.path("format");
        if (!screen.isObject() || screen.size() != 3 || !version.isInt() || version.intValue() != 1
                || !names.isObject() || !counters.isObject() || localizedDisplay == null
                || !localizedDisplay.path("fields").isObject() || !localizedDisplay.path("pages").isArray()) {
            throw new IllegalArgumentException("Malformed native screen specification");
        }
        var fields = localizedDisplay.path("fields");
        if (fields.size() > MAX_FIELDS || names.size() > fields.size() || counters.size() > fields.size()) {
            throw new IllegalArgumentException("Too many native screen bindings");
        }

        var accessible = new HashMap<String, String>();
        for (var entry : names.properties()) {
            if (!fields.path(entry.getKey()).isObject()) throw new IllegalArgumentException("Unknown name binding");
            accessible.put(entry.getKey(), accessibleName(entry.getValue(), localizedDisplay));
        }

        var hints = new HashMap<String, Map<String, Integer>>();
        for (var entry : counters.properties()) {
            var field = fields.path(entry.getKey());
            var limits = entry.getValue();
            if (!"textarea".equals(field.path("type").textValue()) || !limits.isObject() || limits.size() != 2) {
                throw new IllegalArgumentException("Invalid textarea counter binding");
            }
            hints.put(entry.getKey(), Map.of("characters", limit(limits.path("characters"), 65_535),
                    "lines", limit(limits.path("lines"), 1_024)));
        }
        var metadata = new HashMap<String, Object>();
        if (!accessible.isEmpty()) metadata.put("accessibleNames", Map.copyOf(accessible));
        if (!hints.isEmpty()) metadata.put("textCounters", Map.copyOf(hints));
        return Map.copyOf(metadata);
    }

    private static String accessibleName(JsonNode parts, JsonNode display) {
        if (!parts.isArray() || parts.isEmpty() || parts.size() > 16) {
            throw new IllegalArgumentException("Invalid accessible name parts");
        }
        var seen = new HashSet<String>();
        var name = new StringJoiner(" ");
        for (var part : parts) {
            String path = part.textValue();
            if (path == null || !DISPLAY_TEXT.matcher(path).matches() || !seen.add(path)) {
                throw new IllegalArgumentException("Invalid accessible name path");
            }
            String value = display.at(JsonPointer.compile(path)).textValue();
            if (value == null || value.length() > MAX_NAME) {
                throw new IllegalArgumentException("Missing or invalid accessible name text");
            }
            String text = SPACES.matcher(value).replaceAll(" ").strip();
            name.add(text);
            if (text.isEmpty() || text.chars().anyMatch(Character::isISOControl) || name.length() > MAX_NAME) {
                throw new IllegalArgumentException("Invalid accessible name");
            }
        }
        return name.toString();
    }

    private static int limit(JsonNode value, int maximum) {
        if (!value.isInt() || value.intValue() < 1 || value.intValue() > maximum) {
            throw new IllegalArgumentException("Invalid textarea counter limit");
        }
        return value.intValue();
    }
}

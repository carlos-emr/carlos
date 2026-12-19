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
package io.github.carlos_emr.carlos.form.structured.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Unformatted legacy values. A missing key, a present null and an empty string
 * are different. Extensions may have the same local name as native fields.
 * @param columns non-null map of scalar columns to nullable raw values
 * @param flags non-null map of choice columns to nullable states
 * @param extensions non-null map of supplemental keys to nullable raw values
 * @since 2026-12-19
 */
public record LegacyFormValues(Map<String, String> columns,
                               Map<String, Boolean> flags,
                               Map<String, String> extensions) {
    /**
     * Snapshot all three maps in iteration order, preserving null values.
     * @throws NullPointerException if a map is null
     * @throws IllegalArgumentException if any key is null
     */
    public LegacyFormValues {
        columns = freeze(columns);
        flags = freeze(flags);
        extensions = freeze(extensions);
    }

    private static <V> Map<String, V> freeze(Map<String, V> raw) {
        // Map.copyOf rejects SQL NULL. Preserve the original key spelling and values.
        var copy = new LinkedHashMap<>(raw);
        if (copy.containsKey(null)) {
            throw new IllegalArgumentException("Unnamed legacy value");
        }
        return Collections.unmodifiableMap(copy);
    }

    /** @return a constant redacted description that excludes all keys and values */
    @Override
    public String toString() {
        return "LegacyFormValues[redacted]";
    }
}

/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.form.engine.store;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * One authenticated, complete snapshot for printing. Rows are indexed by physical column name,
 * retaining SQL nulls. Child tables must be supplied even when they have no rows.
 *
 * @param manifest writing release of the record, null for an unpinned visit
 */
public record CapturedRecord(String table, String manifest, Map<String, String> record, Map<String, List<Map<String, String>>> children,
                             boolean engineSnapshot, String created, Map<String, String> previousCompletion) {
    /**
     * Wrap an authenticated mapped record. The caller must authorize any use of its contents.
     *
     * @param table String physical record table
     * @param manifest String writing checksum or null before release tracking
     * @param record Map of column names to captured String values including SQL nulls
     * @param children Map of physical table names to their complete lists of captured rows
     */
    public CapturedRecord(String table, String manifest, Map<String, String> record, Map<String, List<Map<String, String>>> children) {
        this(table, manifest, record, children, false);
    }

    /**
     * Wrap a capture from before creation time and completion history were supplied.
     *
     * @param table String physical record table
     * @param manifest String writing checksum or null for an untracked mapped record
     * @param record Map of String column names and values from an authenticated capture
     * @param children Map of complete child tables, empty for an engine snapshot
     * @param engineSnapshot boolean indicating an engine revision instead of mapped columns
     */
    public CapturedRecord(String table, String manifest, Map<String, String> record, Map<String, List<Map<String, String>>> children,
                          boolean engineSnapshot) {
        this(table, manifest, record, children, engineSnapshot, null, Map.of());
    }

    public CapturedRecord {
        previousCompletion = snapshot(previousCompletion);
        record = snapshot(record);
        children = children.entrySet().stream().collect(Collectors.toUnmodifiableMap(Map.Entry::getKey,
                entry -> entry.getValue().stream().map(CapturedRecord::snapshot).toList()));
    }

    private static Map<String, String> snapshot(Map<String, String> row) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(row));
    }

    @Override
    public String toString() {
        return "CapturedRecord[protected]";
    }
}

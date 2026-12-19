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
package io.github.carlos_emr.carlos.form.structured.persistence;

import java.util.List;
import java.util.Set;

/**
 * Approved mappings from a logical read projection to an immutable source and all
 * required physical write targets. Package data never supplies identifiers.
 *
 * @since 2026-12-19
 */
public enum NativePartition {
    FOUR_VISITS("formRourke2009", "formRourke2009_archive",
            List.of("native_rourke2009", "native_rourke2009_p1", "native_rourke2009_p2",
                    "native_rourke2009_p3", "native_rourke2009_p4"));

    private final String projection;
    private final String archive;
    private final List<String> tables;

    NativePartition(String projection, String archive, List<String> tables) {
        this.projection = projection;
        this.archive = archive;
        this.tables = List.copyOf(tables);
    }

    /** @return logical table used for record identity and provenance */
    public String projection() { return projection; }

    /** @return read-only archive table */
    public String archive() { return archive; }

    /** @return header followed by the ordered detail tables */
    public List<String> tables() { return tables; }

    /** @return whether an ordinary legacy XML import would bypass this partition's write contract */
    public boolean owns(String table) {
        return projection.equalsIgnoreCase(table) || archive.equalsIgnoreCase(table)
                || tables.stream().anyMatch(name -> name.equalsIgnoreCase(table));
    }

    /** A physical table is never interchangeable with a view by application configuration. */
    static Set<String> writes(String logical, Set<String> children) {
        for (var partition : values()) {
            if (!partition.projection.equals(logical)) continue;
            if (!Set.copyOf(partition.tables).equals(children)) {
                throw new IllegalArgumentException("Incomplete physical write contract");
            }
            return Set.copyOf(partition.tables);
        }
        var targets = new java.util.HashSet<>(children);
        targets.add(logical);
        return Set.copyOf(targets);
    }
}

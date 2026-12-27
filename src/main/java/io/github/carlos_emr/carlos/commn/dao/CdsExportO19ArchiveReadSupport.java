/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.dao;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * The live columns an OSCAR 19 import adds to keep original values that may change or have no live destination. They
 * are recovery copies: no page of CARLOS shows or writes them, some hold old passwords, and an
 * export never captures them.
 *
 * <p>{@code cds-export/o19-archived-columns.json} names the source columns of each table. It is
 * derived from the reviewed earlier mappings and the import manifest ({@code debian/assets/o19-manifest/o19map_schema.json}), and
 * {@code CdsExportO19ArchiveReadSupportUnitTest} keeps the two in step. A column is known by its
 * table and name, never by the prefix alone: one that only a clinic's own OSCAR had may hold
 * anything, so it still needs review.
 */
public final class CdsExportO19ArchiveReadSupport {
    private static final Map<String, Set<String>> COLUMNS = load();

    private CdsExportO19ArchiveReadSupport() {}

    /** Whether the import keeps a source column of this table under this name. */
    public static boolean isArchived(String table, String name) {
        return name != null && COLUMNS.getOrDefault(table, Set.of()).contains(name);
    }

    /**
     * The table without the preserved columns; every other column or altered descriptor stays in
     * the exact schema comparison. The importer copies the type and encoding of the clinic's own
     * column, which no contract can pin, but always adds it nullable and never generated.
     */
    public static CdsExportTableSchemaDto nativeSchema(CdsExportTableSchemaDto actual) {
        if (!COLUMNS.containsKey(actual.table())) return actual;
        var nativeColumns = new ArrayList<>(actual.columns());
        nativeColumns.removeIf(column -> isArchived(actual.table(), column.name())
                && "YES".equals(column.nullable())
                && column.expression() == null);
        return new CdsExportTableSchemaDto(
                actual.table(), actual.engine(), nativeColumns, actual.primaryKeyColumns());
    }

    private static Map<String, Set<String>> load() {
        try (var input = CdsExportO19ArchiveReadSupport.class.getResourceAsStream(
                "/cds-export/o19-archived-columns.json")) {
            if (input == null) throw new IOException("CDS_EXPORT_O19_ARCHIVED_COLUMNS_MISSING");
            var tables = new ObjectMapper().readValue(input, new TypeReference<Map<String, List<String>>>() {});
            return tables.entrySet().stream().collect(Collectors.toMap(
                    Map.Entry::getKey, table -> archived(table.getValue())));
        } catch (IOException unreadable) {
            throw new IllegalStateException("CDS_EXPORT_O19_ARCHIVED_COLUMNS_INVALID", unreadable);
        }
    }

    private static Set<String> archived(List<String> sources) {
        // MariaDB compares column names without case, and the importer keeps the spelling of the
        // clinic's own dump.
        var names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (String source : sources) names.add("import_archived_" + source);
        return Collections.unmodifiableSet(names);
    }
}

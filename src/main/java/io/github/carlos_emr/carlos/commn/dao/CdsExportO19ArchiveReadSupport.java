/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto;
import java.util.ArrayList;
import java.util.Map;

/** Exact OSCAR stable columns preserved for recovery outside the native CDS capture. */
public final class CdsExportO19ArchiveReadSupport {
    // carlos-ctl adds a nullable twin only for columns present in the source dump.
    private static final Map<String, Map<String, String>> TYPES =
            Map.of(
                    "CVCImmunization",
                    Map.of(
                            "import_archived_route", "varchar(10)",
                            "import_archived_shelfStatus", "varchar(255)",
                            "import_archived_strength", "varchar(255)",
                            "import_archived_typicalDose", "varchar(255)",
                            "import_archived_typicalDoseUofM", "varchar(255)"),
                    "DHIRSubmissionLog", Map.of("import_archived_contentLocation", "varchar(255)"));

    // The importer preserves the source encoding. Pin each reviewed collation to its charset.
    private static final Map<String, String> ENCODINGS =
            Map.of(
                    "latin1_swedish_ci", "latin1",
                    "utf8mb3_general_ci", "utf8mb3",
                    "utf8mb4_general_ci", "utf8mb4",
                    "utf8mb4_uca1400_ai_ci", "utf8mb4");

    private CdsExportO19ArchiveReadSupport() {}

    static boolean isArchived(String table, String name) {
        return TYPES.getOrDefault(table, Map.of()).containsKey(name);
    }

    /** Leave every unexpected column or altered descriptor in the exact schema comparison. */
    public static CdsExportTableSchemaDto nativeSchema(CdsExportTableSchemaDto actual) {
        var types = TYPES.get(actual.table());
        if (types == null) return actual;
        var nativeColumns = new ArrayList<>(actual.columns());
        nativeColumns.removeIf(column -> {
            String type = types.get(column.name());
            return type != null
                    && ENCODINGS.entrySet().stream()
                            .anyMatch(encoding -> column.equals(new CdsExportTableSchemaDto.Column(
                                    column.name(), type, "YES", encoding.getValue(), encoding.getKey(), null)));
        });
        return new CdsExportTableSchemaDto(
                actual.table(), actual.engine(), nativeColumns, actual.primaryKeyColumns());
    }
}

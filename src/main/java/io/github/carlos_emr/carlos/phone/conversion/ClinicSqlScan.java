/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.conversion;

import io.github.carlos_emr.carlos.phone.PhoneField;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Inventory only. Stored queries and form markup are read as text and never executed. */
public final class ClinicSqlScan {
    public record Finding(String kind, String id, String name, String column) {}
    private record Source(String table, String id, String name, String text) {}
    private record Reference(String name, Pattern table, Pattern field) {}
    private static final List<Source> SOURCES = List.of(
            new Source("reportTemplates", "templateid", "templatetitle", "templatesql"),
            new Source("reportByExamples", "id", null, "query"),
            new Source("reportByExamplesFavorite", "id", "name", "query"),
            new Source("eform", "fid", "form_name", "form_html"));
    private static final List<Reference> REFERENCES = PhoneFields.contact().stream()
            .map(ClinicSqlScan::reference).distinct().toList();

    private ClinicSqlScan() {}

    private static Reference reference(PhoneField field) {
        String column = field.key() == null ? field.column() : field.key();
        return new Reference(field.table() + "." + column, token(field.table()), token(column));
    }

    private static Pattern token(String name) {
        return Pattern.compile("(?i)(?<![a-z0-9_$])" + Pattern.quote(name) + "(?![a-z0-9_$])");
    }

    static List<String> matches(String sql) {
        if (sql == null) {
            return List.of();
        }
        return REFERENCES.stream().filter(r -> r.table.matcher(sql).find() && r.field.matcher(sql).find())
                .map(Reference::name).distinct().toList();
    }

    public static List<Finding> find(Connection connection) throws SQLException {
        return find(connection, ConversionSchema.read(connection, null));
    }

    // S2077: Only the fixed SOURCES entries select quoted catalogue identifiers. Stored SQL is read as data.
    @SuppressWarnings("java:S2077")
    static List<Finding> find(Connection db, ConversionSchema schema) throws SQLException {
        List<Finding> findings = new ArrayList<>();
        for (Source source : SOURCES) {
            var table = schema.table(source.table);
            if (table == null || !table.has(source.id) || !table.has(source.text)) {
                continue;
            }
            String name = source.name != null && table.has(source.name) ? table.column(source.name) : "NULL";
            String sql = "SELECT " + table.column(source.id) + "," + name + "," + table.column(source.text)
                    + " FROM " + table.from() + " ORDER BY 1";
            try (var query = db.prepareStatement(sql)) {
                query.setFetchSize(32);
                try (var rows = query.executeQuery()) {
                    while (rows.next()) {
                        for (String column : matches(rows.getString(3))) {
                            findings.add(new Finding(source.table, rows.getString(1), rows.getString(2), column));
                        }
                    }
                }
            }
        }
        return List.copyOf(findings);
    }
}

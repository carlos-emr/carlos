/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.archive;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.Objects;

/** Archive writes on the connection owned by the contact save or the conversion run. */
public final class PhoneOriginalWriter {
    private PhoneOriginalWriter() {
    }

    /** Insert the exact values supplied by the caller, in its transaction. */
    public static void insert(Connection connection, PhoneOriginalRow row) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO phone_number_original
                    (run_id, route, kind, table_name, field_name, row_key, value_before, value_after, fix, detail, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                """)) {
            statement.setObject(1, row.runId(), Types.BIGINT);
            statement.setString(2, row.route());
            statement.setString(3, row.kind());
            statement.setString(4, row.table());
            statement.setString(5, row.field());
            statement.setString(6, row.rowKey());
            statement.setString(7, row.before());
            statement.setString(8, row.after());
            statement.setString(9, row.fix());
            statement.setString(10, row.detailJson());
            if (statement.executeUpdate() != 1 || statement.getWarnings() != null) {
                throw new SQLException("Phone archive write was not lossless");
            }
        }
    }

    /** Create the run marker and return its own generated primary key. */
    public static long insertRun(Connection connection, String route) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO phone_number_original (route, kind, table_name, field_name, row_key, created_at)
                VALUES (?, 'run', '*', '*', '*', CURRENT_TIMESTAMP)
                """, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, route);
            if (statement.executeUpdate() != 1 || statement.getWarnings() != null) {
                throw new SQLException("Phone archive write was not lossless");
            }
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
                throw new SQLException("Phone archive run did not return a generated key");
            }
        }
    }

    /** Attach the caller's count-only report to its run marker. */
    public static void finishRun(Connection connection, long runId, String reportJson) throws SQLException {
        Objects.requireNonNull(reportJson, "reportJson");
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE phone_number_original SET detail=? WHERE id=? AND kind='run' AND detail IS NULL")) {
            statement.setString(1, reportJson);
            statement.setLong(2, runId);
            if (statement.executeUpdate() != 1 || statement.getWarnings() != null) {
                throw new SQLException("Phone archive run marker was not updated");
            }
        }
    }
}

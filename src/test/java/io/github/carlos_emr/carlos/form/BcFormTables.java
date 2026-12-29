/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/**
 * An H2 database that a test owns, with the shipped tables of original forms that British Columbia has. H2 converts like a strict server:
 * it refuses an empty text for a number column.
 */
final class BcFormTables implements AutoCloseable {
    final SingleConnectionDataSource source = new SingleConnectionDataSource("jdbc:h2:mem:bc_forms_" + UUID.randomUUID()
            + ";MODE=MySQL;DATABASE_TO_UPPER=false;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DEFAULT_NULL_ORDERING=HIGH", "sa", "", true);
    final JdbcTemplate jdbc = new JdbcTemplate(source);

    BcFormTables(String... tables) throws IOException {
        StringBuilder migrations = new StringBuilder();
        for (String file : new String[] {"bc/V1.0.1__bc_schema.sql", "bc/V1.0.6__restore_live_legacy_bc_tables_and_reference_data.sql",
                "common/V1__baseline_schema.sql"}) {
            migrations.append(Files.readString(Path.of("database/mysql/migration", file), StandardCharsets.UTF_8));
        }
        for (String table : tables) {
            // Up to the first line that begins with the closing parenthesis. The options behind it are for MySQL only.
            Matcher create = Pattern.compile("CREATE TABLE (?:IF NOT EXISTS )?`?" + table + "`? ?\\(.*?\\n *\\)", Pattern.DOTALL).matcher(migrations);
            if (!create.find()) throw new IllegalStateException("No CREATE TABLE of " + table);
            jdbc.execute(create.group());
        }
    }

    @Override
    public void close() {
        source.destroy(); // Closing the only connection drops the database.
    }
}

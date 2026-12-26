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
package io.github.carlos_emr.carlos.form.engine.store;

import java.sql.Statement;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Database access of this package: the caller's connection, and errors without the driver's text. */
@Component
class StoreJdbc {
    /** They change how the text of a statement is read, so they must stay as the driver knows them. */
    private static final Set<String> KEPT_MODES = Set.of("NO_BACKSLASH_ESCAPES", "ANSI_QUOTES", "PIPES_AS_CONCAT", "IGNORE_SPACE");
    private final JdbcTemplate template;
    private final JdbcClient client;
    private Runnable outdated = () -> { };

    StoreJdbc(DataSource dataSource) {
        template = new JdbcTemplate(dataSource);
        client = JdbcClient.create(template);
    }

    /** @param forget called when a relation or column that a statement names does not exist any more */
    void whenOutdated(Runnable forget) {
        outdated = forget;
    }

    JdbcClient.StatementSpec sql(String statement) {
        return client.sql(statement);
    }

    /**
     * Runs one insert under strict rules, whatever the server's {@code sql_mode} is, and returns the generated identifier or 0.
     * Truncation and replacement characters become errors. Zero and impossible dates that an earlier release stored can
     * still be copied.
     */
    // S2077: exact() concatenates only fixed KEPT_MODES literals; callers build statement from LiveTable-verified identifiers with bound values.
    @SuppressWarnings("java:S2077")
    int insert(String statement, List<?> values) {
        var key = new GeneratedKeyHolder();
        int rows = template.update(connection -> {
            var insert = connection.prepareStatement(exact() + statement, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < values.size(); i++) insert.setObject(i + 1, values.get(i));
            return insert;
        }, key);
        return rows == 0 || key.getKeyList().isEmpty() ? 0 : key.getKeyList().getFirst().values().stream().map(Number.class::cast).findFirst().orElse(0).intValue();
    }

    /** Changes rows that this transaction has just written, under the same rules. */
    // S2077: exact() concatenates only fixed KEPT_MODES literals; callers build statement from LiveTable-verified identifiers with bound values.
    @SuppressWarnings("java:S2077")
    int update(String statement, List<?> values) {
        return template.update(exact() + statement, values.toArray());
    }

    private String exact() {
        String session = template.queryForObject("SELECT @@SESSION.sql_mode", String.class);
        var modes = new LinkedHashSet<>(List.of("STRICT_ALL_TABLES", "ALLOW_INVALID_DATES"));
        for (String mode : session.split(",")) if (KEPT_MODES.contains(mode)) modes.add(mode);
        return "SET STATEMENT sql_mode='" + String.join(",", modes) + "' FOR ";
    }

    // S2077: exact() concatenates only fixed KEPT_MODES literals; callers build statement from LiveTable-verified identifiers with bound values.
    @SuppressWarnings("java:S2077")
    void insertAll(String statement, List<Object[]> rows) {
        if (!rows.isEmpty()) template.batchUpdate(exact() + statement, rows);
    }

    <T> T read(Supplier<T> work) {
        try {
            return work.get();
        } catch (DataAccessException failure) {
            if (failure instanceof BadSqlGrammarException) outdated.run();
            throw StoreRefusal.database(failure);
        }
    }

    /** Refuses to write without a transaction: an autocommitted part of a revision could never be taken back. */
    <T> T write(Supplier<T> work) {
        if (!TransactionSynchronizationManager.isActualTransactionActive() || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("Form storage needs the caller's write transaction");
        }
        return read(() -> {
            // With a snapshot of an earlier moment a newer revision or receipt would stay invisible after the patient lock.
            if (!"READ-COMMITTED".equals(template.queryForObject("SELECT @@SESSION.transaction_isolation", String.class))) {
                throw new IllegalStateException("Form storage needs a READ COMMITTED transaction");
            }
            return work.get();
        });
    }
}

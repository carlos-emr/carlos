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

import com.google.common.base.Ascii;
import io.github.carlos_emr.carlos.form.engine.store.LiveTable.Column;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Column lists of the relations that the inventory names. They are kept until {@link #forget()}, which every failed or
 * explicit check calls, because the schema of a running site changes only during an upgrade.
 */
@Component
class LiveTableLoader {
    private final FormPersistence persistence;
    private final Map<String, LiveTable> known = new ConcurrentHashMap<>();

    LiveTableLoader(FormPersistence persistence) {
        this.persistence = persistence;
        persistence.whenOutdated(this::forget);
    }

    @FunctionalInterface
    interface Check<T> {
        T run() throws StorageMismatch;
    }

    @FunctionalInterface
    interface Verification {
        void run() throws StorageMismatch;
    }

    void forget() {
        known.clear();
    }

    /** Removes only the named relations from the metadata cache. */
    void forget(Collection<String> names) {
        if (names == null || names.isEmpty()) return;
        names.forEach(known::remove);
    }

    /**
     * Runs a schema check or resolution once against cached metadata; on schema-drift {@link StorageMismatch}
     * (excluding {@code RELATION_MISSING} and {@code NOT_GRANTED}), clears only the affected relations (or all when
     * none are named) and retries once, clearing them again if the mismatch persists.
     */
    <T> T withFreshTables(Collection<String> names, Check<T> action) throws StorageMismatch {
        try {
            return action.run();
        } catch (StorageMismatch stale) {
            if (isNonRetryable(stale)) throw stale;
            evict(names);
            try {
                return action.run();
            } catch (StorageMismatch persisted) {
                if (!isNonRetryable(persisted)) evict(names);
                throw persisted;
            }
        }
    }

    <T> T withFreshTables(Check<T> action) throws StorageMismatch {
        return withFreshTables(null, action);
    }

    void withFreshTables(Collection<String> names, Verification action) throws StorageMismatch {
        withFreshTables(names, () -> {
            action.run();
            return null;
        });
    }

    void withFreshTables(Verification action) throws StorageMismatch {
        withFreshTables(null, action);
    }

    private void evict(Collection<String> names) {
        if (names == null || names.isEmpty()) forget();
        else forget(names);
    }

    private static boolean isNonRetryable(StorageMismatch mismatch) {
        return mismatch.reason() == StorageMismatch.Reason.RELATION_MISSING
                || mismatch.reason() == StorageMismatch.Reason.NOT_GRANTED;
    }

    /** A capture keeps the catalogue spelling. A differently cased physical table can be the same one only on a folding server. */
    boolean sameTable(String physical, String captured) throws StorageMismatch {
        if (physical.equals(captured)) return true;
        if (captured == null || !Ascii.equalsIgnoreCase(physical, captured)) return false;
        Number mode;
        try {
            mode = persistence.read(() -> persistence.scalar("SELECT @@lower_case_table_names", List.of(), Number.class));
        } catch (StoreRefusal unavailable) {
            throw new StorageMismatch(StorageMismatch.Reason.UNAVAILABLE, "Cannot read the table name case mode");
        }
        return switch (mode == null ? -1 : mode.intValue()) {
            case 0 -> false;
            case 1, 2 -> true;
            default -> throw new StorageMismatch(StorageMismatch.Reason.UNAVAILABLE, "Unknown table name case mode");
        };
    }

    /** Invisible tables are absent only when the account can see the entire database. */
    boolean confirmedAbsent(String name) {
        return persistence.read(() -> {
            if (!persistence.rows("""
                    SELECT 1 FROM information_schema.TABLES
                    WHERE TABLE_SCHEMA = DATABASE() AND LOWER(TABLE_NAME) = LOWER(?) LIMIT 1""", List.of(name)).isEmpty()) return false;
            return !persistence.rows("""
                    SELECT 1 FROM information_schema.SCHEMA_PRIVILEGES
                     WHERE TABLE_SCHEMA = DATABASE() AND BINARY REPLACE(GRANTEE, CHAR(39), '') = BINARY CURRENT_USER() AND PRIVILEGE_TYPE = 'SELECT'
                    UNION ALL SELECT 1 FROM information_schema.USER_PRIVILEGES
                     WHERE BINARY REPLACE(GRANTEE, CHAR(39), '') = BINARY CURRENT_USER() AND PRIVILEGE_TYPE = 'SELECT' LIMIT 1""", List.of()).isEmpty();
        });
    }

    Optional<LiveTable> find(String name) {
        LiveTable cached = known.get(name);
        return cached != null ? Optional.of(cached) : Optional.ofNullable(read(List.of(name)).get(name));
    }

    /** Reads these relations again. The caller's transaction already uses them, so that nobody can change them before its end. */
    void refresh(Collection<String> names) {
        names.forEach(known::remove);
        load(names);
    }

    void load(Collection<String> names) {
        var missing = names.stream().filter(name -> !known.containsKey(name)).distinct().toList();
        if (!missing.isEmpty()) read(missing);
    }

    /** @return what the database has. Another request can clear the kept lists at any moment, so nobody may look there for the answer. */
    private Map<String, LiveTable> read(List<String> names) {
        return persistence.read(() -> {
            var found = new HashMap<String, LiveTable>();
            for (String name : names) describe(name).ifPresent(table -> found.put(name, table));
            known.putAll(found);
            return found;
        });
    }

    /**
     * Two statements with a literal name each. The server then opens this one relation; for a join or a list of names it
     * opens every relation of every database, which takes seconds.
     */
    private Optional<LiveTable> describe(String name) {
        // The names may be compared without case. Only the exact relation counts.
        var transactional = persistence.rows("""
                SELECT TABLE_NAME, TABLE_TYPE = 'BASE TABLE' AND COALESCE(ENGINE, '') = 'InnoDB' FROM information_schema.TABLES
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?""", List.of(name))
                .stream().map(row -> Map.entry(row.get(0, String.class), row.get(1, Number.class).intValue() != 0)).filter(row -> row.getKey().equals(name)).findFirst();
        // A relation that does not exist yet is asked for again: an import or a restore can add it.
        if (transactional.isEmpty()) return Optional.empty();
        var columns = new LinkedHashMap<String, Column>();
        persistence.rows("""
                SELECT COLUMN_NAME, DATA_TYPE, COLUMN_TYPE LIKE '%unsigned%', IS_NULLABLE = 'YES', COLUMN_DEFAULT,
                       EXTRA LIKE '%auto_increment%', COALESCE(GENERATION_EXPRESSION, '') <> '', CHARACTER_SET_NAME, COALESCE(CHARACTER_MAXIMUM_LENGTH, 0),
                       COALESCE(CHARACTER_OCTET_LENGTH, 0), COALESCE(NUMERIC_PRECISION, DATETIME_PRECISION, 0), COALESCE(NUMERIC_SCALE, -1)
                  FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?
                 ORDER BY ORDINAL_POSITION""", List.of(name))
                .stream().map(row -> new Column(row.get(0, String.class), row.get(1, String.class).toLowerCase(Locale.ROOT), row.get(2, Number.class).intValue() != 0, row.get(3, Number.class).intValue() != 0,
                        row.get(4, String.class), row.get(5, Number.class).intValue() != 0, row.get(6, Number.class).intValue() != 0, row.get(7, String.class), row.get(8, Number.class).longValue(), row.get(9, Number.class).longValue(), row.get(10, Number.class).intValue(), row.get(11, Number.class).intValue()))
                .forEach(column -> columns.put(column.name(), column));
        return Optional.of(new LiveTable(name, transactional.get().getValue(), columns));
    }
}

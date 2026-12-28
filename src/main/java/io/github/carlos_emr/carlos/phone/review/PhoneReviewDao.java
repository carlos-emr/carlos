/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.review;

import io.github.carlos_emr.carlos.phone.PhoneField;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import io.github.carlos_emr.carlos.phone.PhoneStorageCheck;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import io.github.carlos_emr.carlos.phone.review.PhoneReviewViewModel.ListName;
import io.github.carlos_emr.carlos.phone.review.PhoneReviewViewModel.Query;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import org.hibernate.Session;
import org.springframework.transaction.annotation.Transactional;

/** Physical reads use the same registry and exact key comparisons as the conversion. */
public class PhoneReviewDao {
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Transactional(readOnly = true)
    public PhoneReviewViewModel page(Query query, boolean write, boolean demographics,
                                     Predicate<String> chartAccess, String managedClinic) {
        return entityManager.unwrap(Session.class).doReturningWork(db ->
                new Reader(db).page(query, write, demographics, chartAccess, managedClinic));
    }

    @org.springframework.cache.annotation.CacheEvict(value = io.github.carlos_emr.carlos.config.CacheConfig.PROPERTIES, allEntries = true)
    @Transactional
    public void markSeen(ListName list, long through) {
        entityManager.unwrap(Session.class).doWork(db -> markSeen(db, list, through));
    }

    /** Serialize even the first insert. Property has no unique constraint on its name. */
    static void markSeen(Connection db, ListName list, long through) throws SQLException {
        String marker = list.marker();
        if (through <= 0 || db.getAutoCommit()) throw new IllegalArgumentException();
        try (var lock = db.prepareStatement("SELECT id FROM phone_number_original ORDER BY id LIMIT 1 FOR UPDATE");
             var rows = lock.executeQuery()) {
            if (!rows.next()) throw new IllegalStateException("Archive missing");
        }
        try (var select = db.prepareStatement(
                "SELECT id, value FROM property WHERE CAST(name AS BINARY) = ? AND provider_no = '' ORDER BY id FOR UPDATE")) {
            select.setString(1, marker);
            try (var rows = select.executeQuery()) {
                if (rows.next()) {
                    if (rows.getLong(2) >= through) return;
                    try (var update = db.prepareStatement("UPDATE property SET value = ? WHERE id = ?")) {
                        update.setString(1, Long.toString(through));
                        update.setInt(2, rows.getInt(1));
                        update.executeUpdate();
                    }
                    return;
                }
            }
        }
        try (var insert = db.prepareStatement("INSERT INTO property(name,value,provider_no) VALUES (?,?,'')")) {
            insert.setString(1, marker);
            insert.setString(2, Long.toString(through));
            insert.executeUpdate();
        }
    }

    /** An adopted clinic may have different table casing or lack some optional columns. */
    private static final class Table {
        final String name;
        final Set<String> columns = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        String pk;

        Table(String name) {
            this.name = name;
        }
    }

    /** Per-request catalogue. No identifiers come from the request or the archive. */
    static final class Reader {
        private final Connection db;
        private final Map<String, Table> tables = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

        Reader(Connection db) throws SQLException {
            this.db = db;
            try (var query = db.prepareStatement("""
                    SELECT c.TABLE_NAME, c.COLUMN_NAME, c.COLUMN_KEY
                    FROM information_schema.COLUMNS c
                    JOIN information_schema.TABLES t ON t.TABLE_SCHEMA=c.TABLE_SCHEMA
                        AND CAST(t.TABLE_NAME AS BINARY)=CAST(c.TABLE_NAME AS BINARY)
                    WHERE c.TABLE_SCHEMA=DATABASE() AND t.TABLE_TYPE='BASE TABLE'
                    """); var rows = query.executeQuery()) {
                while (rows.next()) {
                    String name = rows.getString(1);
                    Table table = tables.computeIfAbsent(name, Table::new);
                    if (!table.name.equals(name)) throw new SQLException("Ambiguous table spelling");
                    String column = rows.getString(2);
                    table.columns.add(column);
                    if ("PRI".equals(rows.getString(3))) table.pk = column;
                }
            }
        }

        PhoneReviewViewModel page(Query query, boolean write, boolean demographics,
                                  Predicate<String> chartAccess, String managedClinic) throws SQLException {
            var output = new PhoneReviewViewModelAssembler(query, write, demographics, chartAccess, this);
            if (query.list() == ListName.toReview) {
                for (String name : PhoneFields.contact().stream().map(PhoneField::table).distinct().toList()) {
                    if (query.table() == null || name.equals(query.table())) live(output, name, query);
                    if (output.full()) break;
                }
            } else if (tables.containsKey("phone_number_original")) {
                archive(output, query);
            }
            return output.finish(managedClinic);
        }

        private static String quote(String name) {
            return "`" + name.replace("`", "``") + "`";
        }

        // S2077: The registry selects quoted catalogue identifiers. Keys, record ID and cursor are bound.
        @SuppressWarnings("java:S2077")
        private void live(PhoneReviewViewModelAssembler output, String name, Query query) throws SQLException {
            Table table = tables.get(name);
            if (table == null || table.pk == null) return;
            List<PhoneField> fields = PhoneFields.contact().stream()
                    .filter(f -> name.equals(f.table()) && table.columns.contains(f.column()))
                    .filter(f -> f.key() == null || table.columns.contains(PhoneStorageCheck.keyColumn(name))).toList();
            if (fields.isEmpty()) return;
            List<String> columns = new ArrayList<>();
            for (PhoneField f : fields) {
                columns.add(f.column());
                if (f.key() != null) columns.add(PhoneStorageCheck.keyColumn(name));
            }
            if (query.record() != null && "clinic".equals(name)) columns.add("clinic_name");
            if (query.record() != null && "billing_on_3rdPartyAddress".equals(name)) columns.add("company_name");
            String select = columns.stream().distinct().filter(table.columns::contains)
                    .map(Reader::quote).collect(java.util.stream.Collectors.joining(","));
            String pk = quote(table.pk);
            // Check the physical table in the same statement as each read, even if DDL
            // replaced it with a view after Reader took its column snapshot.
            String sql = "SELECT " + pk + "," + select + " FROM " + quote(table.name)
                    + " WHERE EXISTS (SELECT 1 FROM information_schema.TABLES t"
                    + " WHERE t.TABLE_SCHEMA=DATABASE() AND CAST(t.TABLE_NAME AS BINARY)=CAST(? AS BINARY)"
                    + " AND t.TABLE_TYPE='BASE TABLE')";
            List<String> keys = fields.stream().map(PhoneField::key).filter(java.util.Objects::nonNull).toList();
            if (!keys.isEmpty()) {
                // CAST preserves exact byte comparisons and is understood by the CDS SQL parser.
                // Keep unrelated properties and patient notes out of the result set entirely.
                sql += " AND CAST(" + quote(PhoneStorageCheck.keyColumn(name)) + " AS BINARY) IN ("
                        + String.join(",", java.util.Collections.nCopies(keys.size(), "?")) + ")";
            }
            if (query.record() != null) sql += " AND " + pk + "=?";
            else if (!query.includeDeleted()) {
                if (table.columns.contains("deleted")) sql += " AND COALESCE(deleted,0)=0";
                // PharmacyInfo.DELETED is the character '0', rather than a deleted column.
                if ("pharmacyInfo".equals(name) && table.columns.contains("status")) {
                    sql += " AND COALESCE(status,'1')<>'0'";
                }
            }
            String previous = null;
            while (!output.full()) {
                // Close each batch before fetching the next. Use keyset paging even for sparse results.
                String next = previous == null ? "" : " AND " + pk + ">?";
                try (var statement = db.prepareStatement(sql + next + " ORDER BY " + pk + " LIMIT 256")) {
                    int parameter = 1;
                    statement.setString(parameter++, table.name);
                    for (String key : keys) statement.setString(parameter++, key);
                    if (query.record() != null) statement.setString(parameter, query.record());
                    if (previous != null) statement.setString(parameter, previous);
                    int read = 0;
                    try (var rows = statement.executeQuery()) {
                        while (!output.full() && rows.next()) {
                            read++;
                            previous = rows.getString(1);
                            if (query.record() != null && !previous.equals(query.record())) continue;
                            for (PhoneField f : fields) {
                                if (f.key() != null && !f.key().equals(rows.getString(PhoneStorageCheck.keyColumn(name)))) {
                                    continue;
                                }
                                String label = "clinic".equals(name) ? "clinic_name" : "company_name";
                                String title = columns.contains(label) && table.columns.contains(label)
                                        ? rows.getString(label) : null;
                                output.live(f, previous, rows.getString(f.column()), title);
                            }
                        }
                    }
                    if (read < 256 || query.record() != null) break;
                }
            }
        }

        private long seen(ListName list) throws SQLException {
            try (var query = db.prepareStatement("SELECT value FROM property WHERE CAST(name AS BINARY)=? AND provider_no=''")) {
                query.setString(1, list.marker());
                try (var rows = query.executeQuery()) {
                    return rows.next() ? rows.getLong(1) : 0;
                }
            }
        }

        // S2077: The list enum selects a fixed predicate. Both cursor and JSON key are bound.
        @SuppressWarnings("java:S2077")
        private void archive(PhoneReviewViewModelAssembler output, Query query) throws SQLException {
            ListName list = query.list();
            long previous = list.notes() && !query.history() ? seen(list) : 0;
            String filter = switch (list) {
                case conversion, clinicSql -> "kind='run'";
                case corrected -> "kind='corrected'";
                case notesMoved -> "kind='text-moved'";
                case notesNotKept -> "kind='text-not-kept'";
                case typosFixed -> "(fix IS NOT NULL OR kind='typo-fixed')";
                // Test only for the presence of a key here. The assembler still validates
                // the actual JSON flag, including individual XML and list fragments.
                case areaCodeAdded -> "(kind='completed' OR INSTR(CAST(detail AS BINARY), '\"completed\"')>0)";
                case extensionDiffers -> "(INSTR(CAST(detail AS BINARY), '\"extensionConflict\"')>0"
                        + " OR INSTR(CAST(detail AS BINARY), '\"extensionDiffers\"')>0)";
                default -> "kind NOT IN ('run','note-added') AND INSTR(CAST(detail AS BINARY), ?)>0";
            };
            String sql = """
                    SELECT id,run_id,route,kind,table_name,field_name,row_key,value_before,value_after,fix,detail,created_at
                    FROM phone_number_original WHERE id>? AND
                    """ + filter + " ORDER BY id LIMIT 128";
            while (!output.full()) {
                try (var statement = db.prepareStatement(sql)) {
                    statement.setLong(1, previous);
                    if (filter.contains("?")) statement.setString(2, "\"" + list.name() + "\"");
                    int read = 0;
                    try (var rows = statement.executeQuery()) {
                        while (rows.next() && !output.full()) {
                            previous = rows.getLong(1);
                            output.archive(previous, new PhoneOriginalRow(rows.getObject(2, Long.class), rows.getString(3),
                                    rows.getString(4), rows.getString(5), rows.getString(6), rows.getString(7),
                                    rows.getString(8), rows.getString(9), rows.getString(10), rows.getString(11)),
                                    rows.getString(12));
                            read++;
                        }
                    }
                    if (read < 128) break;
                }
            }
        }

        /** Extension access follows the current physical row. Missing ownership fails closed. */
        // S2077: Only quoted catalogue spellings of the two fixed link tables vary. IDs are bound.
        @SuppressWarnings("java:S2077")
        boolean chartsAllowed(String table, String id, Predicate<String> access) throws SQLException {
            if ("demographic".equals(table)) return id != null && access.test(id);
            if ("demographicExt".equals(table)) {
                Table ext = tables.get(table);
                if (ext == null || !ext.columns.contains("demographic_no")) return false;
                try (var query = db.prepareStatement("SELECT demographic_no FROM " + quote(ext.name) + " WHERE id=?")) {
                    query.setString(1, id);
                    try (var rows = query.executeQuery()) {
                        return rows.next() && rows.getString(1) != null && access.test(rows.getString(1));
                    }
                }
            }
            if ("Contact".equals(table)) {
                Table links = tables.get("DemographicContact");
                if (links == null) return false;
                try (var query = db.prepareStatement("SELECT DISTINCT demographicNo FROM " + quote(links.name)
                        + " WHERE type=2 AND contactId=?")) {
                    query.setString(1, id);
                    try (var rows = query.executeQuery()) {
                        while (rows.next()) if (rows.getString(1) == null || !access.test(rows.getString(1))) return false;
                    }
                }
            }
            return true;
        }

        // S2077: Only quoted catalogue and registry identifiers vary. Both the row ID and property key are bound.
        @SuppressWarnings("java:S2077")
        boolean unchanged(PhoneField field, PhoneOriginalRow archive, int entry, String expected) throws SQLException {
            Table table = tables.get(field.table());
            if (table == null || table.pk == null || !table.columns.contains(field.column())) return false;
            String key = field.key() == null ? "" : " AND CAST(" + quote(PhoneStorageCheck.keyColumn(field.table())) + " AS BINARY)=?";
            try (var query = db.prepareStatement("SELECT " + quote(field.column()) + " FROM " + quote(table.name)
                    + " WHERE " + quote(table.pk) + "=?" + key)) {
                query.setString(1, archive.rowKey());
                if (field.key() != null) query.setString(2, field.key());
                try (var rows = query.executeQuery()) {
                    if (!rows.next() || expected == null) return false;
                    String live = rows.getString(1);
                    if (live == null) return false;
                    if (field.xmlTag() != null) {
                        live = PhoneStorageCheck.tagText(live, field.xmlTag());
                    } else if (field.store() == PhoneField.Store.DELIMITED_LIST) {
                        String[] parts = live.split("\\|", -1);
                        if (entry < 1 || entry > parts.length) return false;
                        live = parts[entry - 1];
                    }
                    return expected.equals(live);
                }
            }
        }
    }
}

/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import io.github.carlos_emr.carlos.phone.PhoneField.Store;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * The check at start (spec "Where it runs", part 4): how many contact values are neither empty
 * nor of the stored shape, and whether a conversion run is on record. Shape only: it never calls
 * the phone library and never changes anything, so it is quick.
 *
 * <p>The fields are {@link PhoneFields#contact()}, nothing listed by hand except the column that
 * holds the key of each key/value table. A whole column, and the value column of a key/value
 * row, is one SQL count whose shape test compares bytes ({@code CAST(col AS BINARY) REGEXP}), so
 * a trailing space or {@code ;EXT=} is counted whatever the column's collation. The XML tags of
 * {@code provider.comments} and the {@code |}-separated lists are read and tested here in Java
 * against the same grammar ({@link PhoneNumber#STORED_SHAPE}). A separate extension field has
 * its own stored form, one to ten digits ({@link PhoneNumber#STORED_EXTENSION_SHAPE}).
 *
 * <p>Table and column names come only from {@link PhoneFields} and the schema's own catalogue,
 * never from input; they are still quoted, and every value is bound as a parameter. The SQL is
 * MariaDB's: {@link #notStored} is not meant for H2.
 */
public final class PhoneStorageCheck {

    /** The archive table that holds the run records. */
    static final String ARCHIVE_TABLE = "phone_number_original";
    /** The {@code kind} of the one row each conversion run writes of itself. */
    static final String RUN_KIND = "run";

    /** The column that holds the key, for each key/value table on the field list. */
    private static final Map<String, String> KEY_COLUMNS = Map.of(
            "demographicExt", "key_val",
            "property", "name");

    /**
     * What counts as blank, on both paths: nothing, or only the ASCII whitespace characters
     * (space, tab, LF, VT, FF, CR). One definition for Java and for the SQL bytes, so the two
     * cannot disagree. Other Unicode whitespace that {@link String#isBlank()} would accept is not
     * blank here, on either path: such a value is counted, which keeps the converter passive.
     */
    static final String BLANK = "[\\t\\n\\x0B\\f\\r ]*";

    private static final Pattern BLANK_VALUE = Pattern.compile(BLANK);

    /**
     * One field's count.
     *
     * @param table the table
     * @param field the column, the key of a key/value row, or the XML tag
     * @param count values not in the stored form; 0 for a skipped field
     */
    public record Count(String table, String field, long count) {
    }

    /**
     * @param notStored the fields holding at least one value not in the stored form, in field-list order
     * @param skipped the fields whose table or column the schema lacks
     */
    public record Result(List<Count> notStored, List<Count> skipped) {

        public Result {
            notStored = List.copyOf(notStored);
            skipped = List.copyOf(skipped);
        }

        /** @return every value not in the stored form, over all fields */
        public long total() {
            return notStored.stream().mapToLong(Count::count).sum();
        }
    }

    private PhoneStorageCheck() {
    }

    /**
     * Counts, per contact field, the values that are not null, not blank and not of the field's
     * stored shape. {@code phone_preference} and the other settings are not contact fields and are
     * never counted.
     *
     * @param connection a MariaDB connection
     * @param schemaOrNull the schema to check; null for the connection's current schema
     * @return the counts, and the fields the schema lacks
     * @throws SQLException when a query fails
     */
    public static Result notStored(Connection connection, String schemaOrNull) throws SQLException {
        Catalogue catalogue = Catalogue.read(connection, schemaOrNull);
        List<Count> notStored = new ArrayList<>();
        List<Count> skipped = new ArrayList<>();
        for (PhoneField field : PhoneFields.contact()) {
            String name = fieldName(field);
            String table = catalogue.table(field.table());
            String column = table == null ? null : catalogue.column(table, field.column());
            String keyColumn = field.store() == Store.KEY_VALUE && table != null
                    ? catalogue.column(table, keyColumn(field.table())) : null;
            if (column == null || (field.store() == Store.KEY_VALUE && keyColumn == null)) {
                skipped.add(new Count(field.table(), name, 0));
                continue;
            }
            String from = (schemaOrNull == null ? "" : quote(schemaOrNull) + ".") + quote(table);
            long count = switch (field.store()) {
                case COLUMN -> countColumn(connection, field, from, quote(column), null, null);
                case KEY_VALUE -> countColumn(connection, field, from, quote(column), quote(keyColumn), field.key());
                case XML_TAG, DELIMITED_LIST -> countInJava(connection, field, from, quote(column));
            };
            if (count > 0) {
                notStored.add(new Count(field.table(), name, count));
            }
        }
        return new Result(notStored, skipped);
    }

    /**
     * Whether a conversion run is on record: a finalized row of kind {@code run} in
     * {@code phone_number_original}. A schema without that table has no run on record.
     *
     * @param connection a connection to the application's database
     * @return true when at least one run row exists
     * @throws SQLException when a query fails
     */
    public static boolean runOnRecord(Connection connection) throws SQLException {
        if (!tableExists(connection, ARCHIVE_TABLE)) {
            return false;
        }
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT 1 FROM `phone_number_original` WHERE CAST(kind AS BINARY) = CAST(? AS BINARY) AND detail IS NOT NULL LIMIT 1")) {
            query.setString(1, RUN_KIND);
            try (ResultSet row = query.executeQuery()) {
                return row.next();
            }
        }
    }

    /** @return the column that holds the key of a key/value table on the field list */
    public static String keyColumn(String table) {
        String column = KEY_COLUMNS.get(table);
        if (column == null) {
            throw new IllegalStateException("no key column known for the key/value table " + table);
        }
        return column;
    }

    /** The SQL check and the converter must agree about blank values, including Unicode spaces. */
    public static boolean blank(String value) {
        return value == null || BLANK_VALUE.matcher(value).matches();
    }

    /** @return true when a value is not null, not blank and not of the field's stored shape */
    public static boolean notStoredValue(String value, PhoneField field) {
        if (blank(value)) {
            return false;
        }
        return field.kind() == PhoneFieldKind.EXTENSION
                ? !PhoneNumber.isStoredExtensionShape(value) : !PhoneNumber.isStoredShape(value);
    }

    /**
     * The text between the first {@code <tag>} and the first {@code </tag>} after it, as the
     * provider forms read it; null when the tag is absent or not closed.
     */
    public static String tagText(String xml, String tag) {
        String open = "<" + tag + ">";
        int start = xml.indexOf(open);
        if (start < 0) {
            return null;
        }
        start += open.length();
        int end = xml.indexOf("</" + tag + ">", start);
        return end < 0 ? null : xml.substring(start, end);
    }

    /**
     * Anchors a pattern for MariaDB's PCRE2 at the start and at the absolute end. {@code $} would
     * also match before a final line feed, so {@code +16045551234} followed by LF would pass as
     * stored; {@code \z} does not, and agrees with Java's {@code matches()}.
     */
    static String anchored(String pattern) {
        return "^" + pattern + "\\z";
    }

    private static String fieldName(PhoneField field) {
        return switch (field.store()) {
            case KEY_VALUE -> field.key();
            case XML_TAG -> field.xmlTag();
            case COLUMN, DELIMITED_LIST -> field.column();
        };
    }

    // Identifier fragments are from the fixed registry and the database catalogue, quoted by quote().
    // Every search key and shape is bound, and no phone value is used to construct a query.
    @SuppressWarnings("java:S2077")
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
            value = {"SQL_INJECTION_JDBC", "SQL_PREPARED_STATEMENT_GENERATED_FROM_NONCONSTANT_STRING"},
            justification = "Catalogue identifiers are quoted and all comparison values are bound")
    private static long countColumn(Connection connection, PhoneField field, String from, String column,
                                    String keyColumn, String key) throws SQLException {
        String shape = field.kind() == PhoneFieldKind.EXTENSION
                ? PhoneNumber.STORED_EXTENSION_SHAPE : PhoneNumber.STORED_SHAPE;
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM ").append(from).append(" WHERE ");
        if (keyColumn != null) {
            // The key is matched byte for byte, as the entities match it (PhoneFields.isContactKey).
            sql.append("CAST(").append(keyColumn).append(" AS BINARY) = CAST(? AS BINARY) AND ");
        }
        sql.append(column).append(" IS NOT NULL")
                .append(" AND NOT (CAST(").append(column).append(" AS BINARY) REGEXP ?)")
                .append(" AND NOT (CAST(").append(column).append(" AS BINARY) REGEXP ?)");
        try (PreparedStatement query = connection.prepareStatement(sql.toString())) {
            int index = 1;
            if (keyColumn != null) {
                query.setString(index++, key);
            }
            query.setString(index++, anchored(BLANK));
            query.setString(index, anchored(shape));
            try (ResultSet row = query.executeQuery()) { // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string -- quoted catalogue identifiers; all comparison values are bound
                return row.next() ? row.getLong(1) : 0;
            }
        }
    }

    // Read only the quoted, catalogued column selected by the fixed phone-field registry.
    @SuppressWarnings("java:S2077")
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
            value = {"SQL_INJECTION_JDBC", "SQL_PREPARED_STATEMENT_GENERATED_FROM_NONCONSTANT_STRING"},
            justification = "The identifiers are catalogued and quoted before entering this method")
    private static long countInJava(Connection connection, PhoneField field, String from, String column)
            throws SQLException {
        long count = 0;
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT " + column + " FROM " + from + " WHERE " + column + " IS NOT NULL");
             ResultSet row = query.executeQuery()) { // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string -- quoted catalogue identifiers from the fixed registry
            while (row.next()) {
                String text = row.getString(1);
                if (field.store() == Store.XML_TAG) {
                    if (notStoredValue(tagText(text, field.xmlTag()), field)) {
                        count++;
                    }
                } else {
                    count += countList(text, field);
                }
            }
        }
        return count;
    }

    /** Count noncanonical list entries without allocating a string for every empty position. */
    public static long countList(String text, PhoneField field) {
        long count = 0;
        int start = 0;
        while (start < text.length()) {
            int separator = text.indexOf('|', start);
            int end = separator < 0 ? text.length() : separator;
            if (start < end && notStoredValue(text.substring(start, end), field)) {
                count++;
            }
            start = end + 1;
        }
        return count;
    }

    private static boolean tableExists(Connection connection, String table) throws SQLException {
        DatabaseMetaData metaData = connection.getMetaData();
        try (ResultSet tables = metaData.getTables(connection.getCatalog(), null, table, new String[] {"TABLE"})) {
            while (tables.next()) {
                if (table.equals(tables.getString("TABLE_NAME"))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String quote(String identifier) {
        return "`" + identifier.replace("`", "``") + "`";
    }

    /** The schema's tables and columns, looked up without case, holding the names as the schema spells them. */
    private record Catalogue(Map<String, String> tables, Map<String, Map<String, String>> columns) {

        static Catalogue read(Connection connection, String schemaOrNull) throws SQLException {
            Map<String, String> tables = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            Map<String, Map<String, String>> columns = new HashMap<>();
            try (PreparedStatement query = connection.prepareStatement("SELECT c.TABLE_NAME, c.COLUMN_NAME"
                    + " FROM information_schema.COLUMNS c JOIN information_schema.TABLES t"
                    + " ON c.TABLE_SCHEMA = t.TABLE_SCHEMA AND CAST(c.TABLE_NAME AS BINARY) = CAST(t.TABLE_NAME AS BINARY)"
                    + " WHERE c.TABLE_SCHEMA = COALESCE(?, DATABASE()) AND t.TABLE_TYPE = 'BASE TABLE'")) {
                query.setString(1, schemaOrNull);
                try (ResultSet row = query.executeQuery()) {
                    while (row.next()) {
                        String table = row.getString(1);
                        String column = row.getString(2);
                        tables.putIfAbsent(table, table);
                        columns.computeIfAbsent(table, t -> new TreeMap<>(String.CASE_INSENSITIVE_ORDER))
                                .put(column, column);
                    }
                }
            }
            return new Catalogue(tables, columns);
        }

        /** @return the table as the schema spells it, an exact spelling first; null when absent */
        String table(String name) {
            return columns.containsKey(name) ? name : tables.get(name);
        }

        /** @return the column as the schema spells it; null when absent (column names have no case in MariaDB) */
        String column(String table, String name) {
            Map<String, String> known = columns.get(table);
            return known == null ? null : known.get(name);
        }
    }
}

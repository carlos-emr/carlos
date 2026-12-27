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
import java.io.BufferedReader;
import java.io.IOException;
import java.io.OutputStream;
import java.io.Writer;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Read-only check of the stored patient forms. {@code record} keeps one digest of each row in a private file next to a
 * backup, and {@code compare} looks for the same rows in the restored database. Both first check that nothing that belongs
 * together is torn apart. It needs only a JDK and the MariaDB driver, so that it does not depend on the program it checks.
 */
public final class StoredForms {
    private static final String FORMAT = "carlos-stored-forms 1";
    private static final String USE = """
            Use: StoredForms record  <clinic time zone> <new file>
                 StoredForms compare <clinic time zone> <file> <its SHA-256>
            The database is in CARLOS_CHECK_JDBC, CARLOS_CHECK_USER and CARLOS_CHECK_PASSWORD.""";
    /** What always holds in the tables of the engine. A restore without checked keys can lose any of it. */
    private static final Map<String, String> RULES = new TreeMap<>(Map.of(
            "revisions whose snapshot does not have its digest", "native_form_revision r WHERE r.snapshot_sha256 <> UNHEX(SHA2(r.snapshot, 256))",
            "revisions without their record of the same patient", """
                    native_form_revision r LEFT JOIN native_form_instance i ON i.instance_id = r.instance_id AND i.demographic_no = r.demographic_no
                    WHERE i.instance_id IS NULL""",
            "revisions without the one before", """
                    native_form_revision r LEFT JOIN native_form_revision p ON p.instance_id = r.instance_id AND p.revision_no = r.revision_no - 1
                    WHERE NOT (r.previous_no <=> p.revision_no) OR (r.revision_no > 1 AND p.revision_id IS NULL)""",
            "revisions without their release", "native_form_revision r LEFT JOIN native_form_release l ON l.release_id = r.release_id WHERE l.release_id IS NULL",
            "revisions outside the numbers of their source", """
                    native_form_revision r LEFT JOIN native_form_source s ON s.source_key = r.source_key AND s.write_mode = 'frozen'
                     AND r.source_record_id > s.high_water_id AND r.source_record_id < s.next_id WHERE r.source_key IS NOT NULL AND s.source_key IS NULL""",
            "answers without their revision", """
                    native_form_answer a LEFT JOIN native_form_revision r ON r.revision_id = a.revision_id AND r.demographic_no = a.demographic_no
                    WHERE r.revision_id IS NULL""",
            "revisions without a receipt", """
                    native_form_revision r LEFT JOIN native_form_source s ON s.source_key = r.source_key
                      LEFT JOIN native_form_ledger l ON l.native_table = COALESCE(JSON_VALUE(s.relations, '$.record.table'), 'native_form_revision')
                       AND l.record_id = COALESCE(r.source_record_id, r.revision_id) AND l.demographic_no = r.demographic_no
                    WHERE l.record_id IS NULL"""));

    private final Connection connection;
    /** Every table of the database. A server can be set to keep their names in small letters. */
    private final Set<String> existing = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    /** Only names and counts, never patients or answers. */
    private final List<String> problems = new ArrayList<>();

    private StoredForms(Connection connection) {
        this.connection = connection;
    }

    /** @param whole whether the value is a whole number, which can be shown as the number of a record */
    private record Column(String name, boolean isKey, boolean whole, String expression) { }

    /** A relation that holds one row for each record. */
    private record Records(String table, String id, String patient) { }

    private record Difference(String kind, List<String> examples, int[] count) {
        Difference(String kind) {
            this(kind, new ArrayList<>(), new int[1]);
        }

        void add(String record) {
            if (count[0]++ < 5 && record.chars().allMatch(Character::isDigit)) examples.add(record);
        }

        void report(String table, List<String> problems) {
            if (count[0] > 0) problems.add(table + ": " + count[0] + " rows " + kind + (examples.isEmpty() ? "" : ", such as " + String.join(", ", examples)));
        }
    }

    public static void main(String... arguments) {
        System.exit(run(arguments));
    }

    private static int run(String... arguments) {
        boolean compares = arguments.length == 4 && arguments[0].equals("compare");
        if (!compares && !(arguments.length == 3 && arguments[0].equals("record"))) {
            System.err.println(USE);
            return 2;
        }
        try {
            String zone = ZoneId.of(arguments[1]).getId();
            Path file = Path.of(arguments[2]).toAbsolutePath();
            if (compares) verify(file, zone, arguments[3]);
            else if (Files.exists(file)) throw new FileAlreadyExistsException(file.toString());
            try (var connection = connect(System.getenv())) {
                var check = new StoredForms(connection);
                check.begin();
                List<String> tables = check.structure();
                if (compares) check.compare(file, tables);
                else if (check.problems.isEmpty()) check.record(file, zone, tables);
                connection.rollback();
                check.problems.forEach(problem -> System.err.println("Problem: " + problem));
                if (check.problems.isEmpty()) return 0;
                System.err.println(compares ? "The restored forms are not those of the file." : "No file was written.");
            }
        } catch (FileAlreadyExistsException exists) {
            System.err.println("Check stopped: the file exists, and an older proof is never replaced");
        } catch (SQLException failed) {
            // The message can quote a stored value.
            System.err.println("Check stopped: the database refused with state " + failed.getSQLState() + ", error " + failed.getErrorCode());
        } catch (IOException | DateTimeException | IllegalStateException failed) {
            System.err.println("Check stopped: " + failed.getClass().getSimpleName() + " " + failed.getMessage());
        }
        return 1;
    }

    private static Connection connect(Map<String, String> settings) throws SQLException {
        String url = settings.get("CARLOS_CHECK_JDBC");
        if (url == null) throw new IllegalStateException("CARLOS_CHECK_JDBC is not set");
        String user = settings.get("CARLOS_CHECK_USER");
        return user == null ? DriverManager.getConnection(url) : DriverManager.getConnection(url, user, settings.get("CARLOS_CHECK_PASSWORD"));
    }

    /** One consistent view of all transactional tables. Times are compared as UTC, whatever the time zone of the server. */
    private void begin() throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute("SET SESSION time_zone = '+00:00', sql_mode = '', net_write_timeout = 3600");
            statement.execute("SET SESSION TRANSACTION ISOLATION LEVEL REPEATABLE READ");
            connection.setAutoCommit(false);
            statement.execute("START TRANSACTION WITH CONSISTENT SNAPSHOT, READ ONLY");
        }
    }

    /** Checks what belongs together, prints how much there is, and gives the tables that hold forms. */
    private List<String> structure() throws SQLException {
        var tables = new TreeSet<String>();
        for (var row : rows("SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE()")) existing.add(row.getFirst());
        existing.stream().filter(name -> name.startsWith("native_form_")).forEach(tables::add);
        for (var rule : RULES.entrySet()) problem(rule.getKey(), "SELECT COUNT(*) FROM " + rule.getValue());
        var records = new HashMap<String, Records>();
        for (var source : rows("""
                SELECT source_key, JSON_VALUE(relations, '$.record.table'), JSON_VALUE(relations, '$.record.id'), JSON_VALUE(relations, '$.record.patient'),
                       high_water_id, next_id, relations FROM native_form_source ORDER BY source_key""")) {
            var record = new Records(source.get(1), source.get(2), source.get(3));
            String mark = source.get(4);
            if (!exists(record.table())) {
                // CARLOS knows sources of older installations that this database never had.
                if (mark == null && one("SELECT COUNT(*) FROM native_form_revision WHERE source_key = ?", source.getFirst()).equals("0")) System.out.println("Source " + source.getFirst() + ": not in this database");
                else problems.add("source " + source.getFirst() + ": its relation is missing");
                continue;
            }
            records.putIfAbsent(record.table(), record);
            for (var related : rows("SELECT JSON_VALUE(?, CONCAT('$.\"', k.role, '\".table')) FROM JSON_TABLE(JSON_KEYS(?), '$[*]' COLUMNS (role VARCHAR(64) PATH '$')) k",
                    source.getLast(), source.getLast())) {
                if (exists(related.getFirst())) tables.add(related.getFirst());
                else problems.add("source " + source.getFirst() + ": its relation " + related.getFirst() + " is missing");
            }
            System.out.println("Source " + source.getFirst() + ": " + one("SELECT COUNT(*) FROM " + quoted(record.table())) + " rows, "
                    + one("SELECT COUNT(*) FROM native_form_revision WHERE source_key = ?", source.getFirst()) + " revisions"
                    + (mark == null ? "" : ", frozen after " + mark + ", next " + source.get(5)));
            if (record.id() == null) continue;
            if (mark != null) problem("source " + source.getFirst() + ": rows after it was frozen", "SELECT COUNT(*) FROM " + quoted(record.table()) + " WHERE " + quoted(record.id()) + " > ?", mark);
            if (record.patient() != null) {
                problem("source " + source.getFirst() + ": records that continue a missing row", "SELECT COUNT(*) FROM native_form_instance i LEFT JOIN " + row(record, "i.source_record_id", "i.demographic_no")
                        + " WHERE i.source_key = ? AND i.source_record_id IS NOT NULL AND f." + quoted(record.id()) + " IS NULL", source.getFirst());
            }
        }
        for (var receipts : rows("SELECT native_table, COUNT(*) FROM native_form_ledger GROUP BY native_table")) {
            String table = receipts.getFirst();
            System.out.println("Receipts for " + table + ": " + receipts.getLast());
            Records record = table.equals("native_form_revision") ? new Records(table, "revision_id", "demographic_no") : records.containsKey(table) ? records.get(table) : unlisted(table);
            if (record == null) problems.add("receipts for " + table + ": the relation is missing or has no number and patient");
            else {
                tables.add(table);
                for (String column : List.of("record_id", "source_id")) lost(record, column);
            }
        }
        return List.copyOf(tables);
    }

    /** A record is a row of its relation, or a revision that continues the numbers of a frozen one. */
    private void lost(Records record, String column) throws SQLException {
        problem("receipts for " + record.table() + (column.equals("record_id") ? " without their record" : " whose record was made from a missing one"),
                "SELECT COUNT(*) FROM native_form_ledger l LEFT JOIN " + row(record, "l." + column, "l.demographic_no")
                + " WHERE l.native_table = ? AND l." + column + " > 0 AND f." + quoted(record.id()) + " IS NULL AND NOT EXISTS (SELECT 1 FROM native_form_revision r JOIN native_form_source s"
                + " ON s.source_key = r.source_key WHERE r.source_record_id = l." + column + " AND r.demographic_no = l.demographic_no AND JSON_VALUE(s.relations, '$.record.table') = l.native_table)",
                record.table());
    }

    private static String row(Records record, String id, String patient) {
        return quoted(record.table()) + " f ON f." + quoted(record.id()) + " = " + id + " AND f." + quoted(record.patient()) + " = " + patient;
    }

    /** The relation of an older receipt that no source names. */
    private Records unlisted(String table) throws SQLException {
        var found = rows("""
                SELECT MAX(IF(extra LIKE '%auto_increment%', column_name, NULL)), MAX(IF(LOWER(column_name) = 'demographic_no', column_name, NULL))
                  FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = ?""", table).getFirst();
        return found.getFirst() == null || found.getLast() == null ? null : new Records(table, found.getFirst(), found.getLast());
    }

    private void record(Path file, String zone, List<String> tables) throws IOException, SQLException {
        Path part = Files.createTempFile(file.getParent(), ".stored-forms-", ".part", PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        try {
            try (Writer out = Files.newBufferedWriter(part)) {
                out.write(FORMAT + "\nzone " + zone + "\n");
                for (String table : tables) {
                    List<Column> columns = columns(table);
                    out.write("table " + table + "\n" + signature(columns) + "\n");
                    int rows = digests(table, columns, (record, digest) -> out.write(record + " " + digest + "\n"));
                    out.write("rows " + rows + "\n");
                    System.out.println("Table " + table + ": " + rows + " rows");
                }
            }
            try (var written = FileChannel.open(part, StandardOpenOption.WRITE)) {
                written.force(true);
            }
            String digest = digest(part);
            // Fails when somebody else made the file meanwhile, which a move would replace.
            Files.createLink(file, part);
            System.out.println("SHA-256 " + digest);
        } finally {
            Files.deleteIfExists(part);
        }
    }

    private static void verify(Path file, String zone, String expected) throws IOException {
        if (!digest(file).equalsIgnoreCase(expected)) throw new IllegalStateException("the file does not have this digest");
        try (var in = Files.newBufferedReader(file)) {
            if (!FORMAT.equals(in.readLine())) throw new IllegalStateException("the file is not one of this program");
            if (!("zone " + zone).equals(in.readLine())) throw new IllegalStateException("the file belongs to a clinic in another time zone");
        }
    }

    private void compare(Path file, List<String> tables) throws IOException, SQLException {
        var remaining = new ArrayList<>(tables);
        try (var in = Files.newBufferedReader(file)) {
            in.readLine();
            in.readLine();
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                String table = line.substring("table ".length());
                String signature = in.readLine();
                Map<String, String> expected = expected(in);
                int recorded = expected.size();
                remaining.remove(table);
                List<Column> columns = exists(table) ? columns(table) : List.of();
                if (!signature.equals(signature(columns))) {
                    problems.add(table + (columns.isEmpty() ? ": the table is missing" : ": the columns are not the same"));
                    continue;
                }
                var changed = new Difference("changed");
                var added = new Difference("added");
                digests(table, columns, (record, digest) -> {
                    String before = expected.remove(record);
                    if (before == null) added.add(record);
                    else if (!before.equals(digest)) changed.add(record);
                });
                var missing = new Difference("missing");
                expected.keySet().stream().sorted().forEach(missing::add);
                for (var difference : List.of(missing, changed, added)) difference.report(table, problems);
                System.out.println("Table " + table + ": " + recorded + " rows compared");
            }
        }
        remaining.forEach(table -> problems.add(table + ": the file does not know this table"));
    }

    private static Map<String, String> expected(BufferedReader in) throws IOException {
        var rows = new HashMap<String, String>();
        String line = in.readLine();
        for (; !line.startsWith("rows "); line = in.readLine()) {
            int space = line.indexOf(' ');
            rows.put(line.substring(0, space), line.substring(space + 1));
        }
        return rows;
    }

    @FunctionalInterface
    private interface Rows {
        void accept(String record, String digest) throws IOException;
    }

    /** One digest of every row, which tells NULL, an empty text and two neighbouring texts apart. */
    private int digests(String table, List<Column> columns, Rows rows) throws SQLException, IOException {
        long keys = columns.stream().filter(Column::isKey).count();
        var repeated = new HashMap<String, Integer>();
        int count = 0;
        try (var statement = connection.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)) {
            // Rows arrive in portions, because a table can be larger than the memory.
            statement.setFetchSize(500);
            try (var found = statement.executeQuery("SELECT " + String.join(", ", columns.stream().map(Column::expression).toList()) + " FROM " + quoted(table))) {
                while (found.next()) {
                    MessageDigest all = sha256();
                    MessageDigest key = sha256();
                    String number = null;
                    for (int i = 0; i < columns.size(); i++) {
                        byte[] value = found.getBytes(i + 1);
                        add(all, value);
                        if (!columns.get(i).isKey()) continue;
                        add(key, value);
                        if (keys == 1 && columns.get(i).whole()) number = new String(value, StandardCharsets.US_ASCII);
                    }
                    String digest = HexFormat.of().formatHex(all.digest());
                    // Equal rows of a table without a key are told apart by their count.
                    String record = number != null ? number : keys > 0 ? HexFormat.of().formatHex(key.digest(), 0, 16) : digest + "." + repeated.merge(digest, 1, Integer::sum);
                    rows.accept(record, digest);
                    count++;
                }
            }
        }
        return count;
    }

    private static void add(MessageDigest digest, byte[] value) {
        digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(value == null ? -1 : value.length).flip());
        if (value != null) digest.update(value);
    }

    private boolean exists(String table) {
        return table != null && existing.contains(table);
    }

    private List<Column> columns(String table) throws SQLException {
        var columns = new ArrayList<Column>();
        for (var column : rows("SELECT column_name, column_key = 'PRI', data_type FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = ? ORDER BY ordinal_position", table)) {
            String type = column.getLast();
            // The text of a FLOAT is shortened to six digits.
            String value = quoted(column.getFirst()) + (type.equals("float") ? " + 0e0" : "");
            columns.add(new Column(column.getFirst(), column.get(1).equals("1"), type.endsWith("int"), "CAST(" + value + " AS BINARY)"));
        }
        return columns;
    }

    private static String signature(List<Column> columns) {
        return "columns " + String.join(",", columns.stream().map(Column::name).toList());
    }

    private void problem(String name, String count, String... values) throws SQLException {
        String found = one(count, values);
        if (!found.equals("0")) problems.add(name + ": " + found);
    }

    private String one(String sql, String... values) throws SQLException {
        return rows(sql, values).getFirst().getFirst();
    }

    private List<List<String>> rows(String sql, String... values) throws SQLException {
        try (var statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) statement.setString(i + 1, values[i]);
            try (var found = statement.executeQuery()) {
                var rows = new ArrayList<List<String>>();
                while (found.next()) {
                    var row = new ArrayList<String>();
                    for (int i = 1; i <= found.getMetaData().getColumnCount(); i++) row.add(found.getString(i));
                    rows.add(row);
                }
                return rows;
            }
        }
    }

    private static String quoted(String name) {
        return "`" + name.replace("`", "``") + "`";
    }

    private static String digest(Path file) throws IOException {
        MessageDigest digest = sha256();
        try (var in = new DigestInputStream(Files.newInputStream(file), digest)) {
            in.transferTo(OutputStream.nullOutputStream());
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException required) {
            throw new IllegalStateException(required);
        }
    }
}

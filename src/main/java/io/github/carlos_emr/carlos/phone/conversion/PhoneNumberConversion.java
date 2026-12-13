/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.conversion;

import io.github.carlos_emr.carlos.phone.PhoneField;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import io.github.carlos_emr.carlos.phone.PhoneNoteComposer;
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import io.github.carlos_emr.carlos.phone.PhoneStorageCheck;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalWriter;
import io.github.carlos_emr.carlos.phone.conversion.ConversionSchema.Table;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Offline migration. The caller owns the transaction, including rollback after any failure. */
public final class PhoneNumberConversion {
    private static final String PATIENT = "demographic";
    private static final String EXTRA = "demographicExt";
    private static final String COMMENT = "phoneComment";
    private static final String PREFERENCE = "phone_preference";
    private static final String ARCHIVE = "phone_number_original";
    private static final int PAGE = 256;
    private static final Map<String, List<PhoneField>> FIELDS = PhoneFields.contact().stream()
            .collect(Collectors.groupingBy(PhoneField::table, LinkedHashMap::new, Collectors.toList()));

    public enum Mode {
        CONVERT, DRY_RUN, CHECK;

        String spelling() {
            return name().toLowerCase(Locale.ROOT).replace('_', '-');
        }
    }

    public record Options(Mode mode, String route, String localAreaCode, String schema, List<String> staleArchiveTables) {
        public Options {
            staleArchiveTables = List.copyOf(staleArchiveTables);
            if (mode == null || route == null || !Set.of("migration", "import", "demo-data", "developer-build",
                    "container-image", "operator-command").contains(route)
                    || localAreaCode != null && !localAreaCode.matches("[2-9](?!11)[0-9]{2}")
                    || schema != null && (mode == Mode.CONVERT || !schema.matches("[a-zA-Z0-9_$-]{1,64}"))
                    || !staleArchiveTables.isEmpty() && (!"import".equals(route) || mode != Mode.CONVERT
                    || !FIELDS.keySet().containsAll(staleArchiveTables))) {
                throw new IllegalArgumentException("Invalid phone conversion options");
            }
        }
    }

    private final Connection db;
    private final Options options;
    private final ConversionSchema schema;
    private final boolean writing;
    private final Long run;
    private final PhoneConversionReport report;
    private final PublicSourceCorrections corrections;

    public static PhoneConversionReport run(Connection db, Options options) throws SQLException {
        if (options.mode == Mode.CHECK) {
            var result = new PhoneConversionReport(options, null);
            result.check(PhoneStorageCheck.notStored(db, options.schema));
            return result;
        }
        return new PhoneNumberConversion(db, options).convert();
    }

    private PhoneNumberConversion(Connection db, Options options) throws SQLException {
        this.db = db;
        this.options = options;
        writing = options.mode == Mode.CONVERT;
        schema = ConversionSchema.read(db, options.schema);
        corrections = PublicSourceCorrections.load();
        if (writing) {
            if (db.getAutoCommit() || schema.table(ARCHIVE) == null) {
                throw new SQLException("Phone conversion requires a transaction and the archive migration");
            }
            for (var name : FIELDS.keySet()) {
                requireTransactional(schema.table(name));
            }
            requireTransactional(schema.table(ARCHIVE));
            // Only the supported identity layout may associate chart rows with extra values.
            // In particular a surrogate demographic.id is never a patient number.
            requireKey(schema.table(PATIENT), "demographic_no");
            requireKey(schema.table(EXTRA), "id");
            requireKey(schema.table("professionalSpecialists"), "specId");
            removeReplacedOriginals();
        }
        run = writing ? PhoneOriginalWriter.insertRun(db, options.route) : null;
        report = new PhoneConversionReport(options, run);
    }

    private static void requireKey(Table table, String expected) throws SQLException {
        if (table != null && !hasKey(table, expected)) {
            throw new SQLException("Unsupported contact primary key layout");
        }
    }

    private static boolean hasKey(Table table, String expected) {
        return table.keys().size() == 1 && expected.equalsIgnoreCase(table.keys().getFirst());
    }

    private static void requireTransactional(Table table) throws SQLException {
        if (table != null && !"InnoDB".equalsIgnoreCase(table.engine())) {
            throw new SQLException("Phone conversion requires transactional tables");
        }
    }

    private void removeReplacedOriginals() throws SQLException {
        if (options.staleArchiveTables.isEmpty()) {
            return;
        }
        try (var query = db.prepareStatement("SELECT 1 FROM phone_number_original WHERE kind='run' AND route='import' LIMIT 1");
             var rows = query.executeQuery()) {
            if (rows.next()) {
                return;
            }
        }
        try (var delete = db.prepareStatement("""
                DELETE original FROM phone_number_original original
                JOIN phone_number_original marker ON marker.id=original.run_id AND marker.kind='run'
                WHERE CAST(original.table_name AS BINARY)=CAST(? AS BINARY) AND original.kind<>'run'
                """)) {
            for (String table : options.staleArchiveTables) {
                delete.setString(1, table);
                delete.executeUpdate();
            }
        }
    }

    private PhoneConversionReport convert() throws SQLException {
        for (var entry : FIELDS.entrySet()) {
            var table = schema.table(entry.getKey());
            List<PhoneField> fields = new ArrayList<>();
            for (var field : entry.getValue()) {
                if (table == null || !table.has(field.column())
                        || field.key() != null && !table.has(PhoneStorageCheck.keyColumn(field.table()))) {
                    report.skip(field.table(), fieldName(field), table == null ? "table missing" : "column missing");
                } else {
                    fields.add(field);
                }
                if (field.notesTable() != null && !hasNotes(field)) {
                    report.skip(field.notesTable(), field.notesKey() == null ? field.notesColumn() : field.notesKey(),
                            "notes destination missing");
                }
            }
            if (!fields.isEmpty()) {
                walk(entry.getKey(), table, fields);
            }
        }
        var findings = ClinicSqlScan.find(db, schema);
        report.increment("clinicSql", findings.size());
        if (writing) {
            verify("converted");
            verify("completed");
            PhoneOriginalWriter.finishRun(db, run, report.archive(findings));
        }
        return report;
    }

    private boolean hasNotes(PhoneField field) {
        var dest = schema.table(field.notesTable());
        return dest != null && dest.has(field.notesColumn()) && (field.notesKey() == null
                || dest.has("key_val") && dest.has("demographic_no") && dest.has("id"));
    }

    private static String fieldName(PhoneField field) {
        if (field.key() != null) {
            return field.key();
        }
        return field.xmlTag() == null ? field.column() : field.xmlTag();
    }

    private record Row(String id, Map<String, String> data) {
        String get(String name) {
            return data.get(name);
        }
    }

    private static List<String> columns(String name, Table table, List<PhoneField> fields) {
        List<String> names = new ArrayList<>();
        for (var field : fields) {
            names.add(field.column());
            if (name.equals(field.notesTable())) {
                names.add(field.notesColumn());
            }
            if (field.key() != null) {
                names.add(PhoneStorageCheck.keyColumn(name));
            }
        }
        if (EXTRA.equals(name)) {
            names.add("demographic_no");
        }
        names.add("country");
        if ("professionalSpecialists".equals(name)) {
            names.add("address");
        }
        if ("billingreferral".equals(name)) {
            names.add("referral_no");
        }
        return names.stream().distinct().filter(table::has).toList();
    }

    // S2077: ConversionSchema quotes registry-selected identifiers. The cursor and offset are bound.
    @SuppressWarnings("java:S2077")
    private void walk(String name, Table table, List<PhoneField> fields) throws SQLException {
        var selected = columns(name, table, fields);
        boolean keyed = table.keys().size() == 1;
        if (!keyed && writing) {
            throw new SQLException("Expected a single contact primary key");
        }
        String pk = keyed ? table.pk() : "NULL";
        String source = "SELECT " + pk + "," + selected.stream().map(table::column).collect(Collectors.joining(","))
                + " FROM " + table.from() + " WHERE 1=1";
        boolean patients = PATIENT.equals(name) && hasKey(table, "demographic_no");
        var demo = schema.table(PATIENT);
        if (EXTRA.equals(name) && canJoinExtras() && demo != null && demo.has("demographic_no")
                && hasKey(demo, "demographic_no") && (demo.has("phone") || demo.has("phone2"))) {
            // Patients' extension histories were processed with the patient. Keep orphaned histories too.
            source += " AND NOT EXISTS (SELECT 1 FROM " + demo.from() + " d WHERE d.demographic_no="
                    + table.from() + ".demographic_no)";
        }
        String last = null;
        long offset = 0;
        while (true) {
            String limit = keyed ? (last == null ? "" : " AND " + pk + ">?") + " ORDER BY " + pk
                    + " LIMIT " + PAGE : " LIMIT " + PAGE + " OFFSET ?";
            List<Row> page = new ArrayList<>();
            try (var query = db.prepareStatement(source + limit)) {
                if (!keyed) {
                    query.setLong(1, offset);
                } else if (last != null) {
                    query.setString(1, last);
                }
                try (var rows = query.executeQuery()) {
                    while (rows.next()) {
                        var data = new TreeMap<String, String>(String.CASE_INSENSITIVE_ORDER);
                        for (int i = 0; i < selected.size(); i++) {
                            data.put(selected.get(i), rows.getString(i + 2));
                        }
                        page.add(new Row(rows.getString(1), data));
                    }
                }
            }
            if (page.isEmpty()) {
                break;
            }
            var extras = patients && canJoinExtras() ? histories(page) : Map.<String, List<Row>>of();
            for (Row row : page) {
                process(name, fields, row, extras.getOrDefault(row.id, List.of()), patients);
            }
            last = page.getLast().id;
            offset += page.size();
            if (page.size() < PAGE) {
                break;
            }
        }
    }

    private boolean canJoinExtras() {
        var ext = schema.table(EXTRA);
        return ext != null && ext.has("id") && ext.has("demographic_no") && ext.has("key_val") && ext.has("value")
                && hasKey(ext, "id");
    }

    // S2077: Only the quoted extra table, placeholder count and fixed ordering vary. All IDs are bound.
    @SuppressWarnings("java:S2077")
    private Map<String, List<Row>> histories(List<Row> page) throws SQLException {
        var ext = schema.table(EXTRA);
        Map<String, List<Row>> result = new HashMap<>();
        String sql = "SELECT id,demographic_no,key_val,value,"
                + "CASE key_val WHEN 'phoneComment' THEN 'phoneComment' WHEN 'phone_preference' THEN 'phone_preference'"
                + " WHEN 'demo_cell' THEN 'demo_cell' WHEN 'hPhoneExt' THEN 'hPhoneExt' WHEN 'wPhoneExt' THEN 'wPhoneExt' END"
                + " FROM " + ext.from() + " WHERE demographic_no IN ("
                + String.join(",", Collections.nCopies(page.size(), "?")) + ")"
                + " AND key_val IN ('demo_cell','hPhoneExt','wPhoneExt','phoneComment','phone_preference')"
                + " ORDER BY " + (ext.has("date_time") ? "date_time DESC," : "") + "id DESC";
        try (var query = db.prepareStatement(sql)) {
            for (int i = 0; i < page.size(); i++) {
                query.setString(i + 1, page.get(i).id);
            }
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    var data = new HashMap<String, String>();
                    data.put("key_val", rows.getString(3));
                    data.put("value", rows.getString(4));
                    data.put("clinicalKey", rows.getString(5));
                    result.computeIfAbsent(rows.getString(2), ignored -> new ArrayList<>())
                            .add(new Row(rows.getString(1), data));
                }
            }
        }
        return result;
    }

    private void process(String name, List<PhoneField> fields, Row row, List<Row> history, boolean patients)
            throws SQLException {
        List<PhoneConversionValue> changes = new ArrayList<>();
        Map<String, PhoneConversionValue> current = new LinkedHashMap<>();
        for (PhoneField field : fields) {
            if (field.key() != null && !field.key().equals(row.get(PhoneStorageCheck.keyColumn(name)))) {
                continue;
            }
            if (field.xmlTag() != null && current.containsKey(field.column())) {
                continue;
            }
            var value = read(field, row, fields);
            if (EXTRA.equals(name)) {
                value.withoutNotes();
            }
            current.put(value.name(), value);
            changes.add(value);
        }
        Row comment = null;
        boolean preference = false;
        if (patients) {
            for (Row extra : history) {
                String key = extra.get("clinicalKey");
                if (COMMENT.equals(key) && comment == null) {
                    comment = extra;
                }
                preference |= PREFERENCE.equals(key);
            }
            for (var field : FIELDS.get(EXTRA)) {
                boolean latest = true;
                for (Row extra : history) {
                    if (!field.key().equals(extra.get("clinicalKey"))) {
                        continue;
                    }
                    if (field.key().equals(extra.get("key_val"))) {
                        var value = read(field, extra, List.of(field));
                        if (latest) {
                            current.put(field.key(), value);
                        } else {
                            value.withoutNotes();
                        }
                        changes.add(value);
                    }
                    // An unregistered spelling can still win the clinical collation's lookup.
                    latest = false;
                }
            }
            compareExtensions(current, "phone", "hPhoneExt");
            compareExtensions(current, "phone2", "wPhoneExt");
        } else if ("Contact".equals(name)) {
            compareExtensions(current, "workPhone", "workPhoneExtension");
        }
        var marked = current.values().stream().filter(v -> v.marked).toList();
        if (marked.size() > 1) {
            marked.forEach(v -> v.flag("multipleMarked"));
        }
        for (var value : changes) {
            if (!Objects.equals(value.before, value.after) && writing
                    && !update(value.field.table(), value.field.column(), value.id, value.before, value.after)) {
                value.leave("changed meanwhile");
            }
        }
        if (patients && !preference && marked.size() == 1 && marked.getFirst().marked && canJoinExtras()) {
            String slot = switch (marked.getFirst().name()) {
                case "phone" -> "home";
                case "phone2" -> "work";
                case "demo_cell" -> "cell";
                default -> throw new SQLException("Unexpected preference field");
            };
            insertExtra(row.id, PREFERENCE, slot);
        }
        notes(row, comment, changes.stream().filter(v -> v.line != null).toList());
        for (var value : changes) {
            record(value);
        }
    }

    private PhoneConversionValue read(PhoneField field, Row row, List<PhoneField> fields) {
        var value = new PhoneConversionValue(field, row.id, row.get(field.column()));
        var column = schema.table(field.table()).columns().get(field.column());
        // Source corrections use the directory code (with leading zeroes). The archive
        // always identifies the physical row by primary key.
        String sourceKey = "billingreferral".equals(field.table()) ? row.get("referral_no") : row.id;
        var correction = corrections.find(field.table(), sourceKey, value.name(), value.before);
        if (correction.isPresent()) {
            value.after = correction.get().corrected();
            value.kind = "corrected";
            value.detail.put("source", correction.get().source());
            value.detail.put("checkedOn", correction.get().checkedOn());
            value.detail.put("error", correction.get().error());
        } else if (field.xmlTag() != null || field.store() == PhoneField.Store.DELIMITED_LIST) {
            value.compound(fields.stream().filter(f -> f.xmlTag() != null).toList(), options.localAreaCode, report);
        } else {
            value.read(ConversionRegion.of(row.get("country"), row.get("address")),
                    options.localAreaCode, column.characters(), report);
        }
        if (!Objects.equals(value.after, value.before) && !column.fits(value.after)) {
            value.leave("too long for column");
        }
        return value;
    }

    private static void compareExtensions(Map<String, PhoneConversionValue> fields, String phone, String ext) {
        var main = fields.get(phone);
        var separate = fields.get(ext);
        if (main == null || separate == null || separate.after == null || separate.after.isEmpty()) {
            return;
        }
        String inline = PhoneNumber.fromStored(main.after).extension();
        if (!inline.isEmpty() && !inline.equals(separate.after)) {
            main.flag("extensionDiffers");
        }
    }

    private void notes(Row row, Row comment, List<PhoneConversionValue> values) throws SQLException {
        if (values.isEmpty()) {
            return;
        }
        var field = values.getFirst().field;
        boolean patient = EXTRA.equals(field.notesTable());
        if (!hasNotes(field) || patient && !canJoinExtras()) {
            values.forEach(PhoneConversionValue::withoutNotes);
            return;
        }
        String before = patient ? (comment == null ? null : comment.get("value")) : row.get(field.notesColumn());
        String after = PhoneNoteComposer.append(before, values.stream().map(v -> v.line).toList());
        if (Objects.equals(before, after)) {
            return;
        }
        var dest = schema.table(field.notesTable());
        if (!dest.columns().get(field.notesColumn()).fits(after)) {
            for (var value : values) {
                value.withoutNotes();
                value.detail.put("notesUnavailable", true);
            }
            return;
        }
        String key;
        if (patient && comment == null) {
            if (!dest.has("provider_no") || !dest.has("date_time")) {
                report.skip(EXTRA, COMMENT, "metadata columns missing");
                values.forEach(PhoneConversionValue::withoutNotes);
                return;
            }
            key = insertExtra(row.id, COMMENT, after);
        } else {
            key = patient ? comment.id : row.id;
            if (writing && !update(field.notesTable(), field.notesColumn(), key, before, after)) {
                values.forEach(PhoneConversionValue::withoutNotes);
                return;
            }
        }
        archive(field.notesTable(), patient ? COMMENT : field.notesColumn(), key, before, after,
                "note-added", null, Map.of("fields", values.stream().map(PhoneConversionValue::name).toList()));
    }

    // S2077: Both statements use the quoted extra table from ConversionSchema and bind every row value.
    @SuppressWarnings("java:S2077")
    private String insertExtra(String patient, String key, String text) throws SQLException {
        var ext = schema.table(EXTRA);
        if (!ext.columns().get("value").fits(text)) {
            throw new SQLException("Cannot store phone metadata");
        }
        if (!ext.has("provider_no") || !ext.has("date_time")) {
            report.skip(EXTRA, key, "metadata columns missing");
            return null;
        }
        report.added(key);
        if (!writing) {
            return null;
        }
        try (var insert = db.prepareStatement("INSERT INTO " + ext.from()
                + " (demographic_no,provider_no,key_val,value,date_time) VALUES (?, '-1', ?, ?, CURRENT_TIMESTAMP)",
                Statement.RETURN_GENERATED_KEYS)) {
            insert.setString(1, patient);
            insert.setString(2, key);
            insert.setString(3, text);
            if (insert.executeUpdate() != 1 || insert.getWarnings() != null) {
                throw new SQLException("Cannot insert phone metadata without loss");
            }
            try (var keys = insert.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("No key returned for phone metadata");
                }
                String id = keys.getString(1);
                try (var read = db.prepareStatement("SELECT demographic_no,key_val,value FROM " + ext.from()
                        + " WHERE id=? FOR UPDATE")) {
                    read.setString(1, id);
                    try (var row = read.executeQuery()) {
                        if (!row.next() || !patient.equals(row.getString(1)) || !key.equals(row.getString(2))
                                || !text.equals(row.getString(3))) {
                            throw new SQLException("Phone metadata changed during insert");
                        }
                    }
                }
                return id;
            }
        }
    }

    // S2077: ConversionSchema quotes the table, columns and automatic stamps. All keys and images are bound.
    @SuppressWarnings("java:S2077")
    private boolean update(String tableName, String name, String id, String before, String after) throws SQLException {
        var table = schema.table(tableName);
        String column = table.column(name);
        String sql = "UPDATE " + table.from() + " SET " + column + "=?" + table.holdStamps()
                + " WHERE " + table.pk() + "=? AND " + column + "<=>? AND CAST(" + column
                + " AS BINARY)<=>CAST(? AS BINARY)";
        try (var update = db.prepareStatement(sql)) {
            update.setString(1, after);
            update.setString(2, id);
            update.setString(3, before);
            update.setString(4, before);
            int changed = update.executeUpdate();
            if (changed > 1 || update.getWarnings() != null) {
                throw new SQLException("Phone column update was not lossless");
            }
            if (changed == 0) {
                return false;
            }
        }
        // A legacy BEFORE UPDATE trigger can substitute a different value without a warning.
        try (var read = db.prepareStatement("SELECT " + column + " FROM " + table.from()
                + " WHERE " + table.pk() + "=? FOR UPDATE")) {
            read.setString(1, id);
            try (var row = read.executeQuery()) {
                if (!row.next() || !Objects.equals(row.getString(1), after)) {
                    throw new SQLException("Phone column changed during update");
                }
            }
            return true;
        }
    }

    // S2077: The readback uses only quoted catalogue identifiers and a bound row key.
    @SuppressWarnings("java:S2077")
    private void record(PhoneConversionValue value) throws SQLException {
        long residual = residual(value.field, value.after);
        if ("changed meanwhile".equals(value.detail.get("reason"))) {
            Table table = schema.table(value.field.table());
            try (var query = db.prepareStatement("SELECT " + table.column(value.field.column())
                    + " FROM " + table.from() + " WHERE " + table.pk() + "=? FOR UPDATE")) {
                query.setString(1, value.id);
                try (var survivor = query.executeQuery()) {
                    residual = survivor.next() ? residual(value.field, survivor.getString(1)) : 0;
                }
            }
        }
        report.increment("notStored", residual);
        if ("unchanged".equals(value.kind) || (Objects.equals(value.before, value.after) && alreadyRecorded(value))) {
            return;
        }
        archive(value.field.table(), value.name(), value.id, value.before, value.after,
                value.kind, value.fix, value.detail);
    }

    private static long residual(PhoneField field, String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        if (field.xmlTag() != null) {
            return FIELDS.get(field.table()).stream().filter(f -> f.xmlTag() != null)
                    .filter(f -> PhoneStorageCheck.notStoredValue(PhoneStorageCheck.tagText(text, f.xmlTag()), f))
                    .count();
        }
        if (field.store() == PhoneField.Store.DELIMITED_LIST) {
            return PhoneStorageCheck.countList(text, field);
        }
        return PhoneStorageCheck.notStoredValue(text, field) ? 1 : 0;
    }

    private boolean alreadyRecorded(PhoneConversionValue value) throws SQLException {
        if (schema.table(ARCHIVE) == null || options.schema != null || value.id == null) {
            return false;
        }
        try (var query = db.prepareStatement("""
                SELECT value_after FROM phone_number_original
                WHERE table_name=? AND field_name=? AND row_key=? AND CAST(row_key AS BINARY)=CAST(? AS BINARY)
                ORDER BY id DESC LIMIT 1
                """)) {
            query.setString(1, value.field.table());
            query.setString(2, value.name());
            query.setString(3, value.id);
            query.setString(4, value.id);
            try (var rows = query.executeQuery()) {
                return rows.next() && Objects.equals(value.before, rows.getString(1));
            }
        }
    }

    private void archive(String table, String name, String id, String before, String after,
                         String kind, String fix, Map<String, Object> detail) throws SQLException {
        report.archived(table, name, kind, "".equals(after));
        if (writing) {
            PhoneOriginalWriter.insert(db, new PhoneOriginalRow(run, options.route, kind, table, name, id,
                    before, after, fix, PhoneConversionReport.json(detail)));
        }
    }

    /** Re-read the archive in bounded batches. Replaying the strict reader includes its positional
     * international trunk-prefix and same-digits checks. A completed result additionally requires
     * the specified area code and the original local digits. */
    private void verify(String kind) throws SQLException {
        try (var query = db.prepareStatement("""
                SELECT table_name,field_name,row_key,value_before,value_after FROM phone_number_original
                WHERE run_id=? AND kind=? ORDER BY id
                """)) {
            query.setLong(1, run);
            query.setString(2, kind);
            query.setFetchSize(PAGE);
            var counts = new PhoneConversionReport(options, null);
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    List<PhoneField> fields = FIELDS.get(rows.getString(1));
                    String name = rows.getString(2);
                    var field = fields.stream().filter(f -> (f.key() == null ? f.column() : f.key()).equals(name))
                            .findFirst().orElseThrow();
                    var replay = new PhoneConversionValue(field, rows.getString(3), rows.getString(4));
                    if (field.xmlTag() != null || field.store() == PhoneField.Store.DELIMITED_LIST) {
                        replay.compound(fields.stream().filter(f -> f.xmlTag() != null).toList(),
                                options.localAreaCode, counts);
                    } else {
                        replay.read(null, options.localAreaCode, -1, counts);
                    }
                    if (!kind.equals(replay.kind) || !Objects.equals(replay.after, rows.getString(5))) {
                        throw new SQLException("Phone archive verification failed");
                    }
                }
            }
        }
    }
}

/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsFormSources;
import io.github.carlos_emr.carlos.commn.dao.CdsExportDataSummaryReadDao;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTextRowDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportDateDto;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Groups the authenticated captured rows of the data-summary tables into exported records,
 * following {@link CdsExportDataSummaryRegistry} only. The plan is deterministic: the same
 * capture always yields the same records, in the same order, with the same identities, so the
 * inventory, the emitted Reports and the package ReadMe count the same records.
 *
 * @since 2026-11-13
 */
final class CdsExportDataSummaryPlanner {
    /** How a captured value was stored. */
    enum Storage {
        SQL_NULL,
        TEXT,
        BINARY
    }

    /**
     * One captured value. Text keeps its exact characters. A binary value keeps its stored size
     * and SHA-256, and its bytes only when its column's presentation needs them.
     */
    record Value(Storage storage, String text, long bytes, String sha256, byte[] content) {
        Value {
            Objects.requireNonNull(storage);
            if ((storage == Storage.TEXT) != (text != null)
                    || storage == Storage.BINARY
                            && (sha256 == null || !sha256.matches("[0-9a-f]{64}") || bytes < 0)
                    || content != null && (storage != Storage.BINARY || content.length != bytes))
                throw new IllegalArgumentException("CDS_EXPORT_DATA_SUMMARY_VALUE_INVALID");
        }

        static Value sqlNull() {
            return new Value(Storage.SQL_NULL, null, 0, null, null);
        }

        static Value text(String text) {
            return new Value(Storage.TEXT, Objects.requireNonNull(text), 0, null, null);
        }

        // Records compare arrays by identity; a value is equal by its bytes.
        @Override
        public boolean equals(Object other) {
            return other instanceof Value that
                    && storage == that.storage
                    && bytes == that.bytes
                    && Objects.equals(text, that.text)
                    && Objects.equals(sha256, that.sha256)
                    && java.util.Arrays.equals(content, that.content);
        }

        @Override
        public int hashCode() {
            return Objects.hash(storage, text, bytes, sha256, java.util.Arrays.hashCode(content));
        }

        @Override
        public String toString() {
            return "CdsExportDataSummaryPlanner.Value[protected]";
        }
    }

    /** One captured source row, its columns in name order. */
    record Row(String table, String recordKey, Map<String, Value> values) {
        Row {
            Objects.requireNonNull(table);
            Objects.requireNonNull(recordKey);
            values = Collections.unmodifiableMap(new TreeMap<>(values));
        }

        String text(String column) {
            var value = values.get(column);
            return value == null || value.storage() != Storage.TEXT ? null : value.text();
        }

        /**
         * The row as the field-assessment validator sees it: SQL NULL stays null, an empty value
         * (text or zero bytes) stays empty, and a binary value is represented by its digest.
         */
        CdsExportCapturedTextRowDto assessed() {
            var fields = new TreeMap<String, String>();
            values.forEach(
                    (column, value) ->
                            fields.put(
                                    column,
                                    switch (value.storage()) {
                                        case SQL_NULL -> null;
                                        case TEXT -> value.text();
                                        case BINARY ->
                                                value.bytes() == 0 ? "" : "sha256:" + value.sha256();
                                    }));
            return new CdsExportCapturedTextRowDto(table, recordKey, fields);
        }

        @Override
        public String toString() {
            return "CdsExportDataSummaryPlanner.Row[protected]";
        }
    }

    /**
     * One exported record: its kind, the table and identity of its root row (or of a child row
     * standing alone), every source row in it, its revision number among the form's revisions and
     * its clinical date when the source holds a valid one.
     *
     * <p>A record whose rows pass a {@link Division} is written as several parts ({@link
     * #divide}): {@code part} of {@code parts}, both 0 for a record in one piece. Every part
     * begins with the record's root row; a part after the first lists it again so that it names
     * its record, and accounts only the rows after it ({@link #accounted}).
     */
    record Group(
            CdsExportDataSummaryRegistry.Kind kind,
            String table,
            String id,
            List<Row> rows,
            int revision,
            int revisions,
            CdsExportDateDto event,
            boolean detached,
            String notice,
            int part,
            int parts) {
        Group {
            rows = List.copyOf(rows);
            if (part < 0 || parts < 0 || part > parts || (part == 0) != (parts == 0) || parts == 1)
                throw new IllegalArgumentException("CDS_EXPORT_DATA_SUMMARY_PART_INVALID");
        }

        Group(
                CdsExportDataSummaryRegistry.Kind kind,
                String table,
                String id,
                List<Row> rows,
                int revision,
                int revisions,
                CdsExportDateDto event,
                boolean detached,
                String notice) {
            this(kind, table, id, rows, revision, revisions, event, detached, notice, 0, 0);
        }

        Group(
                CdsExportDataSummaryRegistry.Kind kind,
                String table,
                String id,
                List<Row> rows,
                int revision,
                int revisions,
                CdsExportDateDto event,
                boolean detached) {
            this(kind, table, id, rows, revision, revisions, event, detached, null);
        }

        /**
         * The same record with a fixed, PHI-free notice printed under the summary's statement
         * (an eForm whose rendered form could not be produced, or which part of a record this is).
         */
        Group withNotice(String text) {
            return new Group(
                    kind, table, id, rows, revision, revisions, event, detached, text, part, parts);
        }

        /** The same record, part and notice over other copies of its rows (the stored rows). */
        Group withRows(List<Row> other) {
            return new Group(
                    kind, table, id, other, revision, revisions, event, detached, notice, part,
                    parts);
        }

        /** The root row of the record (the row itself for a detached child). */
        Row root() {
            return rows.getFirst();
        }

        /** True for the whole of a record in one piece and for the first part of a divided one. */
        boolean first() {
            return part <= 1;
        }

        /**
         * The rows this entry accounts for: all of them, or, for a part after the first, the rows
         * after the root row it repeats.
         */
        List<Row> accounted() {
            return first() ? rows : rows.subList(1, rows.size());
        }

        /** "Part n of m" of a divided record; empty for a record in one piece. */
        String partLabel() {
            return parts == 0 ? "" : "Part " + part + " of " + parts;
        }

        /** The CDS SubClass: the record kind, the form and its revision (at most 60 characters). */
        String subClass() {
            if (detached) return kind.label() + ": " + table + " record";
            if (revisions > 0) return history() + " revision " + revision + " of " + revisions;
            return kind.label();
        }

        /**
         * The document title; a revision names its number and, when stored, when it was saved, and
         * a part of a divided record its number.
         */
        String title() {
            String whole = wholeTitle();
            return parts == 0 ? whole : whole + ", part " + part + " of " + parts;
        }

        private String wholeTitle() {
            if (detached)
                return "CARLOS data summary: " + kind.label() + " (" + table + " record)";
            if (revisions > 0)
                return "CARLOS data summary: "
                        + kind.label()
                        + " "
                        + history()
                        + " ("
                        + revisionLabel().substring(0, 1).toLowerCase(java.util.Locale.ROOT)
                        + revisionLabel().substring(1)
                        + ")";
            return "CARLOS data summary: " + kind.label();
        }

        /** The table whose revisions this one is counted with: its own, or the original one that it continues. */
        private String history() {
            return rows.isEmpty() ? table : Objects.requireNonNullElse(continued(root()), table);
        }

        /**
         * "Revision n of m", followed by ", saved <stored save time>" when the revision row holds a
         * valid one, so a reader can tell the revisions of one form apart; empty for a record that
         * is not a revision.
         */
        String revisionLabel() {
            if (detached || revisions == 0) return "";
            String saved = saved();
            return "Revision " + revision + " of " + revisions + (saved == null ? "" : ", saved " + saved);
        }

        /**
         * The stored time this revision was saved, as stored (a local wall-clock value), or null:
         * {@code formEdited} of an encounter form, {@code timeStamp} of a legacy encounter,
         * {@code save_date} of an immunization schedule, {@code lastUpdateDate} of an archived
         * consultation request version and {@code recorded_at} of a revision of the form engine.
         */
        String saved() {
            if (rows.isEmpty()) return null;
            String value = rows.getFirst().text(SAVED.getOrDefault(table, CdsFormSources.reviewed().edited()));
            if (value == null
                    || !value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}(?: [0-9]{2}:[0-9]{2}:[0-9]{2})?(?:\\.[0-9]{1,6})?")
                    || value.startsWith("0000"))
                return null;
            return value.length() > 19 ? value.substring(0, 19) : value;
        }

        boolean hasImage() {
            for (var row : rows) {
                var rule = CdsExportDataSummaryRegistry.rule(row.table());
                for (var entry : rule.binaries().entrySet())
                    if ((entry.getValue() == CdsExportDataSummaryRegistry.BinaryPresentation.IMAGE
                                    || entry.getValue()
                                            == CdsExportDataSummaryRegistry.BinaryPresentation
                                                    .ENCRYPTED_SIGNATURE)
                            && row.values().get(entry.getKey()) != null
                            && row.values().get(entry.getKey()).content() != null) return true;
            }
            return false;
        }

        @Override
        public String toString() {
            return "CdsExportDataSummaryPlanner.Group[protected]";
        }
    }

    /** The save-time column of the revisioned tables that do not use {@code formEdited}. */
    private static final Map<String, String> SAVED =
            Map.of(
                    "eChart", "timeStamp",
                    "immunizations", "save_date",
                    "consultationRequestsArchive", "lastUpdateDate",
                    "native_form_revision", "recorded_at");

    /**
     * Column that names the original table whose records a row continues. A site can freeze the table
     * of an original form; every later revision is then a row of the form engine. Both are one
     * history: counted apart, the last row of the original table would be exported as the newest.
     */
    private static final Map<String, String> CONTINUES = Map.of("native_form_revision", "source_key");

    private CdsExportDataSummaryPlanner() {}

    /** The registered table that the row continues, or null. */
    private static String continued(Row row) {
        String column = CONTINUES.get(row.table());
        String original = column == null ? null : row.text(column);
        if (original == null || !CdsExportDataSummaryRegistry.tables().contains(original)) return null;
        var rule = CdsExportDataSummaryRegistry.rule(original);
        return rule.revisioned() && rule.revisionGroup() == null ? original : null;
    }

    /**
     * The columns of a table that planning reads, in name order: its identity, the columns its own
     * links and the links of its children compare, its revision group, its date and time, its save
     * time and, for an eForm, the two columns that say whether the chart lists it. A row reduced
     * to these columns plans exactly as the whole row does, which lets the whole row stay in
     * protected storage until its record is written ({@link CdsExportDataSummaryRowsReader}).
     */
    static java.util.SortedSet<String> planning(String table) {
        var rule = CdsExportDataSummaryRegistry.rule(table);
        var plan = CdsExportDataSummaryReadDao.plan(table);
        var result = new java.util.TreeSet<String>();
        if (plan.numericIdentity()) result.add(plan.keys().getFirst());
        for (var link : rule.links()) {
            result.addAll(link.childColumns());
            if (link.constantColumn() != null) result.add(link.constantColumn());
        }
        for (String other : CdsExportDataSummaryRegistry.tables())
            for (var link : CdsExportDataSummaryRegistry.rule(other).links())
                if (link.parent().equals(table)) result.addAll(link.parentColumns());
        if (rule.revisionGroup() != null) result.add(rule.revisionGroup());
        if (CONTINUES.containsKey(table)) result.add(CONTINUES.get(table));
        if (CdsExportDataSummaryRegistry.ENGINE_REVISIONS.equals(table)) {
            result.add("is_complete");
            result.add("revision_no");
        }
        if (rule.event() != null) {
            result.add(rule.event().dateColumn());
            if (rule.event().timeColumn() != null) result.add(rule.event().timeColumn());
        }
        result.add(SAVED.getOrDefault(table, CdsFormSources.reviewed().edited()));
        if (table.equals("eform_data")) {
            result.add("patient_independent");
            result.add("status");
        }
        return java.util.Collections.unmodifiableSortedSet(result);
    }

    /**
     * When a record is written as several parts. The numbers are thresholds of how a record is
     * written, never of whether: a part closes before the row that would take it past one of
     * them, and a part always holds at least one row of its own, however large that row is.
     *
     * @param tableFields fields of one table in one part
     * @param fields fields of one part in all (one field-decision receipt accounts a part)
     * @param text UTF-8 bytes of text in one part
     * @param binary bytes of embedded binary values in one part
     */
    record Division(long tableFields, long fields, long text, long binary) {
        /**
         * The numbers that once held a chart, per table or per chart. Every record of a chart
         * that was exported under them lies inside all four, so it has one part and is written
         * exactly as before.
         */
        static final Division STANDARD = new Division(400_000, 1_000_000, 64L << 20, 32L << 20);

        Division {
            if (tableFields < 1 || fields < 1 || text < 1 || binary < 1)
                throw new IllegalArgumentException("CDS_EXPORT_DATA_SUMMARY_PART_INVALID");
        }
    }

    /** What one row counts toward a part: its fields, its text bytes and its embedded bytes. */
    record Weight(long fields, long text, long binary) {
        Weight {
            if (fields < 0 || text < 0 || binary < 0)
                throw new IllegalArgumentException("CDS_EXPORT_DATA_SUMMARY_PART_INVALID");
        }
    }

    /**
     * The parts of one record, in order. A record inside the division is returned as it is. A
     * larger one is divided without splitting or reordering a row: the parts' {@link
     * Group#accounted accounted} rows, one part after the other, are the record's rows in the
     * record's order, each exactly once, and every part begins with the record's root row.
     */
    static List<Group> divide(
            Group record, java.util.function.Function<Row, Weight> weigh, Division division) {
        if (record.parts() != 0)
            throw new IllegalArgumentException("CDS_EXPORT_DATA_SUMMARY_PART_INVALID");
        var root = record.root();
        var rootWeight = weigh.apply(root);
        var parts = new ArrayList<List<Row>>();
        var current = new ArrayList<Row>();
        var tableFields = new HashMap<String, Long>();
        long fields = 0, text = 0, binary = 0;
        int own = 0;
        for (var row : record.rows()) {
            var weight = row == root ? rootWeight : weigh.apply(row);
            boolean past =
                    tableFields.getOrDefault(row.table(), 0L) + weight.fields()
                                    > division.tableFields()
                            || fields + weight.fields() > division.fields()
                            || text + weight.text() > division.text()
                            || binary + weight.binary() > division.binary();
            if (past && own > 0) {
                parts.add(current);
                current = new ArrayList<>();
                current.add(root);
                tableFields.clear();
                tableFields.put(root.table(), rootWeight.fields());
                fields = rootWeight.fields();
                text = rootWeight.text();
                binary = rootWeight.binary();
                own = 0;
            }
            current.add(row);
            tableFields.merge(row.table(), weight.fields(), Long::sum);
            fields += weight.fields();
            text += weight.text();
            binary += weight.binary();
            own++;
        }
        parts.add(current);
        if (parts.size() == 1) return List.of(record);
        var result = new ArrayList<Group>(parts.size());
        for (int index = 0; index < parts.size(); index++)
            result.add(
                    new Group(
                            record.kind(),
                            record.table(),
                            record.id(),
                            parts.get(index),
                            record.revision(),
                            record.revisions(),
                            record.event(),
                            record.detached(),
                            record.notice(),
                            index + 1,
                            parts.size()));
        return List.copyOf(result);
    }

    /**
     * Groups every row of the supplied data-summary tables.
     *
     * @param rows the captured rows of each registered table (absent tables count as empty)
     * @param zone the clinic's zone, for date-times stored as local wall-clock values
     * @return the records in a stable order: registration order of their table, then identity
     */
    static List<Group> plan(Map<String, List<Row>> rows, ZoneId zone) {
        for (String table : rows.keySet()) CdsExportDataSummaryRegistry.rule(table);
        var roots = new LinkedHashMap<String, Map<String, Builder>>();
        var detached = new ArrayList<Builder>();
        // Revisions that are numbered together, by table and value of the rule's revision group.
        var sequences = new LinkedHashMap<List<String>, List<Builder>>();
        for (String table : CdsExportDataSummaryRegistry.tables()) {
            var rule = CdsExportDataSummaryRegistry.rule(table);
            if (!rule.root()) continue;
            var byId = new LinkedHashMap<String, Builder>();
            var ordered = new ArrayList<>(rows.getOrDefault(table, List.of()));
            ordered.sort(identityOrder(table));
            for (var row : ordered) {
                String id = identity(row);
                if (byId.putIfAbsent(id, new Builder(rule, row, id, false)) != null)
                    throw new IllegalStateException("CDS_EXPORT_DATA_SUMMARY_IDENTITY_DUPLICATE");
            }
            if (rule.revisioned()) {
                // One sequence for the table, or one per value of the rule's revision group. What
                // continues an original table comes after the rows of that table, which is
                // registered before it and never written again.
                for (var builder : byId.values()) {
                    String original = continued(builder.root);
                    String group =
                            rule.revisionGroup() == null || original != null
                                    ? ""
                                    : String.valueOf(builder.root.text(rule.revisionGroup())) + '\0';
                    sequences.computeIfAbsent(List.of(original == null ? table : original, group), ignored -> new ArrayList<>())
                            .add(builder);
                }
            }
            roots.put(table, byId);
        }
        for (var sequence : sequences.values()) {
            int n = 0;
            for (var builder : sequence) {
                builder.revision = ++n;
                builder.revisions = sequence.size();
            }
        }
        // Every placed row of each table with the record it joined: a root row is its own record,
        // a child row the record it joined or its own detached record. A child registered later
        // may name any of them as its parent.
        var placed = new HashMap<String, List<Map.Entry<Row, Builder>>>();
        for (var entry : roots.entrySet()) {
            var list = new ArrayList<Map.Entry<Row, Builder>>();
            for (var builder : entry.getValue().values()) list.add(Map.entry(builder.root, builder));
            placed.put(entry.getKey(), list);
        }
        var indices = new HashMap<CdsExportDataSummaryRegistry.Link, Map<List<String>, List<Builder>>>();
        for (String table : CdsExportDataSummaryRegistry.tables()) {
            var rule = CdsExportDataSummaryRegistry.rule(table);
            if (rule.root()) continue;
            var ordered = new ArrayList<>(rows.getOrDefault(table, List.of()));
            ordered.sort(identityOrder(table));
            var here = new ArrayList<Map.Entry<Row, Builder>>();
            for (var row : ordered) {
                // Distinct records, in the order found: two parent rows of the same record are
                // one candidate, two records are an ambiguous link.
                var matches = new java.util.LinkedHashSet<Builder>();
                for (var link : rule.links()) {
                    if (link.constantColumn() != null
                            && !link.discriminator().equals(row.text(link.constantColumn()))) continue;
                    var key = values(row, link.childColumns());
                    if (key == null) continue;
                    var index =
                            indices.computeIfAbsent(
                                    link,
                                    ignored -> {
                                        var byKey = new HashMap<List<String>, List<Builder>>();
                                        for (var parent :
                                                placed.getOrDefault(link.parent(), List.of())) {
                                            var parentKey =
                                                    values(parent.getKey(), link.parentColumns());
                                            if (parentKey != null)
                                                byKey.computeIfAbsent(
                                                                parentKey,
                                                                none -> new ArrayList<>())
                                                        .add(parent.getValue());
                                        }
                                        return byKey;
                                    });
                    matches.addAll(index.getOrDefault(key, List.of()));
                }
                if (matches.size() == 1) {
                    var record = matches.iterator().next();
                    record.children.add(row);
                    here.add(Map.entry(row, record));
                } else {
                    // An orphan, another chart's parent or an ambiguous link is never guessed
                    // into a record: the row is exported as its own record.
                    var alone = new Builder(rule, row, identity(row), true);
                    detached.add(alone);
                    here.add(Map.entry(row, alone));
                }
            }
            placed.put(table, here);
        }
        var result = new ArrayList<Group>();
        for (var byId : roots.values()) for (var builder : byId.values()) result.add(builder.build(zone));
        for (var builder : detached) result.add(builder.build(zone));
        return List.copyOf(result);
    }

    /** The record identity: the integer row identity, or the capture key of a composite one. */
    static String identity(Row row) {
        var plan = CdsExportDataSummaryReadDao.plan(row.table());
        if (plan.numericIdentity()) {
            String id = row.text(plan.keys().getFirst());
            if (id == null || !id.matches("-?(0|[1-9][0-9]{0,18})"))
                throw new IllegalStateException("CDS_EXPORT_DATA_SUMMARY_IDENTITY_INVALID");
            return id;
        }
        if (!row.recordKey().matches("[0-9]{20}"))
            throw new IllegalStateException("CDS_EXPORT_DATA_SUMMARY_IDENTITY_INVALID");
        return row.recordKey();
    }

    private static Comparator<Row> identityOrder(String table) {
        var plan = CdsExportDataSummaryReadDao.plan(table);
        if (plan.numericIdentity())
            return Comparator.comparingLong(row -> Long.parseLong(identity(row)));
        return Comparator.comparing(Row::recordKey);
    }

    /** The exact captured text of the link columns, or null when one is not text. */
    private static List<String> values(Row row, List<String> columns) {
        var result = new ArrayList<String>();
        for (String column : columns) {
            String value = row.text(column);
            if (value == null) return null;
            result.add(value);
        }
        return List.copyOf(result);
    }

    /**
     * The record's clinical date at its true precision: a valid date stays a date; a local
     * date-time becomes an offset date-time in the clinic's zone, or stays a date when that local
     * time is ambiguous or skipped; a date-time stored in UTC is that instant on the clinic's clock.
     * A missing or zero date gives no date (never an invented one).
     */
    static CdsExportDateDto event(Row row, CdsExportDataSummaryRegistry.Event event, ZoneId zone) {
        if (event == null) return null;
        String date = row.text(event.dateColumn());
        if (date == null) return null;
        try {
            // A legacy lab stored its service date as text in the basic form YYYYMMDD (CML).
            if (date.matches("[0-9]{8}"))
                return new CdsExportDateDto(
                        CdsExportDateDto.Precision.DATE,
                        LocalDate.parse(date, DateTimeFormatter.BASIC_ISO_DATE).toString());
            if (date.length() == 10) {
                var day = LocalDate.parse(date);
                String time = event.timeColumn() == null ? null : row.text(event.timeColumn());
                if (time != null && time.matches("[0-9]{2}:[0-9]{2}:[0-9]{2}"))
                    return clock(day.atTime(LocalTime.parse(time)), zone);
                return new CdsExportDateDto(CdsExportDateDto.Precision.DATE, day.toString());
            }
            if (!date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}:[0-9]{2}(?:\\.[0-9]{1,6})?"))
                return null;
            var stored = LocalDateTime.parse(date.substring(0, 19).replace(' ', 'T'));
            return event.utc() ? instant(stored, zone) : clock(stored, zone);
        } catch (DateTimeException invalid) {
            return null;
        }
    }

    /** A time stored in UTC is exact, so it needs no fallback to a date; without a zone it stays UTC. */
    private static CdsExportDateDto instant(LocalDateTime stored, ZoneId zone) {
        if (stored.getYear() < 1) return null;
        var utc = stored.atOffset(ZoneOffset.UTC);
        var local = zone == null ? utc : utc.atZoneSameInstant(zone).toOffsetDateTime();
        // An XML offset has no seconds; only the local mean times of long ago would need them.
        return new CdsExportDateDto(
                CdsExportDateDto.Precision.DATE_TIME,
                DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(
                        local.getOffset().getTotalSeconds() % 60 == 0 ? local : utc));
    }

    private static CdsExportDateDto clock(LocalDateTime local, ZoneId zone) {
        if (local.getYear() < 1) return null;
        var offsets = zone == null ? List.<java.time.ZoneOffset>of() : zone.getRules().getValidOffsets(local);
        if (offsets.size() != 1 || offsets.getFirst().getTotalSeconds() % 60 != 0)
            return new CdsExportDateDto(
                    CdsExportDateDto.Precision.DATE, local.toLocalDate().toString());
        return new CdsExportDateDto(
                CdsExportDateDto.Precision.DATE_TIME,
                DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(local.atOffset(offsets.getFirst())));
    }

    private static final class Builder {
        private final CdsExportDataSummaryRegistry.Rule rule;
        private final Row root;
        private final String id;
        private final boolean detached;
        private final List<Row> children = new ArrayList<>();
        private int revision, revisions;

        private Builder(CdsExportDataSummaryRegistry.Rule rule, Row root, String id, boolean detached) {
            this.rule = rule;
            this.root = root;
            this.id = id;
            this.detached = detached;
        }

        private Group build(ZoneId zone) {
            var all = new ArrayList<Row>();
            all.add(root);
            // Children in registration order of their table, then capture order.
            var order = new HashMap<String, Integer>();
            int index = 0;
            for (String table : CdsExportDataSummaryRegistry.tables()) order.put(table, index++);
            var sorted = new ArrayList<>(children);
            sorted.sort(
                    Comparator.<Row>comparingInt(row -> order.get(row.table()))
                            .thenComparing(Row::recordKey));
            all.addAll(sorted);
            return new Group(
                    rule.kind(),
                    rule.table(),
                    id,
                    all,
                    revision,
                    revisions,
                    event(root, rule.event(), zone),
                    detached);
        }
    }
}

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

import io.github.carlos_emr.carlos.form.NativeFormArchive;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Child;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Moment;
import io.github.carlos_emr.carlos.form.engine.store.Answer.State;
import io.github.carlos_emr.carlos.form.engine.store.AnswerColumn.Cell;
import io.github.carlos_emr.carlos.form.engine.store.AnswerColumn.Unfit;
import io.github.carlos_emr.carlos.form.engine.store.LiveTable.Column;
import io.github.carlos_emr.carlos.form.engine.store.LiveTable.Kind;
import io.github.carlos_emr.carlos.form.engine.store.MappedLayout.CellAnswer;
import io.github.carlos_emr.carlos.form.engine.store.MappedLayout.ChildTable;
import io.github.carlos_emr.carlos.form.engine.store.MappedLayout.Scope;
import io.github.carlos_emr.carlos.form.engine.store.MappedRowLoader.Rows;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Item;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Reason;
import io.github.carlos_emr.carlos.util.JDBCUtil;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.xml.parsers.ParserConfigurationException;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;

/**
 * Writes a revision as new rows of mapped relations. The database copies the base row, so a column that nobody edited keeps
 * its exact bytes even when this version does not know it. Afterwards everything is read back and compared.
 */
@Component
class MappedRowPersister {
    static final int CLOCK_TOLERANCE_SECONDS = 60;
    private static final DateTimeFormatter SECOND = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT);
    private final FormPersistence persistence;
    private final MappedRowLoader loader;

    MappedRowPersister(FormPersistence persistence, MappedRowLoader loader) {
        this.persistence = persistence;
        this.loader = loader;
    }

    /** Columns that a new row needs although nothing gives them a value. The first one without an obvious value is a mismatch. */
    static void verifyDefaults(MappedLayout layout) throws StorageMismatch {
        var known = new HashSet<>(layout.technical());
        known.addAll(layout.fixed().keySet());
        layout.answers().values().forEach(answer -> known.add(answer.column().name()));
        layout.retained().stream().filter(column -> column.defaultValue() != null).forEach(column -> known.add(column.column()));
        verifyDefaults(layout.record().table(), known);
        for (ChildTable child : layout.children().values()) {
            if (child.undeclared()) continue;
            var given = new HashSet<String>(child.scope().fixed(1, 1).keySet());
            child.key().forEach(column -> given.add(column.name()));
            for (Column column : new Column[] {child.value(), child.order(), child.author(), child.edited()}) if (column != null) given.add(column.name());
            if (child.child().kind() == Child.Kind.ROWS) layout.groups().get(child.child().group()).columns().values().forEach(answer -> given.add(answer.column().name()));
            verifyDefaults(child.table(), given);
        }
    }

    private static void verifyDefaults(LiveTable table, Set<String> given) throws StorageMismatch {
        for (Column column : table.writable()) {
            if (needsValue(column) && !given.contains(column.name()) && implicit(column) == null) {
                throw new StorageMismatch(StorageMismatch.Reason.COLUMN_TYPE, "Column " + column.name() + " of " + table.name() + " needs a value that the package does not set");
            }
        }
    }

    private static boolean needsValue(Column column) {
        return !column.nullable() && !column.defaulted() && !column.type().equals("enum");
    }

    /** What the original screens stored in a NOT NULL column that they did not know. */
    private static String implicit(Column column) {
        return switch (column.kind()) {
            case TEXT, BINARY -> "";
            case INTEGER, DECIMAL, FLOAT -> "0";
            default -> null;
        };
    }

    /**
     * @param base rows of {@code revision.base()}, locked and checked, or null for a new record
     * @return the new record as read back
     */
    StoredRecord append(FormPlan plan, MappedLayout layout, Revision revision, Rows base) {
        return new Writing(plan, layout, revision, base).run();
    }

    private final class Writing {
        private final FormPlan plan;
        private final MappedLayout layout;
        private final Storage storage;
        private final Revision revision;
        private final Rows base;
        private final int patient;
        private final Map<String, Answer> before;
        private final Map<String, Answer> after;
        private final List<Item> faults = new ArrayList<>();
        /** Values of the new record row that are not copied. */
        private final Map<String, String> written = new LinkedHashMap<>();
        private final Map<String, Cell> changedCells = new LinkedHashMap<>();
        /** Child relation that gets the changed value, by link id. */
        private final Map<String, String> chosenPlaces = new LinkedHashMap<>();
        private final Map<String, List<NewRow>> groups = new LinkedHashMap<>();
        private NativeFormArchive archive;
        private LocalDateTime edited;
        private int id;

        /** One row of a repeating group. {@code copied} is null for a row that the clinician added. */
        private record NewRow(Map<String, String> copied, Map<String, String> values) { }

        Writing(FormPlan plan, MappedLayout layout, Revision revision, Rows base) {
            this.plan = plan;
            this.layout = layout;
            this.storage = layout.storage();
            this.revision = revision;
            this.base = base;
            patient = revision.demographicNo();
            before = base == null ? Map.of() : revision.base().answers().values();
            after = revision.answers().values();
        }

        StoredRecord run() {
            reserveEditTime();
            decideAnswers();
            decideRows();
            decideColumns();
            if (!faults.isEmpty()) throw new StoreRefusal(Code.NOT_STORABLE, "Answers do not fit their columns", faults);
            id = insertRecord();
            layout.children().forEach((role, child) -> {
                if (child.child().kind() == Child.Kind.ROWS) groups.getOrDefault(child.child().group(), List.of()).forEach(row -> insertRow(child, row));
                else copyCells(role, child);
            });
            changedCells.forEach(this::writeCell);
            StoredRecord stored = verified();
            if (archive != null) archive.afterCommit(document());
            return stored;
        }

        private void reserveEditTime() {
            edited = revision.recorded().truncatedTo(ChronoUnit.SECONDS);
            Moment moment = storage.record().edited();
            if (moment == null) return;
            boolean archived = storage.xmlArchive() && NativeFormArchive.enabled();
            if (!archived && !moment.oncePerSecond()) return;
            Column column = layout.column(moment.column());
            List<LocalDateTime> occupied = persistence.rows("SELECT CAST(" + column.quoted() + " AS CHAR) FROM " + layout.record().table().quoted() + " WHERE "
                    + layout.record().patient().quoted() + " = ? AND " + column.quoted() + " >= ?", List.of(patient, edited.format(SECOND)))
                    .stream().map(row -> AnswerText.moment(row.get(0, String.class))).filter(Objects::nonNull).map(moments -> moments.truncatedTo(ChronoUnit.SECONDS)).toList();
            if (archived) {
                archive = NativeFormArchive.reserve(layout.record().table().name(), patient, Timestamp.valueOf(edited),
                        occupied.stream().<Date>map(Timestamp::valueOf).toList());
                edited = archive.timestamp().toLocalDateTime();
            } else {
                // The rule of the XML copies: a revision comes after its base also when the clock was set back a little, but does not follow a wrong date.
                LocalDateTime limit = edited.plusSeconds(CLOCK_TOLERANCE_SECONDS);
                edited = occupied.stream().filter(taken -> !taken.isAfter(limit)).max(Comparator.naturalOrder()).map(taken -> taken.plusSeconds(1)).orElse(edited);
                while (occupied.contains(edited)) edited = edited.plusSeconds(1);
            }
        }

        private void decideAnswers() {
            for (String linkId : before.keySet()) if (!after.containsKey(linkId)) throw lost(linkId);
            for (String linkId : after.keySet()) {
                if (!plan.questions().containsKey(linkId) || plan.questions().get(linkId).group() != null) throw new IllegalArgumentException("No single question " + linkId);
            }
            for (String linkId : plan.questions().keySet()) {
                if (isSavedPage(linkId)) continue;
                Answer answer = after.get(linkId);
                AnswerColumn column = layout.answers().get(linkId);
                CellAnswer cell = layout.cells().get(linkId);
                if (column == null && cell == null) {
                    if (isEdited(before.get(linkId), answer) && answer.state() != State.NULL) faults.add(new Item(linkId, null, Reason.NOT_AVAILABLE));
                } else if (base == null ? !isStampedLater(linkId, answer) : isEdited(before.get(linkId), answer)) {
                    AnswerColumn target = column != null ? column : cell.columns().get(cell.places().getFirst());
                    if (base != null && target.field().immutable()) {
                        faults.add(new Item(linkId, null, Reason.NOT_AVAILABLE));
                    } else if (column != null) {
                        decide(column, answer, linkId, null).ifPresent(value -> put(written, column.column(), value));
                    } else {
                        decideCell(linkId, cell, answer);
                    }
                }
            }
        }

        /**
         * The save gives the date of the edit to every new record that has none, and the date of creation when nobody has touched
         * that question. A date of creation that the clinician has removed must not come back as a date that nobody entered.
         */
        private boolean isStampedLater(String linkId, Answer answer) {
            return isItem(storage.record().created(), linkId) && answer == null
                    || isItem(storage.record().edited(), linkId) && (answer == null || answer.state() == State.NULL || answer.state() == State.BLANK);
        }

        /** The save has written its own moment over the one of the base. */
        private boolean isStampedAgain(String linkId) {
            return Stream.of(storage.record().created(), storage.record().edited()).anyMatch(moment -> isItem(moment, linkId) && moment.perRevision());
        }

        /** The save writes the code of its own page, whatever the answers say about the last one. */
        private boolean isSavedPage(String linkId) {
            return storage.record().page() != null && linkId.equals(storage.record().page().item());
        }

        private static boolean isItem(Moment moment, String linkId) {
            return moment != null && linkId.equals(moment.item());
        }

        private Optional<Cell> decide(AnswerColumn column, Answer answer, String linkId, String rowKey) {
            try {
                return Optional.of(column.cell(answer, base == null));
            } catch (Unfit unfit) {
                faults.add(new Item(linkId, rowKey, unfit.reason, unfit.size));
                return Optional.empty();
            }
        }

        /** Fits the value into the first relation that can hold it. A value stays in the relation where it already is. */
        private void decideCell(String linkId, CellAnswer cell, Answer answer) {
            var places = new ArrayList<>(cell.places());
            places.sort(Comparator.comparing(place -> existing(place, cell).isEmpty()));
            int known = faults.size();
            for (String place : places) {
                var decided = decide(cell.columns().get(place), answer, linkId, null);
                if (decided.isEmpty()) continue;
                while (faults.size() > known) faults.removeLast();
                changedCells.put(linkId, decided.get());
                chosenPlaces.put(linkId, place);
                return;
            }
            while (faults.size() > known + 1) faults.remove(known);
        }

        private List<Map<String, String>> existing(String place, CellAnswer cell) {
            return base == null ? List.of() : base.cell(place, cell.key());
        }

        private void decideRows() {
            for (String group : revision.answers().rows().keySet()) if (!plan.groups().containsKey(group)) throw new IllegalArgumentException("No repeating group " + group);
            layout.groups().forEach((group, mapped) -> {
                ChildTable child = layout.children().get(mapped.child());
                var stored = base == null ? List.<Map<String, String>>of() : base.children().get(mapped.child());
                var keys = base == null ? List.<String>of() : MappedRowLoader.rowKeys(child, stored, base.id());
                var given = revision.answers().rows().get(group);
                if (given == null && !stored.isEmpty()) throw lost(group);
                var rows = new ArrayList<NewRow>();
                var used = new HashSet<String>();
                for (Answers.Row row : given == null ? List.<Answers.Row>of() : given) {
                    boolean added = row.key().startsWith("new-");
                    int position = keys.indexOf(row.key());
                    if (!added && position < 0 || !used.add(row.key())) throw new IllegalArgumentException("Unknown or repeated row in " + group);
                    rows.add(decideRow(mapped, row, added ? null : stored.get(position), child));
                }
                numberRows(child, stored, rows);
                groups.put(group, rows);
            });
        }

        private NewRow decideRow(MappedLayout.RowGroup mapped, Answers.Row row, Map<String, String> stored, ChildTable child) {
            var values = new LinkedHashMap<String, String>();
            mapped.columns().forEach((linkId, column) -> {
                Answer answer = row.values().get(linkId);
                Answer old = stored == null ? null : column.read(stored.get(column.column().name()));
                if (stored != null && answer == null) throw lost(linkId);
                if (stored != null && !isEdited(old, answer)) return;
                try {
                    put(values, column.column(), column.cell(answer, stored == null));
                } catch (Unfit unfit) {
                    faults.add(new Item(linkId, row.key(), unfit.reason, unfit.size));
                }
            });
            if (!values.isEmpty() || stored == null) stamp(child, values);
            return new NewRow(stored, values);
        }

        /** Position numbers change only when they no longer say the order. */
        private void numberRows(ChildTable child, List<Map<String, String>> stored, List<NewRow> rows) {
            if (child.order() == null) return;
            String column = child.order().name();
            long last = stored.isEmpty() ? 0 : Long.MIN_VALUE;
            boolean kept = true;
            boolean added = false;
            for (NewRow row : rows) {
                if (row.copied() == null) {
                    added = true;
                    continue;
                }
                String number = row.copied().get(column);
                kept &= !added && number != null && AnswerText.isDecimal(number) && Long.parseLong(number) > last;
                if (kept) last = Long.parseLong(number);
            }
            long next = kept ? (last == Long.MIN_VALUE ? 1 : last + 1) : 1;
            for (NewRow row : rows) if (!kept || row.copied() == null) row.values().put(column, Long.toString(next++));
        }

        private void decideColumns() {
            var record = storage.record();
            if (base == null) {
                layout.record().fixed(0, patient).forEach((name, value) -> written.put(name, value));
                // The default of a column that the save sets decides only what is shown. Its value follows below.
                layout.retained().stream().filter(column -> column.defaultValue() != null && layout.column(column.column()) != null && !storage.columns().containsKey(column.column()))
                        .forEach(column -> written.putIfAbsent(column.column(), column.defaultValue()));
            }
            if (record.author() != null && (base == null || record.authorPerRevision())) written.put(record.author(), author(layout.column(record.author())));
            if (record.created() != null) stampMoment(record.created(), createdAt());
            if (record.edited() != null) stampMoment(record.edited(), edited);
            String code = record.page() == null || revision.page() == null ? null : record.page().codes().get(revision.page());
            if (code != null) written.put(record.page().column(), code);
            var withheld = layout.withheld(revision.values());
            for (var column : storage.columns().values()) {
                if (base != null && !column.perRevision()) continue;
                if (!revision.values().containsKey(column.column())) {
                    // The copy of the base already has it. The value of this save could not be read.
                    if (base != null) continue;
                    throw new IllegalArgumentException("No value for column " + column.column());
                }
                put(written, layout.column(column.column()), fixed(layout.fixed().get(column.column()), withheld.contains(column.column()) ? null : revision.values().get(column.column())));
            }
            // An import marker describes that original row alone. A CARLOS revision has its own ledger entry.
            for (Column column : layout.archiveColumns()) {
                if (!column.writable()) continue;
                if (MappedLayout.IMPORTED_ARCHIVED.equalsIgnoreCase(column.name())) {
                    if (!column.nullable()) throw new StoreRefusal(Code.UNAVAILABLE, "The import archive marker must allow NULL");
                    written.put(column.name(), null);
                } else if (base == null && !column.defaulted()) {
                    written.putIfAbsent(column.name(), "0");
                }
            }
            if (base == null) addImplicit(layout.record().table(), written);
        }

        /** A new record belongs to the day on which its form was opened, also when it is saved after midnight. A column with the time has the moment of the save. */
        private LocalDateTime createdAt() {
            boolean opened = base == null && revision.openedOn() != null && hasDayOnly(layout, storage.record().created());
            return opened ? revision.openedOn().atStartOfDay() : revision.recorded();
        }

        /** A date that the clinician has entered or changed in this window stays. A question that only shows the last one gets the new one. */
        private void stampMoment(Moment moment, LocalDateTime time) {
            if (base != null && !moment.perRevision()) return;
            String linkId = moment.item();
            boolean answered = linkId != null && (base == null ? !isStampedLater(linkId, after.get(linkId)) : isEdited(before.get(linkId), after.get(linkId)));
            if (!answered) written.put(moment.column(), format(layout.column(moment.column()), moment.codec(), time));
        }

        private Cell fixed(AnswerColumn column, String value) {
            try {
                return column.copy(value);
            } catch (Unfit unfit) {
                throw new StoreRefusal(Code.UNAVAILABLE, "COLUMN_TYPE: column " + column.column().name() + " cannot hold the value that the package sets");
            }
        }

        private String author(Column column) {
            String provider = revision.providerNo();
            if (column.kind() == Kind.INTEGER && !provider.matches("-?[0-9]{1,18}")) {
                throw new StoreRefusal(Code.UNAVAILABLE, "COLUMN_TYPE: column " + column.name() + " cannot hold this provider number");
            }
            return provider;
        }

        private void stamp(ChildTable child, Map<String, String> values) {
            if (child.author() != null) values.put(child.author().name(), author(child.author()));
            if (child.edited() != null) values.put(child.edited().name(), format(child.edited(), null, edited));
        }

        private String format(Column column, String codec, LocalDateTime time) {
            return column.kind() == Kind.DATE || "date".equals(codec) ? time.toLocalDate().toString() : time.format(SECOND);
        }

        private void addImplicit(LiveTable table, Map<String, String> values) {
            for (Column column : table.writable()) if (needsValue(column)) values.putIfAbsent(column.name(), implicit(column));
        }

        private int insertRecord() {
            LiveTable table = layout.record().table();
            int key = base == null ? insertNew(table, written) : insertCopy(table, written, layout.record(), revision.base().ref().id(), null, null);
            if (key <= 0) throw altered("record row");
            return key;
        }

        private int insert(LiveTable table, String sql, List<?> parameters) {
            return table == layout.record().table() ? persistence.insertRecord(sql, parameters) : persistence.update(sql, parameters);
        }

        private int insertNew(LiveTable table, Map<String, String> values) {
            String columns = String.join(",", values.keySet().stream().map(name -> table.columns().get(name).quoted()).toList());
            return insert(table, "INSERT INTO " + table.quoted() + " (" + columns + ") VALUES (" + String.join(",", Collections.nCopies(values.size(), "?")) + ")",
                    new ArrayList<>(values.values()));
        }

        /** Copies the rows of a scope inside the database and replaces only the given columns. */
        private int insertCopy(LiveTable table, Map<String, String> values, Scope scope, int owner, Column identity, String row) {
            var columns = table.writable();
            var parameters = new ArrayList<Object>();
            var expressions = new ArrayList<String>();
            for (Column column : columns) {
                boolean replaced = values.containsKey(column.name());
                expressions.add(replaced ? "?" : column.quoted());
                if (replaced) parameters.add(values.get(column.name()));
            }
            parameters.addAll(scope.values(owner, patient));
            if (row != null) parameters.add(row);
            return insert(table, "INSERT INTO " + table.quoted() + " (" + String.join(",", columns.stream().map(Column::quoted).toList()) + ") SELECT " + String.join(",", expressions)
                    + " FROM " + table.quoted() + scope.where() + (row != null ? " AND " + identity.quoted() + " = ?" : "") + (identity != null ? " ORDER BY " + identity.quoted() : ""), parameters);
        }

        private void copyCells(String role, ChildTable child) {
            if (base != null && !base.children().get(role).isEmpty()) {
                insertCopy(child.table(), Map.of(child.scope().owner().name(), Integer.toString(id)), child.scope(), revision.base().ref().id(), child.identity(), null);
            }
        }

        private void insertRow(ChildTable child, NewRow row) {
            var values = new LinkedHashMap<>(row.values());
            if (row.copied() == null) {
                values.putAll(child.scope().fixed(id, patient));
                addImplicit(child.table(), values);
                insertNew(child.table(), values);
            } else {
                values.put(child.scope().owner().name(), Integer.toString(id));
                Column identity = child.identity() != null ? child.identity() : child.order();
                insertCopy(child.table(), values, child.scope(), revision.base().ref().id(), identity, row.copied().get(identity.name()));
            }
        }

        /** Works on the copies that this transaction has just made for the new record. */
        private void writeCell(String linkId, Cell value) {
            CellAnswer cell = layout.cells().get(linkId);
            String chosen = chosenPlaces.get(linkId);
            boolean replace = value.present() && existing(chosen, cell).size() == 1 && cell.places().stream().mapToInt(place -> existing(place, cell).size()).sum() == 1;
            for (String place : cell.places()) {
                if (existing(place, cell).isEmpty()) continue;
                ChildTable child = layout.children().get(place);
                var key = new ArrayList<Object>();
                var conditions = new StringBuilder(child.scope().where());
                for (int i = 0; i < cell.key().size(); i++) {
                    conditions.append(" AND ").append(child.key().get(i).is());
                    key.addAll(child.key().get(i).isValues(cell.key().get(i)));
                }
                var values = new LinkedHashMap<String, String>();
                if (replace) {
                    values.put(child.value().name(), value.text());
                    stamp(child, values);
                }
                var parameters = new ArrayList<Object>(values.values());
                parameters.addAll(child.scope().values(id, patient));
                parameters.addAll(key);
                persistence.update((replace ? "UPDATE " + child.table().quoted() + " SET " + String.join(",", values.keySet().stream().map(name -> child.table().columns().get(name).quoted() + " = ?").toList())
                        : "DELETE FROM " + child.table().quoted()) + conditions, parameters);
            }
            if (value.present() && !replace) {
                ChildTable child = layout.children().get(chosen);
                var values = child.scope().fixed(id, patient);
                for (int i = 0; i < cell.key().size(); i++) values.put(child.key().get(i).name(), cell.key().get(i));
                values.put(child.value().name(), value.text());
                stamp(child, values);
                addImplicit(child.table(), values);
                insertNew(child.table(), values);
            }
        }

        private StoredRecord verified() {
            Rows rows = loader.load(layout, patient, id, false).orElseThrow(() -> altered("record row"));
            LiveTable table = layout.record().table();
            for (var value : written.entrySet()) check(table.columns().get(value.getKey()), value.getValue(), rows.record());
            if (base != null) verifyCopy(table);
            layout.children().forEach((role, child) -> {
                if (child.child().kind() == Child.Kind.ROWS) verifyRows(child, groups.getOrDefault(child.child().group(), List.of()), rows.children().get(role));
                else verifyCells(role, child, rows.children().get(role));
            });
            StoredRecord stored = loader.inserted(plan, layout, rows, patient);
            // The last word has the answer itself, whatever the comparisons of rows above have missed.
            before.forEach((linkId, answer) -> {
                if (!isSavedPage(linkId) && !isStampedAgain(linkId) && !isEdited(answer, after.get(linkId)) && !answer.equals(stored.answers().values().get(linkId))) throw altered(linkId);
            });
            return stored;
        }

        /** Compares in the database, where the stored bytes are, and returns only column names. */
        private void verifyCopy(LiveTable table) {
            var copied = table.columns().values().stream().filter(column -> column.writable() && !written.containsKey(column.name())).toList();
            if (copied.isEmpty()) return;
            String differences = String.join(",", IntStream.range(0, copied.size())
                    .mapToObj(i -> "IF(" + copied.get(i).same("n", "b") + ",NULL,'" + i + "')").toList());
            String id = layout.record().owner().quoted();
            String different = persistence.scalar("SELECT CONCAT_WS(','," + differences + ") FROM " + table.quoted() + " n JOIN " + table.quoted() + " b ON b." + id + " = ? WHERE n." + id + " = ?",
                    List.of(revision.base().ref().id(), this.id), String.class);
            if (!different.isEmpty()) throw altered(String.join(", ", List.of(different.split(",")).stream().map(i -> copied.get(Integer.parseInt(i)).name()).toList()));
        }

        private void verifyCells(String role, ChildTable child, List<Map<String, String>> stored) {
            var edited = new LinkedHashMap<List<String>, String>();
            changedCells.keySet().forEach(linkId -> {
                CellAnswer cell = layout.cells().get(linkId);
                if (cell.places().contains(role)) edited.put(cell.key(), linkId);
            });
            var expected = new ArrayList<Map<String, String>>();
            if (base != null) base.children().get(role).stream().filter(row -> !edited.containsKey(child.keyOf(row))).map(row -> comparable(child, row)).forEach(expected::add);
            var seen = new LinkedHashSet<String>();
            for (var row : stored) {
                String linkId = edited.get(child.keyOf(row));
                if (linkId == null) {
                    if (!expected.remove(comparable(child, row))) throw altered(role);
                } else {
                    Cell value = changedCells.get(linkId);
                    if (!role.equals(chosenPlaces.get(linkId)) || !value.present() || !seen.add(linkId)) throw altered(linkId);
                    check(child.value(), value.text(), row);
                }
            }
            long present = edited.values().stream().filter(linkId -> role.equals(chosenPlaces.get(linkId)) && changedCells.get(linkId).present()).count();
            if (!expected.isEmpty() || seen.size() != present) throw altered(role);
        }

        private void verifyRows(ChildTable child, List<NewRow> expected, List<Map<String, String>> stored) {
            if (expected.size() != stored.size()) throw altered(child.table().name());
            for (int i = 0; i < stored.size(); i++) {
                NewRow row = expected.get(i);
                for (var value : row.values().entrySet()) check(child.table().columns().get(value.getKey()), value.getValue(), stored.get(i));
                if (row.copied() == null) continue;
                var copy = comparable(child, stored.get(i));
                var original = comparable(child, row.copied());
                row.values().keySet().forEach(name -> {
                    copy.remove(name);
                    original.remove(name);
                });
                if (!copy.equals(original)) throw altered(child.table().name());
            }
        }

        private Map<String, String> comparable(ChildTable child, Map<String, String> row) {
            var comparable = new LinkedHashMap<>(row);
            comparable.remove(child.scope().owner().name());
            child.table().columns().values().stream().filter(column -> !column.writable()).forEach(column -> comparable.remove(column.name()));
            return comparable;
        }

        private void check(Column column, String value, Map<String, String> row) {
            if (!AnswerColumn.stores(column, value, row.get(column.name()))) throw altered(column.name());
        }

        private Document document() {
            var scope = layout.record();
            var selection = scope.archive(id, patient);
            var rows = persistence.textRows(selection);
            if (rows.size() != 1) throw altered("archive row");
            var values = new LinkedHashMap<String, String>();
            for (Column column : selection.columns()) values.put(column.name(), rows.getFirst().get(values.size(), String.class));
            try {
                return JDBCUtil.formDocument(values);
            } catch (ParserConfigurationException unavailable) {
                throw new IllegalStateException(unavailable);
            }
        }
    }

    /** The column has no time, or the package leaves it out. */
    static boolean hasDayOnly(MappedLayout layout, Moment moment) {
        return layout.column(moment.column()).kind() == Kind.DATE || "date".equals(moment.codec());
    }

    static boolean isEdited(Answer before, Answer after) {
        return !(before == null ? after == null || after.state() == State.NULL : before.equals(after));
    }

    private static void put(Map<String, String> values, Column column, Cell cell) {
        if (!cell.present()) return;
        if (values.containsKey(column.name()) && !Objects.equals(values.get(column.name()), cell.text())) throw new IllegalStateException("Two values for column " + column.name());
        values.put(column.name(), cell.text());
    }

    private static IllegalArgumentException lost(String linkId) {
        return new IllegalArgumentException("The revision has no answer for " + linkId + ", which the base record has");
    }

    private static StoreRefusal altered(String where) {
        return new StoreRefusal(Code.ALTERED, "Stored content differs from the submitted revision: " + where);
    }
}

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

import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.KeptGroup;
import io.github.carlos_emr.carlos.form.engine.plan.Message;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Child;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Retained;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.SavedPage;
import io.github.carlos_emr.carlos.form.engine.store.Answer.State;
import io.github.carlos_emr.carlos.form.engine.store.AnswerColumn.Unfit;
import io.github.carlos_emr.carlos.form.engine.store.FormBackend.Excerpt;
import io.github.carlos_emr.carlos.form.engine.store.ListParser.Property;
import io.github.carlos_emr.carlos.form.engine.store.LiveTable.Column;
import io.github.carlos_emr.carlos.form.engine.store.LiveTable.Kind;
import io.github.carlos_emr.carlos.form.engine.store.MappedLayout.CellAnswer;
import io.github.carlos_emr.carlos.form.engine.store.MappedLayout.ChildTable;
import io.github.carlos_emr.carlos.form.engine.store.MappedLayout.ListColumn;
import io.github.carlos_emr.carlos.form.engine.store.MappedLayout.Scope;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/** Reads complete rows of mapped relations as exact texts and presents them as answers. */
@Component
class MappedRowLoader {
    private final FormPersistence persistence;
    private final FormLedgerDao ledger;

    MappedRowLoader(FormPersistence persistence, FormLedgerDao ledger) {
        this.persistence = persistence;
        this.ledger = ledger;
    }

    /**
     * Every column of the record row and of its child rows, by child role.
     *
     * @param cells the rows of a child with one value each, by their key. A record can have thousands of them, so nothing looks through all rows for one key
     */
    record Rows(int id, Map<String, String> record, Map<String, List<Map<String, String>>> children, Map<String, Map<List<String>, List<Map<String, String>>>> cells) {
        List<Map<String, String>> cell(String role, List<String> key) {
            return cells.get(role).getOrDefault(key, List.of());
        }
    }

    /** Use the same exact strings on live reads and captured rows, independent of database collation. */
    static Comparator<Map<String, String>> repeatedOrder(Column position, Column identity) {
        return order(position).thenComparing(order(identity)).thenComparing(row -> row.values().toString());
    }

    private static Comparator<Map<String, String>> order(LiveTable.Column column) {
        if (column == null) return (a, b) -> 0;
        Comparator<String> values = switch (column.kind()) {
            case INTEGER, DECIMAL, FLOAT -> Comparator.comparing(BigDecimal::new);
            default -> Comparator.naturalOrder();
        };
        return Comparator.comparing(row -> row.get(column.name()), Comparator.nullsFirst(values));
    }

    Optional<Rows> load(MappedLayout layout, int demographicNo, int id, boolean lock) {
        var record = select(layout.record(), id, demographicNo, List.of(), lock);
        if (record.isEmpty()) return Optional.empty();
        var children = new LinkedHashMap<String, List<Map<String, String>>>();
        var cells = new HashMap<String, Map<List<String>, List<Map<String, String>>>>();
        layout.children().forEach((role, child) -> {
            var order = new ArrayList<Column>();
            if (child.order() != null) order.add(child.order());
            if (child.identity() != null) order.add(child.identity());
            var rows = select(child.scope(), id, demographicNo, order, lock);
            if (child.child().kind() == Child.Kind.ROWS) {
                rows = rows.stream().sorted(repeatedOrder(child.order(), child.identity())).toList();
            } else if (child.identity() == null && child.order() == null) rows = rows.stream().sorted(Comparator.comparing(row -> row.values().toString())).toList();
            children.put(role, rows);
            if (child.child().kind() != Child.Kind.ROWS) cells.put(role, rows.stream().collect(Collectors.groupingBy(child::keyOf)));
        });
        return Optional.of(new Rows(id, record.getFirst(), children, cells));
    }

    private List<Map<String, String>> select(Scope scope, int owner, int demographicNo, List<Column> order, boolean lock) {
        return select(scope.recordColumns(List.copyOf(scope.table().columns().values()), owner, demographicNo, order, lock));
    }

    private List<Map<String, String>> select(MappedLayout.Selection selection) {
        var columns = selection.columns();
        return persistence.textRows(selection).stream().map(result -> {
            Map<String, String> row = new LinkedHashMap<>();
            for (int i = 0; i < columns.size(); i++) row.put(columns.get(i).name(), columns.get(i).exact(result.get(i, String.class)));
            return row;
        }).toList();
    }

    /** Answers of the record relation alone, in one query for all records of the patient. */
    Map<RecordRef, Excerpt> excerpts(MappedLayout layout, int demographicNo, Set<RecordRef> wanted, Set<String> linkIds) {
        var scope = layout.record();
        var answers = new LinkedHashMap<String, AnswerColumn>();
        linkIds.forEach(linkId -> Optional.ofNullable(layout.answers().get(linkId)).ifPresent(column -> answers.put(linkId, column)));
        var heading = Heading.of(layout);
        var names = new LinkedHashSet<>(Arrays.asList(scope.owner().name(), heading.author(), heading.created(), heading.edited()));
        answers.values().forEach(answer -> names.add(answer.column().name()));
        names.remove(null);
        var columns = names.stream().map(scope.table().columns()::get).filter(Objects::nonNull).toList();
        var chain = ledger.chain(scope.table().name(), demographicNo);
        var found = new HashMap<RecordRef, Excerpt>();
        for (var row : select(scope.patientColumns(columns, demographicNo))) {
            int id = Integer.parseInt(row.get(scope.owner().name()));
            var ref = new RecordRef(layout.source().key(), id);
            if (!wanted.contains(ref)) continue;
            var given = new LinkedHashMap<String, Answer>();
            answers.forEach((linkId, column) -> given.put(linkId, column.read(row.get(column.column().name()))));
            found.put(ref, new Excerpt(ref, row.get(heading.author()), AnswerText.moment(row.get(heading.created())), AnswerText.moment(row.get(heading.edited())),
                    chain.revisionOrigin(id), given));
        }
        return found;
    }

    /** Names of the columns that say who saved a record and when. A package can name others than the source does. */
    private record Heading(String author, String created, String edited) {
        static Heading of(MappedLayout layout) {
            var named = layout.storage().record();
            var granted = layout.source().relations().get("record");
            return new Heading(named.author() != null ? named.author() : granted.author(), named.created() != null ? named.created().column() : granted.created(),
                    named.edited() != null ? named.edited().column() : granted.edited());
        }
    }

    StoredRecord record(FormPlan plan, MappedLayout layout, Rows rows, int demographicNo, int id, boolean latest) {
        return record(plan, layout, rows, demographicNo, id, latest, false);
    }

    /** Readback before the caller has written the receipt in the same transaction. */
    StoredRecord inserted(FormPlan plan, MappedLayout layout, Rows rows, int demographicNo) {
        return record(plan, layout, rows, demographicNo, rows.id(), true, true);
    }

    private StoredRecord record(FormPlan plan, MappedLayout layout, Rows rows, int demographicNo, int id, boolean latest, boolean inserted) {
        var pin = ledger.pin(layout.record().table().name(), demographicNo, id);
        var chain = ledger.chain(layout.record().table().name(), demographicNo);
        var history = new History(pin.map(FormLedgerDao.Pin::manifest).orElse(null), chain.origin(id), chain.beginning(id), chain.revisionOrigin(id));
        return decode(plan, layout, rows, demographicNo, id, latest, history, isReadOnly(plan, layout, rows, inserted || RecordChain.OWN.equals(history.revisionOrigin())));
    }

    private record History(String manifest, String origin, StoredRecord.Beginning beginning, String revisionOrigin) { }

    /** The capture knows only the writing digest. Do not consult or infer the history of the visit. */
    static StoredRecord captured(FormPlan plan, MappedLayout layout, Rows rows, int demographicNo, String manifest) {
        var history = new History(manifest, RecordChain.UNKNOWN, null, RecordChain.UNKNOWN);
        return decode(plan, layout, rows, demographicNo, rows.id(), true, history, true);
    }

    private static StoredRecord decode(FormPlan plan, MappedLayout layout, Rows rows, int demographicNo, int id, boolean latest, History history, boolean readOnly) {
        var values = new LinkedHashMap<String, Answer>();
        for (String linkId : plan.questions().keySet()) {
            AnswerColumn column = layout.answers().get(linkId);
            CellAnswer cell = layout.cells().get(linkId);
            Answer answer = column != null ? column.read(rows.record().get(column.column().name())) : cell != null ? cell(layout, rows, cell) : null;
            if (answer != null) values.put(linkId, answer);
        }
        var groups = new LinkedHashMap<String, List<Answers.Row>>();
        layout.groups().forEach((group, mapped) -> {
            ChildTable child = layout.children().get(mapped.child());
            var children = rows.children().get(mapped.child());
            var keys = rowKeys(child, children, id);
            var list = new ArrayList<Answers.Row>();
            for (int i = 0; i < keys.size(); i++) {
                var row = children.get(i);
                var answers = new LinkedHashMap<String, Answer>();
                mapped.columns().forEach((linkId, column) -> answers.put(linkId, column.read(row.get(column.column().name()))));
                list.add(new Answers.Row(keys.get(i), answers));
            }
            groups.put(group, list);
        });
        var unreadable = new HashSet<String>();
        var beside = new HashSet<String>();
        layout.lists().forEach((role, list) -> content(list, rows).ifPresentOrElse(content -> {
            groups.put(list.child().group(), list(plan, list, content, id));
            list.child().beside().forEach((linkId, name) -> {
                Property property = content.around().get(name);
                if (property != null) values.put(linkId, answer(plan, linkId, property));
                beside.add(role + "." + name);
            });
        }, () -> {
            unreadable.addAll(list.properties().keySet());
            unreadable.addAll(list.child().beside().keySet());
        }));
        var heading = Heading.of(layout);
        String author = rows.record().get(heading.author());
        String created = rows.record().get(heading.created());
        String edited = rows.record().get(heading.edited());
        return new StoredRecord(new RecordRef(layout.source().key(), id), demographicNo, author, AnswerText.moment(created), AnswerText.moment(edited),
                history.manifest(), history.origin(), new Answers(values, groups), kept(plan, layout, rows).stream().filter(value -> value.disclosed() && !beside.contains(value.column())).map(KeptValue::shown).toList(),
                fingerprint(layout, rows), latest, readOnly || !unreadable.isEmpty(), null, history.beginning(), page(layout.storage().record().page(), rows),
                unreadable, history.revisionOrigin(), oneDigitTexts(layout, rows, values));
    }

    private static Map<String, String> oneDigitTexts(MappedLayout layout, Rows rows, Map<String, Answer> answers) {
        var found = new HashMap<String, String>();
        layout.answers().forEach((linkId, column) -> found.put(linkId, column.oneDigitText(rows.record().get(column.column().name()))));
        layout.cells().forEach((linkId, cell) -> cell.columns().forEach((place, column) -> {
            String value = layout.children().get(place).value().name();
            rows.cell(place, cell.key()).stream().map(row -> column.oneDigitText(row.get(value))).filter(Objects::nonNull).forEach(text -> found.put(linkId, text));
        }));
        // Two rows with different days are shown as stored already.
        found.entrySet().removeIf(text -> text.getValue() == null || answers.get(text.getKey()).state() != State.VALUE);
        return found;
    }

    /**
     * Earlier programs have also stored a code with blanks around it or with slashes behind it, and opened the same page for it. Every other
     * text names no page. The column keeps what it has.
     */
    private static String page(SavedPage saved, Rows rows) {
        String stored = saved == null ? null : rows.record().get(saved.column());
        if (stored == null) return null;
        String plain = stored.strip();
        int end = plain.length();
        while (end > 0 && (plain.charAt(end - 1) == '/' || Character.isWhitespace(plain.charAt(end - 1)))) end--;
        String code = plain.substring(0, end);
        return Stream.of(stored, code).flatMap(text -> saved.codes().entrySet().stream().filter(page -> page.getValue().equals(text)).map(Map.Entry::getKey)).findFirst().orElse(null);
    }

    private static boolean isReadOnly(FormPlan plan, MappedLayout layout, Rows rows, boolean engineRow) {
        var record = layout.storage().record();
        return plan.behaviour().lifecycle().readOnlyAfterSave()
                || layout.archiveColumns().stream().anyMatch(column -> MappedLayout.blocksEdit(column.name(), rows.record().get(column.name()), engineRow))
                || record.readOnlyColumn() != null && !record.editableValues().contains(rows.record().get(record.readOnlyColumn()));
    }

    private static Answer cell(MappedLayout layout, Rows rows, CellAnswer cell) {
        var found = new ArrayList<Answer>();
        var texts = new ArrayList<String>();
        for (String place : cell.places()) {
            String value = layout.children().get(place).value().name();
            AnswerColumn column = cell.columns().get(place);
            for (var row : rows.cell(place, cell.key())) {
                Answer answer = column.read(row.get(value));
                String asStored = column.oneDigitText(row.get(value));
                found.add(answer);
                texts.add(asStored != null ? asStored : answer.text() == null ? "" : answer.text());
            }
        }
        if (found.isEmpty()) return null;
        if (found.stream().distinct().count() == 1) return found.getFirst();
        // Two rows disagree about one answer. Both are shown and kept until the question is edited.
        return new Answer(State.UNREPRESENTED, String.join(" | ", texts));
    }

    /** The rows that a column of the record holds as text. A property that was not stored has no answer. */
    private static List<Answers.Row> list(FormPlan plan, ListColumn list, ListParser.Content content, int id) {
        var found = new ArrayList<Answers.Row>();
        var keys = positions(content.rows().size(), id);
        for (int i = 0; i < keys.size(); i++) {
            var row = content.rows().get(i);
            var answers = new LinkedHashMap<String, Answer>();
            list.properties().forEach((linkId, name) -> {
                Property property = row.get(name);
                if (property != null) answers.put(linkId, answer(plan, linkId, property));
            });
            found.add(new Answers.Row(keys.get(i), answers));
        }
        return found;
    }

    private static Answer answer(FormPlan plan, String linkId, Property property) {
        return property.structure() ? new Answer(State.UNREPRESENTED, property.text()) : AnswerText.of(plan.questions().get(linkId), property.text());
    }

    /** Empty when the text cannot be read as a whole. */
    private static Optional<ListParser.Content> content(ListColumn list, Rows rows) {
        String stored = rows.record().get(list.column().name());
        return stored == null || list.column().kind() != Kind.BINARY ? ListParser.read(stored, list.child().at()) : ListParser.read(HexFormat.of().parseHex(stored), list.child().at());
    }

    /**
     * Keys that name a row of this revision only. Every revision has new child rows, so a key of an earlier revision must be
     * unknown here instead of naming another row. A key never holds clinical text.
     *
     * @param id identifier of the record
     */
    static List<String> rowKeys(ChildTable child, List<Map<String, String>> rows, int id) {
        if (child.identity() != null && child.identity().kind() == Kind.INTEGER) {
            var keys = rows.stream().map(row -> row.get(child.identity().name())).toList();
            if (keys.stream().allMatch(Objects::nonNull) && Set.copyOf(keys).size() == rows.size()) return keys;
        }
        return positions(rows.size(), id);
    }

    private static List<String> positions(int rows, int id) {
        return IntStream.rangeClosed(1, rows).mapToObj(position -> id + "." + position).toList();
    }

    /** Every stored value of the rows that is not an answer. Identifiers, patient and fixed columns of child rows follow from the record. */
    static List<KeptValue> kept(FormPlan plan, MappedLayout layout, Rows rows) {
        var kept = new ArrayList<KeptValue>();
        var declared = new LinkedHashMap<String, Retained>();
        layout.retained().forEach(column -> declared.put(column.column(), column));
        var left = new HashSet<Column>(layout.answers().values().stream().map(AnswerColumn::column).toList());
        left.addAll(List.of(layout.record().owner(), layout.record().patient()));
        layout.lists().forEach((role, list) -> {
            left.add(list.column());
            content(list, rows).ifPresentOrElse(content -> keptProperties(role, list, content, rows.id(), kept), () -> kept.add(damaged(plan, list, rows)));
        });
        for (Column column : layout.record().table().columns().values()) {
            if (left.contains(column)) continue;
            Retained known = declared.get(column.name());
            String stored = rows.record().get(column.name());
            boolean disclosed = !layout.technical().contains(column.name()) && isRecorded(stored)
                    && (known == null || known.defaultValue() == null || !isUsual(column, layout.fixed().get(column.name()), known.defaultValue(), stored));
            kept.add(new KeptValue(column.name(), known == null ? null : wording(plan, known.label()), stored, column.kind() == Kind.BINARY, isNoDate(column, stored), disclosed,
                    known == null ? KeptGroup.ANSWERS : known.group(), null, null));
        }
        layout.children().forEach((role, child) -> {
            if (child.child().kind() == Child.Kind.ROWS) keptRows(layout, role, child, rows.children().get(role), rows.id(), kept);
            else keptCells(layout, role, child, rows, kept);
        });
        return kept;
    }

    private static void keptCells(MappedLayout layout, String role, ChildTable child, Rows all, List<KeptValue> kept) {
        var rows = all.children().get(role);
        var silent = Arrays.asList(child.order(), child.author(), child.edited());
        var claimed = new HashSet<List<String>>();
        for (CellAnswer cell : layout.cells().values()) if (cell.places().contains(role)) claimed.add(cell.key());
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            var key = child.keyOf(row);
            String place = role + (child.undeclared() ? List.of(i + 1) : key);
            boolean isAnswer = claimed.contains(key);
            for (Column column : child.table().columns().values()) {
                String stored = row.get(column.name());
                boolean isValue = column.equals(child.value());
                if (isStructure(child, column) || child.key().contains(column)) continue;
                // An answer that is stored twice shows both texts as one. Each of them is kept as well.
                if (isValue && isAnswer && all.cell(role, key).size() == 1) continue;
                kept.add(new KeptValue(place + (isValue ? "" : "." + column.name()), null, stored, column.kind() == Kind.BINARY, isNoDate(column, stored),
                        !(isValue && isAnswer) && !silent.contains(column) && isRecorded(stored), KeptGroup.ANSWERS, null, null));
            }
        }
    }

    private static void keptRows(MappedLayout layout, String role, ChildTable child, List<Map<String, String>> rows, int id, List<KeptValue> kept) {
        String group = child.child().group();
        var answers = layout.groups().get(group).columns().values().stream().map(AnswerColumn::column).toList();
        var silent = Arrays.asList(child.order(), child.author(), child.edited());
        var keys = rowKeys(child, rows, id);
        for (int i = 0; i < rows.size(); i++) {
            for (Column column : child.table().columns().values()) {
                String stored = rows.get(i).get(column.name());
                if (isStructure(child, column) || answers.contains(column)) continue;
                kept.add(new KeptValue(role + "[" + keys.get(i) + "]." + column.name(), null, stored, column.kind() == Kind.BINARY, isNoDate(column, stored),
                        !silent.contains(column) && isRecorded(stored), KeptGroup.ANSWERS, group, keys.get(i)));
            }
        }
    }

    private static void keptProperties(String role, ListColumn list, ListParser.Content content, int id, List<KeptValue> kept) {
        content.around().forEach((name, value) -> kept.add(property(role + "." + name, value, null, null)));
        var keys = positions(content.rows().size(), id);
        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(i);
            content.rows().get(i).forEach((name, value) -> {
                if (!list.properties().containsValue(name)) kept.add(property(role + "[" + key + "]." + name, value, list.child().group(), key));
            });
        }
    }

    private static KeptValue property(String place, Property value, String group, String row) {
        return new KeptValue(place, null, value.text(), false, false, isRecorded(value.text()), KeptGroup.ANSWERS, group, row);
    }

    /** The whole text under the title of its group. */
    private static KeptValue damaged(FormPlan plan, ListColumn list, Rows rows) {
        String stored = rows.record().get(list.column().name());
        String text = list.column().kind() == Kind.BINARY ? ListParser.printable(HexFormat.of().parseHex(stored)) : stored;
        return new KeptValue(list.column().name(), plan.groups().get(list.child().group()).text(), text, false, false, true, KeptGroup.ANSWERS, null, null);
    }

    private static boolean isStructure(ChildTable child, Column column) {
        return column.equals(child.scope().owner()) || column.equals(child.scope().patient()) || column.equals(child.identity()) || child.scope().match().containsKey(column);
    }

    /** A zero and a zero date are shown: only a package can say, with the default of a retained column, that they mean "nothing recorded". */
    private static boolean isRecorded(String stored) {
        return stored != null && !stored.isEmpty();
    }

    /** Whether {@code stored} is the value that says nothing, in the spelling of the column or of a save that sets it. */
    private static boolean isUsual(Column column, AnswerColumn set, String usual, String stored) {
        if (stored.equals(usual) || AnswerColumn.stores(column, usual, stored)) return true;
        try {
            return set != null && AnswerColumn.stores(column, set.copy(usual).text(), stored);
        } catch (Unfit otherKind) {
            return false;
        }
    }

    /** Such a value can be what is left of a date that somebody typed and that the database could not store. */
    private static boolean isNoDate(Column column, String stored) {
        if (stored == null || column.kind() != Kind.DATE && column.kind() != Kind.DATETIME) return false;
        try {
            LocalDate.parse(stored.substring(0, Math.min(10, stored.length())));
            return false;
        } catch (DateTimeParseException impossible) {
            return true;
        }
    }

    private static String wording(FormPlan plan, Message label) {
        if (label == null) return null;
        return label.literal() != null ? label.literal() : label.key() == null ? null : plan.locales().getOrDefault(plan.language(), Map.of()).get(label.key());
    }

    private static String fingerprint(MappedLayout layout, Rows rows) {
        var texts = new ArrayList<String>(List.of(layout.record().table().name()));
        add(texts, rows.record());
        rows.children().forEach((role, children) -> {
            texts.add(role);
            texts.add(Integer.toString(children.size()));
            children.forEach(row -> add(texts, row));
        });
        return Fingerprint.of(texts);
    }

    private static void add(List<String> texts, Map<String, String> row) {
        row.forEach((name, text) -> {
            texts.add(name);
            texts.add(text);
        });
    }
}

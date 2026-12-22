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

import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.KeptGroup;
import io.github.carlos_emr.carlos.form.engine.plan.Message;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Child;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Retained;
import io.github.carlos_emr.carlos.form.engine.store.Answer.State;
import io.github.carlos_emr.carlos.form.engine.store.FormBackend.Excerpt;
import io.github.carlos_emr.carlos.form.engine.store.LiveTable.Column;
import io.github.carlos_emr.carlos.form.engine.store.LiveTable.Kind;
import io.github.carlos_emr.carlos.form.engine.store.MappedLayout.CellAnswer;
import io.github.carlos_emr.carlos.form.engine.store.MappedLayout.ChildTable;
import io.github.carlos_emr.carlos.form.engine.store.MappedLayout.Scope;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import org.springframework.stereotype.Component;

/** Reads complete rows of mapped relations as exact texts and presents them as answers. */
@Component
class MappedRowLoader {
    private static final String UNKNOWN = "unknown";
    private final StoreJdbc jdbc;
    private final FormLedgerDao ledger;

    MappedRowLoader(StoreJdbc jdbc, FormLedgerDao ledger) {
        this.jdbc = jdbc;
        this.ledger = ledger;
    }

    /** Every column of the record row and of its child rows, by child role. */
    record Rows(int id, Map<String, String> record, Map<String, List<Map<String, String>>> children) { }

    Optional<Rows> load(MappedLayout layout, int demographicNo, int id, boolean lock) {
        var record = select(layout.record(), id, demographicNo, List.of(), lock);
        if (record.isEmpty()) return Optional.empty();
        var children = new LinkedHashMap<String, List<Map<String, String>>>();
        layout.children().forEach((role, child) -> {
            var order = new ArrayList<Column>();
            if (child.order() != null) order.add(child.order());
            if (child.identity() != null) order.add(child.identity());
            var rows = select(child.scope(), id, demographicNo, order, lock);
            if (child.identity() == null && child.order() == null) rows = rows.stream().sorted(Comparator.comparing(row -> row.values().toString())).toList();
            children.put(role, rows);
        });
        return Optional.of(new Rows(id, record.getFirst(), children));
    }

    private List<Map<String, String>> select(Scope scope, int owner, int demographicNo, List<Column> order, boolean lock) {
        return select(scope.table(), List.copyOf(scope.table().columns().values()),
                scope.where() + (order.isEmpty() ? "" : " ORDER BY " + String.join(",", order.stream().map(Column::quoted).toList())) + (lock ? " FOR UPDATE" : ""),
                scope.values(owner, demographicNo));
    }

    private List<Map<String, String>> select(LiveTable table, List<Column> columns, String condition, List<Object> values) {
        String sql = "SELECT " + String.join(",", columns.stream().map(Column::text).toList()) + " FROM " + table.quoted() + condition;
        return jdbc.sql(sql).params(values).query((result, index) -> {
            Map<String, String> row = new LinkedHashMap<>();
            for (int i = 0; i < columns.size(); i++) row.put(columns.get(i).name(), columns.get(i).exact(result.getString(i + 1)));
            return row;
        }).list();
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
        var values = new ArrayList<Object>(List.of(demographicNo));
        values.addAll(scope.matched());
        var origins = new HashMap<Integer, String>();
        ledger.pins(List.of(scope.table().name()), demographicNo).values().forEach(pins -> pins.forEach(pin -> origins.put(pin.record(), pin.origin())));
        var found = new HashMap<RecordRef, Excerpt>();
        for (var row : select(scope.table(), names.stream().map(scope.table().columns()::get).filter(Objects::nonNull).toList(), scope.where(scope.patient()), values)) {
            int id = Integer.parseInt(row.get(scope.owner().name()));
            var ref = new RecordRef(layout.source().key(), id);
            if (!wanted.contains(ref)) continue;
            var given = new LinkedHashMap<String, Answer>();
            answers.forEach((linkId, column) -> given.put(linkId, column.read(row.get(column.column().name()))));
            found.put(ref, new Excerpt(ref, row.get(heading.author()), AnswerText.moment(row.get(heading.created())), AnswerText.moment(row.get(heading.edited())),
                    origins.getOrDefault(id, UNKNOWN), given));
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
        var heading = Heading.of(layout);
        String author = rows.record().get(heading.author());
        String created = rows.record().get(heading.created());
        String edited = rows.record().get(heading.edited());
        var pin = ledger.pin(layout.record().table().name(), demographicNo, id);
        String origin = pin.map(FormLedgerDao.Pin::origin).orElse(UNKNOWN);
        return new StoredRecord(new RecordRef(layout.source().key(), id), demographicNo, author, AnswerText.moment(created), AnswerText.moment(edited),
                pin.map(FormLedgerDao.Pin::manifest).orElse(null), origin, new Answers(values, groups), kept(plan, layout, rows).stream().filter(KeptValue::disclosed).map(KeptValue::shown).toList(),
                fingerprint(layout, rows), latest, isReadOnly(plan, layout, rows), null, ledger.chain(layout.record().table().name(), demographicNo).beginning(id));
    }

    private static boolean isReadOnly(FormPlan plan, MappedLayout layout, Rows rows) {
        var record = layout.storage().record();
        return plan.behaviour().lifecycle().readOnlyAfterSave()
                || record.readOnlyColumn() != null && !record.editableValues().contains(rows.record().get(record.readOnlyColumn()));
    }

    private static Answer cell(MappedLayout layout, Rows rows, CellAnswer cell) {
        var found = new ArrayList<Answer>();
        for (String place : cell.places()) {
            ChildTable child = layout.children().get(place);
            for (var row : rows.children().get(place)) {
                if (child.keyOf(row).equals(cell.key())) found.add(cell.columns().get(place).read(row.get(child.value().name())));
            }
        }
        if (found.isEmpty()) return null;
        if (found.stream().distinct().count() == 1) return found.getFirst();
        // Two rows disagree about one answer. Both are shown and kept until the question is edited.
        return new Answer(State.UNREPRESENTED, String.join(" | ", found.stream().map(answer -> answer.text() == null ? "" : answer.text()).toList()));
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
        return IntStream.rangeClosed(1, rows.size()).mapToObj(position -> id + "." + position).toList();
    }

    /** Every stored value of the rows that is not an answer. Identifiers, patient and fixed columns of child rows follow from the record. */
    static List<KeptValue> kept(FormPlan plan, MappedLayout layout, Rows rows) {
        var kept = new ArrayList<KeptValue>();
        var declared = new LinkedHashMap<String, Retained>();
        layout.retained().forEach(column -> declared.put(column.column(), column));
        var left = new HashSet<Column>(layout.answers().values().stream().map(AnswerColumn::column).toList());
        left.addAll(List.of(layout.record().owner(), layout.record().patient()));
        for (Column column : layout.record().table().columns().values()) {
            if (left.contains(column)) continue;
            Retained known = declared.get(column.name());
            String stored = rows.record().get(column.name());
            boolean disclosed = !layout.technical().contains(column.name()) && isRecorded(stored)
                    && (known == null || !stored.equals(known.defaultValue()));
            kept.add(new KeptValue(column.name(), known == null ? null : wording(plan, known.label()), stored, column.kind() == Kind.BINARY, isNoDate(column, stored), disclosed,
                    known == null ? KeptGroup.ANSWERS : known.group(), null, null));
        }
        layout.children().forEach((role, child) -> {
            var children = rows.children().get(role);
            if (child.child().kind() == Child.Kind.ROWS) keptRows(layout, role, child, children, rows.id(), kept);
            else keptCells(layout, role, child, children, kept);
        });
        return kept;
    }

    private static void keptCells(MappedLayout layout, String role, ChildTable child, List<Map<String, String>> rows, List<KeptValue> kept) {
        var silent = Arrays.asList(child.order(), child.author(), child.edited());
        var claimed = new HashSet<List<String>>();
        for (CellAnswer cell : layout.cells().values()) if (cell.places().contains(role)) claimed.add(cell.key());
        for (var row : rows) {
            var key = child.keyOf(row);
            boolean isAnswer = claimed.contains(key);
            for (Column column : child.table().columns().values()) {
                String stored = row.get(column.name());
                boolean isValue = column.equals(child.value());
                if (isStructure(child, column) || child.key().contains(column)) continue;
                // An answer that is stored twice shows both texts as one. Each of them is kept as well.
                if (isValue && isAnswer && rows.stream().filter(other -> child.keyOf(other).equals(key)).count() == 1) continue;
                kept.add(new KeptValue(role + key + (isValue ? "" : "." + column.name()), null, stored, column.kind() == Kind.BINARY, isNoDate(column, stored),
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

    private static boolean isStructure(ChildTable child, Column column) {
        return column.equals(child.scope().owner()) || column.equals(child.scope().patient()) || column.equals(child.identity()) || child.scope().match().containsKey(column);
    }

    /** A zero and a zero date are shown: only a package can say, with the default of a retained column, that they mean "nothing recorded". */
    private static boolean isRecorded(String stored) {
        return stored != null && !stored.isEmpty();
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
        var digest = new Fingerprint().add(layout.record().table().name()).add(rows.record());
        rows.children().forEach((role, children) -> {
            digest.add(role).add(Integer.toString(children.size()));
            children.forEach(digest::add);
        });
        return digest.hex();
    }
}

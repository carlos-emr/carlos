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
import io.github.carlos_emr.carlos.form.engine.plan.Message;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Child;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Retained;
import io.github.carlos_emr.carlos.form.engine.store.Answer.State;
import io.github.carlos_emr.carlos.form.engine.store.LiveTable.Column;
import io.github.carlos_emr.carlos.form.engine.store.LiveTable.Kind;
import io.github.carlos_emr.carlos.form.engine.store.MappedLayout.CellAnswer;
import io.github.carlos_emr.carlos.form.engine.store.MappedLayout.ChildTable;
import io.github.carlos_emr.carlos.form.engine.store.MappedLayout.Scope;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord.Undisplayed;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import org.springframework.stereotype.Component;

/** Reads complete rows of mapped relations as exact texts and presents them as answers. */
@Component
class MappedRowLoader {
    private final StoreJdbc jdbc;
    private final FormLedgerDao ledger;

    MappedRowLoader(StoreJdbc jdbc, FormLedgerDao ledger) {
        this.jdbc = jdbc;
        this.ledger = ledger;
    }

    /** Every column of the record row and of its child rows, by child role. */
    record Rows(Map<String, String> record, Map<String, List<Map<String, String>>> children) { }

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
        return Optional.of(new Rows(record.getFirst(), children));
    }

    private List<Map<String, String>> select(Scope scope, int owner, int demographicNo, List<Column> order, boolean lock) {
        var names = List.copyOf(scope.table().columns().keySet());
        String sql = "SELECT " + scope.table().selectList() + " FROM " + scope.table().quoted() + scope.where()
                + (order.isEmpty() ? "" : " ORDER BY " + String.join(",", order.stream().map(Column::quoted).toList())) + (lock ? " FOR UPDATE" : "");
        return jdbc.sql(sql).params(scope.values(owner, demographicNo)).query((result, index) -> {
            Map<String, String> row = new LinkedHashMap<>();
            for (int i = 0; i < names.size(); i++) row.put(names.get(i), result.getString(i + 1));
            return row;
        }).list();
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
            var keys = rowKeys(child, children);
            var list = new ArrayList<Answers.Row>();
            for (int i = 0; i < keys.size(); i++) {
                var row = children.get(i);
                var answers = new LinkedHashMap<String, Answer>();
                mapped.columns().forEach((linkId, column) -> answers.put(linkId, column.read(row.get(column.column().name()))));
                list.add(new Answers.Row(keys.get(i), answers));
            }
            groups.put(group, list);
        });
        var storage = layout.storage();
        var granted = layout.source().relations().get("record");
        String author = rows.record().get(storage.record().author() != null ? storage.record().author() : granted.author());
        String created = rows.record().get(storage.record().created() != null ? storage.record().created().column() : granted.created());
        String edited = rows.record().get(storage.record().edited() != null ? storage.record().edited().column() : granted.edited());
        var pin = ledger.pin(layout.record().table().name(), demographicNo, id);
        String origin = pin.map(FormLedgerDao.Pin::origin).orElse("unknown");
        return new StoredRecord(new RecordRef(layout.source().key(), id), demographicNo, author, AnswerText.moment(created), AnswerText.moment(edited),
                pin.map(FormLedgerDao.Pin::manifest).orElse(null), origin, new Answers(values, groups), undisplayed(plan, layout, rows),
                fingerprint(layout, rows), latest, isReadOnly(plan, layout, rows), null);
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

    /** Position numbers where the relation has them, otherwise row identifiers. A key never holds clinical text. */
    static List<String> rowKeys(ChildTable child, List<Map<String, String>> rows) {
        for (Column column : new Column[] {child.order(), child.identity()}) {
            if (column == null || column.kind() != Kind.INTEGER) continue;
            var keys = rows.stream().map(row -> row.get(column.name())).toList();
            if (keys.stream().allMatch(key -> key != null) && Set.copyOf(keys).size() == rows.size()) return keys;
        }
        return IntStream.rangeClosed(1, rows.size()).mapToObj(Integer::toString).toList();
    }

    private static List<Undisplayed> undisplayed(FormPlan plan, MappedLayout layout, Rows rows) {
        var found = new ArrayList<Undisplayed>();
        var retained = new LinkedHashMap<String, Retained>();
        layout.retained().forEach(column -> retained.put(column.column(), column));
        var shown = new HashSet<>(layout.technical());
        layout.answers().values().forEach(answer -> shown.add(answer.column().name()));
        for (Column column : layout.record().table().columns().values()) {
            Retained known = retained.get(column.name());
            String stored = rows.record().get(column.name());
            if (shown.contains(column.name()) || known != null && !known.disclose()) continue;
            if (isRecorded(column, stored) && !(known != null && stored.equals(known.defaultValue()))) {
                found.add(new Undisplayed(column.name(), known == null ? null : wording(plan, known.label()), readable(column, stored)));
            }
        }
        layout.children().forEach((role, child) -> {
            var children = rows.children().get(role);
            if (child.child().kind() == Child.Kind.ROWS) undisplayedRows(layout, role, child, children, found);
            else undisplayedCells(layout, role, child, children, found);
        });
        return found;
    }

    private static void undisplayedCells(MappedLayout layout, String role, ChildTable child, List<Map<String, String>> rows, List<Undisplayed> found) {
        var claimed = new HashSet<List<String>>();
        for (CellAnswer cell : layout.cells().values()) if (cell.places().contains(role)) claimed.add(cell.key());
        for (var row : rows) {
            var key = child.keyOf(row);
            String stored = row.get(child.value().name());
            if (!claimed.contains(key) && isRecorded(child.value(), stored)) found.add(new Undisplayed(role + key, null, readable(child.value(), stored)));
        }
    }

    private static void undisplayedRows(MappedLayout layout, String role, ChildTable child, List<Map<String, String>> rows, List<Undisplayed> found) {
        var shown = new HashSet<Column>(child.scope().match().keySet());
        for (Column column : new Column[] {child.scope().owner(), child.scope().patient(), child.identity(), child.order(), child.author(), child.edited()}) shown.add(column);
        layout.groups().get(child.child().group()).columns().values().forEach(answer -> shown.add(answer.column()));
        var keys = rowKeys(child, rows);
        for (int i = 0; i < rows.size(); i++) {
            for (Column column : child.table().columns().values()) {
                String stored = rows.get(i).get(column.name());
                if (!shown.contains(column) && isRecorded(column, stored)) found.add(new Undisplayed(role + "[" + keys.get(i) + "]." + column.name(), null, readable(column, stored)));
            }
        }
    }

    /** An unchecked box and a zero date say that nothing was recorded. */
    private static boolean isRecorded(Column column, String stored) {
        if (stored == null || stored.isEmpty()) return false;
        return switch (column.kind()) {
            case INTEGER -> !(column.type().equals("tinyint") && stored.equals("0"));
            case DATE, DATETIME -> !stored.startsWith("0000-00-00");
            default -> true;
        };
    }

    private static String readable(Column column, String stored) {
        return column.kind() == Kind.BINARY ? "[" + stored.length() / 2 + " bytes]" : stored;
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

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
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Child;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Codec;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Field;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.FixedColumn;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Moment;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.SavedPage;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource.Relation;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource.Write;
import io.github.carlos_emr.carlos.form.engine.store.LiveTable.Column;
import io.github.carlos_emr.carlos.form.engine.store.LiveTable.Kind;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch.Reason;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.StringJoiner;
import java.util.stream.Collectors;

/**
 * The storage mapping of one package, resolved against the site inventory and the live relations. A package can only name
 * columns of relations that the site granted to its source key.
 *
 * @param answers questions with a column of the record, by link id
 * @param cells questions with a child row of their own, by link id
 * @param groups repeating groups by link id
 * @param lists repeating groups that the record holds in a column of its own, by role
 * @param fixed columns that the server sets, by column name
 * @param unavailable questions whose relation or column does not exist in this source, so that an answer can neither be shown nor stored
 * @param lost relations that the site has granted and that do not exist any more. Their answers are missing, not empty
 * @param unstored questions that the package does not map at all
 * @param technical columns that place the record, or say who saved it, when and on which page. The record shows that in another way.
 *                  Among them is the number that the record had in OSCAR 19, which the import can keep beside its own
 */
record MappedLayout(HistorySource source, Storage storage, Scope record, Map<String, AnswerColumn> answers, Map<String, CellAnswer> cells,
                    Map<String, RowGroup> groups, Map<String, ListColumn> lists, Map<String, ChildTable> children, Map<String, AnswerColumn> fixed, Set<String> unavailable, Set<String> lost, Set<String> unstored,
                    Set<String> technical) {

    private static final String IMPORTED_NUMBER = "import_archived_";
    static final String ARCHIVED = "archived";
    static final String IMPORTED_ARCHIVED = IMPORTED_NUMBER + ARCHIVED;

    /** The direct OSCAR marker and the importer's preserved copy are independent of a package's own restrictions. */
    static boolean archiveMarker(String name) {
        return ARCHIVED.equalsIgnoreCase(name) || IMPORTED_ARCHIVED.equalsIgnoreCase(name);
    }

    List<Column> archiveColumns() {
        return record.table().columns().values().stream().filter(column -> archiveMarker(column.name())).toList();
    }

    /** Only a row this engine wrote can have no imported status in a table that preserves one. */
    static boolean blocksEdit(String name, String value, boolean engineRow) {
        if ("0".equals(value)) return false;
        if (ARCHIVED.equalsIgnoreCase(name)) return true;
        return IMPORTED_ARCHIVED.equalsIgnoreCase(name) && !(value == null && engineRow);
    }

    /** Projection and matching values built together from the live relation. */
    record Selection(List<Column> columns, String statement, List<Object> values) { }

    /** Rows of one relation that belong to one owner and patient. {@code owner} is the identifier for the record itself. */
    record Scope(LiveTable table, Column owner, Column patient, Map<Column, String> match) {
        String where() {
            return where(owner);
        }

        /** Condition for the rows that have one value in this column, usually the owner or the patient. */
        String where(Column of) {
            var conditions = new ArrayList<String>(List.of(of.quoted() + " = ?"));
            if (patient != null && of != patient) conditions.add(patient.quoted() + " = ?");
            for (Column column : match.keySet()) conditions.add(column.is());
            return " WHERE " + String.join(" AND ", conditions);
        }

        List<Object> values(int ownerId, int demographicNo) {
            var values = new ArrayList<Object>(List.of(ownerId));
            if (patient != null) values.add(demographicNo);
            values.addAll(matched());
            return values;
        }

        Selection recordColumns(List<Column> columns, int ownerId, int demographicNo, List<Column> order, boolean lock) {
            String sort = order.isEmpty() ? "" : " ORDER BY " + String.join(",", order.stream().map(Column::quoted).toList());
            return new Selection(columns, projection(columns, false) + where() + sort + (lock ? " FOR UPDATE" : ""), values(ownerId, demographicNo));
        }

        Selection patientColumns(List<Column> columns, int demographicNo) {
            var parameters = new ArrayList<Object>(List.of(demographicNo));
            parameters.addAll(matched());
            return new Selection(columns, projection(columns, false) + where(patient), parameters);
        }

        /** XML copies use the database's original string conversion, including for binary and date columns. */
        Selection archive(int ownerId, int demographicNo) {
            var columns = List.copyOf(table.columns().values());
            return new Selection(columns, projection(columns, true) + where(), values(ownerId, demographicNo));
        }

        private String projection(List<Column> columns, boolean archive) {
            var fields = new StringJoiner(",");
            for (int i = 0; i < columns.size(); i++) {
                Column column = columns.get(i);
                fields.add((archive ? column.quoted() : column.text()) + " AS col" + i);
            }
            return "SELECT " + fields + " FROM " + table.quoted();
        }

        /** Values for the fixed columns in every condition. */
        List<Object> matched() {
            var values = new ArrayList<Object>();
            match.forEach((column, value) -> values.addAll(column.isValues(value)));
            return values;
        }

        /** Values that every new row of this scope has. */
        Map<String, String> fixed(int ownerId, int demographicNo) {
            var fixed = new LinkedHashMap<String, String>();
            if (owner.writable()) fixed.put(owner.name(), Integer.toString(ownerId));
            if (patient != null) fixed.put(patient.name(), Integer.toString(demographicNo));
            match.forEach((column, value) -> fixed.put(column.name(), value));
            return fixed;
        }
    }

    /** @param identity column that tells the rows apart, null when the relation has none */
    record ChildTable(Child child, Scope scope, List<Column> key, Column value, Column identity, Column order, Column author, Column edited) {
        LiveTable table() {
            return scope.table();
        }

        List<String> keyOf(Map<String, String> row) {
            return key.stream().map(column -> row.get(column.name())).toList();
        }

        /** The site grants it, and the package does not know it. */
        boolean undeclared() {
            return child.kind() == Child.Kind.CELLS && value == null;
        }
    }

    /** @param places the declared child and, for longer values, the relations after it */
    record CellAnswer(List<String> places, List<String> key, Map<String, AnswerColumn> columns) { }

    record RowGroup(String child, Map<String, AnswerColumn> columns) { }

    /** @param properties name in the stored list by link id */
    record ListColumn(Child child, Column column, Map<String, String> properties) { }

    /** Record rows of a source as the inventory describes them, without a package. */
    static Scope scope(LiveTable table, Relation record) throws StorageMismatch {
        return new Scope(table, Resolver.column(table, record.id()), Resolver.column(table, record.patient()), Resolver.match(table, record.match()));
    }

    /** @param granted relation {@code record} of the source */
    static void requireGranted(Storage.RecordColumns columns, Relation granted, String source) throws StorageMismatch {
        requireGranted(columns.id().equals(granted.id()) && columns.patient().equals(granted.patient()), source, "record");
    }

    /** @param granted relation of this role, null when the source has none */
    static void requireGranted(Child child, Relation granted, String source, String role) throws StorageMismatch {
        requireGranted(granted != null && child.owner().equals(granted.owner()) && Objects.equals(child.patient(), granted.patient())
                && child.match().entrySet().containsAll(granted.match().entrySet()), source, role);
    }

    private static void requireGranted(boolean granted, String source, String role) throws StorageMismatch {
        if (!granted) throw new StorageMismatch(Reason.NOT_GRANTED, "Source " + source + " does not grant relation " + role + " as mapped");
    }

    /** New records of a mapped form are rows of the source. Those of a continued form need a source that gets no rows any more. */
    static void requireWritable(Storage storage, Write write, String source) throws StorageMismatch {
        if (storage.backend() == Storage.Backend.MAPPED && write != Write.APPEND) throw new StorageMismatch(Reason.NOT_GRANTED, "Source " + source + " does not accept new records");
        if (storage.backend() == Storage.Backend.CONTINUED && write != Write.FROZEN) throw new StorageMismatch(Reason.NOT_GRANTED, "Source " + source + " is not frozen");
    }

    static MappedLayout resolve(FormPlan plan, HistorySource source, LiveTableLoader tables) throws StorageMismatch {
        return new Resolver(plan, source, tables).resolve(false);
    }

    static MappedLayout resolveCaptured(FormPlan plan, HistorySource source, LiveTableLoader tables) throws StorageMismatch {
        return new Resolver(plan, source, tables).resolve(true);
    }

    /** Recovery copies of the original ID are outside the export. Exclude them before resolving fields
     * so a package cannot interpret an absent recovery value as a captured SQL null. */
    private static LiveTable withoutImportedNumber(LiveTable table, String id) {
        String copy = IMPORTED_NUMBER + id;
        var column = table.columns().values().stream().filter(c -> Ascii.equalsIgnoreCase(copy, c.name())).findFirst();
        if (column.isEmpty() || !column.get().nullable() || column.get().generated()) return table;
        var columns = new LinkedHashMap<>(table.columns());
        columns.remove(column.get().name());
        return new LiveTable(table.name(), table.transactional(), columns);
    }

    /** Entries of the package about columns without a question that apply to this source. */
    List<Storage.Retained> retained() {
        return storage.retained().stream().filter(column -> appliesTo(source, column.sources())).toList();
    }

    /** Columns whose value may only be stored whole and does not fit. */
    Set<String> withheld(Map<String, String> values) {
        return storage.columns().values().stream().filter(FixedColumn::isWhole).map(FixedColumn::column)
                .filter(name -> values.get(name) != null && !fixed.get(name).holdsWhole(values.get(name))).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static boolean appliesTo(HistorySource source, Set<String> sources) {
        return sources.isEmpty() || sources.contains(source.key()) || sources.contains(source.origin());
    }

    /** Every live relation. */
    List<LiveTable> tables() {
        var all = new ArrayList<LiveTable>(List.of(record.table()));
        children.values().forEach(child -> all.add(child.table()));
        return all;
    }

    Column column(String name) {
        return record.table().columns().get(name);
    }

    private static final class Resolver {
        private final FormPlan plan;
        private final Storage storage;
        private final HistorySource source;
        private final LiveTableLoader tables;
        private final Map<String, AnswerColumn> answers = new LinkedHashMap<>();
        private final Map<String, CellAnswer> cells = new LinkedHashMap<>();
        private final Map<String, RowGroup> groups = new LinkedHashMap<>();
        private final Map<String, ListColumn> lists = new LinkedHashMap<>();
        private final Map<String, ChildTable> children = new LinkedHashMap<>();
        private final Set<String> unavailable = new LinkedHashSet<>();
        private final Set<String> lost = new LinkedHashSet<>();

        Resolver(FormPlan plan, HistorySource source, LiveTableLoader tables) {
            this.plan = plan;
            this.storage = plan.storage();
            this.source = source;
            this.tables = tables;
        }

        MappedLayout resolve(boolean captured) throws StorageMismatch {
            tables.load(source.relations().values().stream().map(Relation::table).toList());
            var columns = storage.record();
            Relation granted = source.relations().get("record");
            requireGranted(columns, granted, source.key());
            LiveTable table = table(granted.table());
            if (captured) table = withoutImportedNumber(table, columns.id());
            Scope record = scope(table, granted);
            if (!record.owner().automatic()) throw new StorageMismatch(Reason.COLUMN_TYPE, "Column " + columns.id() + " does not number its rows");
            for (var child : storage.children().entrySet()) {
                if (child.getValue().kind() == Child.Kind.LIST) resolveList(child.getKey(), child.getValue(), table);
                else resolveChild(child.getKey(), child.getValue());
            }
            for (var relation : source.relations().entrySet()) resolveUndeclared(relation.getKey(), relation.getValue());
            var fields = withOwnColumns();
            for (Field field : fields.values()) resolveField(table, field);
            verifyPage(table);
            var unstored = new HashSet<>(plan.questions().keySet());
            unstored.removeAll(fields.keySet());
            lists.values().forEach(list -> unstored.removeAll(list.child().beside().keySet()));
            return new MappedLayout(source, storage, record, answers, cells, groups, lists, children, fixed(table), unavailable, lost, unstored, technical(table));
        }

        private Map<String, AnswerColumn> fixed(LiveTable table) throws StorageMismatch {
            var fixed = new LinkedHashMap<String, AnswerColumn>();
            for (FixedColumn value : storage.columns().values()) {
                Column column = column(table, value.column());
                Question.Type type = switch (value.codec()) {
                    case FLAG, FLAG_TEXT -> Question.Type.BOOLEAN;
                    case DATE, DATE_TEXT -> Question.Type.DATE;
                    case INTEGER, DECIMAL -> Question.Type.DECIMAL;
                    case null, default -> Question.Type.STRING;
                };
                var question = new Question(value.column(), type, null, null, null, List.of(), false, true, 0, null);
                // The package has no question that could state what a value that is not known becomes.
                String unknown = column.nullable() ? "null" : type == Question.Type.BOOLEAN ? "zero" : null;
                var field = new Field(value.column(), value.column(), null, List.of(), value.codec(), "1", "0", unknown, type == Question.Type.BOOLEAN ? unknown : null, null, false, Set.of(), false);
                var target = AnswerColumn.bind(question, field, column, false, 0, 0);
                // Otherwise the form would work until a patient has a longer name, and then nobody could save it.
                if (!target.holdsAny(value.longest())) throw new StorageMismatch(Reason.COLUMN_TYPE, "Column " + column.name() + " is shorter than the longest text that the package sets");
                fixed.put(value.column(), target);
            }
            return fixed;
        }

        /** The column has to give back the code of each page as it was written. */
        private void verifyPage(LiveTable table) throws StorageMismatch {
            SavedPage page = storage.record().page();
            if (page == null) return;
            Column column = column(table, page.column());
            if (!column.writable()) throw new StorageMismatch(Reason.COLUMN_TYPE, "Column " + column.name() + " cannot be written");
            var text = new Question(column.name(), Question.Type.STRING, null, null, null, List.of(), false, true, 0, null);
            var target = AnswerColumn.bind(text, new Field(column.name(), column.name(), null, List.of(), null, null, null, null, null, null, false, Set.of(), false), column, false, 0, 0);
            for (var code : page.codes().entrySet()) {
                try {
                    if (target.write(Answer.of(code.getValue())).text().equals(code.getValue())) continue;
                } catch (AnswerColumn.Unfit unfit) {
                    // Reported below like a code that comes back changed.
                }
                throw new StorageMismatch(Reason.COLUMN_TYPE, "Column " + column.name() + " cannot hold the code of page " + code.getKey());
            }
        }

        /** A question on the creation date, the edit date or the page of the last save uses the column that the record itself has for it. */
        private Map<String, Field> withOwnColumns() {
            var fields = new LinkedHashMap<>(storage.fields());
            for (Moment moment : moments()) {
                if (moment.item() == null) continue;
                Codec codec = switch (moment.codec() == null ? "" : moment.codec()) {
                    case "date" -> Codec.DATE;
                    case "timestamp" -> Codec.TIMESTAMP;
                    case "text" -> Codec.TEXT;
                    default -> null;
                };
                fields.putIfAbsent(moment.item(), new Field(moment.item(), moment.column(), null, List.of(), codec, null, null, null, null, null, false, Set.of(), false));
            }
            SavedPage page = storage.record().page();
            if (page != null && page.item() != null) {
                fields.putIfAbsent(page.item(), new Field(page.item(), page.column(), null, List.of(), null, null, null, null, null, null, false, Set.of(), false));
            }
            return fields;
        }

        private List<Moment> moments() {
            var moments = new ArrayList<Moment>();
            if (storage.record().created() != null) moments.add(storage.record().created());
            if (storage.record().edited() != null) moments.add(storage.record().edited());
            return moments;
        }

        /** It has no relation of its own, so there is nothing that a site could grant or leave out. */
        private void resolveList(String role, Child child, LiveTable table) throws StorageMismatch {
            Column column = column(table, child.column());
            if (column.kind() != Kind.TEXT && column.kind() != Kind.BINARY) throw new StorageMismatch(Reason.COLUMN_TYPE, "Column " + column.name() + " is not a text");
            if (!plan.groups().containsKey(child.group())) throw new StorageMismatch(Reason.COLUMN_MISSING, "Child " + role + " has no repeating group");
            lists.put(role, new ListColumn(child, column, new LinkedHashMap<>()));
        }

        private void resolveChild(String role, Child child) throws StorageMismatch {
            Relation granted = source.relations().get(role);
            if (granted == null && child.optional()) return;
            requireGranted(child, granted, source.key(), role);
            if (child.optional() && tables.find(granted.table()).isEmpty()) {
                lost.add(role);
                return;
            }
            LiveTable table = table(granted.table());
            var key = new ArrayList<Column>();
            for (String name : child.key()) key.add(column(table, name));
            Column identity = child.id() != null ? column(table, child.id()) : table.columns().values().stream().filter(Column::automatic).findFirst().orElse(null);
            var scope = new Scope(table, column(table, child.owner()), optional(table, child.patient()), match(table, child.match()));
            var resolved = new ChildTable(child, scope, List.copyOf(key), optional(table, child.value()), identity, optional(table, child.order()),
                    optional(table, child.author()), optional(table, child.edited()));
            boolean shaped = child.kind() == Child.Kind.ROWS ? child.group() != null && plan.groups().containsKey(child.group()) : resolved.value() != null && !key.isEmpty();
            if (!shaped) throw new StorageMismatch(Reason.COLUMN_MISSING, "Child " + role + " has no key and value, or no repeating group");
            for (ChildTable other : children.values()) {
                if (other.table().name().equals(table.name()) && other.scope().match().equals(scope.match())) {
                    throw new StorageMismatch(Reason.NOT_GRANTED, "Children " + other.child().name() + " and " + role + " have the same rows");
                }
            }
            children.put(role, resolved);
            if (child.kind() == Child.Kind.ROWS) groups.put(child.group(), new RowGroup(role, new LinkedHashMap<>()));
        }

        /**
         * Rows of the record in a relation that the package does not know, for example the notes that another program kept for it. They are shown
         * as they are, and every copy of the record takes them along.
         */
        private void resolveUndeclared(String role, Relation granted) throws StorageMismatch {
            Child declared = storage.children().get(role);
            if (role.equals("record") || declared != null && declared.kind() != Child.Kind.LIST || tables.find(granted.table()).isEmpty()) return;
            LiveTable table = table(granted.table());
            var scope = new Scope(table, column(table, granted.owner()), optional(table, granted.patient()), match(table, granted.match()));
            for (ChildTable other : children.values()) {
                if (!other.table().name().equals(table.name())) continue;
                var theirs = other.scope().match();
                if (scope.match().entrySet().containsAll(theirs.entrySet())) return;
                boolean apart = scope.match().entrySet().stream().anyMatch(mine -> theirs.containsKey(mine.getKey()) && !theirs.get(mine.getKey()).equals(mine.getValue()));
                if (!apart) throw new StorageMismatch(Reason.NOT_GRANTED, "Child " + other.child().name() + " has only some of the rows of relation " + role);
            }
            var child = new Child(role, Child.Kind.CELLS, granted.owner(), granted.patient(), granted.match(), List.of(), null, null, null, null, null, null, 0, 0, null, true);
            Column identity = table.columns().values().stream().filter(Column::automatic).findFirst().orElse(null);
            children.put(role, new ChildTable(child, scope, List.of(), null, identity, null, null, null));
        }

        private void resolveField(LiveTable table, Field field) throws StorageMismatch {
            Question question = plan.questions().get(field.linkId());
            if (question == null) throw new StorageMismatch(Reason.COLUMN_MISSING, "No question " + field.linkId());
            if (!appliesTo(source, field.sources())) {
                unavailable.add(field.linkId());
            } else if (field.column() != null) {
                if (question.group() != null) throw new StorageMismatch(Reason.COLUMN_TYPE, "Repeated question " + field.linkId() + " needs a child relation");
                var answer = AnswerColumn.bind(question, field, column(table, field.column()), false, 0, 0);
                // The save writes the time itself, and the record shows it.
                boolean isMoment = moments().stream().anyMatch(moment -> field.linkId().equals(moment.item()));
                answers.put(field.linkId(), isMoment ? answer.withDayOnly() : answer);
            } else {
                resolveChildField(question, field);
            }
        }

        private void resolveChildField(Question question, Field field) throws StorageMismatch {
            Child child = storage.children().get(field.child());
            if (child == null) throw new StorageMismatch(Reason.NOT_GRANTED, "No child " + field.child());
            if (child.kind() != Child.Kind.LIST && !children.containsKey(field.child())) {
                unavailable.add(field.linkId());
                return;
            }
            boolean rows = child.kind() == Child.Kind.ROWS || child.kind() == Child.Kind.LIST;
            if (rows ? !child.group().equals(question.group()) || field.key().size() != 1 : question.group() != null || field.key().size() != child.key().size()) {
                throw new StorageMismatch(Reason.COLUMN_TYPE, "Question " + field.linkId() + " does not fit child " + field.child());
            }
            if (child.kind() == Child.Kind.LIST) {
                lists.get(field.child()).properties().put(field.linkId(), field.key().getFirst());
                return;
            }
            if (rows) {
                Column column = column(children.get(field.child()).table(), field.key().getFirst());
                groups.get(child.group()).columns().put(field.linkId(), AnswerColumn.bind(question, field, column, false, child.maxCharacters(), child.maxBytes()));
                return;
            }
            var columns = new LinkedHashMap<String, AnswerColumn>();
            for (String place = field.child(); place != null && !columns.containsKey(place); place = storage.children().get(place).longer()) {
                ChildTable target = children.get(place);
                if (lost.contains(place)) unavailable.add(field.linkId());
                if (target == null) break;
                if (target.key().size() != field.key().size()) throw new StorageMismatch(Reason.COLUMN_TYPE, "Child " + place + " has other coordinates");
                columns.put(place, AnswerColumn.bind(question, field, target.value(), true, target.child().maxCharacters(), target.child().maxBytes()));
            }
            cells.put(field.linkId(), new CellAnswer(List.copyOf(columns.keySet()), field.key(), columns));
        }

        private Set<String> technical(LiveTable table) throws StorageMismatch {
            var record = storage.record();
            var names = new HashSet<>(Set.of(record.id(), record.patient()));
            if (record.author() != null) names.add(column(table, record.author()).name());
            for (Moment moment : moments()) names.add(column(table, moment.column()).name());
            if (record.readOnlyColumn() != null) names.add(column(table, record.readOnlyColumn()).name());
            if (record.page() != null) names.add(column(table, record.page().column()).name());
            Relation granted = source.relations().get("record");
            names.addAll(granted.match().keySet());
            names.add(IMPORTED_NUMBER + record.id());
            for (String name : new String[] {granted.created(), granted.edited(), granted.author()}) if (name != null) names.add(name);
            return names;
        }

        private LiveTable table(String name) throws StorageMismatch {
            return tables.find(name).orElseThrow(() -> new StorageMismatch(Reason.RELATION_MISSING, "Relation " + name + " does not exist"));
        }

        private static Column optional(LiveTable table, String name) throws StorageMismatch {
            return name == null ? null : column(table, name);
        }

        private static Column column(LiveTable table, String name) throws StorageMismatch {
            Column column = table.columns().get(name);
            if (column == null) throw new StorageMismatch(Reason.COLUMN_MISSING, "Relation " + table.name() + (name == null ? " has no identifying column" : " has no column " + name));
            return column;
        }

        private static Map<Column, String> match(LiveTable table, Map<String, String> match) throws StorageMismatch {
            var columns = new LinkedHashMap<Column, String>();
            for (var entry : match.entrySet()) {
                Column column = column(table, entry.getKey());
                if (column.kind() == Kind.INTEGER && !AnswerText.isDecimal(entry.getValue())) {
                    throw new StorageMismatch(Reason.COLUMN_TYPE, "Column " + column.name() + " is not a text");
                }
                columns.put(column, entry.getValue());
            }
            return columns;
        }
    }
}

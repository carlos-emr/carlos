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

import static io.github.carlos_emr.carlos.form.engine.store.StoreDatabase.OTHER_PATIENT;
import static io.github.carlos_emr.carlos.form.engine.store.StoreDatabase.PATIENT;
import static io.github.carlos_emr.carlos.form.engine.store.StoreDatabase.PROVIDER;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.compiler.DefaultPackageCompiler;
import io.github.carlos_emr.carlos.form.engine.expression.DefaultExpressionCompiler;
import io.github.carlos_emr.carlos.form.engine.operation.DeclaredOperations;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.store.Answers.Row;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;

/**
 * Every accepted package on the real tables of this province. Visits as the original programs left them are opened, saved without a change, and saved
 * again with one other answer for each kind of column. Every byte of every column is compared with the row before.
 *
 * <p>{@value #PACKAGES} can name other directories with packages, and {@value #INVENTORIES} the inventories that were published with them, each list
 * with the path separator between its entries. There have to be packages: without one the class fails. The inventory says which tables belong to a
 * form and which province has them. All rows are FAKE. The database is named as for {@link StoreDatabase}.
 *
 * <p>It is one case for all packages, so that a release of a form does not change the list of cases that a release of CARLOS has to pass. It goes
 * on after a problem, and names the package, the table and the column of each.
 */
@Tag("integration")
class AcceptedRecordsIntegrationTest {
    static final String PACKAGES = "native.forms.store.test.packages";
    static final String INVENTORIES = "native.forms.store.test.inventories";
    private static final String RESOURCES = "src/test/resources/native-forms/";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 23, 9, 8, 7);
    private static final String AUTHOR = "101";

    /** FULL: something in every column and in every child row. EMPTY: what a page without an answer sends. DEFAULTS: only what a visit always has. */
    private enum Kind { FULL, EMPTY, DEFAULTS }

    /** One column of a live table. */
    private record Column(String name, String type, long length, boolean nullable) { }

    private final List<String> problems = new ArrayList<>();
    private StoreDatabase database;
    private FormPlan plan;
    private FormBackend backend;
    private MappedLayout layout;
    private String name;
    private String table;

    private static List<Path> files(String property, String standard, String end) throws IOException {
        var files = new ArrayList<Path>();
        for (String place : System.getProperty(property, RESOURCES + standard).split(File.pathSeparator)) {
            try (var found = Files.walk(Path.of(place))) {
                found.filter(path -> path.getFileName().toString().endsWith(end)).sorted().forEach(files::add);
            }
        }
        return files;
    }

    @Test
    void shouldKeepEveryColumn_whenARecordIsSavedAgain(TestReporter reporter) throws Exception {
        List<Path> manifests = files(PACKAGES, "accepted", "manifest.json");
        assertThat(manifests).as("packages in %s", System.getProperty(PACKAGES, RESOURCES + "accepted")).isNotEmpty();
        String province;
        try (var site = new StoreDatabase(StoreDatabase.PACKAGED)) {
            province = switch (site.one("SELECT script FROM flyway_schema_history WHERE version = '1.0.1' AND success = 1")) {
                case "V1.0.1__on_schema.sql" -> "ON";
                case "V1.0.1__bc_schema.sql" -> "BC";
                default -> throw new IllegalStateException("The province of the database is not known");
            };
        }
        var checked = new ArrayList<String>();
        for (Path manifest : manifests) {
            JsonNode json = JSON.readTree(manifest.toFile());
            name = json.get("id").textValue() + " " + json.get("release").textValue();
            table = "";
            layout = null;
            try (var site = new StoreDatabase(StoreDatabase.PACKAGED)) {
                database = site;
                if (check(manifest.getParent(), province)) checked.add(name);
            } catch (Exception | AssertionError failure) {
                problem(failure.toString());
            }
        }
        reporter.publishEntry("Packages with a table in " + province, checked.size() + " of " + manifests.size() + ": " + checked);
        assertThat(problems).isEmpty();
        assertThat(checked).isNotEmpty();
    }

    private void problem(String text) {
        problems.add(name + " " + table + ": " + text);
    }

    /** @return false for a form of the other province */
    private boolean check(Path directory, String province) throws Exception {
        plan = new DefaultPackageCompiler(new DefaultExpressionCompiler(), DeclaredOperations.facts(), DeclaredOperations.catalogue()).compile(directory);
        if (plan.storage().backend() == Storage.Backend.GENERIC) {
            roundTrip();
            return true;
        }
        ObjectNode source = source(plan.storage().source());
        table = source.at("/relations/record/table").textValue();
        JsonNode provinces = source.remove("provinces");
        if (columns(table).isEmpty()) {
            if (provinces == null || JSON.convertValue(provinces, List.class).contains(province)) problem("the table does not exist in " + province);
            return false;
        }
        backend = plan.storage().backend() == Storage.Backend.MAPPED ? database.mapped : database.continued;
        try (var site = new RealSource(database, plan.storage().source(), JSON.createObjectNode().put("format", 1).set("sources", JSON.createArrayNode().add(source)))) {
            layout = database.mapped.layout(plan);
            remove();
            // All visits first: a frozen table gets no row after the first save in the tables of the engine.
            List<Visits> visits = Stream.of(Kind.values()).map(kind -> new Visits(kind, insert(kind, PATIENT), insert(kind, OTHER_PATIENT), insert(kind, PATIENT))).toList();
            if (backend == database.continued) freeze(visits.getLast().id());
            backend.verify(plan);
            for (Visits one : visits) keep(one);
        } finally {
            if (layout != null) remove();
        }
        return true;
    }

    private static ObjectNode source(String key) throws IOException {
        for (Path file : files(INVENTORIES, "accepted-inventories", ".json")) {
            for (JsonNode source : JSON.readTree(file.toFile()).path("sources")) {
                if (source.get("key").textValue().equals(key)) return source.deepCopy();
            }
        }
        throw new IllegalStateException("No inventory has the source " + key);
    }

    /** Two visits of a patient and one of another: the newer one of the patient is saved again and again, and all three stay as they were. */
    private record Visits(Kind kind, int earlier, int other, int id) { }

    private void freeze(int last) {
        database.sql("UPDATE native_form_source SET high_water_id = ?, next_id = ? WHERE source_key = ?", last, last + 1, plan.storage().source());
    }

    private void keep(Visits visits) {
        Kind kind = visits.kind();
        String rows = "SELECT COUNT(*) FROM `" + table + "`", counted = database.one(rows);
        var before = new LinkedHashMap<Integer, Map<String, String>>();
        for (int visit : new int[] {visits.earlier(), visits.other(), visits.id()}) before.put(visit, everything(visit));

        LocalDateTime time = NOW.plusDays(kind.ordinal());
        StoredRecord record = save(kind, read(visits.id()), null, time);
        for (String linkId : edited()) {
            if (backend == database.mapped) before.computeIfAbsent(record.ref().id(), this::everything);
            record = save(kind, record, linkId, time = time.plusMinutes(1));
        }

        before.forEach((visit, row) -> compare(kind + ", row " + visit + " after later saves", row, everything(visit), _ -> false));
        if (backend == database.continued && !counted.equals(database.one(rows))) problem(kind + ": a row was added to a frozen table");
    }

    private StoredRecord read(int id) {
        return database.commit(() -> backend.read(plan, PATIENT, new RecordRef(plan.numbering(), id))).orElseThrow();
    }

    /** @param edited question that gets another answer, or null */
    private StoredRecord save(Kind kind, StoredRecord base, String edited, LocalDateTime time) {
        String what = kind + (edited == null ? ", saved without a change" : ", another answer to " + edited);
        var answers = new HashMap<>(base.answers().values());
        AnswerColumn column = edited == null ? null : column(edited);
        if (edited != null) answers.put(edited, another(column.question(), column.codec(), answers.get(edited)));
        StoredRecord saved;
        try {
            saved = database.save(backend, plan, StoreDatabase.revision(base, new Answers(answers, base.answers().rows()), Map.of(), time));
        } catch (StoreRefusal refusal) {
            problem(what + ": refused, " + refusal.getMessage());
            return base;
        }
        var read = read(saved.ref().id());
        var others = new HashSet<>(answers.keySet());
        others.addAll(read.answers().values().keySet());
        others.removeIf(linkId -> Objects.equals(answers.get(linkId), read.answers().values().get(linkId)));
        if (!others.isEmpty()) problem(what + ": answers were read back with another text: " + others);
        if (!read.answers().rows().equals(base.answers().rows())) problem(what + ": the rows of a list have changed");
        if (!read.undisplayed().equals(base.undisplayed())) problem(what + ": what is shown beside the questions has changed");
        if (backend == database.mapped) row(what, base.ref().id(), saved.ref().id(), edited, time);
        return read;
    }

    /** The new row has everything of the old one except the edited answer and what each save sets: its number, its author and its time. */
    private void row(String what, int old, int id, String edited, LocalDateTime time) {
        var record = plan.storage().record();
        var before = everything(old);
        var after = everything(id);
        var free = new HashSet<>(Set.of(table + "." + record.id()));
        if (id <= old) problem(what + ": number " + id + " after " + old);
        if (record.authorPerRevision()) {
            String author = table + "." + record.author();
            free.add(author);
            if (!characters(after.get(author)).equals(PROVIDER)) problem(what + ": " + author + " is " + text(after.get(author)));
        }
        for (Storage.Moment moment : Stream.of(record.created(), record.edited()).filter(moment -> moment != null && moment.perRevision()).toList()) {
            free.add(table + "." + moment.column());
            String stored = database.one("SELECT CAST(`" + moment.column() + "` AS CHAR) FROM `" + table + "` WHERE `" + record.id() + "` = " + id);
            if (stored == null || stored.length() < 10 || !time.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")).startsWith(stored)) problem(what + ": " + table + "." + moment.column() + " is " + stored);
        }
        if (edited == null) {
            compare(what, before, after, free::contains);
            return;
        }
        String place = place(edited);
        compare(what, before, after, name -> free.contains(name) || isAt(place, name));
        if (at(place, before).equals(at(place, after))) problem(what + ": " + place + " was not written");
    }

    /** Name of the column with the answer to a question, or the beginning of the names of a child row, up to the point. */
    private String place(String linkId) {
        if (layout.answers().containsKey(linkId)) return table + "." + column(linkId).column().name();
        MappedLayout.CellAnswer cell = layout.cells().get(linkId);
        return place(layout.children().get(cell.places().getFirst()), cell.key()) + ".";
    }

    private static boolean isAt(String place, String name) {
        return place.endsWith(".") ? name.startsWith(place) : name.equals(place);
    }

    private static Map<String, String> at(String place, Map<String, String> row) {
        return row.entrySet().stream().filter(cell -> isAt(place, cell.getKey())).collect(HashMap::new, (map, cell) -> map.put(cell.getKey(), cell.getValue()), Map::putAll);
    }

    private void compare(String what, Map<String, String> before, Map<String, String> after, Predicate<String> isFree) {
        var names = new TreeSet<>(before.keySet());
        names.addAll(after.keySet());
        for (String cell : names) {
            if (!isFree.test(cell) && !Objects.equals(before.get(cell), after.get(cell))) problem(what + ": " + cell + " " + text(before.get(cell)) + " -> " + text(after.get(cell)));
        }
    }

    private AnswerColumn column(String linkId) {
        AnswerColumn column = layout.answers().get(linkId);
        return column != null ? column : layout.cells().get(linkId).columns().values().iterator().next();
    }

    /** One question for each kind of answer, conversion and column that somebody can edit. */
    private List<String> edited() {
        var chosen = new TreeMap<String, String>();
        var questions = new ArrayList<>(layout.answers().keySet());
        questions.addAll(layout.cells().keySet());
        questions.removeAll(backend.unavailable(plan));
        for (String linkId : questions) {
            AnswerColumn column = column(linkId);
            if (column.dayOnly() || column.field().immutable() || column.codec() == Storage.Codec.OPAQUE || layout.answers().containsKey(linkId) && layout.technical().contains(column.column().name())) continue;
            chosen.putIfAbsent(column.question().type() + " " + column.codec() + " " + column.column().type() + " " + layout.cells().containsKey(linkId), linkId);
        }
        return List.copyOf(chosen.values());
    }

    /** An answer that the question does not have yet, and that every column of its kind can hold. */
    private static Answer another(Question question, Storage.Codec codec, Answer before) {
        return switch (question.type()) {
            case BOOLEAN -> Answer.YES.equals(before) ? Answer.NO : Answer.YES;
            case CHOICE -> question.options().stream().map(option -> Answer.of(option.code())).filter(answer -> !answer.equals(before)).findFirst().orElse(Answer.NULL);
            case DATE -> Answer.of("2026-03-07");
            case DECIMAL, STRING, TEXT -> Answer.of(codec == null ? "7" : switch (codec) {
                case DATE, DATE_TEXT -> "2026-03-07";
                case TIMESTAMP -> "2026-03-07 08:09";
                case TIME -> "08:09";
                default -> "7";
            });
        };
    }

    /** A form in the tables of the engine: every question answered, read, and answered in another way. */
    private void roundTrip() {
        backend = database.generic;
        StoredRecord base = null;
        var first = new ArrayList<Map<String, String>>();
        for (int round = 1; round <= 2; round++) {
            Answers old = base == null ? Answers.EMPTY : base.answers();
            var values = plan.questions().values().stream().filter(question -> question.group() == null)
                    .collect(Collectors.toMap(Question::linkId, question -> another(question, null, old.values().get(question.linkId()))));
            var rows = plan.groups().values().stream().collect(Collectors.toMap(FormPlan.Group::linkId, group -> List.of(new Row("1", plan.questions().values().stream().filter(question -> group.linkId().equals(question.group()))
                    .collect(Collectors.toMap(Question::linkId, question -> another(question, null, old.rows().isEmpty() ? null : old.rows().get(group.linkId()).getFirst().values().get(question.linkId()))))))));
            var answers = new Answers(values, rows);
            var saved = database.save(backend, plan, StoreDatabase.revision(base, answers, Map.of(), NOW.plusMinutes(round)));
            if (!read(saved.ref().id()).answers().equals(answers)) problem("the answers of save " + round + " were read back with another text");
            String stored = "revision_id = (SELECT MIN(revision_id) FROM native_form_revision WHERE demographic_no = " + PATIENT + ") ORDER BY link_id, row_key";
            if (round == 1) first.addAll(database.bytes("native_form_answer", stored));
            else if (!first.equals(database.bytes("native_form_answer", stored))) problem("the answers of the first save have changed");
            base = saved;
        }
    }

    // ---- a visit as the original program left it

    private List<Column> columns(String name) {
        return database.rows("SELECT COLUMN_NAME AS name, DATA_TYPE AS type, COALESCE(CHARACTER_MAXIMUM_LENGTH, 0) AS length, IS_NULLABLE AS nullable FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?"
                + " AND EXTRA NOT LIKE '%auto_increment%' AND EXTRA NOT LIKE '%GENERATED%' ORDER BY ORDINAL_POSITION", name).stream()
                .map(row -> new Column(row.get("name"), row.get("type"), Long.parseLong(row.get("length")), row.get("nullable").equals("YES"))).toList();
    }

    private int insert(Kind kind, int patient) {
        var record = plan.storage().record();
        var row = new LinkedHashMap<String, Object>();
        layout.record().match().forEach((column, value) -> row.put(column.name(), value));
        row.put(record.patient(), patient);
        if (record.author() != null) row.put(record.author(), AUTHOR);
        if (record.created() != null) row.put(record.created().column(), "2019-03-05");
        if (record.edited() != null) row.put(record.edited().column(), "2019-03-05 10:11:12");
        // The value of a visit that nobody has closed.
        if (record.readOnlyColumn() != null) row.put(record.readOnlyColumn(), record.editableValues().stream().sorted().findFirst().orElse(null));
        if (kind == Kind.FULL) layout.lists().values().forEach(list -> row.put(list.column().name(), list(list)));
        var questions = layout.answers().values().stream().collect(Collectors.toMap(answer -> answer.column().name(), Function.identity(), (one, _) -> one));
        for (Column column : columns(table)) {
            if (kind == Kind.EMPTY) row.putIfAbsent(column.name(), empty(column));
            if (kind == Kind.FULL) row.putIfAbsent(column.name(), value(questions.get(column.name()), column));
        }
        int id = insert(table, row);
        if (kind == Kind.FULL) layout.children().values().forEach(child -> children(child, id, patient));
        return id;
    }

    private int insert(String name, Map<String, Object> row) {
        return database.sql("INSERT INTO `" + name + "` (`" + String.join("`, `", row.keySet()) + "`) VALUES (" + "?, ".repeat(row.size() - 1) + "?)", row.values().toArray());
    }

    /** A row for every question that has one, and one that no question reads. */
    private void children(MappedLayout.ChildTable child, int id, int patient) {
        var live = columns(child.table().name());
        var rows = new ArrayList<Map<String, Object>>();
        String role = child.child().name();
        layout.cells().values().stream().filter(cell -> cell.places().getFirst().equals(role)).forEach(cell -> {
            var row = new HashMap<String, Object>();
            for (int part = 0; part < cell.key().size(); part++) row.put(child.key().get(part).name(), cell.key().get(part));
            row.put(child.value().name(), value(cell.columns().get(role), live.stream().filter(column -> column.name().equals(child.value().name())).findFirst().orElseThrow()));
            rows.add(row);
        });
        rows.add(child.key().stream().collect(Collectors.toMap(LiveTable.Column::name, column -> column.kind() == LiveTable.Kind.TEXT ? "FAKE_other" : 9)));
        for (var row : rows) {
            var all = new LinkedHashMap<String, Object>(row);
            child.scope().match().forEach((column, value) -> all.put(column.name(), value));
            all.put(child.scope().owner().name(), id);
            if (child.scope().patient() != null) all.put(child.scope().patient().name(), patient);
            if (child.author() != null) all.put(child.author().name(), AUTHOR);
            for (Column column : live) all.putIfAbsent(column.name(), value(null, column));
            insert(child.table().name(), all);
        }
    }

    private static String list(MappedLayout.ListColumn list) {
        var row = JSON.createObjectNode();
        list.properties().values().forEach(property -> row.put(property, "FAKE caf\u00e9"));
        var rows = JSON.createArrayNode().add(row);
        return (list.child().at() == null ? rows : JSON.createObjectNode().set(list.child().at(), rows)).toString();
    }

    /** What a page sends for a question that nobody has answered. */
    private static Object empty(Column column) {
        return switch (column.type()) {
            case "char", "varchar", "tinytext", "text", "mediumtext", "longtext", "enum", "set" -> "";
            case "binary", "varbinary", "tinyblob", "blob", "mediumblob", "longblob" -> new byte[0];
            case "date", "datetime", "timestamp", "time", "year" -> column.nullable() ? null : "0000-00-00 00:00:00";
            default -> 0;
        };
    }

    /** @param answer question of this column, or null */
    private static Object value(AnswerColumn answer, Column column) {
        Question question = answer == null ? null : answer.question();
        String code = question == null || question.type() != Question.Type.CHOICE ? null : question.options().getFirst().code();
        return switch (column.type()) {
            case "char", "varchar", "tinytext", "text", "mediumtext", "longtext", "enum", "set" -> {
                String text = question == null ? "FAKE" : switch (question.type()) {
                    case BOOLEAN -> answer.field().yes() == null ? "1" : answer.field().yes();
                    case CHOICE -> code;
                    case DATE -> LocalDate.of(2019, 3, 4).format(DateTimeFormatter.ofPattern(answer.field().format() == null ? "yyyy-MM-dd" : answer.field().format()));
                    case DECIMAL -> "12";
                    case STRING, TEXT -> "FAKE caf\u00e9";
                };
                yield text.substring(0, (int) Math.min(text.length(), column.length()));
            }
            case "binary", "varbinary", "tinyblob", "blob", "mediumblob", "longblob" -> "FAKE".substring(0, (int) Math.min(4, column.length())).getBytes(StandardCharsets.US_ASCII);
            case "date" -> "2018-02-03";
            case "datetime", "timestamp" -> "2018-02-03 04:05:06";
            case "time" -> "10:20:00";
            default -> code != null && code.matches("[0-9]+") ? code : 1;
        };
    }

    // ---- reading with SQL of its own

    /** Every byte of a visit by table, place and column, except the numbers of its child rows. */
    private Map<String, String> everything(int id) {
        var found = new TreeMap<String, String>();
        database.only(table, "`" + plan.storage().record().id() + "` = " + id).forEach((column, value) -> found.put(table + "." + column, value));
        for (var child : layout.children().values()) {
            Set<String> numbers = Stream.of(child.identity(), child.scope().owner()).filter(Objects::nonNull).map(LiveTable.Column::name).collect(Collectors.toSet());
            for (var row : database.bytes(child.table().name(), of(child) + " = " + id)) {
                String place = place(child, child.key().stream().map(column -> characters(row.get(column.name()))).toList());
                row.forEach((column, value) -> { if (!numbers.contains(column) && found.put(place + "." + column, value) != null) throw new IllegalStateException("Two rows " + place); });
            }
        }
        return found;
    }

    private static String place(MappedLayout.ChildTable child, List<String> key) {
        return child.table().name() + key;
    }

    /** Condition up to the column with the number of the visit. */
    private static String of(MappedLayout.ChildTable child) {
        return child.scope().match().entrySet().stream().map(match -> "`" + match.getKey().name() + "` = '" + match.getValue() + "' AND ").collect(Collectors.joining()) + "`" + child.scope().owner().name() + "`";
    }

    private void remove() {
        String visits = "`" + plan.storage().record().patient() + "` IN (" + PATIENT + ", " + OTHER_PATIENT + ")";
        for (var child : layout.children().values()) database.sql("DELETE FROM `" + child.table().name() + "` WHERE " + of(child) + " IN (SELECT `" + plan.storage().record().id() + "` FROM `" + table + "` WHERE " + visits + ")");
        database.sql("DELETE FROM `" + table + "` WHERE " + visits);
    }

    /** Hexadecimal digits as text; a moment is text already. */
    private static String text(String hex) {
        return hex == null ? "NULL" : hex.matches("([0-9A-F]{2})*") ? "'" + characters(hex) + "'" : hex;
    }

    private static String characters(String hex) {
        return new String(HexFormat.of().parseHex(hex), StandardCharsets.UTF_8);
    }
}

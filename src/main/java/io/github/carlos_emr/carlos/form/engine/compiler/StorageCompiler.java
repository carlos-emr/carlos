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
package io.github.carlos_emr.carlos.form.engine.compiler;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.plan.KeptGroup;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.plan.Question.Type;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Backend;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Child;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Codec;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Field;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.FixedColumn;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Moment;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.RecordColumns;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Retained;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.SavedPage;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException.Code;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Checks the storage file: one place for each question and no column with two owners. Live columns are checked by the backend. */
final class StorageCompiler {
    private static final int UNLIMITED = Integer.MAX_VALUE;
    private static final Pattern PROPERTY = Pattern.compile("[^\\x00-\\x1f\\x7f]{1,64}");
    private final Checker check;
    private final Cursor storage;
    private final Set<String> otherQuestions;
    private final Set<String> pages;
    private final Map<String, Child> children = new LinkedHashMap<>();
    /** Fields by the place where they are stored. */
    private final Map<String, List<Field>> owners = new HashMap<>();

    /** @param otherQuestions link ids of the other presentations of this package, which can share the file */
    StorageCompiler(Checker check, Cursor storage, Set<String> otherQuestions, Set<String> pages) {
        this.check = check;
        this.storage = storage;
        this.otherQuestions = otherQuestions;
        this.pages = pages;
    }

    Storage compile() throws SpecException {
        var backend = Backend.valueOf(storage.text("backend", "generic").toUpperCase(Locale.ROOT));
        if (backend == Backend.GENERIC) {
            return new Storage(backend, null, null, Map.of(), Map.of(), Map.of(), List.of(), false);
        }
        var record = record(storage.at("record"));
        if (record.page() != null && backend == Backend.CONTINUED) throw storage.at("record").at("page").error(Code.UNSUPPORTED, "needs the backend \"mapped\"");
        var reserved = reserved(record);
        for (var entry : storage.at("children").entries()) {
            var child = child(entry);
            if (child.group() != null && children.values().stream().anyMatch(other -> child.group().equals(other.group()))) {
                throw entry.at("group").error(Code.REFERENCE, "is held by another child already");
            }
            if (child.kind() == Child.Kind.LIST) {
                if (backend == Backend.MAPPED) throw entry.at("kind").error(Code.UNSUPPORTED, "needs the backend \"continued\", because such a column is only read");
                if (!reserved.add(child.column())) throw entry.at("column").error(Code.REFERENCE, "\"" + child.column() + "\" has another purpose already");
            }
            children.put(child.name(), child);
        }
        for (var entry : storage.at("children").entries()) {
            var longer = children.get(entry.text("longer", ""));
            if (entry.at("longer").exists() && (longer == null || longer.kind() != children.get(entry.key()).kind())) throw entry.at("longer").error(Code.REFERENCE, "is no child of the same kind");
        }
        var fields = fields(record, reserved);
        var columns = new LinkedHashMap<String, FixedColumn>();
        if (backend == Backend.CONTINUED && storage.at("columns").exists()) throw storage.at("columns").error(Code.UNSUPPORTED, "needs the backend \"mapped\"");
        check.each(storage.at("columns"), column -> {
            if (!reserved.add(column.key()) || owners.containsKey(column.key())) throw column.error(Code.REFERENCE, "\"" + column.key() + "\" has another purpose already");
            var value = check.shown(column.at("value"), check.scope());
            var codec = codec(column);
            boolean isText = value.type() == ValueType.TEXT && (codec == null || Set.of(Codec.TEXT, Codec.CODE, Codec.OPAQUE).contains(codec));
            boolean isWhole = isText && value.readsNumber();
            int longest = isText ? longest(column.at("value").node()) : 0;
            if (longest == UNLIMITED && !isWhole) {
                // Nobody can edit this value, so the clinician could neither save the form for a patient with a long name nor shorten it.
                throw column.at("value").error(Code.COVERAGE, "needs \"slice\" with the length of the column, because a longer text stops every save");
            }
            columns.put(column.key(), new FixedColumn(column.key(), "revision".equals(column.text("set", null)), value, codec, isWhole ? 0 : longest, isWhole));
        });
        return new Storage(backend, storage.text("source", null), record, Collections.unmodifiableMap(children), Collections.unmodifiableMap(fields),
                Collections.unmodifiableMap(columns), retained(reserved, columns.keySet()), storage.flag("xmlArchive", false));
    }

    /**
     * Greatest number of characters of a text, as far as the package itself shows it. The chart gives a text of any length, and
     * an old record can hold a longer answer than its question allows.
     */
    private static int longest(JsonNode value) {
        if (value.isTextual()) return value.textValue().codePointCount(0, value.textValue().length());
        if (value.isNull()) return 0;
        if (!value.isObject() || value.size() != 1) return UNLIMITED;
        var operator = value.properties().iterator().next();
        var arguments = operator.getValue().isArray() ? operator.getValue().valueStream().toList() : List.of(operator.getValue());
        return switch (operator.getKey()) {
            case "trim" -> longest(arguments.getFirst());
            case "if" -> Math.max(longest(arguments.get(1)), longest(arguments.get(2)));
            case "concat" -> together(arguments, 0);
            case "join" -> together(arguments.subList(1, arguments.size()), longest(arguments.getFirst()));
            case "slice", "part" -> {
                int whole = longest(arguments.getFirst());
                boolean isLimited = arguments.size() == 3 && arguments.get(1).isInt() && arguments.get(2).isInt();
                yield isLimited ? Math.min(whole, Math.max(0, arguments.get(2).intValue() - Math.max(0, arguments.get(1).intValue()))) : whole;
            }
            default -> UNLIMITED;
        };
    }

    private static int together(List<JsonNode> values, int separator) {
        long length = (long) separator * (values.size() - 1);
        for (var value : values) length += longest(value);
        return (int) Math.min(UNLIMITED, length);
    }

    private RecordColumns record(Cursor record) throws SpecException {
        var readOnly = record.at("readOnlyWhen");
        Set<String> editable = Set.of();
        if (readOnly.exists()) {
            // A stored NULL can also mean that the record is still open.
            var values = new LinkedHashSet<String>();
            readOnly.at("not").entries().forEach(value -> values.add(value.text()));
            editable = Collections.unmodifiableSet(values);
        }
        return new RecordColumns(record.text("id", null), record.text("patient", null), record.at("author").text("column", null),
                !"create".equals(record.at("author").text("set", "revision")), moment(record.at("created"), false), moment(record.at("edited"), true),
                readOnly.text("column", null), editable, page(record.at("page")));
    }

    private SavedPage page(Cursor page) throws SpecException {
        if (!page.exists()) return null;
        var codes = new LinkedHashMap<String, String>();
        for (var code : page.at("codes").entries()) {
            if (!pages.contains(code.key())) throw code.error(Code.REFERENCE, "Unknown page \"" + code.key() + '"');
            if (codes.containsValue(code.text())) throw code.error(Code.REFERENCE, "is the code of another page already");
            codes.put(code.key(), code.text());
        }
        var item = page.at("item");
        if (item.exists()) requireReadOut(item, check.question(item), "every save writes the code of its page");
        return new SavedPage(page.text("column", null), Collections.unmodifiableMap(codes), item.text());
    }

    /** A question that shows a stored text as it is, and that nobody can enter. */
    private static void requireReadOut(Cursor item, Question question, String reason) throws SpecException {
        if (question.group() != null) throw item.error(Code.REFERENCE, "is in a repeating group");
        if (question.type() == Type.BOOLEAN || question.valueType() != ValueType.TEXT) throw item.error(Code.TYPE, "is not a question with a text");
        if (question.isEditable()) throw item.error(Code.REFERENCE, "can be entered by the clinician, but " + reason);
    }

    /** Questions on the properties around a list. A question of another presentation of the package is left out, as in the fields. */
    private Map<String, String> beside(Cursor child) throws SpecException {
        var result = new LinkedHashMap<String, String>();
        for (var entry : child.at("beside").entries()) {
            if (!child.at("at").exists()) throw child.at("beside").error(Code.SCHEMA, "needs \"at\", because only an object has other properties");
            var question = check.scope().names().questions().get(entry.key());
            if (question == null && otherQuestions.contains(entry.key())) continue;
            if (question == null) throw entry.error(Code.REFERENCE, "Unknown question \"" + entry.key() + '"');
            requireReadOut(entry, question, "nothing writes the list in which it stands");
            if (entry.text().equals(child.text("at", null))) throw entry.error(Code.REFERENCE, "\"" + entry.text() + "\" holds the list");
            if (result.containsValue(entry.text())) throw entry.error(Code.COVERAGE, "\"" + entry.text() + "\" is read by another question already");
            result.put(entry.key(), entry.text());
        }
        return Collections.unmodifiableMap(result);
    }

    private Moment moment(Cursor moment, boolean perRevision) throws SpecException {
        if (!moment.exists()) return null;
        var item = moment.at("item");
        if (item.exists() && check.question(item).group() != null) throw item.error(Code.REFERENCE, "is in a repeating group");
        return new Moment(moment.text("column", null), moment.text("codec", null), moment.text("set", perRevision ? "revision" : "create").equals("revision"),
                moment.flag("oncePerSecond", false), item.text());
    }

    private static Set<String> reserved(RecordColumns record) {
        var result = new HashSet<String>();
        result.add(record.id());
        result.add(record.patient());
        if (record.author() != null) result.add(record.author());
        if (record.created() != null) result.add(record.created().column());
        if (record.edited() != null) result.add(record.edited().column());
        if (record.page() != null) result.add(record.page().column());
        return result;
    }

    private Child child(Cursor child) throws SpecException {
        var kind = Child.Kind.valueOf(child.text("kind", "").toUpperCase(Locale.ROOT));
        var group = child.at("group");
        if (kind == Child.Kind.ROWS || kind == Child.Kind.LIST) {
            if (!group.exists() || !check.scope().isGroup(group.text())) throw child.error(Code.REFERENCE, "needs the repeating group whose rows it holds");
            if (child.at("key").exists() || child.at("value").exists()) throw child.error(Code.SCHEMA, "\"key\" and \"value\" belong to flags and cells");
        } else if (group.exists() || !child.at("key").exists() || !child.at("value").exists()) {
            throw child.error(Code.SCHEMA, "needs \"key\" and \"value\" and has no group");
        }
        var match = new LinkedHashMap<String, String>();
        child.at("match").entries().forEach(value -> match.put(value.key(), value.node().asText()));
        return new Child(child.key(), kind, child.text("owner", null), child.text("patient", null), Collections.unmodifiableMap(match),
                List.copyOf(child.texts("key")), child.text("value", null), child.text("id", null), child.text("order", null), group.text(),
                child.text("author", null), child.text("edited", null), child.at("limit").number("characters", 0), child.at("limit").number("bytes", 0),
                child.text("longer", null), child.flag("optional", false), child.text("column", null), child.text("at", null), beside(child));
    }

    // ---- answers

    private Map<String, Field> fields(RecordColumns record, Set<String> reserved) throws SpecException {
        var questions = check.scope().names().questions();
        var result = new LinkedHashMap<String, Field>();
        check.each(storage.at("fields"), entry -> {
            var question = questions.get(entry.key());
            if (question == null && otherQuestions.contains(entry.key())) return;
            if (question == null) throw entry.unknown("question");
            if (isBeside(question.linkId())) throw entry.error(Code.REFERENCE, "\"" + question.linkId() + "\" is read beside a list already");
            var field = field(entry, question);
            if (field.column() != null && reserved.contains(field.column()) && !isMoment(record, field)) throw entry.error(Code.REFERENCE, "\"" + field.column() + "\" has another purpose already");
            var place = field.child() == null ? field.column() : field.child() + '\n' + String.join("\n", field.key());
            var others = owners.computeIfAbsent(place, _ -> new ArrayList<>());
            for (var other : others) {
                if (field.sources().isEmpty() || !Collections.disjoint(field.sources(), other.sources()) || other.sources().isEmpty()) {
                    throw entry.error(Code.COVERAGE, "is stored in the same place as \"" + other.linkId() + '"');
                }
            }
            others.add(field);
            result.put(question.linkId(), field);
        });
        for (var question : questions.values()) {
            if (!storage.at("fields").at(question.linkId()).exists() && !isMoment(record.created(), question.linkId()) && !isMoment(record.edited(), question.linkId())
                    && (record.page() == null || !question.linkId().equals(record.page().item())) && !isBeside(question.linkId())) {
                throw storage.at("fields").error(Code.COVERAGE, "\"" + question.linkId() + "\" has no field");
            }
        }
        return result;
    }

    private boolean isBeside(String linkId) {
        return children.values().stream().anyMatch(child -> child.beside().containsKey(linkId));
    }

    private static boolean isMoment(Moment moment, String linkId) {
        return moment != null && linkId.equals(moment.item());
    }

    private static boolean isMoment(RecordColumns record, Field field) {
        for (var moment : new Moment[] {record.created(), record.edited()}) {
            if (isMoment(moment, field.linkId()) && moment.column().equals(field.column())) return true;
        }
        return false;
    }

    private Field field(Cursor field, Question question) throws SpecException {
        var child = field.at("child");
        var target = child.exists() ? children.get(child.text()) : null;
        if (child.exists() && target == null) throw child.unknown("child");
        var key = new ArrayList<String>();
        field.at("key").entries().forEach(value -> key.add(value.node().isNumber() ? value.node().decimalValue().toBigInteger().toString() : value.text()));
        if (child.exists() && key.size() != (target.group() != null ? 1 : target.key().size())) throw field.at("key").error(Code.SCHEMA, "does not have the parts of the child's key");
        String group = target == null ? null : target.group();
        if (question.group() == null ? group != null : !question.group().equals(group)) {
            throw field.error(Code.REFERENCE, question.group() == null ? "is not repeated and cannot be stored in rows" : "belongs in the rows of \"" + question.group() + '"');
        }
        if (target != null && target.kind() == Child.Kind.ROWS && isOwnColumn(target, key.getFirst())) {
            // The save numbers the rows and says to whom they belong, so an answer in such a column would be replaced.
            throw field.at("key").error(Code.REFERENCE, "\"" + key.getFirst() + "\" has another purpose already");
        }
        if (target != null && target.kind() == Child.Kind.FLAGS && question.type() != Type.BOOLEAN) throw field.error(Code.TYPE, "is not a yes or no question");
        if (target != null && target.kind() == Child.Kind.LIST) requireText(field, question);
        var codec = codec(field);
        if ((codec == Codec.FLAG || codec == Codec.FLAG_TEXT) && question.type() != Type.BOOLEAN) throw field.at("codec").error(Code.TYPE, "belongs to a yes or no question");
        for (String rule : List.of("unset", "cleared")) {
            if (question.type() != Type.BOOLEAN && field.text(rule, "").equals("zero")) {
                throw field.at(rule).error(Code.TYPE, "\"zero\" belongs to a yes or no question, where it is No. Here a 0 would look like an answer that somebody gave");
            }
        }
        var own = codec == Codec.INTEGER || codec == Codec.DECIMAL ? Type.DECIMAL : codec == Codec.DATE ? Type.DATE : null;
        if (own != null && !question.readOnly() && (question.type() == Type.STRING || question.type() == Type.TEXT)) {
            throw field.at("codec").error(Code.TYPE, "belongs to a question of type " + own.name().toLowerCase(Locale.ROOT) + ", because such a column refuses other typed text");
        }
        if (codec == Codec.FLAG_TEXT && !field.at("yes").exists()) throw field.error(Code.SCHEMA, "needs \"yes\", the stored text of a chosen answer");
        return new Field(question.linkId(), field.text("column", null), child.text(), List.copyOf(key), codec, field.text("yes", null), field.text("no", null),
                field.text("cleared", null), field.text("unset", null), field.text("format", null), field.flag("ignoreCase", false),
                Collections.unmodifiableSet(field.texts("sources")), field.flag("immutable", false), readAsYes(field, codec), oneDigit(field, question, codec));
    }

    /** 1/6/2026 is a day only where the package names the order. The page shows the stored text beside it, and there is one place for that per question. */
    private boolean oneDigit(Cursor field, Question question, Codec codec) throws SpecException {
        if (!field.flag("oneDigit", false)) return false;
        var option = field.at("oneDigit");
        if (codec != Codec.DATE_TEXT || question.type() != Type.DATE || field.text("format", "typed").equals("typed")) {
            throw option.error(Code.SCHEMA, "needs a date question, the codec dateText and a format with the order of day, month and year");
        }
        if (question.group() != null || !storage.text("backend", "generic").equals("mapped")) {
            throw option.error(Code.UNSUPPORTED, "needs a question outside repeating groups and the backend \"mapped\"");
        }
        return true;
    }

    private static boolean isOwnColumn(Child child, String column) {
        return child.match().containsKey(column) || Arrays.asList(child.owner(), child.patient(), child.id(), child.order(), child.author(), child.edited()).contains(column);
    }

    /** Other programs wrote other words for a chosen box. A word with two meanings would change the answer. */
    private static Set<String> readAsYes(Cursor field, Codec codec) throws SpecException {
        var words = field.at("readAsYes");
        if (words.exists() && codec != Codec.FLAG_TEXT) throw words.error(Code.SCHEMA, "belongs to the codec flagText");
        boolean ignoreCase = field.flag("ignoreCase", false);
        var known = new HashSet<String>();
        for (var name : List.of("yes", "no")) {
            if (field.text(name, null) != null) known.add(folded(field.text(name, null), ignoreCase));
        }
        var result = new LinkedHashSet<String>();
        for (var word : words.entries()) {
            if (!known.add(folded(word.text(), ignoreCase))) throw word.error(Code.REFERENCE, "has a meaning already");
            result.add(word.text());
        }
        return Collections.unmodifiableSet(result);
    }

    private static String folded(String word, boolean ignoreCase) {
        return ignoreCase ? word.toLowerCase(Locale.ROOT) : word;
    }

    /** A property of a list has the text that was written there. It has no column that could say more, and nothing writes it. */
    private static void requireText(Cursor field, Question question) throws SpecException {
        var property = field.at("key").entries().getFirst();
        if (!property.node().isTextual() || !PROPERTY.matcher(property.text()).matches()) throw property.error(Code.SCHEMA, "is not the name of a property");
        if (question.type() != Type.STRING && question.type() != Type.TEXT) throw field.error(Code.TYPE, "needs a question for text, because a list is read as text");
        for (var rule : field.entries()) {
            boolean text = rule.key().equals("codec") && "text".equals(rule.text());
            if (!text && !List.of("child", "key").contains(rule.key())) throw rule.error(Code.SCHEMA, "has no meaning for a list, which is only read");
        }
    }

    /** @return null when the file has none, and the backend decides by the column */
    private static Codec codec(Cursor at) {
        return switch (at.text("codec", null)) {
            case null -> null;
            case "dateText" -> Codec.DATE_TEXT;
            case "flagText" -> Codec.FLAG_TEXT;
            case String name -> Codec.valueOf(name.toUpperCase(Locale.ROOT));
        };
    }

    /** @param set columns that a save sets by itself. The package can name them too, for a label, a default or another list */
    private List<Retained> retained(Set<String> reserved, Set<String> set) throws SpecException {
        var result = new ArrayList<Retained>();
        // The entry of the package comes later and replaces this one for its sources.
        for (var column : storage.at("columns").entries()) {
            result.add(new Retained(column.key(), null, KeptGroup.DETAILS, Set.of(), constant(column.at("value").node())));
        }
        for (var column : storage.at("retained").entries()) {
            String name = column.text("column", null);
            var sources = Collections.unmodifiableSet(column.texts("sources"));
            // A column can have a question in one shape of the source and none in another.
            boolean owned = owners.getOrDefault(name, List.of()).stream()
                    .anyMatch(field -> field.sources().isEmpty() || sources.isEmpty() || !Collections.disjoint(field.sources(), sources));
            if (reserved.contains(name) && !set.contains(name) || owned) throw column.at("column").error(Code.REFERENCE, "\"" + name + "\" has another purpose already");
            result.add(new Retained(name, check.message(column.at("label"), check.scope()), KeptGroup.of(column.node()), sources, column.text("default", null)));
        }
        return List.copyOf(result);
    }

    /** Text of a value that is the same in every record and therefore says nothing about one, null for every other value. */
    private static String constant(JsonNode value) {
        return value.isValueNode() && !value.isNull() ? value.asText() : null;
    }
}

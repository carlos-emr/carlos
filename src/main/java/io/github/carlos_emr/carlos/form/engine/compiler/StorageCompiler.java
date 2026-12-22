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
package io.github.carlos_emr.carlos.form.engine.compiler;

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
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Checks the storage file: one place for each question and no column with two owners. Live columns are checked by the backend. */
final class StorageCompiler {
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
        var backend = Backend.valueOf(storage.text("backend", "").toUpperCase(Locale.ROOT));
        if (backend == Backend.GENERIC) {
            return new Storage(backend, null, null, Map.of(), Map.of(), Map.of(), List.of(), false);
        }
        var record = record(storage.at("record"));
        if (record.page() != null && backend == Backend.CONTINUED) throw storage.at("record").at("page").error(Code.UNSUPPORTED, "needs the backend \"mapped\"");
        for (var child : storage.at("children").entries()) children.put(child.key(), child(child));
        for (var child : storage.at("children").entries()) {
            if (child.at("longer").exists() && !children.containsKey(child.text("longer", null))) throw child.at("longer").unknown("child");
        }
        var reserved = reserved(record);
        var fields = fields(record, reserved);
        var columns = new LinkedHashMap<String, FixedColumn>();
        for (var column : storage.at("columns").entries()) {
            if (!reserved.add(column.key()) || owners.containsKey(column.key())) throw column.error(Code.REFERENCE, "\"" + column.key() + "\" has another purpose already");
            columns.put(column.key(), new FixedColumn(column.key(), "revision".equals(column.text("set", null)),
                    check.shown(column.at("value"), check.scope()), codec(column)));
        }
        return new Storage(backend, storage.text("source", null), record, Collections.unmodifiableMap(children), Collections.unmodifiableMap(fields),
                Collections.unmodifiableMap(columns), retained(reserved), storage.flag("xmlArchive", false));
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
        return new SavedPage(page.text("column", null), Collections.unmodifiableMap(codes));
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
        if (kind == Child.Kind.ROWS) {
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
                child.text("longer", null), child.flag("optional", false));
    }

    // ---- answers

    private Map<String, Field> fields(RecordColumns record, Set<String> reserved) throws SpecException {
        var questions = check.scope().names().questions();
        var result = new LinkedHashMap<String, Field>();
        for (var entry : storage.at("fields").entries()) {
            var question = questions.get(entry.key());
            if (question == null && otherQuestions.contains(entry.key())) continue;
            if (question == null) throw entry.unknown("question");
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
        }
        for (var question : questions.values()) {
            if (!result.containsKey(question.linkId()) && !isMoment(record.created(), question.linkId()) && !isMoment(record.edited(), question.linkId())) {
                throw storage.at("fields").error(Code.COVERAGE, "\"" + question.linkId() + "\" has no field");
            }
        }
        return result;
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
        if (child.exists() && key.size() != (target.kind() == Child.Kind.ROWS ? 1 : target.key().size())) throw field.at("key").error(Code.SCHEMA, "does not have the parts of the child's key");
        String group = target == null ? null : target.group();
        if (question.group() == null ? group != null : !question.group().equals(group)) {
            throw field.error(Code.REFERENCE, question.group() == null ? "is not repeated and cannot be stored in rows" : "belongs in the rows of \"" + question.group() + '"');
        }
        if (target != null && target.kind() == Child.Kind.FLAGS && question.type() != Type.BOOLEAN) throw field.error(Code.TYPE, "is not a yes or no question");
        var codec = codec(field);
        if ((codec == Codec.FLAG || codec == Codec.FLAG_TEXT) && question.type() != Type.BOOLEAN) throw field.at("codec").error(Code.TYPE, "belongs to a yes or no question");
        var own = codec == Codec.INTEGER || codec == Codec.DECIMAL ? Type.DECIMAL : codec == Codec.DATE ? Type.DATE : null;
        if (own != null && !question.readOnly() && (question.type() == Type.STRING || question.type() == Type.TEXT)) {
            throw field.at("codec").error(Code.TYPE, "belongs to a question of type " + own.name().toLowerCase(Locale.ROOT) + ", because such a column refuses other typed text");
        }
        if (codec == Codec.FLAG_TEXT && !field.at("yes").exists()) throw field.error(Code.SCHEMA, "needs \"yes\", the stored text of a chosen answer");
        return new Field(question.linkId(), field.text("column", null), child.text(), List.copyOf(key), codec, field.text("yes", null), field.text("no", null),
                field.text("cleared", null), field.text("unset", null), field.text("format", null), field.flag("ignoreCase", false),
                Collections.unmodifiableSet(field.texts("sources")), field.flag("immutable", false));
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

    private List<Retained> retained(Set<String> reserved) throws SpecException {
        var result = new ArrayList<Retained>();
        for (var column : storage.at("retained").entries()) {
            String name = column.text("column", null);
            var sources = Collections.unmodifiableSet(column.texts("sources"));
            // A column can have a question in one shape of the source and none in another.
            boolean owned = owners.getOrDefault(name, List.of()).stream()
                    .anyMatch(field -> field.sources().isEmpty() || sources.isEmpty() || !Collections.disjoint(field.sources(), sources));
            if (reserved.contains(name) || owned) throw column.at("column").error(Code.REFERENCE, "\"" + name + "\" has another purpose already");
            result.add(new Retained(name, check.message(column.at("label"), check.scope()), KeptGroup.of(column.node()), sources, column.text("default", null)));
        }
        return List.copyOf(result);
    }
}

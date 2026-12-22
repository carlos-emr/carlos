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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import io.github.carlos_emr.carlos.form.engine.expression.DefaultExpressionCompiler;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Reference.Kind;
import io.github.carlos_emr.carlos.form.engine.expression.ExpressionScope;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.JsonControl;
import io.github.carlos_emr.carlos.form.engine.plan.Message;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.plan.Reports;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Makes a plan from short authoring JSON for a test of the lifecycle. It does not check a package: that is what the
 * compiler and its tests are for.
 */
final class PlanReader {
    static final ObjectMapper JSON = new ObjectMapper().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    private static final JsonNode NONE = JsonNodeFactory.instance.objectNode();
    /** Facts with a type of their own; every other one is text. */
    static final Map<String, ValueType> FACTS = Map.of("today", ValueType.DATE, "patient.birthDate", ValueType.DATE, "chart.weight", ValueType.DECIMAL);

    private final Map<String, Question> questions = new LinkedHashMap<>();
    private final Map<String, FormPlan.Group> groups = new LinkedHashMap<>();
    private final Map<String, ValueType> derivedTypes = new HashMap<>();
    private final Map<String, Registration.Parameter> parameters = new HashMap<>();
    private final Scope scope = new Scope(null);

    static FormPlan sample(String id) {
        try {
            Path folder = Path.of(PlanReader.class.getResource("/native-forms/samples/authoring/" + id).toURI());
            Map<String, JsonNode> files = new HashMap<>();
            for (String name : List.of("form", "layout", "behaviour", "registration", "reports", "storage")) files.put(name, JSON.readTree(folder.resolve(name + ".json").toFile()));
            var locales = new HashMap<String, Map<String, String>>();
            try (var languages = Files.list(folder.resolve("locale"))) {
                for (Path file : languages.toList()) {
                    var texts = new HashMap<String, String>();
                    JSON.readTree(file.toFile()).path("messages").properties().forEach(text -> texts.put(text.getKey(), text.getValue().asText()));
                    locales.put(file.getFileName().toString().replace(".json", ""), texts);
                }
            }
            return new PlanReader().read(files, locales, "f".repeat(63) + "1");
        } catch (Exception failure) {
            throw new IllegalStateException("Sample " + id + " cannot be read", failure);
        }
    }

    /** {@code form} is one JSON object with the members {@code id}, {@code pages}, {@code controls}, {@code behaviour}, {@code registration}, {@code storage} and {@code reports}. */
    static FormPlan of(String form, String manifest) {
        try {
            JsonNode all = JSON.readTree(form);
            var layout = JSON.createObjectNode();
            layout.set("controls", all.path("controls"));
            layout.set("pages", all.path("layoutPages"));
            var texts = new HashMap<String, String>();
            all.path("messages").properties().forEach(text -> texts.put(text.getKey(), text.getValue().asText()));
            return new PlanReader().read(Map.of("form", all, "layout", layout, "behaviour", all.path("behaviour"), "registration", all.path("registration"),
                    "reports", all.path("reports").isMissingNode() ? NONE : all.path("reports"), "storage", all.path("storage")), Map.of("en", texts), manifest);
        } catch (IOException | SpecException failure) {
            throw new IllegalStateException(failure.getMessage(), failure);
        }
    }

    private FormPlan read(Map<String, JsonNode> files, Map<String, Map<String, String>> locales, String manifest) throws SpecException {
        JsonNode form = files.get("form");
        JsonNode layout = files.get("layout");
        JsonNode behaviour = files.get("behaviour");
        JsonNode registration = files.get("registration");
        registration.path("parameters").properties().forEach(entry -> parameters.put(entry.getKey(),
                new Registration.Parameter(entry.getValue().path("type").asText("text"), entry.getValue().path("maxLength").asInt(100), Set.of())));
        var pageIds = new ArrayList<String>();
        for (int i = 0; i < form.path("pages").size(); i++) {
            String page = layout.path("pages").path(i).path("id").asText("page-" + (i + 1));
            pageIds.add(page);
            for (JsonNode item : form.path("pages").path(i).path("items")) {
                if (!"group".equals(item.path("type").asText())) {
                    question(item, page, null, layout);
                    continue;
                }
                var members = new ArrayList<String>();
                for (JsonNode member : item.path("items")) {
                    question(member, page, item.path("id").asText(), layout);
                    members.add(member.path("id").asText());
                }
                groups.put(item.path("id").asText(), new FormPlan.Group(item.path("id").asText(), item.path("text").asText(), page, members, item.path("max").asInt()));
            }
        }
        var pages = new ArrayList<FormPlan.Page>();
        for (int i = 0; i < pageIds.size(); i++) pages.add(new FormPlan.Page(pageIds.get(i), null, expression(layout.path("pages").path(i).path("when"), scope)));
        String id = form.path("id").asText();
        return new FormPlan(id, form.path("edition").asText("1"), form.path("release").asText("1.0.0"), "1.0.0", form.path("title").asText(id),
                form.path("language").asText("en"), null, manifest, Map.copyOf(questions), groups, pages, layout, Map.of(), registration(registration),
                behaviour(behaviour), storage(files.get("storage")), reports(files.get("reports")), locales, Map.of(), Set.of(), Map.of());
    }

    private void question(JsonNode item, String page, String group, JsonNode layout) {
        String id = item.path("id").asText();
        var options = new ArrayList<Question.Option>();
        for (JsonNode option : item.path("options")) options.add(new Question.Option("", option.path("code").asText(), option.path("display").asText()));
        JsonNode control = layout.path("controls").path(id);
        questions.put(id, new Question(id, Question.Type.valueOf(item.path("type").asText().toUpperCase(Locale.ROOT)), item.path("text").asText(id), page, group,
                options, item.path("required").asBoolean(), item.path("readOnly").asBoolean(), item.path("maxLength").asInt(),
                new JsonControl(control.path("control").asText("text"), control.isObject() ? control : NONE)));
    }

    private Behaviour behaviour(JsonNode file) throws SpecException {
        for (var entry : file.path("derived").properties()) {
            derivedTypes.put(entry.getKey(), ValueType.valueOf(entry.getValue().path("type").asText("decimal").toUpperCase(Locale.ROOT)));
        }
        var derived = new LinkedHashMap<String, Expression>();
        for (var entry : file.path("derived").properties()) derived.put(entry.getKey(), expression(entry.getValue().path("value"), scope));
        var calculations = new LinkedHashMap<String, Behaviour.Calculation>();
        for (JsonNode each : file.path("calculations")) {
            String item = each.path("item").asText();
            calculations.put(item, new Behaviour.Calculation(item, expression(each.path("value"), scope(item)), !"command".equals(each.path("mode").asText()),
                    !"allowed".equals(each.path("override").asText()), each.path("missing").asText("clear")));
        }
        var prefill = new ArrayList<Behaviour.Prefill>();
        for (JsonNode each : file.path("prefill")) {
            prefill.add(new Behaviour.Prefill(each.path("item").asText(), expression(each.path("value"), scope), expression(each.path("when"), scope),
                    each.path("record").asText("always"), each.path("overflow").asText("refuse"), message(each.path("missing"), scope)));
        }
        var live = new LinkedHashMap<String, Expression>();
        for (var entry : file.path("live").properties()) live.put(entry.getKey(), expression(entry.getValue(), scope));
        Behaviour.ChartRefresh refresh = null;
        if (file.has("chartRefresh")) {
            var items = new ArrayList<Behaviour.RefreshItem>();
            for (JsonNode each : file.path("chartRefresh").path("items")) {
                items.add(new Behaviour.RefreshItem(each.path("item").asText(), expression(each.path("value"), scope), message(each.path("label"), scope), true));
            }
            refresh = new Behaviour.ChartRefresh(file.path("chartRefresh").path("mode").asText("offer"), null, items);
        }
        var choices = new ArrayList<Behaviour.Choice>();
        for (JsonNode each : file.path("choices")) {
            choices.add(new Behaviour.Choice(texts(each.path("members")), "mirror".equals(each.path("relation").asText()), each.path("required").asBoolean(),
                    message(each.path("label"), scope)));
        }
        var dependencies = new ArrayList<Behaviour.Dependency>();
        for (JsonNode each : file.path("dependencies")) {
            List<String> items = texts(each.path("items"));
            Scope local = scope(items.getFirst());
            dependencies.add(new Behaviour.Dependency(items, expression(each.path("when"), local),
                    Behaviour.Dependency.Effects.valueOf(each.path("effect").asText().toUpperCase(Locale.ROOT)), "clear".equals(each.path("otherwise").asText()),
                    each.has("on") ? Set.copyOf(texts(each.path("on"))) : Set.of("complete"), message(each.path("message"), local)));
        }
        var copies = new ArrayList<Behaviour.Copy>();
        for (JsonNode each : file.path("copies")) {
            copies.add(new Behaviour.Copy(each.path("from").asText(), each.path("to").asText(), expression(each.path("when"), scope)));
        }
        var checks = new ArrayList<Behaviour.Check>();
        for (JsonNode each : file.path("checks")) {
            List<String> items = texts(each.path("items"));
            Scope local = items.isEmpty() ? scope : scope(items.getFirst());
            checks.add(new Behaviour.Check(each.path("id").asText(), expression(each.path("valid"), local), items,
                    Behaviour.Check.Severity.valueOf(each.path("severity").asText("error").toUpperCase(Locale.ROOT)),
                    each.has("on") ? Set.copyOf(texts(each.path("on"))) : Set.of("save", "complete"), !"always".equals(each.path("scope").asText()),
                    message(each.path("message"), local)));
        }
        var operations = new LinkedHashMap<String, Behaviour.OperationUse>();
        for (var entry : file.path("operations").properties()) {
            JsonNode use = entry.getValue();
            operations.put(entry.getKey(), new Behaviour.OperationUse(entry.getKey(), use.path("operation").asText(), input(use.path("input"), scope),
                    "open".equals(use.path("load").asText()), expression(use.path("when"), scope), message(use.path("unavailable"), scope)));
        }
        var effects = new ArrayList<Behaviour.Effect>();
        for (JsonNode each : file.path("effects")) {
            Scope local = each.has("row") ? new Scope(each.path("row").asText()) : scope;
            effects.add(new Behaviour.Effect(each.path("id").asText(), each.path("operation").asText(), Set.copyOf(texts(each.path("on"))),
                    expression(each.path("when"), local), Set.copyOf(texts(each.path("edited"))), input(each.path("input"), local)));
        }
        JsonNode lifecycle = file.path("lifecycle");
        boolean closes = lifecycle.path("readOnlyAfterSave").asBoolean();
        var submissions = new LinkedHashMap<String, Behaviour.Submission>();
        submissions.put("save", new Behaviour.Submission("save", false, "stay", closes));
        submissions.put("saveExit", new Behaviour.Submission("saveExit", true, "exit", closes));
        var links = new LinkedHashMap<String, Behaviour.Link>();
        for (var entry : file.path("links").properties()) {
            var with = new HashMap<String, Expression>();
            for (var value : entry.getValue().path("with").properties()) with.put(value.getKey(), expression(value.getValue(), scope));
            links.put(entry.getKey(), new Behaviour.Link(entry.getValue().path("to").asText(), with, null, 0, 0));
        }
        return new Behaviour(prefill, live, refresh, derived, calculations, choices, dependencies, copies, checks, operations, effects, submissions,
                new Behaviour.Lifecycle(lifecycle.path("autosave").path("mode").asText("off"), 60, false, closes, message(lifecycle.path("encounterText"), scope)),
                links, order(derived, calculations, copies), file);
    }

    /** What is read comes before what reads it. */
    private static List<String> order(Map<String, Expression> derived, Map<String, Behaviour.Calculation> calculations, List<Behaviour.Copy> copies) {
        var order = new LinkedHashSet<String>();
        derived.keySet().forEach(name -> visit("derived:" + name, derived, calculations, copies, order, new HashSet<>()));
        calculations.keySet().forEach(name -> visit(name, derived, calculations, copies, order, new HashSet<>()));
        return List.copyOf(order);
    }

    private static void visit(String node, Map<String, Expression> derived, Map<String, Behaviour.Calculation> calculations, List<Behaviour.Copy> copies,
                              Set<String> order, Set<String> open) {
        if (order.contains(node) || !open.add(node)) return;
        Expression expression = node.startsWith("derived:") ? derived.get(node.substring(8)) : calculations.containsKey(node) ? calculations.get(node).value() : null;
        if (expression != null) {
            expression.references().forEach(reference -> visit(reference.kind() == Kind.DERIVED ? "derived:" + reference.name() : reference.name(),
                    derived, calculations, copies, order, open));
        }
        copies.stream().filter(copy -> copy.to().equals(node)).forEach(copy -> visit(copy.from(), derived, calculations, copies, order, open));
        if (expression != null) order.add(node);
    }

    private Registration registration(JsonNode file) {
        var entries = new ArrayList<Registration.Entry>();
        for (JsonNode each : file.path("entries")) {
            entries.add(new Registration.Entry(each.path("id").asText(), each.path("label").asText(), Set.of(), new Registration.Menu(true, 1), Map.of(),
                    each.path("page").textValue(), Map.of()));
        }
        JsonNode access = file.path("access");
        var require = new ArrayList<Registration.Privilege>();
        for (JsonNode each : access.path("require")) require.add(new Registration.Privilege(each.path("object").asText(), true, each.path("write").asBoolean()));
        return new Registration(Map.of(), entries, Set.of(), Set.of(), List.of(), parameters, 0, 0,
                new Registration.Access(require, Set.copyOf(texts(access.path("denyWhenExcluded"))), access.path("authorOnly").asBoolean()),
                "longitudinal".equals(file.path("capture").asText()), List.of(), Set.of(), null, null, null);
    }

    private Storage storage(JsonNode file) throws SpecException {
        var columns = new LinkedHashMap<String, Storage.FixedColumn>();
        for (var entry : file.path("columns").properties()) {
            columns.put(entry.getKey(), new Storage.FixedColumn(entry.getKey(), entry.getValue().path("perRevision").asBoolean(true),
                    expression(entry.getValue().path("value"), scope), Storage.Codec.TEXT));
        }
        return new Storage(Storage.Backend.valueOf(file.path("backend").asText("GENERIC")), file.path("source").textValue(), null, Map.of(), Map.of(), columns, List.of(), false);
    }

    private static Reports reports(JsonNode file) {
        var reports = new LinkedHashMap<String, Reports.Report>();
        for (var entry : file.path("reports").properties()) {
            var selections = new LinkedHashMap<String, Reports.Selection>();
            for (JsonNode each : entry.getValue().path("selections")) {
                selections.put(each.path("id").asText(), new Reports.Selection(each.path("id").asText(), null, List.of(), null));
            }
            reports.put(entry.getKey(), new Reports.Report(entry.getKey(), null, null, "current".equals(entry.getValue().path("shows").asText()), entry.getValue(), selections));
        }
        return new Reports(reports, NONE, Map.of());
    }

    private Map<String, Object> input(JsonNode source, Scope local) throws SpecException {
        var input = new LinkedHashMap<String, Object>();
        for (var entry : source.properties()) {
            JsonNode value = entry.getValue();
            input.put(entry.getKey(), value.isObject() ? expression(value, local) : value);
        }
        return input;
    }

    private Expression expression(JsonNode source, Scope local) throws SpecException {
        return source.isMissingNode() ? null : new DefaultExpressionCompiler().compile(source, local, null, "test.json", "");
    }

    private Message message(JsonNode source, Scope local) throws SpecException {
        if (source.isMissingNode()) return null;
        if (source.isTextual()) return Message.of(source.asText());
        if (!source.has("text") || !source.path("text").isTextual()) return new Message(null, null, expression(source, local), Map.of());
        var with = new HashMap<String, Expression>();
        for (var entry : source.path("with").properties()) with.put(entry.getKey(), expression(entry.getValue(), local));
        return new Message(null, source.path("text").asText(), null, with);
    }

    private static List<String> texts(JsonNode list) {
        var texts = new ArrayList<String>();
        list.forEach(each -> texts.add(each.asText()));
        return texts;
    }

    private Scope scope(String item) {
        Question question = questions.get(item);
        return question == null || question.group() == null ? scope : new Scope(question.group());
    }

    private final class Scope implements ExpressionScope {
        private final String group;

        private Scope(String group) {
            this.group = group;
        }

        @Override
        public ValueType item(String linkId) {
            Question question = questions.get(linkId);
            return question == null || question.group() != null && !question.group().equals(group) ? null : question.valueType();
        }

        @Override
        public ValueType column(String linkId) {
            Question question = questions.get(linkId);
            return question == null || question.group() == null ? null : question.valueType().list();
        }

        @Override
        public ValueType fact(String name) {
            return FACTS.getOrDefault(name, ValueType.TEXT);
        }

        @Override
        public ValueType derived(String name) {
            return derivedTypes.get(name);
        }

        @Override
        public ValueType result(String operation, String field) {
            return field == null ? ValueType.ROWS : field.startsWith("text") ? ValueType.TEXT : ValueType.DECIMAL;
        }

        @Override
        public ValueType parameter(String name) {
            return parameters.containsKey(name) ? ValueType.TEXT : null;
        }

        @Override
        public ValueType variable(String name, String field) {
            return null;
        }

        @Override
        public ExpressionScope inside(String inner) {
            return new Scope(inner);
        }

        @Override
        public boolean isGroup(String linkId) {
            return groups.containsKey(linkId);
        }
    }
}

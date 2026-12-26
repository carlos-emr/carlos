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
package io.github.carlos_emr.carlos.form.engine.report;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import io.github.carlos_emr.carlos.form.engine.expression.DefaultExpressionCompiler;
import io.github.carlos_emr.carlos.form.engine.expression.EvaluationContext;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.ExpressionScope;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.expression.Values;
import io.github.carlos_emr.carlos.form.engine.operation.DeclaredOperations;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.JsonControl;
import io.github.carlos_emr.carlos.form.engine.plan.Message;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.plan.Reports;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/** A small form plan written in JSON, with the real expression compiler, and a context that reads the given answers. */
final class ReportFixture {
    static final JsonMapper JSON = JsonMapper.builder().configure(com.fasterxml.jackson.core.JsonParser.Feature.ALLOW_SINGLE_QUOTES, true)
            .configure(com.fasterxml.jackson.core.JsonParser.Feature.ALLOW_UNQUOTED_FIELD_NAMES, true)
            .enable(com.fasterxml.jackson.databind.DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();
    final FormPlan plan;
    final Map<String, Object> facts = new HashMap<>();
    final Map<String, List<Map<String, Object>>> results = new HashMap<>();
    /** Reasons by operation. Its rows are missing, as the engine gives them to an expression. */
    final Map<String, String> unavailable = new HashMap<>();
    final Map<ReportRequest.Cell, String> remarks = new HashMap<>();
    LocalDate edited = LocalDate.of(2026, 12, 3);
    /** Release that saved the first revision; null when it could not be read. */
    String firstRelease = "1.0.0";

    /**
     * @param questions {@code {id: {type, text, page, group, options: {code: display}, control, source}}}
     * @param media files by asset path; anything that starts with %PDF is a PDF, everything else a PNG
     */
    ReportFixture(String questions, String reports, Map<String, byte[]> media, Path folder) {
        this(questions, reports, media, folder, Map.of());
    }

    ReportFixture(String questions, String reports, Map<String, byte[]> media, Path folder, Map<String, Map<String, String>> locales) {
        try {
            var known = new LinkedHashMap<String, Question>();
            var groups = new LinkedHashMap<String, FormPlan.Group>();
            var pages = new LinkedHashMap<String, FormPlan.Page>();
            for (var entry : JSON.readTree(questions).properties()) {
                JsonNode node = entry.getValue();
                var options = new ArrayList<Question.Option>();
                node.path("options").properties().forEach(option -> options.add(new Question.Option("", option.getKey(), option.getValue().asText())));
                String group = node.path("group").asText(null);
                String page = node.path("page").asText("one");
                var type = Question.Type.valueOf(node.path("type").asText("string").toUpperCase(Locale.ROOT));
                String usual = switch (type) {
                    case BOOLEAN -> "checkbox";
                    case TEXT -> "textarea";
                    case CHOICE -> "select";
                    case DATE -> "date";
                    case DECIMAL -> "number";
                    case STRING -> "text";
                };
                JsonControl control = new JsonControl(node.path("control").asText(usual), node.has("source") ? node.get("source") : JSON.createObjectNode());
                known.put(entry.getKey(), new Question(entry.getKey(), type,
                        node.path("text").asText(null), page, group, options, false, false, 0, control));
                if (group != null) groups.putIfAbsent(group, new FormPlan.Group(group, "Group " + group, page, List.of(), 0));
                pages.putIfAbsent(page, new FormPlan.Page(page, Message.of("Page " + page), null));
            }
            var assets = new HashMap<String, FormPlan.Asset>();
            for (var entry : media.entrySet()) {
                Path file = folder.resolve(entry.getKey().replace('/', '_'));
                Files.write(file, entry.getValue());
                assets.put(entry.getKey(), new FormPlan.Asset(entry.getKey(), HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(entry.getValue())),
                        entry.getValue()[0] == '%' ? "application/pdf" : "image/png", file));
            }
            JsonNode source = JSON.readTree(reports);
            var calculated = new LinkedHashMap<String, Expression>();
            for (var entry : source.path("derived").properties()) {
                String at = "/derived/" + entry.getKey() + "/value";
                calculated.put(entry.getKey(), new DefaultExpressionCompiler().compile(entry.getValue().path("value"), new Scope(known, null, calculated), null, "behaviour.json", at));
            }
            var expressions = new Walk(new Scope(known, null, calculated)).run(source);
            var found = new LinkedHashMap<String, Reports.Report>();
            source.path("reports").properties().forEach(entry -> {
                var selections = new LinkedHashMap<String, Reports.Selection>();
                entry.getValue().path("selections").properties().forEach(selection -> {
                    var sheets = new ArrayList<String>();
                    selection.getValue().path("sheets").forEach(sheet -> sheets.add(sheet.asText()));
                    selections.put(selection.getKey(), new Reports.Selection(selection.getKey(), Message.of(selection.getValue().path("label").asText()), sheets,
                            expressions.get("/reports/" + entry.getKey() + "/selections/" + selection.getKey() + "/when")));
                });
                found.put(entry.getKey(), new Reports.Report(entry.getKey(), message(entry.getValue().path("title")), "file",
                        "current".equals(entry.getValue().path("shows").asText()), entry.getValue(), selections));
            });
            var choices = new ArrayList<Behaviour.Choice>();
            for (JsonNode choice : source.path("choices")) choices.add(new Behaviour.Choice(choice.path("members").valueStream().map(JsonNode::asText).toList(), choice.path("mirror").asBoolean(), false, null));
            var behaviour = choices.isEmpty() && calculated.isEmpty() ? null : new Behaviour(List.of(), Map.of(), null, calculated, Map.of(), choices, List.of(), List.of(), List.of(), Map.of(), List.of(), Map.of(), null, Map.of(), List.of(), null, List.of());
            plan = new FormPlan("fake", "1", "1.0.0", "1", "FAKE form", "en", "CA", "0".repeat(64), known, groups, List.copyOf(pages.values()), JSON.createObjectNode(),
                    Map.of(), null, behaviour, null, new Reports(found, source.path("plots"), expressions), locales, Map.of(), Set.of(), assets);
        } catch (IOException | java.security.NoSuchAlgorithmException | SpecException error) {
            throw new IllegalStateException(error);
        }
    }

    /** A compiled package. Facts that a test does not name have an ordinary value of their type. */
    ReportFixture(FormPlan plan) {
        this.plan = plan;
        var types = DeclaredOperations.facts();
        for (var read : Stream.concat(plan.reports().expressions().values().stream(), plan.behaviour().derived().values().stream()).flatMap(rule -> rule.references().stream()).toList()) {
            if (read.kind() == Expression.Reference.Kind.FACT) facts.put(read.name(), usual(types.type(read.name())));
        }
    }

    private static Object usual(ValueType type) {
        return switch (type) {
            case DATE -> LocalDate.of(1992, 3, 14);
            case DECIMAL -> BigDecimal.TEN;
            case BOOLEAN -> true;
            case TEXT -> "FAKE-fact";
            default -> List.of("FAKE-fact");
        };
    }

    private static Message message(JsonNode node) {
        return node.has("text") ? new Message(null, node.get("text").asText(), null, Map.of()) : Message.of(node.asText());
    }

    /** Answers by link id. A list holds the rows of a group; {@code raw:} marks a value that its question cannot express. */
    static Answers answers(Map<String, Object> source) {
        var values = new LinkedHashMap<String, Answer>();
        var rows = new LinkedHashMap<String, List<Answers.Row>>();
        source.forEach((id, value) -> {
            if (value instanceof List<?> list) {
                var group = new ArrayList<Answers.Row>();
                for (Object row : list) {
                    var cells = new LinkedHashMap<String, Answer>();
                    ((Map<?, ?>) row).forEach((key, cell) -> cells.put((String) key, answer(cell)));
                    group.add(new Answers.Row("k" + group.size(), cells));
                }
                rows.put(id, group);
            } else values.put(id, answer(value));
        });
        return new Answers(values, rows);
    }

    private static Answer answer(Object value) {
        if (value instanceof String text && text.startsWith("raw:")) return new Answer(Answer.State.UNREPRESENTED, text.substring(4));
        return Answer.of(value == null ? null : value.toString());
    }

    ReportRequest request(String report, String selection, Map<String, Object> answers) {
        return request(report, selection, answers, List.of(), false, "en");
    }

    ReportRequest request(String report, String selection, Map<String, Object> answers, List<ReportRequest.Kept> undisplayed, boolean unsaved, String language) {
        Answers stored = answers(answers);
        return new ReportRequest(plan, report, selection, stored, new Context(stored, null), undisplayed, unavailable, remarks,
                unsaved ? plan.questions().keySet() : Set.of(), Set.of(), language);
    }

    /** Reads the answers as the engine does: a blank, null or unrepresented answer is missing. */
    private final class Context implements EvaluationContext {
        private final Answers answers;
        private final Map<String, Object> row;

        Context(Answers answers, Map<String, Object> row) {
            this.answers = answers;
            this.row = row;
        }

        private Object value(String linkId, Answer answer) {
            if (answer == null || answer.state() != Answer.State.VALUE) return null;
            Question question = plan.questions().get(linkId);
            // Null for a text column with other words than the number or the date that it normally holds.
            return switch (question.valueType()) {
                case BOOLEAN -> Boolean.valueOf(answer.text());
                // Only a text column has a date as people write it.
                case DATE -> Values.date(answer.text(), question.type() == Question.Type.DATE ? "year-first" : question.control().source().path("date").path("order").asText("year-first"));
                case DECIMAL -> Values.number(answer.text());
                default -> answer.text();
            };
        }

        @Override
        public Object item(String linkId) {
            return row != null && row.containsKey(linkId) ? row.get(linkId) : value(linkId, answers.values().get(linkId));
        }

        @Override
        public String written(String linkId) {
            Answer answer = answers.values().get(linkId);
            return answer != null && answer.isRecorded() ? answer.text() : null;
        }

        @Override
        public List<Object> column(String linkId) {
            return rows(plan.questions().get(linkId).group()).stream().map(cells -> cells.get(linkId)).toList();
        }

        @Override
        public Object stored(String linkId) {
            return item(linkId);
        }

        @Override
        public Object fact(String name) {
            return facts.get(name);
        }

        @Override
        public Object derived(String name) {
            return plan.behaviour().derived().get(name).evaluate(this);
        }

        @Override
        public Object result(String operation, String field) {
            var found = unavailable.containsKey(operation) ? null : results.get(operation);
            return field == null || found == null ? found : found.isEmpty() ? null : found.getFirst().get(field);
        }

        @Override
        public Object parameter(String name) {
            return null;
        }

        @Override
        public Object variable(String name) {
            return null;
        }

        @Override
        public Object record(String name) {
            return switch (name) {
                case "edited" -> edited;
                case "id" -> "7";
                case "firstRelease" -> firstRelease;
                default -> null;
            };
        }

        @Override
        public String submission() {
            return null;
        }

        @Override
        public List<Map<String, Object>> rows(String group) {
            return answers.rows().getOrDefault(group, List.of()).stream().map(stored -> {
                Map<String, Object> cells = new LinkedHashMap<>();
                plan.questions().values().stream().filter(question -> group.equals(question.group()))
                        .forEach(question -> cells.put(question.linkId(), value(question.linkId(), stored.values().get(question.linkId()))));
                return cells;
            }).toList();
        }

        @Override
        public EvaluationContext at(Map<String, Object> cells) {
            return new Context(answers, cells);
        }

        @Override
        public ZoneId zone() {
            return ZoneId.of("America/Toronto");
        }

        @Override
        public Locale locale() {
            return Locale.CANADA;
        }
    }

    /** Facts are text, or a date when their name says so; the operations {@code list} and {@code readings} have rows with text fields of any name. */
    private record Scope(Map<String, Question> questions, String group, Map<String, Expression> derived) implements ExpressionScope {
        @Override
        public ValueType item(String linkId) {
            Question question = questions.get(linkId);
            if (question == null || question.group() != null && !question.group().equals(group)) return null;
            return type(question);
        }

        private static ValueType type(Question question) {
            return switch (question.type()) {
                case BOOLEAN -> ValueType.BOOLEAN;
                case DATE -> ValueType.DATE;
                case DECIMAL -> ValueType.DECIMAL;
                default -> ValueType.TEXT;
            };
        }

        @Override
        public ValueType column(String linkId) {
            Question question = questions.get(linkId);
            return question == null || question.group() == null ? null : type(question).list();
        }

        @Override
        public ValueType fact(String name) {
            return name.endsWith("Date") ? ValueType.DATE : ValueType.TEXT;
        }

        @Override
        public ValueType derived(String name) {
            return derived.containsKey(name) ? derived.get(name).type() : null;
        }

        @Override
        public ValueType result(String operation, String field) {
            return Set.of("list", "readings").contains(operation) ? field == null ? ValueType.ROWS : ValueType.TEXT : null;
        }

        @Override
        public ValueType parameter(String name) {
            return null;
        }

        @Override
        public ValueType variable(String name, String field) {
            return field == null ? null : ValueType.TEXT;
        }

        @Override
        public boolean isNumber(Expression.Reference reference) {
            return false;
        }

        @Override
        public ExpressionScope inside(String inner) {
            return new Scope(questions, inner, derived);
        }

        @Override
        public boolean isGroup(String linkId) {
            return questions.values().stream().anyMatch(question -> linkId.equals(question.group()));
        }
    }

    /** Compiles every expression of a reports file under its JSON pointer, as the package compiler does. */
    private static final class Walk {
        private static final Set<String> CONDITIONS = Set.of("when", "refuseWhen");
        private final Map<String, Expression> found = new HashMap<>();
        private final Scope outer;

        Walk(Scope outer) {
            this.outer = outer;
        }

        Map<String, Expression> run(JsonNode reports) throws SpecException {
            node(reports.path("reports"), "/reports", outer);
            node(reports.path("plots"), "/plots", outer);
            return found;
        }

        private void node(JsonNode node, String pointer, Scope scope) throws SpecException {
            Scope inner = scope;
            JsonNode from = node.path("from");
            if (from.isObject()) {
                Expression.Reference source = new DefaultExpressionCompiler().compile(from, scope, ValueType.ROWS, "reports.json", pointer + "/from").source();
                if (source.kind() == Expression.Reference.Kind.GROUP) inner = new Scope(scope.questions(), source.name(), scope.derived());
            }
            if (node.path("kind").asText().equals("repeat")) inner = new Scope(scope.questions(), node.path("group").asText(), scope.derived());
            for (var entry : node.properties()) {
                String name = entry.getKey();
                String at = pointer + '/' + name;
                JsonNode child = entry.getValue();
                boolean point = !node.has("kind") && !node.has("from") && !node.has("min") && !node.has("series") && node.has("x") || node.has("from") && !node.has("kind");
                if (CONDITIONS.contains(name)) compile(child, inner, ValueType.BOOLEAN, at);
                else if (name.equals("value") || (name.equals("x") || name.equals("y")) && point && !pointer.endsWith("/marks") && isPlotPoint(pointer)) compile(child, inner, null, at);
                else if (name.equals("from") && child.isObject()) compile(child, scope, ValueType.ROWS, at);
                else if (name.equals("with")) for (var part : child.properties()) compile(part.getValue(), inner, null, at + '/' + part.getKey());
                else if (child.isContainerNode()) node(child, at, inner);
            }
            if (node.isArray()) for (int i = 0; i < node.size(); i++) node(node.get(i), pointer + '/' + i, scope);
        }

        private static boolean isPlotPoint(String pointer) {
            return pointer.startsWith("/plots/") && pointer.contains("/points");
        }

        private void compile(JsonNode source, Scope scope, ValueType expected, String at) throws SpecException {
            found.put(at, new DefaultExpressionCompiler().compile(source, scope, expected, "reports.json", at));
        }
    }
}

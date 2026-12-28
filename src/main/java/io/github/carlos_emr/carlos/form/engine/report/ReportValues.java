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
import com.fasterxml.jackson.databind.node.MissingNode;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.Values;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Message;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import java.math.BigDecimal;
import java.text.MessageFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Everything a report turns into text: values, package wording, answers as a reader sees them, and the engine's own words. */
final class ReportValues {
    /** Value of an expression that needs something that could not be read. */
    static final Object UNREAD = new Object();
    /** Boxes with and without a tick, as the document printer draws them. */
    static final String CHECKED = "\u2612";
    static final String UNCHECKED = "\u2610";
    private static final String WORDS = "native-forms/report";
    /** What a database returns for a date column that holds no date. */
    private static final Pattern NO_DATE = Pattern.compile("0000-00-00( 00:00:00(\\.0+)?)?");

    /** Whether a condition holds. Without what it needs nobody knows. */
    enum Holds { YES, NO, UNREAD }

    private final FormPlan plan;
    private final String language;
    private final ReportContext context;
    private final Locale locale;
    private final ResourceBundle words;
    private final boolean referenceOnlyOnOverflow;

    ReportValues(ReportRequest request) {
        plan = request.plan();
        referenceOnlyOnOverflow = request.referenceOnlyOnOverflow();
        language = Objects.requireNonNullElse(request.language(), plan.language());
        locale = Locale.forLanguageTag(language);
        words = ResourceBundle.getBundle(WORDS, locale, ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
        var reasons = new HashMap<>(request.unavailable());
        reasons.put(ReportContext.ORIGIN, word("unreadOrigin"));
        context = new ReportContext(request.context(), new ReportContext.Unread(reasons, plan));
    }

    boolean referenceOnlyOnOverflow() {
        return referenceOnlyOnOverflow;
    }

    FormPlan plan() {
        return plan;
    }

    String language() {
        return language;
    }

    ReportContext context() {
        return context;
    }

    /** Why the report could not get what it needed so far. */
    List<String> unread() {
        return context.unread().asked();
    }

    /** One of the engine's own phrases in the language of the form. A key without a phrase is a mistake of the engine and stops the print. */
    String word(String key, Object... arguments) {
        return new MessageFormat(words.getString(key), locale).format(arguments);
    }

    Expression expression(Located node) {
        Expression compiled = plan.reports().expressions().get(node.pointer());
        if (compiled == null) throw new IllegalStateException("reports.json " + node.pointer() + " has no compiled expression");
        return compiled;
    }

    /** {@link #UNREAD} instead of a value that would look like "none". */
    Object evaluate(Located node, ReportContext scope) {
        return node.present() ? evaluate(expression(node), node.node(), scope) : null;
    }

    private static Object evaluate(Expression expression, JsonNode source, ReportContext scope) {
        scope.unread().met();
        Object value = expression.evaluate(scope);
        return scope.unread().met() && !isDecided(source, scope) ? UNREAD : value;
    }

    /** What a plot has to say about points that it does not have, such as those that the user may not see. */
    List<String> unshown(Located plot) {
        return context.unread().unshown(drawn(plot));
    }

    /** Whether a plot also lacks something that {@link #unshown} does not name. */
    boolean isUntold(Located plot) {
        return context.unread().isUntold(drawn(plot));
    }

    private List<Expression> drawn(Located plot) {
        return plan.reports().expressions().entrySet().stream().filter(each -> each.getKey().startsWith(plot.pointer() + '/')).map(Map.Entry::getValue).toList();
    }

    /** Whether the rows of a repeating group are stored in a form that nobody can read. No rows would mean "none". */
    boolean isUnread(String group) {
        context.unread().met();
        context.rows(group);
        return context.unread().met();
    }

    /** The recorded answer in front of a value from the chart is all that is needed. */
    private static boolean isDecided(JsonNode source, ReportContext scope) {
        for (JsonNode entry : source.path("first")) {
            if (!entry.path("item").isTextual()) return false;
            if (scope.item(entry.get("item").asText()) != null) return true;
        }
        return false;
    }

    /** YES without a condition. A condition with a missing value does not hold. */
    Holds holds(Located node, String condition, ReportContext scope) {
        return node.has(condition) ? holds(evaluate(node.at(condition), scope)) : Holds.YES;
    }

    Holds holds(Expression condition) {
        return condition == null ? Holds.YES : holds(evaluate(condition, MissingNode.getInstance(), context));
    }

    private static Holds holds(Object value) {
        return value == UNREAD ? Holds.UNREAD : Boolean.TRUE.equals(value) ? Holds.YES : Holds.NO;
    }

    /** Value of an expression as text; a plain date question keeps the way its control writes dates. */
    String text(Located node, ReportContext scope) {
        return text(node, evaluate(node, scope));
    }

    String text(Located node, Object value) {
        if (value instanceof Boolean ticked && isTick(node)) return listed(ticked);
        Question question = node.node().size() == 1 ? plan.questions().get(node.node().path("item").asText()) : null;
        return value instanceof LocalDate date && question != null ? dateFormat(question).format(date) : question != null ? trimmed(text(value)) : text(value);
    }

    /** Whether an expression gives a tick as it is, of the record or of a row. A calculated yes or no is an answer. */
    private boolean isTick(Located node) {
        return (node.has("item") || node.has("field")) && expression(node).references().stream().filter(reference -> PrintedAnswers.ANSWERS.contains(reference.kind()))
                .map(reference -> plan.questions().get(reference.name())).anyMatch(question -> question != null && question.isTick());
    }

    /**
     * Without the white space at both ends, which takes room and shows nothing. The original pages stored the tabs and line breaks of
     * their own source with every text, also with an empty one.
     */
    static String trimmed(String text) {
        return Values.trim(text);
    }

    String text(Object value) {
        return switch (value) {
            case null -> "";
            case Object unread when unread == UNREAD -> word("unread");
            case BigDecimal number -> number.toPlainString();
            case Boolean flag -> word(flag ? "yes" : "no");
            case List<?> list -> list.stream().filter(Objects::nonNull).map(this::text).filter(text -> !trimmed(text).isEmpty()).collect(Collectors.joining(", "));
            default -> value.toString();
        };
    }

    String message(Located node, ReportContext scope) {
        JsonNode source = node.node();
        if (source.has("text")) return wording(source.get("text").asText(), name -> text(node.at("with").at(name), scope));
        return source.has("value") ? text(node.at("value"), scope) : source.asText("");
    }

    String message(Message message) {
        if (message == null) return "";
        if (message.literal() != null) return message.literal();
        if (message.value() != null) return text(evaluate(message.value(), MissingNode.getInstance(), context));
        return wording(message.key(), name -> message.with().containsKey(name) ? text(evaluate(message.with().get(name), MissingNode.getInstance(), context)) : "");
    }

    private String wording(String key, Function<String, String> places) {
        String text = plan.locales().getOrDefault(language, Map.of()).get(key);
        if (text == null) text = plan.locales().getOrDefault(plan.language(), Map.of()).getOrDefault(key, key);
        var result = new StringBuilder();
        int from = 0;
        for (int open; (open = text.indexOf('{', from)) >= 0 && text.indexOf('}', open) > 0; ) {
            int close = text.indexOf('}', open);
            result.append(text, from, open).append(places.apply(text.substring(open + 1, close)));
            from = close + 1;
        }
        return result.append(text.substring(from)).toString();
    }

    /** Wording of a question, or the accessible name of its control, or its link id. */
    String label(Question question) {
        if (question.text() != null && !question.text().isBlank()) return question.text();
        JsonNode label = question.control().source().get("label");
        if (label == null || label.has("value")) return question.linkId();
        return message(new Located(label, ""), context);
    }

    /** A stored value that no question expresses, as it is. The zeros of a date that was never entered say so in words. */
    String stored(String text) {
        return NO_DATE.matcher(text).matches() ? word("noDate") : text;
    }

    /** An answer as a reader sees it. A stored value that the question cannot express is shown as it is stored. */
    String shown(Question question, Answer answer) {
        if (answer == null || !answer.isRecorded()) return "";
        // Only an answer that is not recorded has no text.
        String text = Objects.requireNonNull(answer.text());
        if (answer.state() == Answer.State.UNREPRESENTED) return stored(text);
        return switch (question.type()) {
            case BOOLEAN -> word(Boolean.parseBoolean(text) ? "yes" : "no");
            case DATE -> dateFormat(question).format(LocalDate.parse(text));
            case CHOICE -> question.options().stream().filter(option -> text.equals(option.code())).map(Question.Option::display)
                    .filter(display -> display != null && !display.isBlank()).findFirst().orElse(text);
            default -> text;
        };
    }

    /**
     * An answer beside its name in a list. A tick has its mark instead of the word "Yes", because its name can be an option such as
     * "Breastfeeding: no", or can lack that word by mistake. Without a tick there is nothing to list.
     */
    String listed(Question question, Answer answer) {
        if (!question.isTick() || answer == null || answer.state() != Answer.State.VALUE) return shown(question, answer);
        return listed(Answer.YES.equals(answer));
    }

    private static String listed(boolean ticked) {
        return ticked ? CHECKED : "";
    }

    /** The same defaults as {@code datePattern} in js/native-form/model.js: paper and screen write a date the same way. */
    private static DateTimeFormatter dateFormat(Question question) {
        JsonNode date = question.control().source().path("date");
        String order = date.path("order").asText("year-first");
        String separator = date.path("separator").asText(question.type() == Question.Type.DATE ? "-" : "/");
        return DateTimeFormatter.ofPattern(String.join("'" + separator + "'", switch (order) {
            case "day-first" -> List.of("dd", "MM", "uuuu");
            case "month-first" -> List.of("MM", "dd", "uuuu");
            default -> List.of("uuuu", "MM", "dd");
        }));
    }
}

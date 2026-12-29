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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.engine.expression.Values;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/** Conversion between stored answers and the values of expressions, and the rules that a new answer has to meet. */
final class AnswerValues {
    private static final Pattern PLAIN_DECIMAL = Pattern.compile("[+-]?[0-9]{1,40}([.][0-9]{1,40})?");
    private static final Pattern ISO_DATE = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");
    private static final Pattern PARTIAL_DATE = Pattern.compile("[0-9]{4}([-/.](0?[1-9]|1[0-2]))?");
    private static final Pattern TIME = Pattern.compile("([01][0-9]|2[0-3]):[0-5][0-9]");
    private static final Pattern TIME_SECONDS = Pattern.compile("([01][0-9]|2[0-3]):[0-5][0-9]:[0-5][0-9]");
    private static final int FIRST_YEAR = 1000;
    private static final int LAST_YEAR = 9999;

    private AnswerValues() { }

    /** A broken rule: key of an engine text and its arguments, which never contain an answer. */
    record Broken(String key, List<Object> arguments) {
        Broken(String key, Object... arguments) {
            this(key, List.of(arguments));
        }
    }

    /** Value in expressions, null when the question is not answered or the text is not a value of its type. */
    static Object value(Question question, Answer answer) {
        if (answer == null || answer.state() != Answer.State.VALUE) return null;
        String text = answer.text();
        return switch (question.valueType()) {
            case BOOLEAN -> "true".equals(text) ? Boolean.TRUE : "false".equals(text) ? Boolean.FALSE : null;
            case DECIMAL -> Values.number(text);
            case DATE -> Values.date(text, order(question));
            default -> text;
        };
    }

    /** The answer that records a calculated or prefilled value, beside the one that the record has. */
    static Answer answer(Question question, Object value, Answer recorded) {
        return written(question, recorded, switch (value) {
            case null -> Answer.NULL;
            case Boolean flag -> flag ? Answer.YES : Answer.NO;
            case LocalDate date when question.type() != Question.Type.DATE -> Answer.of(Values.format(date, pattern(question), Locale.ENGLISH));
            default -> Answer.of(Values.text(value));
        });
    }

    /**
     * What a new answer becomes before anything reads, measures or stores it. A question of one line has a blank for each line
     * break. The answer that the record has is no new one, so its line breaks stay until somebody changes it.
     */
    static Answer written(Question question, Answer recorded, Answer given) {
        boolean isOneLine = "blank".equals(question.control().source().path("newline").asText());
        if (!isOneLine || given.state() != Answer.State.VALUE) return given;
        return unchanged(recorded, given) ? recorded : Answer.of(lineFeeds(given.text()).replace('\n', ' '));
    }

    /** Whether two answers mean the same in a calculation. */
    static boolean sameValue(Question question, Answer first, Answer second) {
        Object one = value(question, first);
        Object two = value(question, second);
        if (one == null && two == null && isRecorded(first) && isRecorded(second)) return first.text().equals(second.text());
        return isRecorded(first) == isRecorded(second) && same(one, two);
    }

    /** Whether an edit leaves the stored answer as it is. A browser replaces every line break by a single line feed. */
    static boolean unchanged(Answer stored, Answer edited) {
        if (!isRecorded(stored) || !isRecorded(edited)) return isRecorded(stored) == isRecorded(edited);
        return stored.text().equals(edited.text()) || lineFeeds(stored.text()).equals(lineFeeds(edited.text()));
    }

    /** Equality of expression values: 7.5 and 7.50 are the same number, also inside lists and rows. */
    static boolean same(Object one, Object two) {
        if (one instanceof BigDecimal a && two instanceof BigDecimal b) return a.compareTo(b) == 0;
        if (one instanceof List<?> a && two instanceof List<?> b) {
            if (a.size() != b.size()) return false;
            for (int i = 0; i < a.size(); i++) if (!same(a.get(i), b.get(i))) return false;
            return true;
        }
        if (one instanceof Map<?, ?> a && two instanceof Map<?, ?> b) {
            return a.keySet().equals(b.keySet()) && a.keySet().stream().allMatch(key -> same(a.get(key), b.get(key)));
        }
        return Objects.equals(one, two);
    }

    static boolean isRecorded(Answer answer) {
        return answer != null && answer.isRecorded();
    }

    /** Whether it answers the question for a rule. A recorded text of blanks does not, but it stays recorded as it is. */
    static boolean isAnswer(Answer answer) {
        return isRecorded(answer) && (answer.text() == null || Values.isAnswer(answer.text()));
    }

    /** A stored answer that its question cannot express, a 7 in a tick box for example. It is not an empty one. */
    static boolean isUnreadable(Answer answer) {
        return answer != null && answer.state() == Answer.State.UNREPRESENTED;
    }

    /** The first rule that a new answer breaks, null when it can be stored. */
    static Broken broken(Question question, Answer answer) {
        if (!answer.isRecorded()) return null;
        String text = answer.text();
        if (!isStorable(text)) return new Broken("characters");
        JsonNode control = question.control().source();
        Broken broken = switch (question.type()) {
            case BOOLEAN -> "true".equals(text) || "false".equals(text) ? null : new Broken("yesNo");
            case CHOICE -> question.options().stream().anyMatch(option -> option.code().equals(text)) ? null : new Broken("option");
            case DATE -> ISO_DATE.matcher(text).matches() ? dateRange(control.path("date"), Values.date(text, "year-first")) : new Broken("date");
            case DECIMAL -> number(control.path("number"), text);
            case STRING, TEXT -> text(control, question, text);
        };
        if (broken == null && question.maxLength() > 0 && length(text) > question.maxLength()) {
            broken = new Broken("length", question.maxLength(), length(text));
        }
        return broken;
    }

    /** Characters as the database counts them. */
    static int length(String text) {
        return text.codePointCount(0, text.length());
    }

    private static Broken text(JsonNode control, Question question, String text) {
        if (control.has("number") && !"text".equals(control.path("number").path("accept").asText())) return number(control.path("number"), text);
        if (control.has("time")) return time(control.path("time"), text);
        if (!control.has("date")) return null;
        JsonNode date = control.path("date");
        String accept = date.path("accept").asText("date");
        if ("text".equals(accept)) return null;
        if ("partial".equals(accept) && PARTIAL_DATE.matcher(text).matches()) return yearRange(date, Integer.parseInt(text, 0, 4, 10));
        return dateRange(date, Values.date(text, order(question)));
    }

    private static Broken time(JsonNode format, String text) {
        boolean seconds = format.path("seconds").asBoolean();
        Pattern pattern = seconds ? TIME_SECONDS : TIME;
        return pattern.matcher(text).matches() ? null : new Broken(seconds ? "timeSeconds" : "time");
    }

    private static Broken dateRange(JsonNode limits, LocalDate date) {
        return date == null ? new Broken("date") : yearRange(limits, date.getYear());
    }

    private static Broken yearRange(JsonNode limits, int year) {
        int first = limits.path("minYear").asInt(FIRST_YEAR);
        int last = limits.path("maxYear").asInt(LAST_YEAR);
        return year < first || year > last ? new Broken("year", Integer.toString(first), Integer.toString(last)) : null;
    }

    private static Broken number(JsonNode limits, String text) {
        if (!PLAIN_DECIMAL.matcher(text).matches()) return new Broken("number");
        BigDecimal value = Values.number(text);
        if (value == null) return new Broken("number");
        if (value.signum() < 0 && limits.has("signed") && !limits.path("signed").asBoolean()) return new Broken("negative");
        int whole = Math.max(1, value.precision() - value.scale());
        if (whole > limits.path("integerDigits").asInt(Integer.MAX_VALUE)) return new Broken("wholeDigits", limits.path("integerDigits").asInt());
        // 82.50 has one place: a zero at the end says nothing new. The answer keeps it as it was written.
        if (value.stripTrailingZeros().scale() > limits.path("fractionDigits").asInt(Integer.MAX_VALUE)) {
            return limits.path("fractionDigits").asInt() == 0 ? new Broken("whole") : new Broken("decimals", limits.path("fractionDigits").asInt());
        }
        if (limits.has("min")) {
            int side = value.compareTo(limits.path("min").decimalValue());
            if (side < 0 || side == 0 && limits.path("exclusiveMin").asBoolean()) {
                return new Broken(limits.path("exclusiveMin").asBoolean() ? "above" : "minimum", plain(limits.path("min")));
            }
        }
        if (limits.has("max") && value.compareTo(limits.path("max").decimalValue()) > 0) return new Broken("maximum", plain(limits.path("max")));
        return null;
    }

    private static String plain(JsonNode number) {
        return number.decimalValue().stripTrailingZeros().toPlainString();
    }

    private static String order(Question question) {
        return question.type() == Question.Type.DATE ? "year-first" : question.control().source().path("date").path("order").asText("year-first");
    }

    /** How a calculated date is written into a text column that holds dates. */
    private static String pattern(Question question) {
        String separator = question.control().source().path("date").path("separator").asText("/");
        return switch (order(question)) {
            case "day-first" -> String.join(separator, "dd", "MM", "yyyy");
            case "month-first" -> String.join(separator, "MM", "dd", "yyyy");
            default -> String.join(separator, "yyyy", "MM", "dd");
        };
    }

    /** Text that UTF-8, XML and JSON can carry: no control characters except tab and line breaks, no half characters. */
    private static boolean isStorable(String text) {
        return text.codePoints().allMatch(c -> c == '\t' || c == '\n' || c == '\r' || c >= ' ' && c != 0x7f && !(c >= 0xd800 && c <= 0xdfff) && c != 0xfffe && c != 0xffff);
    }

    private static String lineFeeds(String text) {
        return text.replace("\r\n", "\n").replace('\r', '\n');
    }
}

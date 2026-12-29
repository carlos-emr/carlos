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

import io.github.carlos_emr.carlos.form.engine.expression.EvaluationContext;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.Values;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Message;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.MissingResourceException;
import java.util.ResourceBundle;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** Sentences for the clinician: texts of the engine in the language of the form, and the reviewed wording of a package. */
@Service
public class MessageComposer {
    private static final String BUNDLE = "oscarResources";
    private static final String PREFIX = "form.engine.";
    private static final Pattern PLACE = Pattern.compile("[{]([A-Za-z0-9_.-]{1,128})[}]");
    private static final int LISTED = 12;
    // Never the language of the server: a missing translation is English.
    private static final ResourceBundle.Control EXACT = ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES);

    /** Language of a form page: the user's language when the package has reviewed wording for it, otherwise its own. */
    public String language(FormPlan plan, Locale user) {
        if (user == null) return plan.language();
        String wanted = user.toLanguageTag();
        if (plan.locales().containsKey(wanted) || wanted.equals(plan.language())) return wanted;
        return plan.locales().containsKey(user.getLanguage()) ? user.getLanguage() : plan.language();
    }

    /** Text of the engine. The places {@code {0}}, {@code {1}} … are filled with the arguments. */
    public String engine(String language, String key, Object... arguments) {
        String text;
        try {
            text = bundle(Locale.forLanguageTag(language)).getString(PREFIX + key);
        } catch (MissingResourceException _) {
            text = bundle(Locale.ENGLISH).getString(PREFIX + key);
        }
        return fill(text, place -> {
            int index = place.length() == 1 ? place.charAt(0) - '0' : -1;
            return index >= 0 && index < arguments.length ? String.valueOf(arguments[index]) : null;
        });
    }

    /** @param entry what the package calls the entry in the chart. Without it a sentence about one has a neutral word */
    public String remark(String language, OperationResult.Remark remark, String entry) {
        var arguments = new ArrayList<String>();
        if (remark.isAboutEntry()) arguments.add(entry == null ? engine(language, "operation.entryName") : entry);
        remark.arguments().forEach(argument -> arguments.add(argument(language, argument, entry)));
        return engine(language, "operation." + remark.key(), arguments.toArray());
    }

    private String argument(String language, Object argument, String entry) {
        return switch (argument) {
            case OperationResult.Remark words -> remark(language, words, entry);
            case List<?> several -> several.stream().map(each -> argument(language, each, entry)).collect(Collectors.joining(", "));
            default -> argument.toString();
        };
    }

    /** Wording of the package. A key without a text in this language is shown in the language of the package. */
    public String text(FormPlan plan, String language, Message message, EvaluationContext context) {
        if (message == null) return null;
        if (message.literal() != null) return message.literal();
        Expression shown = message.value();
        if (shown != null) return value(language, shown, context);
        String text = words(plan, language, message.key());
        return fill(text == null ? message.key() : text, place -> {
            var expression = message.with().get(place);
            return expression == null ? null : value(language, expression, context);
        });
    }

    private static String words(FormPlan plan, String language, String key) {
        String text = plan.locales().getOrDefault(language, Map.of()).get(key);
        return text != null ? text : plan.locales().getOrDefault(plan.language(), Map.of()).get(key);
    }

    /** Chart information that could not be read is named as such, because an empty place would look like "none". */
    private String value(String language, Expression expression, EvaluationContext context) {
        if (context instanceof FormContext form && form.unavailable(expression) != null) return engine(language, "value.unreadable");
        String value = Values.text(expression.evaluate(context));
        return value == null ? "" : value;
    }

    /** Name of a question as the clinician sees it. {@code row} counts from 1, 0 means that it is not in a row. */
    public String question(FormPlan plan, String language, String item, int row) {
        Question question = plan.questions().get(item);
        var group = plan.groups().get(item);
        String text = question != null ? question.text() : group != null ? group.text() : null;
        if (question != null && (text == null || text.isBlank())) {
            var label = question.control().source().path("label");
            text = label.isTextual() ? label.asText() : words(plan, language, label.path("text").asText());
        }
        if (text == null || text.isBlank()) text = item;
        return row > 0 ? engine(language, "question.row", text, row) : text;
    }

    /** An answer as text for a comparison that the clinician reads. */
    String answer(Question question, String language, Answer answer) {
        if (!AnswerValues.isRecorded(answer)) return engine(language, "value.none");
        if (question.type() == Question.Type.BOOLEAN && answer.state() == Answer.State.VALUE) {
            // "Smoker: No" for a box that nobody has ticked would be an answer that nobody gave.
            if (question.isTick()) return engine(language, answer.equals(Answer.YES) ? "answer.ticked" : "answer.unticked");
            return engine(language, answer.equals(Answer.YES) ? "value.yes" : "value.no");
        }
        return question.options().stream().filter(option -> option.code().equals(answer.text())).map(Question.Option::display).findFirst().orElse(answer.text());
    }

    /** Names for a sentence, without an endless list. */
    public String questions(FormPlan plan, String language, Collection<String> items) {
        List<String> some = items.stream().distinct().limit(LISTED).toList();
        long more = items.stream().distinct().count() - LISTED;
        String names = eachQuestion(plan, language, some);
        return more > 0 ? engine(language, "question.more", names, more) : names;
    }

    /** All of their names, where the clinician must not miss one. */
    String eachQuestion(FormPlan plan, String language, List<String> items) {
        return String.join(", ", items.stream().map(item -> question(plan, language, item, 0)).toList());
    }

    /** Names of the questions that an entry in the chart is made of, or that it has none. */
    String entry(FormPlan plan, String language, Collection<String> items) {
        return items.isEmpty() ? engine(language, "entry.unnamed") : questions(plan, language, items);
    }

    private static ResourceBundle bundle(Locale locale) {
        return ResourceBundle.getBundle(BUNDLE, locale, EXACT);
    }

    private static String fill(String text, Function<String, String> value) {
        return PLACE.matcher(text).replaceAll(match -> {
            String filled = value.apply(match.group(1));
            return Matcher.quoteReplacement(filled == null ? match.group() : filled);
        });
    }
}

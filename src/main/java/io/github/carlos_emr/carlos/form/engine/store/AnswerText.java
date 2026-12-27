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

import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.store.Answer.State;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Reason;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.regex.Pattern;

/** Which exact texts each question type can express. */
final class AnswerText {
    private static final Pattern DECIMAL = Pattern.compile("-?[0-9]+(\\.[0-9]+)?");
    private static final Pattern DATE = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");

    private AnswerText() { }

    static boolean expresses(Question question, String text) {
        return switch (question.type()) {
            case BOOLEAN -> text.equals("true") || text.equals("false");
            case DECIMAL -> isDecimal(text);
            case DATE -> isDate(text);
            case CHOICE -> question.options().stream().anyMatch(option -> option.code().equals(text));
            case STRING, TEXT -> true;
        };
    }

    /** The stored text as an answer of this question. A text the type cannot express is kept as it is. */
    static Answer of(Question question, String text) {
        Answer answer = Answer.of(text);
        return answer.state() == State.VALUE && !expresses(question, text) ? new Answer(State.UNREPRESENTED, text) : answer;
    }

    /** Why a new answer cannot be stored. An unrepresented text can only be kept, never entered. */
    static Optional<Reason> fault(Question question, Answer answer) {
        if (answer.state() == State.UNREPRESENTED) return Optional.of(Reason.WRONG_TYPE);
        if (answer.state() != State.VALUE) return Optional.empty();
        if (!isUnicode(answer.text())) return Optional.of(Reason.UNSUPPORTED_CHARACTER);
        if (expresses(question, answer.text())) return Optional.empty();
        return Optional.of(question.type() == Question.Type.CHOICE ? Reason.NOT_AN_OPTION : Reason.WRONG_TYPE);
    }

    static boolean isDecimal(String text) {
        return DECIMAL.matcher(text).matches();
    }

    static Optional<BigDecimal> decimal(String text) {
        return isDecimal(text) ? Optional.of(new BigDecimal(text)) : Optional.empty();
    }

    static boolean isDate(String text) {
        if (!DATE.matcher(text).matches()) return false;
        try {
            return LocalDate.parse(text).getYear() > 0;
        } catch (DateTimeException invalid) {
            return false;
        }
    }

    /** A stored date or time, null when it is missing, zero, partial or free text. */
    static LocalDateTime moment(String stored) {
        if (stored == null || stored.length() < 10 || !isDate(stored.substring(0, 10))) return null;
        try {
            return stored.length() == 10 ? LocalDate.parse(stored).atStartOfDay() : LocalDateTime.parse(stored.replace(' ', 'T'));
        } catch (DateTimeException other) {
            return null;
        }
    }

    /** Half of a surrogate pair would be replaced by a question mark on its way to the database. */
    static boolean isUnicode(String text) {
        return text.codePoints().noneMatch(point -> point >= Character.MIN_SURROGATE && point <= Character.MAX_SURROGATE);
    }
}

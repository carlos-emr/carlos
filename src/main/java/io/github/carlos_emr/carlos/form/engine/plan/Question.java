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
package io.github.carlos_emr.carlos.form.engine.plan;

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import java.util.List;

/**
 * One question of the Questionnaire.
 *
 * @param text wording, null when the Questionnaire has none and the label of the control has to be resolved in the language of the reader
 * @param group link id of its repeating group, null for a single answer
 * @param maxLength greatest number of characters, 0 when the Questionnaire has none
 */
public record Question(String linkId, Type type, String text, String page, String group, List<Option> options,
                       boolean required, boolean readOnly, int maxLength, JsonControl control) {
    public Question {
        options = List.copyOf(options);
    }

    /** Type of the answer in expressions. A text column that normally holds a number or a date is read as one. */
    public ValueType valueType() {
        return switch (type) {
            case BOOLEAN -> ValueType.BOOLEAN;
            case DATE -> ValueType.DATE;
            case DECIMAL -> ValueType.DECIMAL;
            case CHOICE -> ValueType.TEXT;
            case STRING, TEXT -> control.source().has("number") ? ValueType.DECIMAL
                    : control.source().has("date") ? ValueType.DATE : ValueType.TEXT;
        };
    }

    /** Whether the answer is stored but has no visible control. A recorded one is listed in {@link #keptGroup}. */
    public boolean isHidden() {
        return control.control().equals("hidden");
    }

    /** Whether the clinician can type or choose the answer. */
    public boolean isEditable() {
        return !readOnly && !isHidden() && !control.control().equals("readout");
    }

    /** One box to tick; without its tick nothing was answered. */
    public boolean isTick() { return type == Type.BOOLEAN && !control.control().equals("yesno") && !control.control().equals("readout"); }

    /** List for a recorded answer of a hidden question. */
    public KeptGroup keptGroup() {
        return KeptGroup.of(control.source());
    }

    /**
     * Whether a hidden question holds the answer that means nothing was recorded, so that it is not listed.
     *
     * @param answer text of the answer as it is stored in the plan's notation, such as {@code false}
     */
    public boolean isUnrecorded(String answer) {
        var value = control.source().path("default");
        return isHidden() && value.isValueNode() && value.asText().equals(answer);
    }

    /** Questionnaire item type. */
    public enum Type { BOOLEAN, STRING, TEXT, DATE, DECIMAL, CHOICE }

    /** One coded answer. The code is stored. */
    public record Option(String system, String code, String display) { }
}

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
package io.github.carlos_emr.carlos.form.engine.plan;

import java.util.List;

/**
 * One question of the Questionnaire.
 *
 * @param group link id of its repeating group, null for a single answer
 * @param maxLength greatest number of characters, 0 when the Questionnaire has none
 */
public record Question(String linkId, Type type, String text, String page, String group, List<Option> options,
                       boolean required, boolean readOnly, int maxLength, JsonControl control) {
    public Question {
        options = List.copyOf(options);
    }

    /** Questionnaire item type. */
    public enum Type { BOOLEAN, STRING, TEXT, DATE, DECIMAL, CHOICE }

    /** One coded answer. The code is stored. */
    public record Option(String system, String code, String display) { }
}

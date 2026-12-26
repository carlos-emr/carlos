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

import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import java.util.Map;

/**
 * Wording of a package: literal text, a key of the locale files, or an expression. Exactly one of the three is set.
 *
 * @param with values for the {@code {name}} places of a locale text
 */
public record Message(String literal, String key, Expression value, Map<String, Expression> with) {
    public Message {
        with = Map.copyOf(with);
    }

    public static Message of(String literal) {
        return new Message(literal, null, null, Map.of());
    }
}

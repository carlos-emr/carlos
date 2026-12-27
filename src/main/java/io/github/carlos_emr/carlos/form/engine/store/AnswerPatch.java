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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the clinician changed. A cleared answer is {@link Answer#NULL}. {@code rows} has the complete order of every
 * changed group; a row that is not listed was removed.
 */
public record AnswerPatch(Map<String, Answer> values, Map<String, List<Answers.Row>> rows) {
    public static final AnswerPatch NONE = new AnswerPatch(Map.of(), Map.of());

    public AnswerPatch {
        values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
        var copy = new LinkedHashMap<String, List<Answers.Row>>();
        rows.forEach((group, list) -> copy.put(group, List.copyOf(list)));
        rows = Collections.unmodifiableMap(copy);
    }

    public boolean isEmpty() {
        return values.isEmpty() && rows.isEmpty();
    }
}

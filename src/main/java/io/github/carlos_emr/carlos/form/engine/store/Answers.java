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

/** All answers of one revision. Absent questions have no entry. */
public record Answers(Map<String, Answer> values, Map<String, List<Row>> rows) {
    public static final Answers EMPTY = new Answers(Map.of(), Map.of());

    public Answers {
        values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
        var copy = new LinkedHashMap<String, List<Row>>();
        rows.forEach((group, list) -> copy.put(group, List.copyOf(list)));
        rows = Collections.unmodifiableMap(copy);
    }

    /** One occurrence of a repeating group. The key stays the same in later revisions. */
    public record Row(String key, Map<String, Answer> values) {
        public Row {
            values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
        }
    }

    @Override
    public String toString() {
        return "Answers[" + values.size() + " values, " + rows.size() + " groups]";
    }
}

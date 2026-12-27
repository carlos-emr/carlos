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

import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Answers of one form while a request works on them. Not for concurrent use. */
final class AnswerState {
    private final Map<String, Answer> values;
    private final Map<String, List<Answers.Row>> rows = new LinkedHashMap<>();
    private int version;

    /** Position of one answer. {@code row} is null outside a repeating group. */
    record Place(String item, String row) {
        static Place of(String item) {
            return new Place(item, null);
        }
    }

    AnswerState(Answers answers) {
        values = new LinkedHashMap<>(answers.values());
        answers.rows().forEach((group, list) -> rows.put(group, new ArrayList<>(list)));
    }

    /** Increases with every real change. */
    int version() {
        return version;
    }

    /** Null when nothing was ever recorded. */
    Answer get(String item) {
        return values.get(item);
    }

    Answer get(String group, String row, String item) {
        Answers.Row found = row(group, row);
        return found == null ? null : found.values().get(item);
    }

    List<Answers.Row> rows(String group) {
        return rows.getOrDefault(group, List.of());
    }

    Answers.Row row(String group, String key) {
        return rows(group).stream().filter(row -> row.key().equals(key)).findFirst().orElse(null);
    }

    void set(String item, Answer answer) {
        Answer old = values.get(item);
        // A question that was never answered stays absent when it is cleared.
        if (same(old, answer)) return;
        values.put(item, answer);
        version++;
    }

    void set(String group, String key, String item, Answer answer) {
        List<Answers.Row> list = rows.get(group);
        for (int i = 0; list != null && i < list.size(); i++) {
            Answers.Row row = list.get(i);
            if (!row.key().equals(key) || same(row.values().get(item), answer)) continue;
            var changed = new LinkedHashMap<>(row.values());
            changed.put(item, answer);
            list.set(i, new Answers.Row(key, changed));
            version++;
            return;
        }
    }

    void setRows(String group, List<Answers.Row> list) {
        if (rows(group).equals(list)) return;
        rows.put(group, new ArrayList<>(list));
        version++;
    }

    /** Copy without the listed answers. */
    Answers without(Collection<String> items) {
        var kept = new LinkedHashMap<>(values);
        items.forEach(kept::remove);
        return new Answers(kept, rows);
    }

    Answers answers() {
        return new Answers(values, rows);
    }

    private static boolean same(Answer old, Answer answer) {
        return old == null ? answer == null || !answer.isRecorded() : old.equals(answer);
    }
}

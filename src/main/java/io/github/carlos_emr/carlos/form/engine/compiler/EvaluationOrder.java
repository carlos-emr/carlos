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
package io.github.carlos_emr.carlos.form.engine.compiler;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/** Order in which results that feed each other are calculated. */
final class EvaluationOrder {
    private EvaluationOrder() { }

    /**
     * @param inputs what each result reads, in file order. Names that are not results themselves do not matter
     * @return results in dependency order and otherwise in file order. Results that wait for each other are left out
     */
    static List<String> of(Map<String, Set<String>> inputs) {
        var names = List.copyOf(inputs.keySet());
        var index = new HashMap<String, Integer>();
        for (var name : names) index.put(name, index.size());
        var waiting = new int[names.size()];
        var readers = new HashMap<String, List<Integer>>();
        inputs.forEach((name, sources) -> {
            for (var source : sources) {
                if (!index.containsKey(source)) continue;
                waiting[index.get(name)]++;
                readers.computeIfAbsent(source, _ -> new ArrayList<>()).add(index.get(name));
            }
        });
        var ready = new PriorityQueue<Integer>();
        for (int i = 0; i < waiting.length; i++) if (waiting[i] == 0) ready.add(i);
        var result = new ArrayList<String>();
        while (!ready.isEmpty()) {
            var name = names.get(ready.remove());
            result.add(name);
            for (int reader : readers.getOrDefault(name, List.of())) if (--waiting[reader] == 0) ready.add(reader);
        }
        return result;
    }
}

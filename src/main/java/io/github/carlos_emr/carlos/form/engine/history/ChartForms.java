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
package io.github.carlos_emr.carlos.form.engine.history;

import io.github.carlos_emr.carlos.form.engine.availability.HandlerProblem;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Everything the chart shows about forms of one patient.
 *
 * @param offered forms and presets that can be started
 * @param problems sources or handlers that could not be read; an empty list with problems does not mean "no forms"
 */
public record ChartForms(List<Offer> offered, List<HistoryEntry> records, List<HandlerProblem> problems) {
    /** Form names as the chart's form lists have always had them: the ones that start with BC first. */
    public static final Comparator<String> MENU_ORDER =
            Comparator.comparing((String name) -> !name.startsWith("BC")).thenComparing(Comparator.naturalOrder());

    public ChartForms {
        offered = List.copyOf(offered);
        records = List.copyOf(records);
        problems = List.copyOf(problems);
    }

    /** One line per form: its newest record and, when that one cannot be opened, also the newest that can. */
    public List<HistoryEntry> started() {
        Set<String> forms = new HashSet<>();
        Set<String> openable = new HashSet<>();
        return records.stream().filter(record -> {
            boolean newest = forms.add(record.form());
            return record.problem() == null && openable.add(record.form()) || newest;
        }).toList();
    }

    /** Records of each form, newest first. The forms are in the order of the chart's form lists. */
    public List<List<HistoryEntry>> byForm() {
        Map<String, List<HistoryEntry>> forms = records.stream().collect(Collectors.groupingBy(HistoryEntry::form, LinkedHashMap::new, Collectors.toList()));
        return forms.values().stream().sorted(Comparator.comparing(form -> form.getFirst().label(), MENU_ORDER)).toList();
    }

    /** {@code url} is relative to the context path unless the site registered another address. */
    public record Offer(String formId, String entry, String label, int order, String url) { }
}

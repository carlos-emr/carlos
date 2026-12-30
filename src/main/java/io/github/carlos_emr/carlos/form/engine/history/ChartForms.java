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
package io.github.carlos_emr.carlos.form.engine.history;

import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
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
 * @param problems sources or handlers that could not be read, and whether a merged chart that is closed to the user has records; an
 *                 empty list with problems does not mean "no forms"
 */
public record ChartForms(List<Offer> offered, List<HistoryEntry> records, List<HandlerProblem> problems) {
    private static final Set<HandlerState> GAPS = Set.of(HandlerState.STORAGE_UNAVAILABLE, HandlerState.STORAGE_MISMATCH, HandlerState.WITHHELD);

    public ChartForms {
        offered = List.copyOf(offered);
        records = List.copyOf(records);
        problems = List.copyOf(problems);
    }

    /** Problems because of which saved records can be missing from {@link #records}. The others only keep a form from being used. */
    public List<HandlerProblem> gaps() {
        return problems.stream().filter(problem -> GAPS.contains(problem.state())).toList();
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

    /**
     * Records of each form, newest first.
     *
     * @param order order of the forms by their names
     */
    public List<List<HistoryEntry>> byForm(Comparator<String> order) {
        Map<String, List<HistoryEntry>> forms = records.stream().collect(Collectors.groupingBy(HistoryEntry::form, LinkedHashMap::new, Collectors.toList()));
        return forms.values().stream().sorted(Comparator.comparing(form -> form.getFirst().label(), order)).toList();
    }

    /** {@code url} is relative to the context path unless the site registered another address. */
    public record Offer(String formId, String entry, String label, int order, String url, boolean writable) { }
}

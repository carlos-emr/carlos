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
import java.util.List;

/**
 * Everything the chart shows about forms of one patient.
 *
 * @param offered forms and presets that can be started
 * @param problems sources or handlers that could not be read; an empty list with problems does not mean "no forms"
 */
public record ChartForms(List<Offer> offered, List<HistoryEntry> records, List<HandlerProblem> problems) {
    public ChartForms {
        offered = List.copyOf(offered);
        records = List.copyOf(records);
        problems = List.copyOf(problems);
    }

    /** {@code url} is relative to the context path. */
    public record Offer(String formId, String entry, String label, int order, String url) { }
}

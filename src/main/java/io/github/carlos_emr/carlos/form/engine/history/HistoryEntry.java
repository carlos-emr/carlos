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
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import java.time.LocalDateTime;

/**
 * One saved record in a chart list.
 *
 * @param demographicNo chart that holds it; another number than the open chart when that chart was merged into it
 * @param formId installed form that opens it, null when none does
 * @param label form name for the chart
 * @param latest newest record of its form in this chart
 * @param problem null when it can be opened
 * @param url address relative to the context path that opens it or explains why it cannot be opened
 */
public record HistoryEntry(RecordRef ref, int demographicNo, String formId, String label, LocalDateTime created, LocalDateTime edited,
                           String author, boolean latest, Boolean complete, HandlerProblem problem, String url) { }

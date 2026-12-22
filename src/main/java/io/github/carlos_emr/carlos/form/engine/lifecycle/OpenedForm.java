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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/**
 * Everything that the page of one form shows.
 *
 * @param plan definition or alternate that presents this record
 * @param record saved revision, null for a new one
 * @param initial prefilled answers that are not saved yet
 * @param token editor token, null when the record is read-only
 * @param facts chart facts that the browser needs
 * @param links address by link name; a link that is not available has no entry
 */
public record OpenedForm(FormPlan plan, String entry, String page, int demographicNo, StoredRecord record, Map<String, Answer> initial, String token,
                         Map<String, Object> facts, Map<String, OperationResult> results, Map<String, String> parameters, Map<String, String> links,
                         List<ChartChange> chartRefresh, List<Notice> notices, AnswerPatch draft, LocalDate today, ZoneId zone, String language) {

    public record ChartChange(String item, String label, String stored, String chart) { }

    public record Notice(String severity, String text) { }
}

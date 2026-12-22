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

import io.github.carlos_emr.carlos.form.engine.expression.WorkLimit;
import io.github.carlos_emr.carlos.form.engine.operation.OperationContext;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * What one opened form was made of. A save uses the same values, so a form that is saved after midnight or after a new
 * package was installed follows the rules and the day that the clinician saw.
 *
 * @param record saved revision, null for a new record
 * @param newest newest revision of that record, or of a longitudinal form, when it was opened; null when there was none
 * @param initial answers that are shown and not stored yet
 * @param waiting prefilled questions that a save does not include by itself, with the page whose first save includes
 *        them, or an empty text when only an edit does
 * @param refresh chart values that the clinician was offered
 * @param renewed operations that were read again in this editor and gave another result
 * @param draft base of an offered draft that is not the draft of this record, null when there is none
 */
record Opening(FormPlan plan, String entry, String page, int demographicNo, Integer appointmentNo, LocalDate day, ZoneId zone, String language,
               Map<String, String> parameters, StoredRecord record, RecordRef newest, Map<String, Answer> initial, Map<String, String> waiting,
               Map<String, Object> facts, Map<String, OperationResult> results, Map<String, Answer> refresh, Set<String> renewed, OldDraft draft) {
    Opening {
        initial = Collections.unmodifiableMap(new LinkedHashMap<>(initial));
        waiting = Map.copyOf(waiting);
        results = Map.copyOf(results);
        refresh = Map.copyOf(refresh);
        renewed = Set.copyOf(renewed);
    }

    /** @param base null when that draft was started as a new record */
    record OldDraft(RecordRef base) { }

    /** Answers as the clinician saw them first. */
    Answers shown() {
        Answers stored = stored();
        var values = new LinkedHashMap<>(stored.values());
        values.putAll(initial);
        return new Answers(values, stored.rows());
    }

    Answers stored() {
        return record == null ? Answers.EMPTY : record.answers();
    }

    boolean isLongitudinal() {
        return plan.registration().longitudinal();
    }

    /** Everything that an expression can read except the answers. */
    FormContext.Known known(String submission, String page, WorkLimit work) {
        return new FormContext.Known(plan, stored(), facts, results, parameters, FormContext.record(record, false, page), submission, zone, language, work);
    }

    /** The record is always named, so that an operation for new records never replaces what a saved one holds. */
    OperationContext call(LoggedInInfo user, RecordRef written, String receipt) {
        RecordRef ref = written != null ? written : record == null ? null : record.ref();
        return new OperationContext(user, plan.id(), demographicNo, appointmentNo, day, zone, ref, receipt);
    }

    Opening with(Map<String, OperationResult> newResults, Set<String> newRenewed) {
        return new Opening(plan, entry, page, demographicNo, appointmentNo, day, zone, language, parameters, record, newest, initial, waiting, facts,
                newResults, refresh, newRenewed, draft);
    }

    /** The same editor after its answers were saved. */
    Opening after(StoredRecord saved, String savedPage, Map<String, Answer> stillInitial, Map<String, String> stillWaiting, Map<String, Answer> stillOffered) {
        return new Opening(plan, entry, savedPage == null ? page : savedPage, demographicNo, appointmentNo, day, zone, language, parameters, saved, saved.ref(),
                stillInitial, stillWaiting, facts, results, stillOffered, Set.of(), null);
    }

    @Override
    public String toString() {
        return "Opening[" + plan.id() + "]";
    }
}

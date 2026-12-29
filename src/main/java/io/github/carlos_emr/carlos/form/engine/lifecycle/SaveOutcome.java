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

import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * @param plan release that saved the record
 * @param token next editor token, null when the record can no longer be edited
 * @param then {@code stay}, {@code exit} or {@code continue}
 * @param effects what this save did in other parts of the chart, and everything that still has to be done there
 * @param waiting suggested answers that this save left out, as in {@link OpenedForm#waiting}
 * @param rowKeys keys of all rows of every repeating group as they are stored, in their order; an empty list for a group
 *        without rows
 * @param assigned answers that writes of this save have given, as they are stored now
 * @param stored what the record holds and the window does not show: an answer that has another form there than it was sent, because
 *        a column cannot tell the two apart, and one that the server has calculated, copied or cleared although the request did not
 *        contain it. A row has its stored key, and only the rows and answers that differ are there
 * @param untouched places of {@code stored} whose answer is still, or again, the one that the window showed when it was opened, also
 *        where only the column holds it in another form. Every other one is a change since then
 * @param outdated all results of the saved record that do not belong to the answers beside them, as in {@link OpenedForm#outdated}
 * @param results of the operations that were read again because this save has changed what they read. The page puts them in the place
 *        of the earlier ones, and everything that is made of them is calculated again
 * @param hasDraft this window still has a draft. After a repeat that found the save done it can hold more than the record, which the
 *        clinician has entered, or entered and taken back, while the outcome was unknown. Only the page can tell the two apart
 * @param links those of the page with the saved record, for this user and at this moment, as in {@link OpenedForm#links}
 * @param replayed the receipt had already been saved; nothing was written now
 */
public record SaveOutcome(FormPlan plan, StoredRecord record, String token, String then, List<EffectState> effects, List<OpenedForm.Notice> notices,
                          Map<String, String> waiting, Map<String, List<String>> rowKeys, Map<String, Answer> assigned, Answers stored,
                          List<Untouched> untouched, List<OpenedForm.Outdated> outdated, Map<String, OperationResult> results, boolean hasDraft, Map<String, String> links, boolean replayed) {
    /** @param row stored key of the row, null outside of repeating groups */
    public record Untouched(String item, String row) { }

    /**
     * @param text what the entry is called, in the language of the form
     * @param state {@code done}; {@code pending} for work that another system has to finish; {@code skipped} after the
     *        clinician confirmed it; {@code waiting} when these answers belong into the chart, but only another submission
     *        writes them. The list always has every waiting one
     * @param on submissions that write a waiting one, empty otherwise
     * @param items edited questions that a waiting one is about, empty otherwise
     */
    public record EffectState(String id, String text, String state, Set<String> on, List<String> items) {
        public EffectState(String id, String text, String state) {
            this(id, text, state, Set.of(), List.of());
        }
    }
}

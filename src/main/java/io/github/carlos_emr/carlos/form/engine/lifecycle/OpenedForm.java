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
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Everything that the page of one form shows.
 *
 * @param plan definition or alternate that presents this record
 * @param record saved revision, null for a new one
 * @param initial prefilled answers that are not saved yet
 * @param waiting those of them that a save does not include by itself, with the page whose first save includes them, or an
 *        empty text when only the clinician's confirmation does
 * @param outdated results that do not belong to the answers beside them, because what they need from the chart could not be
 *        read when they were saved
 * @param unavailable questions without a place to store an answer at this site. They are not the same as unanswered ones
 * @param token editor token, null when nothing can be saved from this page
 * @param readingToken with which such a page can still read from the chart; it cannot save, keep a draft or write. Null when
 *        there is an editor token
 * @param facts chart facts that the browser needs
 * @param denied names of the writes that this user has no right to carry out, so that the page does not offer them
 * @param links address by link name; a link that is not available has no entry
 * @param draft unsaved work of this user that is offered, null when there is none
 * @param today day of the opening, taken from {@code now}, the time of the server. The page adds the time that has passed since
 */
public record OpenedForm(FormPlan plan, String entry, String page, int demographicNo, StoredRecord record, Map<String, Answer> initial,
                         Map<String, String> waiting, List<Outdated> outdated, Set<String> unavailable, String token, String readingToken,
                         Map<String, Object> facts, Map<String, OperationResult> results, Set<String> denied, Map<String, String> parameters, Map<String, String> links,
                         List<ChartChange> chartRefresh, List<Notice> notices, OfferedDraft draft, LocalDate today, Instant now, ZoneId zone,
                         String language) {

    /** @param answer the chart value as an answer of this question; {@code stored} and {@code chart} are the words for the clinician */
    public record ChartChange(String item, String label, String stored, String chart, Answer answer) { }

    /** @param row key of the row in a repeating group, null otherwise */
    public record Outdated(String item, String row) { }

    /**
     * @param patch empty when nothing of an older draft fits any more. The clinician can only discard that one
     * @param page page of its first change, null when the form has no pages or nothing fits
     * @param notice what is different, null when it continues exactly this record in this release. It belongs to the offer
     *        and goes with it, so it is not one of the {@link #notices}
     */
    public record OfferedDraft(AnswerPatch patch, LocalDateTime saved, String page, String notice) {
        public boolean isOlder() { return notice != null; }
    }

    /** @param url address relative to the context path to which the sentence refers, null when there is none */
    public record Notice(String severity, String text, String url) {
        public Notice(String severity, String text) {
            this(severity, text, null);
        }
    }
}

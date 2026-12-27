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

import io.github.carlos_emr.carlos.form.engine.expression.WorkLimit;
import io.github.carlos_emr.carlos.form.engine.lifecycle.AnswerState.Place;
import io.github.carlos_emr.carlos.form.engine.operation.OperationContext;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * What one opened form was made of. A save uses the same values, so a form that is saved after midnight or after a new
 * package was installed follows the rules that the clinician saw. Also its day stays, for everything that the page shows.
 *
 * @param readOnly nothing can be saved from here
 * @param record saved revision, null for a new record
 * @param newest newest revision of that record, or for a new one the newest record of the form, when it was opened; null when there was none
 * @param outdated results of the saved revision that were not calculated from the answers beside them, with the reason
 * @param unavailable questions without a place for an answer at this site, and those whose stored text is damaged
 * @param initial answers that are shown and not stored yet
 * @param waiting suggested answers that a save does not include by itself, with the page whose first save includes them, or
 *        an empty text when only the clinician's confirmation does
 * @param asked what the operations were asked whose results are in use, by name
 * @param refresh chart values that the clinician was offered. They stay: the page can offer one again after another answer was saved
 * @param first what was looked up when the form was opened, or last before the last save; null when that is what is in use now
 * @param drafts those of this window: the one that was offered to it and the one that it kept last
 * @param window null when this is what the window was opened with
 */
record Opening(FormPlan plan, String entry, String page, int demographicNo, Integer appointmentNo, LocalDate day, ZoneId zone, String language,
               Map<String, String> parameters, boolean readOnly, StoredRecord record, RecordRef newest, Map<Place, Missing> outdated,
               Set<String> unavailable, Map<String, Answer> initial, Map<String, String> waiting, Map<String, Object> facts,
               Map<String, OperationResult> results, Map<String, Map<String, Object>> asked, Map<String, Answer> refresh, Lookups first, List<KeptDraft> drafts, Window window) {
    Opening {
        outdated = Map.copyOf(outdated);
        unavailable = Set.copyOf(unavailable);
        initial = Collections.unmodifiableMap(new LinkedHashMap<>(initial));
        waiting = Map.copyOf(waiting);
        results = Map.copyOf(results);
        asked = Map.copyOf(asked);
        refresh = Map.copyOf(refresh);
        if (first == null) first = new Lookups(results, asked);
        drafts = List.copyOf(drafts);
        if (window == null) window = Window.of(shown(record, initial), record == null ? Answers.EMPTY : record.answers());
    }

    /**
     * @param base null when that draft was started as a new record
     * @param kept its moment, which tells it from the draft of another window
     * @param isPartly it was offered here without a part that does not fit. The window does not have that part, so no newer draft holds it
     */
    record KeptDraft(RecordRef base, LocalDateTime kept, boolean isPartly) { }

    /** @param asked question that each of the operations was asked. An operation that could not be asked has none */
    record Lookups(Map<String, OperationResult> results, Map<String, Map<String, Object>> asked) { }

    /** Operations whose results count as new, so that a recorded result that is made of one is calculated again. */
    Set<String> renewed() {
        return results.keySet().stream().filter(this::isRenewed).collect(Collectors.toUnmodifiableSet());
    }

    /**
     * An answer to the question that had failed when the form was opened comes late, but it is no news: what was recorded with it
     * stays, however many tries it took. The answer to another question is news, and so is a failure to answer that one. This
     * depends only on the first and the last question, and not on what was asked in between.
     */
    boolean isRenewed(String operation) {
        OperationResult now = results.get(operation);
        OperationResult before = first.results().get(operation);
        if (now == before) return false;
        return record == null || before == null || before.state() == OperationResult.State.OK
                || !AnswerValues.same(first.asked().get(operation), asked.get(operation));
    }

    /** Answers as the clinician saw them first. */
    Answers shown() {
        return shown(record, initial);
    }

    private static Answers shown(StoredRecord record, Map<String, Answer> initial) {
        Answers stored = record == null ? Answers.EMPTY : record.answers();
        var values = new LinkedHashMap<>(stored.values());
        values.putAll(initial);
        return new Answers(values, stored.rows());
    }

    /** A site has explicitly selected another presenter for an identifiable previous release. */
    boolean changesRelease() {
        return record != null && record.manifest() != null && !record.manifest().equals(plan.manifest());
    }

    Answers stored() {
        return record == null ? Answers.EMPTY : record.answers();
    }

    boolean isLongitudinal() {
        return plan.registration().longitudinal();
    }

    /** Everything that an expression can read except the answers. */
    FormContext.Known known(String page, WorkLimit work) {
        return new FormContext.Known(plan, stored(), facts, results, parameters, FormContext.record(plan, record, readOnly, page), null, zone, language, unavailable, work);
    }

    /** Day of a request in this editor. A clock that was set back does not lead to a day before the opening. */
    LocalDate today(Clock clock) {
        LocalDate now = LocalDate.now(clock.withZone(zone));
        return now.isBefore(day) ? day : now;
    }

    /**
     * The record is always named, so that an operation for new records never replaces what a saved one holds.
     *
     * @param today day of the request
     */
    OperationContext call(LoggedInInfo user, RecordRef written, String receipt, LocalDate today) {
        RecordRef ref = written != null ? written : record == null ? null : record.ref();
        return new OperationContext(user, plan.id(), demographicNo, appointmentNo, today, zone, ref, receipt, true, plan.right());
    }

    /** For a write whose result becomes part of the revision. There is none yet that it could name. */
    OperationContext early(LoggedInInfo user, String receipt, LocalDate today) {
        return new OperationContext(user, plan.id(), demographicNo, appointmentNo, today, zone, null, receipt, true, plan.right());
    }

    /** The same opening with everything that was read from the chart. */
    Opening filled(Map<String, Object> chart, Map<String, OperationResult> read, Map<String, Map<String, Object>> inputs,
                   Map<Place, Missing> stillOutdated, Map<String, Answer> shown, Map<String, String> suggested, Map<String, Answer> offered) {
        return new Opening(plan, entry, page, demographicNo, appointmentNo, day, zone, language, parameters, readOnly, record, newest, stillOutdated, unavailable,
                shown, suggested, chart, read, inputs, offered, null, drafts, null);
    }

    Opening with(Map<String, OperationResult> newResults, Map<String, Map<String, Object>> newAsked) {
        return new Opening(plan, entry, page, demographicNo, appointmentNo, day, zone, language, parameters, readOnly, record, newest, outdated, unavailable,
                initial, waiting, facts, newResults, newAsked, refresh, first, drafts, window);
    }

    /** The window after a save with what lookups have found meanwhile, except where the save itself has read what it changed. */
    Opening joining(Opening now) {
        Opening known = now.learning(this);
        return with(known.results(), known.asked());
    }

    /** This window with what a save has read in the chart after its entries. */
    Opening learning(Opening saved) {
        var newResults = new HashMap<>(results);
        var newAsked = new HashMap<>(asked);
        for (String name : saved.renewed()) {
            newResults.put(name, saved.results().get(name));
            newAsked.put(name, saved.asked().get(name));
        }
        return with(newResults, newAsked);
    }

    /**
     * The same window after a save, with what its own entries have changed in the chart. That is news, whatever these operations
     * had said before: a recorded result that is made of one is calculated again.
     *
     * @param again results of the operations that were read again
     */
    Opening renewed(Map<String, OperationResult> again, Map<String, Map<String, Object>> askedAgain) {
        var newResults = new HashMap<>(results);
        newResults.putAll(again);
        var newAsked = new HashMap<>(asked);
        newAsked.putAll(askedAgain);
        var others = new HashMap<>(results);
        others.keySet().removeAll(again.keySet());
        return new Opening(plan, entry, page, demographicNo, appointmentNo, day, zone, language, parameters, readOnly, record, newest, outdated, unavailable,
                initial, waiting, facts, newResults, newAsked, refresh, new Lookups(others, asked), drafts, window);
    }

    Opening withDrafts(List<KeptDraft> now) {
        return new Opening(plan, entry, page, demographicNo, appointmentNo, day, zone, language, parameters, readOnly, record, newest, outdated, unavailable,
                initial, waiting, facts, results, asked, refresh, first, now, window);
    }

    /**
     * The same editor after its answers were saved. It goes on with the drafts that this one still has.
     *
     * @param sent answers of that save, with the rows as the browser named them
     * @param isDone the record cannot be edited any more
     */
    Opening after(StoredRecord saved, String savedPage, Answers sent, Map<Place, Missing> stillOutdated, Map<String, Answer> stillInitial,
                  Map<String, String> stillWaiting, Set<Window.Step> done, boolean isDone) {
        return new Opening(plan, entry, savedPage == null ? page : savedPage, demographicNo, appointmentNo, day, zone, language, parameters, isDone, saved,
                saved.ref(), stillOutdated, unavailable, stillInitial, stillWaiting, facts, results, asked, refresh, null, drafts,
                window.after(sent, saved.answers(), shown(saved, stillInitial), done));
    }

    @Override
    public String toString() {
        return "Opening[" + plan.id() + "]";
    }
}

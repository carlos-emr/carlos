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

import io.github.carlos_emr.carlos.form.engine.lifecycle.AnswerState.Place;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What "changed in this editor" is compared with. A save, also one by the timer, does not end an edit: a check of a later
 * submission has not seen it, and an entry in the chart that belongs to a later submission has not been made.
 *
 * @param opened answers that were shown when the window was opened
 * @param recorded those of them that the record had
 * @param handled answers at the moment when an effect was last carried out, for those that were
 * @param given what the record holds in the rows that were added since then for questions without an answer, such as 0 for a flag
 */
record Window(Answers opened, Answers recorded, Map<Step, Answers> handled, Map<Place, Answer> given) {
    /** Key of a row that has been removed. No store and no browser gives it to a row. */
    private static final String REMOVED = "removed";

    /** One effect, or one row of it when it is carried out for every row. {@code group} and {@code row} are null otherwise. */
    record Step(String effect, String group, String row) { }

    Window {
        handled = Map.copyOf(handled);
        given = Map.copyOf(given);
    }

    static Window of(Answers opened, Answers recorded) {
        return new Window(opened, recorded, Map.of(), Map.of());
    }

    /**
     * Steps of an effect that an earlier save can have carried out, each with the answers of that time.
     *
     * @param group repeating group when it is carried out for each row, otherwise null
     */
    Map<Step, Answers> earlier(String effect, String group) {
        var found = new LinkedHashMap<Step, Answers>();
        if (group == null) found.put(new Step(effect, null, null), recorded);
        else recorded.rows().getOrDefault(group, List.of()).stream().filter(row -> !row.key().equals(REMOVED)).forEach(row -> found.put(new Step(effect, group, row.key()), recorded));
        handled.forEach((step, answers) -> {
            if (step.effect().equals(effect)) found.put(step, answers);
        });
        return found;
    }

    Answers since(Step step) {
        return handled.getOrDefault(step, opened);
    }

    /**
     * The same window after a save.
     *
     * @param sent answers of the save, with the rows as the browser named them
     * @param saved the same answers as they were stored, with the rows in the same order and with their permanent keys
     * @param shown what the window shows now
     * @param done effects that were carried out, or that the clinician has decided to leave out
     */
    Window after(Answers sent, Answers saved, Answers shown, Collection<Step> done) {
        var keys = keys(sent, saved);
        var known = new IdentityHashMap<Answers, Answers>();
        var next = new HashMap<Step, Answers>();
        handled.forEach((step, answers) -> {
            Step now = rename(step, keys);
            if (now != null) next.put(now, known.computeIfAbsent(answers, each -> rename(stored(each, sent, saved), keys)));
        });
        for (Step step : done) {
            Step now = rename(step, keys);
            if (now != null) next.put(now, shown);
        }
        return new Window(rename(stored(opened, sent, saved), keys), rename(stored(recorded, sent, saved), keys), next, given(sent, saved));
    }

    /** A row that was not there at the opening has no earlier answers to compare with. */
    private Map<Place, Answer> given(Answers sent, Answers saved) {
        var next = new HashMap<Place, Answer>();
        sent.rows().forEach((group, before) -> {
            List<Answers.Row> now = saved.rows().getOrDefault(group, List.of());
            for (int i = 0; i < before.size() && i < now.size(); i++) {
                Answers.Row was = before.get(i);
                Answers.Row held = now.get(i);
                held.values().forEach((item, answer) -> {
                    Answer own = AnswerValues.unchanged(was.values().get(item), answer) ? given.get(new Place(item, was.key())) : answer;
                    if (own != null) next.put(new Place(item, held.key()), own);
                });
            }
        });
        return next;
    }

    /**
     * What a column holds in the place of an answer that nobody has changed was there from the beginning: a flag without an
     * answer that is stored as 0 must not count as a No that the clinician entered.
     */
    private static Answers stored(Answers base, Answers sent, Answers saved) {
        var rows = new LinkedHashMap<String, List<Answers.Row>>();
        base.rows().forEach((group, list) -> {
            List<Answers.Row> before = sent.rows().getOrDefault(group, List.of());
            List<Answers.Row> now = saved.rows().getOrDefault(group, List.of());
            var next = new ArrayList<>(list);
            for (int i = 0; i < before.size() && i < now.size(); i++) {
                Answers.Row was = before.get(i);
                Map<String, Answer> held = now.get(i).values();
                next.replaceAll(row -> row.key().equals(was.key()) ? new Answers.Row(row.key(), stored(row.values(), was.values(), held)) : row);
            }
            rows.put(group, next);
        });
        return new Answers(stored(base.values(), sent.values(), saved.values()), rows);
    }

    private static Map<String, Answer> stored(Map<String, Answer> base, Map<String, Answer> sent, Map<String, Answer> saved) {
        var next = new LinkedHashMap<>(base);
        saved.forEach((item, now) -> {
            Answer was = sent.get(item);
            if (!AnswerValues.unchanged(was, now) && AnswerValues.unchanged(base.get(item), was)) next.put(item, now);
        });
        return next;
    }

    /** The places of these answers of the saved record that hold what the opening showed, as {@link #after} has taken it over. */
    List<SaveOutcome.Untouched> untouched(Answers stored) {
        var places = new ArrayList<SaveOutcome.Untouched>();
        stored.values().forEach((item, now) -> {
            if (AnswerValues.unchanged(opened.values().get(item), now)) places.add(new SaveOutcome.Untouched(item, null));
        });
        stored.rows().forEach((group, rows) -> {
            var before = new HashMap<String, Answers.Row>();
            opened.rows().getOrDefault(group, List.of()).forEach(row -> before.put(row.key(), row));
            for (Answers.Row row : rows) row.values().forEach((item, now) -> {
                Answers.Row was = before.get(row.key());
                if (AnswerValues.unchanged(was == null ? given.get(new Place(item, row.key())) : was.values().get(item), now)) places.add(new SaveOutcome.Untouched(item, row.key()));
            });
        });
        return places;
    }

    /** Permanent key of every row by the key that the browser used, for each group. */
    static Map<String, Map<String, String>> keys(Answers sent, Answers saved) {
        var keys = new HashMap<String, Map<String, String>>();
        sent.rows().forEach((group, rows) -> {
            List<Answers.Row> stored = saved.rows().getOrDefault(group, List.of());
            var renamed = new HashMap<String, String>();
            for (int i = 0; i < rows.size() && i < stored.size(); i++) renamed.put(rows.get(i).key(), stored.get(i).key());
            keys.put(group, renamed);
        });
        return keys;
    }

    private static Step rename(Step step, Map<String, Map<String, String>> keys) {
        if (step.row() == null) return step;
        String key = keys.getOrDefault(step.group(), Map.of()).get(step.row());
        return key == null ? null : new Step(step.effect(), step.group(), key);
    }

    private static Answers rename(Answers answers, Map<String, Map<String, String>> keys) {
        var rows = new LinkedHashMap<String, List<Answers.Row>>();
        answers.rows().forEach((group, list) -> {
            Map<String, String> renamed = keys.getOrDefault(group, Map.of());
            var next = new ArrayList<Answers.Row>();
            for (Answers.Row row : list) next.add(new Answers.Row(renamed.getOrDefault(row.key(), REMOVED), row.values()));
            rows.put(group, next);
        });
        return new Answers(answers.values(), rows);
    }
}

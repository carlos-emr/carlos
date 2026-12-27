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
package io.github.carlos_emr.carlos.form.engine.store;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.KeptGroup;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.store.Answer.State;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Item;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord.Undisplayed;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Complete content of one revision in the engine tables. It also carries what the current definition does not know, so
 * that an edit with a newer or older release never drops an answer.
 *
 * @param nextKeys next number of a new row by group; a removed row's key is never given to another row
 * @param retained values of the original source that are not answers
 */
record Snapshot(Map<String, Answer> values, Map<String, List<Answers.Row>> rows, Map<String, Integer> nextKeys, List<KeptValue> retained) {
    static final Snapshot EMPTY = new Snapshot(Map.of(), Map.of(), Map.of(), List.of());
    private static final String ADDED = "new-";

    /** What the current definition shows of a snapshot. */
    record View(Answers answers, List<Undisplayed> undisplayed) { }

    /** First content of a record that continues a source which is not written any more. */
    static Snapshot of(Answers source, List<KeptValue> kept) {
        return new Snapshot(source.values(), source.rows(), Map.of(), kept);
    }

    String json(FormPlan plan) {
        ObjectNode json = AnswerJson.MAPPER.createObjectNode().put("format", 1).put("form", plan.id()).put("manifest", plan.manifest());
        json.set("answers", AnswerJson.write(values));
        ObjectNode groups = json.putObject("groups");
        new TreeMap<>(rows).forEach((group, list) -> {
            ObjectNode node = groups.putObject(group).put("next", nextKeys.getOrDefault(group, 1));
            AnswerJson.writeRows(node.putArray("rows"), list);
        });
        var kept = json.putArray("retained");
        for (KeptValue value : retained) {
            ObjectNode node = kept.addObject().put("column", value.column()).put("label", value.label()).put("text", value.text());
            if (value.binary()) node.put("binary", true);
            if (value.noDate()) node.put("noDate", true);
            if (!value.disclosed()) node.put("hidden", true);
            if (value.list() == KeptGroup.DETAILS) node.put("details", true);
            if (value.group() != null) node.put("group", value.group()).put("row", value.row());
        }
        return json.toString();
    }

    static Snapshot parse(String text) {
        JsonNode json = AnswerJson.parse(text);
        var rows = new LinkedHashMap<String, List<Answers.Row>>();
        var next = new LinkedHashMap<String, Integer>();
        json.get("groups").properties().forEach(group -> {
            rows.put(group.getKey(), AnswerJson.readRows(group.getValue().get("rows")));
            next.put(group.getKey(), group.getValue().get("next").intValue());
        });
        var retained = new ArrayList<KeptValue>();
        json.get("retained").forEach(value -> retained.add(new KeptValue(value.get("column").textValue(), value.get("label").textValue(), value.get("text").textValue(),
                value.has("binary"), value.has("noDate"), !value.has("hidden"),
                value.has("details") ? KeptGroup.DETAILS : KeptGroup.ANSWERS, value.path("group").textValue(), value.path("row").textValue())));
        return new Snapshot(AnswerJson.read(json.get("answers")), rows, next, retained);
    }

    View view(FormPlan plan) {
        var undisplayed = new ArrayList<Undisplayed>();
        var shown = view(plan, null, "", values, undisplayed);
        var groups = new LinkedHashMap<String, List<Answers.Row>>();
        rows.forEach((group, list) -> {
            var visible = new ArrayList<Answers.Row>();
            for (Answers.Row row : list) visible.add(new Answers.Row(row.key(), view(plan, group, group + "[" + row.key() + "].", row.values(), undisplayed)));
            if (plan.groups().containsKey(group)) groups.put(group, visible);
        });
        retained.stream().filter(KeptValue::disclosed).map(KeptValue::shown).forEach(undisplayed::add);
        return new View(new Answers(shown, groups), undisplayed);
    }

    private static Map<String, Answer> view(FormPlan plan, String group, String place, Map<String, Answer> answers, List<Undisplayed> undisplayed) {
        var shown = new LinkedHashMap<String, Answer>();
        answers.forEach((linkId, answer) -> {
            Question question = plan.questions().get(linkId);
            if (isIn(question, group)) shown.put(linkId, answer.state() == State.VALUE ? AnswerText.of(question, answer.text()) : answer);
            else if (answer.isRecorded()) undisplayed.add(new Undisplayed(place + linkId, null, answer.text()));
        });
        return shown;
    }

    private static boolean isIn(Question question, String group) {
        return question != null && (group == null ? question.group() == null : group.equals(question.group()));
    }

    /**
     * Content after an edit. Only answers that differ from what was shown are replaced; everything else keeps its stored form.
     *
     * @param given complete answers of the new revision
     */
    Snapshot edited(FormPlan plan, Answers given) {
        Answers shown = view(plan).answers();
        var faults = new ArrayList<Item>();
        var newValues = edit(plan, null, null, values, shown.values(), given.values(), faults);
        var newRows = new LinkedHashMap<>(rows);
        var next = new LinkedHashMap<>(nextKeys);
        given.rows().keySet().forEach(group -> {
            if (!plan.groups().containsKey(group)) throw new IllegalArgumentException("No repeating group " + group);
        });
        for (String group : plan.groups().keySet()) {
            var list = given.rows().get(group);
            if (list == null) {
                if (!shown.rows().getOrDefault(group, List.of()).isEmpty()) throw lost(group);
                continue;
            }
            var stored = byKey(rows.getOrDefault(group, List.of()));
            var visible = byKey(shown.rows().getOrDefault(group, List.of()));
            var used = new HashSet<String>();
            var result = new ArrayList<Answers.Row>();
            for (Answers.Row row : list) {
                boolean added = row.key().startsWith(ADDED);
                if (!added && !stored.containsKey(row.key()) || !used.add(row.key())) throw new IllegalArgumentException("Unknown or repeated row in " + group);
                String key = row.key();
                if (added) {
                    int number = next.getOrDefault(group, 1);
                    key = "r" + number;
                    next.put(group, number + 1);
                }
                result.add(new Answers.Row(key, edit(plan, group, row.key(), stored.getOrDefault(row.key(), Map.of()), visible.getOrDefault(row.key(), Map.of()), row.values(), faults)));
            }
            newRows.put(group, result);
        }
        if (!faults.isEmpty()) throw new StoreRefusal(Code.NOT_STORABLE, "Answers do not fit their questions", faults);
        // With a row that the clinician removed goes what was stored beside its answers.
        // Archive markers govern the original row, not the new revision. Keep every other retained value.
        var left = retained.stream().filter(value -> !MappedLayout.archiveMarker(value.column()))
                .filter(value -> value.group() == null || !plan.groups().containsKey(value.group())
                || newRows.getOrDefault(value.group(), List.of()).stream().anyMatch(row -> row.key().equals(value.row()))).toList();
        return new Snapshot(newValues, newRows, next, left);
    }

    private static Map<String, Answer> edit(FormPlan plan, String group, String row, Map<String, Answer> stored, Map<String, Answer> shown, Map<String, Answer> given, List<Item> faults) {
        for (String linkId : shown.keySet()) if (!given.containsKey(linkId)) throw lost(linkId);
        var result = new LinkedHashMap<>(stored);
        given.forEach((linkId, answer) -> {
            Question question = plan.questions().get(linkId);
            if (!isIn(question, group)) throw new IllegalArgumentException("No question " + linkId + " in " + (group == null ? "the form" : group));
            if (answer.equals(shown.get(linkId))) return;
            AnswerText.fault(question, answer).ifPresent(reason -> faults.add(new Item(linkId, row, reason)));
            result.put(linkId, answer);
        });
        return result;
    }

    private static Map<String, Map<String, Answer>> byKey(List<Answers.Row> rows) {
        var byKey = new LinkedHashMap<String, Map<String, Answer>>();
        rows.forEach(row -> byKey.put(row.key(), row.values()));
        return byKey;
    }

    private static IllegalArgumentException lost(String linkId) {
        return new IllegalArgumentException("The revision has no answer for " + linkId + ", which the base record has");
    }
}

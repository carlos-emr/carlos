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
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.history.HistoryEntry;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.FormBackend;
import io.github.carlos_emr.carlos.form.engine.store.FormBackend.Excerpt;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/**
 * Answers of records that the patient already has: of this form or of another one, newest first. Only records that the
 * user could open are read. A record that cannot be read makes the operation fail, so that nobody takes it for "nothing recorded".
 * When the patient has others that the user may not see, every row says {@code withheld}, and without any row the answer is a refusal.
 */
@Component
class FormEarlierOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.READ, "form.earlier@1").needs("_form", "r")
            .fixed(ValueType.TEXT, "form").fixed(ValueType.TEXTS, "fields")
            .option(ValueType.TEXT, "group", "distinctBy").option(ValueType.BOOLEAN, "changes").option(ValueType.DECIMAL, "limit")
            .agreeing(fixed -> {
                if (Boolean.TRUE.equals(fixed.get("changes")) && (fixed.containsKey("group") || fixed.containsKey("distinctBy"))) {
                    throw new IllegalArgumentException("changes looks at single answers of every record, not at a group or at distinctBy");
                }
            })
            .gives(ValueType.TEXT, "id", "row", "author", "origin").givesNumber(ValueType.TEXT, "answer.*").gives(ValueType.DATE, "created", "edited")
            .gives(ValueType.BOOLEAN, WITHHELD).rows();
    /** Every record is a query of its own. */
    private static final int MOST_RECORDS = 50;
    /** For changes, which are read in one query. */
    private static final int MOST_VERSIONS = 1000;

    private final FormHistory history;
    private final FormCatalog catalog;
    private final List<FormBackend> backends;

    /** The catalogue of forms is built with the catalogue of operations, therefore these two are looked up later. */
    FormEarlierOperation(SecurityInfoManager security, @Lazy FormHistory history, @Lazy FormCatalog catalog, List<FormBackend> backends) {
        super(CONTRACT, security);
        this.history = history;
        this.catalog = catalog;
        this.backends = backends;
    }

    @Override
    OperationResult.Remark withheld() {
        return new OperationResult.Remark("measurementsWithheld");
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        return readable(answers(context, input), !history.withheld(context.user(), context.demographicNo(), input.needed("form")).isEmpty());
    }

    private List<Row> answers(OperationContext context, Input input) throws OperationFailure {
        int limit = input.whole("limit", 1, MOST_RECORDS, 1);
        var fields = input.texts("fields");
        var group = input.text("group");
        var distinctBy = input.text("distinctBy");
        var all = history.records(context.user(), context.demographicNo(), input.needed("form"));
        int open = context.record() == null ? -1 : all.stream().map(HistoryEntry::ref).toList().indexOf(context.record());
        if (input.flag("changes", false)) return changes(all.subList(Math.max(open, 0), Math.min(Math.max(open, 0) + MOST_VERSIONS, all.size())), fields, limit);
        // When a saved record is open, those that were saved before it.
        var entries = all.subList(open + 1, all.size());

        var seen = new HashSet<String>();
        var rows = new ArrayList<Row>();
        int kept = 0;
        for (var entry : entries.subList(0, Math.min(distinctBy == null ? limit : MOST_RECORDS, entries.size()))) {
            var plan = plan(entry, fields, group, distinctBy);
            var record = backend(plan).read(plan, entry.demographicNo(), entry.ref())
                    .filter(found -> Collections.disjoint(found.unreadable(), fields)).orElseThrow(FormEarlierOperation::unreadable);
            if (distinctBy != null) {
                var value = record.answers().values().get(distinctBy);
                if (value == null || !value.isRecorded() || !seen.add(value.text().strip())) continue;
            }
            if (group == null) {
                rows.add(row(Excerpt.of(record), null, record.answers().values(), fields));
            } else {
                record.answers().rows().getOrDefault(group, List.of()).forEach(one -> rows.add(row(Excerpt.of(record), one.key(), one.values(), fields)));
            }
            if (++kept == limit) break;
        }
        return rows;
    }

    /**
     * The newest version, those in which one of the answers differs from the version before, and the first one of each record.
     * Versions with the same day of creation are one record, because an original form copies that day into every version.
     */
    private List<Row> changes(List<HistoryEntry> entries, List<String> fields, int limit) throws OperationFailure {
        record Kept(String formId, int chart) { }
        if (entries.stream().anyMatch(entry -> entry.problem() != null)) throw unreadable();
        var found = new HashMap<RecordRef, Excerpt>();
        for (var kept : entries.stream().collect(Collectors.groupingBy(entry -> new Kept(entry.formId(), entry.demographicNo()))).values()) {
            var plan = plan(kept.getFirst(), fields, null, null);
            found.putAll(backend(plan).excerpts(plan, kept.getFirst().demographicNo(), kept.stream().map(HistoryEntry::ref).toList(), Set.copyOf(fields)));
        }
        if (found.size() != entries.size()) throw unreadable();

        var rows = new ArrayList<Row>();
        for (int i = 0; i < entries.size() && rows.size() < limit; i++) {
            var version = found.get(entries.get(i).ref());
            var before = i + 1 == entries.size() ? null : found.get(entries.get(i + 1).ref());
            boolean isFirst = before == null || entries.get(i).demographicNo() != entries.get(i + 1).demographicNo() || !Objects.equals(day(version.created()), day(before.created()));
            if (i == 0 || isFirst || !recorded(version, fields).equals(recorded(before, fields))) rows.add(row(version, null, version.answers(), fields));
        }
        return rows;
    }

    private static Map<String, String> recorded(Excerpt version, List<String> fields) {
        var recorded = new HashMap<String, String>();
        for (var field : fields) {
            var answer = version.answers().get(field);
            if (answer != null && answer.isRecorded()) recorded.put(field, answer.text());
        }
        return recorded;
    }

    private static LocalDate day(LocalDateTime time) {
        return time == null ? null : time.toLocalDate();
    }

    private FormPlan plan(HistoryEntry entry, List<String> fields, String group, String distinctBy) throws OperationFailure {
        var plan = entry.problem() != null || entry.formId() == null ? null : catalog.active(entry.formId()).orElse(null);
        if (plan == null) throw unreadable();
        for (var field : fields) {
            if (!plan.questions().containsKey(field) || group != null && !plan.groups().containsKey(group)
                    || distinctBy != null && !plan.questions().containsKey(distinctBy)) {
                throw new IllegalStateException("Form " + plan.id() + " has no such question");
            }
        }
        return plan;
    }

    private FormBackend backend(FormPlan plan) throws OperationFailure {
        return backends.stream().filter(one -> one.supports(plan)).findFirst().orElseThrow(FormEarlierOperation::unreadable);
    }

    private static OperationFailure unreadable() {
        return new OperationFailure("An earlier form of this patient cannot be read.");
    }

    private static Row row(Excerpt record, String key, Map<String, Answer> answers, List<String> fields) {
        var row = new Row().text("id", record.ref().source() + "/" + record.ref().id()).text("row", key).text("author", record.author()).text("origin", record.origin())
                .put("created", day(record.created())).put("edited", day(record.edited()));
        for (var field : fields) {
            var answer = answers.get(field);
            if (answer != null && answer.isRecorded()) row.text("answer." + field, answer.text());
        }
        return row;
    }
}

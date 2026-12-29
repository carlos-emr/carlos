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
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.form.engine.contract.DeclaredContracts;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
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
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/**
 * Answers of records that the patient already has: of this form or of another one, newest first. Only records that the
 * user could open are read. A record that cannot be read makes the operation fail, so that nobody takes it for "nothing recorded".
 * When the patient has others that the user may not see, every row says {@code withheld}, and without any row the answer is a refusal.
 * All records are searched until {@code limit} is reached. When older ones are left then, every row says {@code more}.
 * The newest one is the last that was saved, or with {@code order} the last that was begun.
 */
@Component
class FormEarlierOperation extends ClinicalOperation {
    private static final String MORE = "more";
    private static final String ORDER = "order";
    private static final String CREATED = "created";
    /**
     * The record that was begun last, as some original pages choose it. Only the day of creation counts, because an old table has no time,
     * and the last save stands in for a missing one. Of one day, the highest number comes first, whichever table it is from.
     */
    private static final Comparator<HistoryEntry> LAST_BEGUN_FIRST = Comparator.comparing(FormEarlierOperation::begun, Comparator.nullsLast(Comparator.<LocalDateTime>reverseOrder()))
            .thenComparing(entry -> entry.ref().id(), Comparator.reverseOrder());
    private static final int MOST_ROWS = 50;
    /** Records whose answers are read together at first. */
    private static final int PAGE = 50;

    private final FormHistory history;
    private final FormCatalog catalog;
    private final List<FormBackend> backends;

    /** The catalogue of forms is built with the catalogue of operations, therefore these two are looked up later. */
    FormEarlierOperation(SecurityInfoManager security, FormHistory history, FormCatalog catalog, List<FormBackend> backends) {
        super(DeclaredContracts.FORM_EARLIER, security);
        this.history = history;
        this.catalog = catalog;
        this.backends = backends;
    }

    @Override
    OperationResult.Remark withheld() {
        return OperationResult.Remark.of("measurementsWithheld");
    }

    /** Who asks for the last record knows that there can be others. A history without its beginning looks complete. */
    @Override
    List<OperationResult.Remark> unshown(OperationContext context, Input input, List<Map<String, Object>> rows) throws OperationFailure {
        var told = super.unshown(context, input, rows);
        if (!input.flag("changes", false) || rows.stream().noneMatch(row -> row.containsKey(MORE))) return told;
        return Stream.concat(told.stream(), Stream.of(OperationResult.Remark.of("earlierVersions"))).toList();
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        return readable(answers(context, input), !history.withheld(context.user(), context.demographicNo(), input.needed("form")).isEmpty());
    }

    private List<Row> answers(OperationContext context, Input input) throws OperationFailure {
        int limit = input.whole("limit", 1, MOST_ROWS, 1);
        var fields = input.texts("fields");
        var group = input.text("group");
        var distinctBy = input.text("distinctBy");
        var records = history.records(context.user(), context.demographicNo(), input.needed("form"));
        var all = CREATED.equals(input.text(ORDER)) ? records.stream().sorted(LAST_BEGUN_FIRST).toList() : records;
        int open = context.record() == null ? -1 : all.stream().map(HistoryEntry::ref).toList().indexOf(context.record());
        if (input.flag("changes", false)) return changes(all.subList(Math.max(open, 0), all.size()), fields, limit);
        // When a saved record of this form is open, those that were saved before it. Of another form all count, also later ones: the open
        // record is none of them, and a row has its dates.
        var entries = all.subList(open + 1, all.size());

        var wanted = distinctBy == null ? entries.subList(0, Math.min(limit, entries.size())) : newestOfEach(entries, distinctBy, limit);
        boolean isMore = wanted.size() == limit && !wanted.getLast().equals(entries.getLast());
        var rows = new ArrayList<Row>();
        for (var entry : wanted) {
            var plan = plan(entry, fields, group, distinctBy);
            var record = backend(plan, fields).read(plan, entry.demographicNo(), entry.ref())
                    .filter(found -> Collections.disjoint(found.unreadable(), fields)).orElseThrow(FormEarlierOperation::unreadable);
            if (group == null) {
                rows.add(row(Excerpt.of(record), null, record.answers().values(), fields, isMore));
            } else {
                record.answers().rows().getOrDefault(group, List.of()).forEach(one -> rows.add(row(Excerpt.of(record), one.key(), one.values(), fields, isMore)));
            }
        }
        return rows;
    }

    /** The newest record of each value of this answer. Records without the answer are none of them. */
    private List<HistoryEntry> newestOfEach(List<HistoryEntry> entries, String distinctBy, int limit) throws OperationFailure {
        var newest = new LinkedHashMap<String, HistoryEntry>();
        var excerpts = new Excerpts(entries, List.of(distinctBy));
        for (int i = 0; i < entries.size() && newest.size() < limit; i++) {
            var value = excerpts.next().answers().get(distinctBy);
            if (value != null && value.isRecorded()) newest.putIfAbsent(value.text().strip(), entries.get(i));
        }
        return List.copyOf(newest.values());
    }

    /**
     * The newest version, those in which one of the answers differs from the version before, and the first one of each record.
     * Versions with the same day of creation are one record, because an original form copies that day into every version.
     */
    private List<Row> changes(List<HistoryEntry> entries, List<String> fields, int limit) throws OperationFailure {
        var kept = new ArrayList<Excerpt>();
        var excerpts = new Excerpts(entries, fields);
        var version = excerpts.next();
        for (int i = 0; version != null && kept.size() < limit; i++) {
            var before = excerpts.next();
            boolean isFirst = before == null || entries.get(i).demographicNo() != entries.get(i + 1).demographicNo() || !Objects.equals(day(version.created()), day(before.created()));
            if (i == 0 || isFirst || !recorded(version, fields).equals(recorded(before, fields))) kept.add(version);
            version = before;
        }
        // What is left has at least the first version, which is always one of the rows.
        boolean isMore = version != null;
        return kept.stream().map(one -> row(one, null, one.answers(), fields, isMore)).toList();
    }

    /** Some answers of these records, one record after the other. A chart can have thousands, and the rows are often full after a few. */
    private final class Excerpts {
        private final List<HistoryEntry> entries;
        private final List<String> fields;
        private Map<RecordRef, Excerpt> page = Map.of();
        private int next;
        private int read;

        private Excerpts(List<HistoryEntry> entries, List<String> fields) {
            this.entries = entries;
            this.fields = fields;
        }

        /** Null after the last record. */
        private Excerpt next() throws OperationFailure {
            if (next == entries.size()) return null;
            if (next == read) {
                // As many as all before, because a storage can read every row of the patient for each page.
                read = Math.min(entries.size(), read + Math.max(PAGE, read));
                page = read(entries.subList(next, read));
            }
            // A record that cannot be read fails only when it is reached: rows that are full do not need it.
            var found = page.get(entries.get(next++).ref());
            if (found == null) throw unreadable();
            return found;
        }

        private Map<RecordRef, Excerpt> read(List<HistoryEntry> wanted) throws OperationFailure {
            record Kept(String formId, String manifest, String source, int chart) { }
            var found = new HashMap<RecordRef, Excerpt>();
            for (var kept : wanted.stream().filter(entry -> entry.problem() == null && entry.formId() != null)
                    .collect(Collectors.groupingBy(entry -> new Kept(entry.formId(), entry.manifest(), entry.ref().source(), entry.demographicNo()))).values()) {
                var plan = plan(kept.getFirst(), fields, null, null);
                var backend = backend(plan, fields);
                boolean hasConditionalAlternate = plan.registration() != null && plan.registration().presentations().stream()
                        .anyMatch(p -> p.when() != null && plan.alternates().containsKey(p.alternate())
                                && kept.getFirst().ref().source().equals(plan.alternates().get(p.alternate()).numbering()));
                if (hasConditionalAlternate) {
                    for (var entry : kept) {
                        backend.read(plan, entry.demographicNo(), entry.ref())
                                .filter(record -> Collections.disjoint(record.unreadable(), fields))
                                .ifPresent(record -> found.put(entry.ref(), Excerpt.of(record)));
                    }
                } else {
                    found.putAll(backend.excerpts(plan, kept.getFirst().demographicNo(), kept.stream().map(HistoryEntry::ref).toList(), Set.copyOf(fields)));
                }
            }
            return found;
        }
    }

    private static Map<String, String> recorded(Excerpt version, List<String> fields) {
        var recorded = new HashMap<String, String>();
        for (var field : fields) {
            var answer = version.answers().get(field);
            if (answer != null && answer.isRecorded()) recorded.put(field, answer.text());
        }
        return recorded;
    }

    private static LocalDateTime begun(HistoryEntry entry) {
        return entry.created() == null ? entry.edited() : entry.created().toLocalDate().atStartOfDay();
    }

    private static LocalDate day(LocalDateTime time) {
        return time == null ? null : time.toLocalDate();
    }

    private FormPlan plan(HistoryEntry entry, List<String> fields, String group, String distinctBy) throws OperationFailure {
        if (entry.problem() != null || entry.formId() == null) throw unreadable();
        FormPlan base = entry.manifest() != null
                ? catalog.presenter(entry.manifest()).or(() -> catalog.release(entry.manifest())).orElse(null)
                : catalog.reader(entry.ref().source()).or(() -> catalog.active(entry.formId())).orElse(null);
        if (base == null) throw unreadable();
        FormPlan plan = FormPlan.readerFor(base, entry.ref().source());
        for (var field : fields) {
            if (!plan.questions().containsKey(field) || group != null && !plan.groups().containsKey(group)
                    || distinctBy != null && !plan.questions().containsKey(distinctBy)) {
                throw new IllegalStateException("Form " + plan.id() + " has no such question");
            }
        }
        return plan;
    }

    /** An answer can be in a relation that this site has lost or does not grant. The record does not have it then, and that does not mean "not answered". */
    private FormBackend backend(FormPlan plan, List<String> questions) throws OperationFailure {
        var backend = backends.stream().filter(one -> one.supports(plan)).findFirst().orElseThrow(FormEarlierOperation::unreadable);
        if (!Collections.disjoint(backend.unavailable(plan), questions)) throw unreadable();
        return backend;
    }

    private static OperationFailure unreadable() {
        return new OperationFailure("earlierForm");
    }

    private static Row row(Excerpt record, String key, Map<String, Answer> answers, List<String> fields, boolean isMore) {
        var row = new Row().text("id", record.ref().source() + "/" + record.ref().id()).text("row", key).text("author", record.author()).text("origin", record.origin())
                .put(CREATED, day(record.created())).put("edited", day(record.edited())).put(MORE, isMore ? true : null);
        for (var field : fields) {
            var answer = answers.get(field);
            if (answer != null && answer.isRecorded()) row.text("answer." + field, answer.text());
        }
        return row;
    }
}

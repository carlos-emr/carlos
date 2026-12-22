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
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/**
 * Answers of records that the patient already has: of this form or of another one, newest first. Only records that the
 * user could open are read. A record that cannot be read makes the operation fail, so that nobody takes it for "nothing recorded".
 */
@Component
class FormEarlierOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.READ, "form.earlier@1").needs("_form", "r")
            .fixed(ValueType.TEXT, "form").fixed(ValueType.TEXTS, "fields")
            .option(ValueType.TEXT, "group", "distinctBy").option(ValueType.DECIMAL, "limit")
            .gives(ValueType.TEXT, "id", "row", "author", "answer.*").gives(ValueType.DATE, "created", "edited").rows();
    /** Every record is a query of its own. */
    private static final int MOST_RECORDS = 50;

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
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        int limit = input.whole("limit", 1, MOST_RECORDS, 1);
        var fields = input.texts("fields");
        var group = input.text("group");
        var distinctBy = input.text("distinctBy");
        var entries = before(context, history.records(context.user(), context.demographicNo(), input.text("form")));

        var seen = new HashSet<String>();
        var rows = new ArrayList<Map<String, Object>>();
        int kept = 0;
        for (var entry : entries.subList(0, Math.min(distinctBy == null ? limit : MOST_RECORDS, entries.size()))) {
            var record = read(entry, fields, group, distinctBy);
            if (distinctBy != null) {
                var value = record.answers().values().get(distinctBy);
                if (value == null || !value.isRecorded() || !seen.add(value.text().strip())) continue;
            }
            if (group == null) {
                rows.add(row(record, null, record.answers().values(), fields));
            } else {
                record.answers().rows().getOrDefault(group, List.of()).forEach(one -> rows.add(row(record, one.key(), one.values(), fields)));
            }
            if (++kept == limit) break;
        }
        return rows;
    }

    /** When a saved record is open, those that were saved before it. */
    private static List<HistoryEntry> before(OperationContext context, List<HistoryEntry> entries) {
        if (context.record() == null) return entries;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).ref().equals(context.record())) return entries.subList(i + 1, entries.size());
        }
        return entries;
    }

    private StoredRecord read(HistoryEntry entry, List<String> fields, String group, String distinctBy) throws OperationFailure {
        var plan = entry.problem() != null || entry.formId() == null ? null : catalog.active(entry.formId()).orElse(null);
        if (plan == null) throw unreadable();
        for (var field : fields) {
            if (!plan.questions().containsKey(field) || group != null && !plan.groups().containsKey(group)
                    || distinctBy != null && !plan.questions().containsKey(distinctBy)) {
                throw new IllegalStateException("Form " + plan.id() + " has no such question");
            }
        }
        return backend(plan).read(plan, entry.demographicNo(), entry.ref()).orElseThrow(FormEarlierOperation::unreadable);
    }

    private FormBackend backend(FormPlan plan) throws OperationFailure {
        return backends.stream().filter(one -> one.supports(plan)).findFirst().orElseThrow(FormEarlierOperation::unreadable);
    }

    private static OperationFailure unreadable() {
        return new OperationFailure("An earlier form of this patient cannot be read.");
    }

    private static Map<String, Object> row(StoredRecord record, String key, Map<String, Answer> answers, List<String> fields) {
        var row = new Row().text("id", record.ref().source() + "/" + record.ref().id()).text("row", key).text("author", record.author())
                .put("created", record.created() == null ? null : record.created().toLocalDate())
                .put("edited", record.edited() == null ? null : record.edited().toLocalDate());
        for (var field : fields) {
            var answer = answers.get(field);
            if (answer != null && answer.isRecorded()) row.text("answer." + field, answer.text());
        }
        return row.map();
    }
}

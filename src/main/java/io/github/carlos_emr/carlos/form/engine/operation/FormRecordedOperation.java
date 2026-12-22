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
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/**
 * Named columns of the latest row that one source of saved records has for the patient, for example the number under which
 * the patient takes part in a study. The site describes the source in its inventory and grants it to the package, so no
 * package can name a table. An empty column of that row stays empty: an older row never supplies it.
 */
@Component
class FormRecordedOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.READ, "form.recorded@1").needs("_form", "r")
            .fixed(ValueType.TEXT, "source").option(ValueType.TEXTS, "columns").option(ValueType.TEXT, "order")
            .gives(ValueType.TEXT, "id").givesNumber(ValueType.TEXT, "value.*").gives(ValueType.DATE, "date").single();

    private final FormHistory history;
    private final FormCatalog catalog;
    private final RecordDirectory records;

    /** The history and the catalogue need the operations themselves when they start. */
    FormRecordedOperation(SecurityInfoManager security, @Lazy FormHistory history, @Lazy FormCatalog catalog, RecordDirectory records) {
        super(CONTRACT, security);
        this.history = history;
        this.catalog = catalog;
        this.records = records;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        var key = input.text("source");
        boolean oldest = "oldest".equals(input.word("order", "newest", "newest", "oldest"));
        if (catalog.installed().stream().noneMatch(one -> one.formId().equals(context.formId()) && !"revoked".equals(one.state()) && one.sources().contains(key))) {
            throw new OperationFailure("The site has not granted the source " + key + " to this form.");
        }
        var source = records.source(key).orElseThrow(() -> new OperationFailure("The site does not describe the source " + key + "."));
        // The number and the columns are those of a row of this source, never of a record that a form keeps elsewhere.
        var found = history.records(context.user(), context.demographicNo(), key).stream().filter(entry -> entry.ref().source().equals(key)).toList();
        if (found.isEmpty()) return List.of();
        var entry = oldest ? found.getLast() : found.getFirst();
        try {
            var row = new Row().text("id", Integer.toString(entry.ref().id()))
                    .put("date", entry.edited() != null ? entry.edited().toLocalDate() : entry.created() != null ? entry.created().toLocalDate() : null);
            var columns = input.texts("columns");
            if (!columns.isEmpty()) records.columns(source, entry.ref().id(), entry.demographicNo(), columns).forEach((column, value) -> row.text("value." + column, value));
            return List.of(row.map());
        } catch (StorageMismatch mismatch) {
            throw new IllegalStateException(mismatch.getMessage());
        }
    }
}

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

import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.store.MappedLayout.Scope;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;

/** Interprets a complete capture of a mapped record and its flag and cell relations. Only schema metadata is read live. */
@Component
public class CapturedRecordReader {
    private final LiveTableLoader tables;

    CapturedRecordReader(LiveTableLoader tables) {
        this.tables = tables;
    }

    /** Use the same grants, column codecs, unknown values and undisplayed answers as a saved form. */
    public StoredRecord read(FormPlan plan, HistorySource source, int patient, int id, CapturedRecord capture) throws StorageMismatch {
        if (plan.storage().backend() != Storage.Backend.MAPPED || !source.key().equals(plan.storage().source())) throw mismatch();
        var names = source.relations().values().stream().map(HistorySource.Relation::table).toList();
        var layout = tables.withFreshTables(names, () -> MappedLayout.resolveCaptured(plan, source, tables));
        if (!tables.sameTable(layout.record().table().name(), capture.table()) || !layout.unavailable().isEmpty() || !layout.lost().isEmpty()
                || !layout.unstored().isEmpty() || !layout.groups().isEmpty() || !layout.lists().isEmpty()) throw mismatch();

        var record = checked(layout.record(), capture.record(), patient, id);
        var children = new LinkedHashMap<String, List<Map<String, String>>>();
        var cells = new HashMap<String, Map<List<String>, List<Map<String, String>>>>();
        var remaining = new HashSet<>(capture.children().keySet());
        for (var entry : layout.children().entrySet()) {
            var child = entry.getValue();
            String table = child.table().name();
            if (child.undeclared() || !remaining.remove(table)) throw mismatch();
            var rows = new ArrayList<Map<String, String>>();
            var indexed = new HashMap<List<String>, List<Map<String, String>>>();
            for (var supplied : capture.children().get(table)) {
                var row = checked(child.scope(), supplied, patient, id);
                var key = child.keyOf(row);
                if (key.stream().anyMatch(Objects::isNull) || indexed.putIfAbsent(key, List.of(row)) != null) throw mismatch();
                rows.add(row);
            }
            children.put(entry.getKey(), rows);
            cells.put(entry.getKey(), indexed);
        }
        if (!remaining.isEmpty()) throw mismatch();
        var rows = new MappedRowLoader.Rows(id, record, children, cells);
        return MappedRowLoader.captured(plan, layout, rows, patient, capture.manifest());
    }

    /** Repeat the predicates of the mapped SELECT. A missing column cannot stand for a captured SQL null. */
    private static Map<String, String> checked(Scope scope, Map<String, String> row, int patient, int id) throws StorageMismatch {
        if (!row.keySet().equals(scope.table().columns().keySet()) || !Integer.toString(id).equals(row.get(scope.owner().name()))
                || !row.entrySet().containsAll(scope.fixed(id, patient).entrySet())) throw mismatch();
        var exact = new LinkedHashMap<String, String>();
        for (var column : scope.table().columns().values()) exact.put(column.name(), column.exact(row.get(column.name())));
        return exact;
    }

    private static StorageMismatch mismatch() {
        return new StorageMismatch(StorageMismatch.Reason.COLUMN_TYPE, "The captured rows do not match the approved storage mapping");
    }
}

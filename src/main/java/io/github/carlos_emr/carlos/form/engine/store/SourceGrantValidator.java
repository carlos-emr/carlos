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
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource.Relation;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource.Write;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Compares what a package stores with what the inventory of a generation grants, before the generation is used and without a
 * database. It says nothing about columns that the inventory leaves out: {@link SourceInventory#apply} takes them from the relation.
 */
public final class SourceGrantValidator {
    private SourceGrantValidator() { }

    /** @param source place of the source in the inventory */
    public record Mismatch(int source, StorageMismatch problem) { }

    /**
     * The first mismatch of each presentation. A source that the inventory does not have is not compared.
     *
     * @param inventory content of {@code inventory.json} that has passed its schema
     * @param isActive whether the form takes new records
     */
    public static List<Mismatch> mismatches(FormPlan plan, JsonNode inventory, boolean isActive) {
        var found = new ArrayList<Mismatch>();
        compare(plan.storage(), inventory, isActive, found);
        plan.alternates().values().forEach(alternate -> compare(alternate.storage(), inventory, false, found));
        return found;
    }

    private static void compare(Storage storage, JsonNode inventory, boolean isActive, List<Mismatch> found) {
        if (storage.backend() == Storage.Backend.GENERIC) return;
        Mismatch first = null;
        for (int i = 0; i < inventory.path("sources").size(); i++) {
            JsonNode source = inventory.path("sources").get(i);
            if (!source.path("key").asText().equals(storage.source())) continue;
            try {
                compare(storage, source, isActive);
                // The other provinces can have another description of the same source.
                return;
            } catch (StorageMismatch problem) {
                if (first == null) first = new Mismatch(i, problem);
            }
        }
        if (first != null) found.add(first);
    }

    private static void compare(Storage storage, JsonNode source, boolean isActive) throws StorageMismatch {
        String key = storage.source();
        var columns = storage.record();
        Relation record = SourceInventory.relation(source.at("/relations/record"));
        MappedLayout.requireGranted(columns, new Relation(record.table(), record.id() == null ? columns.id() : record.id(), record.patient() == null ? columns.patient() : record.patient(),
                null, null, null, null, record.match()), key);
        for (var child : storage.children().entrySet()) {
            JsonNode granted = source.path("relations").path(child.getKey());
            if (child.getValue().kind() == Storage.Child.Kind.LIST || granted.isMissingNode() && child.getValue().optional()) continue;
            MappedLayout.requireGranted(child.getValue(), granted.isMissingNode() ? null : SourceInventory.relation(granted), key, child.getKey());
        }
        if (isActive || storage.backend() == Storage.Backend.CONTINUED) {
            MappedLayout.requireWritable(storage, Write.valueOf(source.path("write").asText("none").toUpperCase(Locale.ROOT)), key);
        }
    }
}

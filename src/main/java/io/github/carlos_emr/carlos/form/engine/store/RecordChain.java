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
package io.github.carlos_emr.carlos.form.engine.store;

import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord.Beginning;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Which revision continues which, for all ledger rows of one patient in one original relation.
 *
 * <p>The rows are read with an ordinary statement and followed here. A recursive statement stops at a limit of the server
 * and returns a shorter line with a mere warning, so an old revision would look like the newest one.
 */
final class RecordChain {
    private final String table;
    private final Map<Integer, Link> links = new HashMap<>();
    private final Map<Integer, List<Integer>> successors = new HashMap<>();

    /**
     * @param base record that was edited, 0 for a new one
     * @param mounted whether this engine wrote the record. The others are verified imports
     */
    record Link(int record, int base, boolean mounted, Beginning release) { }

    RecordChain(String table, List<Link> rows) {
        this.table = table;
        for (Link link : rows) {
            links.put(link.record(), link);
            if (link.mounted() && link.base() > 0) successors.computeIfAbsent(link.base(), unused -> new ArrayList<>()).add(link.record());
        }
    }

    /**
     * Newest record that continues the given one, or the record itself. The search ends only where no row names a successor.
     *
     * @throws StoreRefusal when the ledger cannot tell. No revision is named then
     */
    int newest(int record) {
        int newest = record;
        var open = new ArrayDeque<>(List.of(record));
        while (!open.isEmpty()) {
            int base = open.remove();
            for (int next : successors.getOrDefault(base, List.of())) {
                // Numbers of a relation only grow, so a lower one means a circle or a damaged row. This also ends the search.
                if (next <= base) throw unclear(next);
                newest = Math.max(newest, next);
                open.add(next);
            }
        }
        return newest;
    }

    /**
     * Release of the first revision behind a record. The engine writes a ledger row with every record, so one without was
     * written by the earlier program, and so was the original of an import.
     *
     * @throws StoreRefusal when the ledger cannot tell
     */
    Beginning beginning(int record) {
        Link link = links.get(record);
        while (link != null && link.mounted()) {
            if (link.base() == 0) return link.release();
            if (link.base() >= link.record()) throw unclear(link.record());
            link = links.get(link.base());
        }
        return Beginning.EARLIER_PROGRAM;
    }

    /** For questions about all records of the patient, where one damaged row can hide the newest of them. */
    void requireOrder() {
        for (Link link : links.values()) {
            if (link.mounted() && link.base() >= link.record()) throw unclear(link.record());
        }
    }

    /** Opening the record again cannot help, so this is no {@code ALTERED}. The administrator needs the row. */
    private StoreRefusal unclear(int record) {
        MiscUtils.getLogger().error("The form ledger of {} names a later record as the base of record {}", table, record);
        return new StoreRefusal(Code.UNAVAILABLE, "The ledger does not say in which order the revisions of this record were saved");
    }
}

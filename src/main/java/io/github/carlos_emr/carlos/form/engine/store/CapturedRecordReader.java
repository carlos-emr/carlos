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

/** Interprets a captured snapshot or mapped record and its children. Only schema metadata is read live. */
@Component
public class CapturedRecordReader {
    private final LiveTableLoader tables;

    CapturedRecordReader(LiveTableLoader tables) {
        this.tables = tables;
    }

    /** Use the same grants, column codecs, unknown values and undisplayed answers as a saved form. */
    public StoredRecord read(FormPlan plan, HistorySource source, int patient, int id, CapturedRecord capture) throws StorageMismatch {
        if (capture.engineSnapshot()) return snapshot(plan, source, patient, id, capture);
        if (plan.storage().backend() == Storage.Backend.GENERIC || !source.key().equals(plan.storage().source())) throw mismatch();
        var names = source.relations().values().stream().map(HistorySource.Relation::table).toList();
        var layout = tables.withFreshTables(names, () -> MappedLayout.resolveCaptured(plan, source, tables));
        if (!tables.sameTable(layout.record().table().name(), capture.table()) || !layout.unavailable().isEmpty() || !layout.lost().isEmpty()
                || !layout.unstored().isEmpty()) throw mismatch();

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
            boolean repeated = child.child().kind() == Storage.Child.Kind.ROWS;
            for (var supplied : capture.children().get(table)) {
                var row = checked(child.scope(), supplied, patient, id);
                if (!repeated) {
                    var key = child.keyOf(row);
                    if (key.stream().anyMatch(Objects::isNull) || indexed.putIfAbsent(key, List.of(row)) != null) throw mismatch();
                }
                rows.add(row);
            }
            if (repeated) rows.sort(MappedRowLoader.repeatedOrder(child.order(), child.identity()));
            else cells.put(entry.getKey(), indexed);
            children.put(entry.getKey(), rows);
        }
        if (!remaining.isEmpty()) throw mismatch();
        var rows = new MappedRowLoader.Rows(id, record, children, cells);
        return MappedRowLoader.captured(plan, layout, rows, patient, capture.manifest());
    }

    /**
     * Compare authenticated answers using the standalone export's completion rules.
     *
     * @param capture CapturedRecord already read and authorized for this patient and release
     * @return boolean true only for a later completion with changed answers
     * @throws StorageMismatch when the preceding completion is corrupt or belongs to another record
     */
    public static boolean amended(CapturedRecord capture) throws StorageMismatch {
        var current = capture.record();
        var previous = capture.previousCompletion();
        if (!capture.engineSnapshot() || !"1".equals(current.get("is_complete")) || previous.isEmpty()) return false;
        String text = previous.get("snapshot");
        if (text == null || !"1".equals(previous.get("is_complete")) || current.get("instance_id") == null
                || !current.get("instance_id").equals(previous.get("instance_id"))
                || !Objects.equals(current.get("demographic_no"), previous.get("demographic_no"))
                || !("sha256:" + org.apache.commons.codec.digest.DigestUtils.sha256Hex(Fingerprint.sha256(text)))
                        .equals(previous.get("snapshot_sha256"))) throw mismatch();
        return RevisionDao.differentAnswers(Snapshot.parse(text), Snapshot.parse(current.get("snapshot")));
    }

    /** Use the saved snapshot, including repeated and retained answers. The export represents
     * binary fields by the SHA-256 of their bytes, including the saved digest itself. */
    private static StoredRecord snapshot(FormPlan plan, HistorySource source, int patient, int id, CapturedRecord capture) throws StorageMismatch {
        var row = capture.record();
        String text = row.get("snapshot");
        if (text == null || capture.manifest() == null || !Integer.toString(patient).equals(row.get("demographic_no"))
                || !Integer.toString(id).equals(row.get("revision_id"))) throw mismatch();
        String digest = org.apache.commons.codec.digest.DigestUtils.sha256Hex(Fingerprint.sha256(text));
        if (!("sha256:" + digest).equals(row.get("snapshot_sha256"))) throw mismatch();
        var saved = AnswerJson.parse(text);
        if (!plan.id().equals(saved.path("form").textValue()) || !capture.manifest().equals(saved.path("manifest").textValue())) throw mismatch();
        int address = id;
        String origin = RecordChain.OWN;
        if (plan.storage().backend() == Storage.Backend.CONTINUED) {
            if (source == null || !source.key().equals(row.get("source_key")) || !source.key().equals(plan.numbering())) throw mismatch();
            address = Integer.parseInt(row.get("source_record_id"));
            origin = RecordChain.UNKNOWN;
        } else if (plan.storage().backend() != Storage.Backend.GENERIC || row.get("source_key") != null
                || row.get("source_record_id") != null) throw mismatch();
        var view = Snapshot.parse(text).view(plan);
        return new StoredRecord(new RecordRef(plan.numbering(), address), patient, row.get("provider_no"), AnswerText.moment(capture.created()),
                AnswerText.moment(row.get("recorded_at")), capture.manifest(), origin, view.answers(), view.undisplayed(),
                digest, true, true, "1".equals(row.get("is_complete")));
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

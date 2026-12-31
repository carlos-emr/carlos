/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsCppExtensionProjection;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.*;
import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportReviewException;
import io.github.carlos_emr.carlos.utility.CdsImportKeys;
import java.io.IOException;
import java.util.*;

/**
 * Binds the CPP editor rows written by the importer to the retained elements that supplied
 * them. Each row has its own preparation and receipt, separate from the note and its date
 * metadata. Only an unchanged projection with its complete original field may use this path.
 */
final class CdsExportHistoryExtensions {
    private static final Set<String> CATEGORIES = CdsCppExtensionProjection.SECTIONS.stream()
            .map(section -> section + "_EXTENSION")
            .collect(java.util.stream.Collectors.toUnmodifiableSet());
    private final CdsExportRetainedIndexDto index;
    private final Map<String, List<String>> children = new HashMap<>();

    /** Index the dependency edges once per captured patient, including for windowed reads. */
    CdsExportHistoryExtensions(CdsExportRetainedIndexDto index, Runnable checkpoint) {
        this.index = index;
        var units = index.tables().getOrDefault("cds_import_unit", Map.of());
        var pending = new HashSet<String>();
        for (var unit : units.values()) {
            checkpoint.run();
            var fields = unit.fields();
            String category = fields.get("category");
            if (category == null || !CATEGORIES.contains(category)) continue;
            String address = fields.get("run_id") + ":" + fields.get("unit_key");
            if (index.appliedUnits().contains(address)) pending.add(address);
        }
        if (pending.isEmpty()) return;
        for (var edge : index.tables().getOrDefault("cds_import_dependency", Map.of()).values()) {
            checkpoint.run();
            String run = edge.fields().get("run_id"),
                    child = edge.fields().get("unit_key"),
                    parent = edge.fields().get("depends_on_unit_key");
            var unit = units.get(CdsImportKeys.hash(run, child));
            String address = run + ":" + child;
            if (unit == null || !index.appliedUnits().contains(address)
                    || !CATEGORIES.contains(unit.fields().get("category"))) continue;
            var owner = units.get(CdsImportKeys.hash(run, parent));
            // The importer also binds each child to its demographic unit.
            if (owner == null) review();
            String section = owner.fields().get("category");
            if ("Demographics".equals(section)) continue;
            String id = CdsImportKeys.hash(run, child, parent);
            if (!id.equals(edge.recordKey()) || !id.equals(edge.fields().get("id"))
                    || !CdsCppExtensionProjection.SECTIONS.contains(section)
                    || !(section + "_EXTENSION").equals(unit.fields().get("category"))
                    || !pending.remove(address)) review();
            children.computeIfAbsent(run + ":" + parent, ignored -> new ArrayList<>()).add(address);
        }
        if (!pending.isEmpty()) review();
    }

    /** The row IDs whose current values are carried by the named elements of this occurrence. */
    Map<String, String> verified(
            int patient, CdsCategory category, String address,
            CdsExportRetainedReceiptVerificationDto checked,
            CdsExportHistoryFieldReconciler.Current current,
            List<CdsExportRetainedFieldDto> fields,
            CdsExportHistoryRetainedSource.Result source,
            CdsExportRetainedSectionWriter.Values values, Runnable checkpoint) throws IOException {
        var childrenOfNote = children.get(address);
        if (childrenOfNote == null) return Map.of();
        String run = address.substring(0, 36), key = address.substring(37);
        var units = index.tables().get("cds_import_unit");
        var parent = units.get(CdsImportKeys.hash(run, key)).fields();
        String root = CdsExportRetainedOccurrencePath.root(fields.getFirst(), category);
        String patientKey = fields.getFirst().sourcePatientKey(), lineage = parent.get("lineage_key");
        var owner = index.tables().getOrDefault("cds_import_patient", Map.of())
                .get(CdsImportKeys.hash(run, patientKey));
        if (!index.sourceManifestSha256().equals(checked.sourceManifestSha256())
                || owner == null || !run.equals(owner.fields().get("run_id"))
                || !patientKey.equals(owner.fields().get("patient_key"))
                || !Integer.toString(patient).equals(owner.fields().get("target_demographic_no"))
                || !patientKey.equals(parent.get("patient_key"))
                || lineage == null || !lineage.equals(owner.fields().get("lineage_key"))
                || !key.equals(CdsImportKeys.hash(lineage, root, "NATIVE", "0"))) review();
        // An edited note revision is reconciled separately with the entire native chain.
        if (index.references().get(address).stream().noneMatch(ref ->
                "casemgmt_note".equals(ref.table()) && ref.id().equals(current.note().witness().id())))
            review();
        var rows = new HashMap<String, CdsExportHistoryFieldReconciler.Row>();
        for (var row : current.extensions()) {
            checkpoint.run();
            if (rows.put(row.witness().id(), row) != null) review();
        }
        var seen = new HashSet<String>();
        var mapped = new HashMap<String, String>();
        for (String child : childrenOfNote) {
            checkpoint.run();
            String childKey = child.substring(37);
            var unit = units.get(CdsImportKeys.hash(run, childKey)).fields();
            String ordinal = unit.get("ordinal");
            if (!patientKey.equals(unit.get("patient_key"))
                    || !lineage.equals(unit.get("lineage_key"))
                    || ordinal == null || !ordinal.matches("[1-9][0-9]{0,18}")
                    || !childKey.equals(CdsImportKeys.hash(lineage,
                            root + "/CARLOSNativeExtension[" + ordinal + "]", "_EXTENSION", ordinal)))
                review();
            var prepared = new CdsExportRetainedPreparationReader()
                    .historyExtension(index, child, category.wireName());
            if (!category.wireName().equals(prepared.parentSection())
                    || !Long.toString(prepared.parentOrdinal()).equals(parent.get("ordinal"))
                    || !prepared.parentDigest().equals(parent.get("source_digest"))) review();
            if (!prepared.apply()) {
                // An unapplied carrier only references the owning demographic.
                var refs = index.references().get(child);
                if (refs == null || refs.size() != 1 || !"demographic".equals(refs.getFirst().table())
                        || !Integer.toString(patient).equals(refs.getFirst().id())) review();
                continue;
            }
            var proof = checked.units().get(child);
            if (!checked.unchangedUnits().contains(child) || proof == null || proof.size() != 1)
                review();
            var ref = proof.getFirst().expected();
            var row = rows.get(ref.id());
            if (!List.of(ref).equals(index.references().get(child))
                    || !"casemgmt_note_ext".equals(ref.table()) || row == null
                    || !ref.digest().equals(row.witness().digest())
                    || !current.note().witness().id().equals(row.value().fields().get("note_id"))
                    || !prepared.key().equals(row.value().fields().get("key_val"))
                    || !Objects.equals(prepared.value(), row.value().fields().get("value"))
                    || !Objects.equals(Objects.toString(prepared.date(), null),
                            row.value().fields().get("date_value"))) review();
            String path = CdsCppExtensionProjection.path(category.wireName(), prepared.key());
            if (path == null || !seen.add(path)) review();
            if (CdsCppExtensionProjection.DATE_KEYS.contains(prepared.key())) {
                var wire = source.dates().get(path + "[1]");
                if (prepared.date() == null || wire == null
                        || !Objects.equals(wire.lexical(), CdsCppExtensionProjection.date(
                                prepared.date().toString(), prepared.value()))) review();
            } else {
                String target = root + "/" + path + "[1]";
                var matches = fields.stream().filter(f -> target.equals(f.sourcePath())).toList();
                if (matches.size() != 1 || prepared.value() == null
                        || !prepared.value().equals(CdsExportHistoryFieldReconciler.text(
                                values, matches.getFirst(), checkpoint))) review();
            }
            if (mapped.put(ref.id(), path) != null) review();
        }
        return mapped;
    }

    private static void review() {
        throw new CdsExportReviewException(CdsExportReviewException.Reason.UNMAPPED_DATA);
    }
}

/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport;
import io.github.carlos_emr.carlos.demographic.cds.contract.*;
import java.util.*;

/**
 * Schema-evolution compatibility evidence for {@code drugs} native baselines recorded before the
 * nullable lifecycle-snapshot, medication-components and dispense-unit origin
 * columns were added.
 *
 * <p>Callers must verify the original baseline's physical digest against the recorded import
 * receipt before comparing through this adapter. Stored receipts are never rewritten.</p>
 *
 * @since 2026-11-28
 */
final class CdsExportMedicationProjectionEvidence {
    /** Nullable drugs columns introduced by the reviewed migrations after beta9. */
    static final Set<String> ADDED_DRUG_COLUMNS =
            Set.of(
                    "archived_before_lifecycle",
                    "archived_date_before_lifecycle",
                    "archived_reason_before_lifecycle",
                    "medication_components",
                    "cds_dispense_unit_copied");

    private CdsExportMedicationProjectionEvidence() {}

    /**
     * Compares an import baseline with the current {@code drugs} row state. When {@code original}
     * is an exact earlier released {@code drugs} baseline missing only
     * {@link #ADDED_DRUG_COLUMNS}, extends {@code original} in memory with SQL {@code NULL} cells
     * for the absent columns so untouched rows remain unchanged and post-upgrade lifecycle or
     * component updates are reported as changed columns rather than a schema mismatch.
     *
     * @param original CdsNativeRowState the verified recorded baseline
     * @param current CdsNativeRowState the current captured row state
     * @return CdsNativeRowComparison fieldwise projection comparison
     */
    static CdsNativeRowComparison compare(CdsNativeRowState original, CdsNativeRowState current) {
        if (original.columns().equals(current.columns())) {
            return CdsNativeRowComparison.compare(original, current);
        }
        var extended = extendPreUpgradeBaseline(original, current);
        if (extended != null) {
            return CdsNativeRowComparison.compare(extended, current);
        }
        return CdsNativeRowComparison.compare(original, current);
    }

    private static CdsNativeRowState extendPreUpgradeBaseline(
            CdsNativeRowState original, CdsNativeRowState current) {
        if (!"drugs".equals(original.table())
                || !"drugs".equals(current.table())
                || !original.id().equals(current.id())
                || !matchesCurrentDrugsSchema(current)) {
            return null;
        }
        var currentColumns = current.columns();
        var originalColumns = original.columns();
        var extendedColumns = new ArrayList<CdsNativeRowDigest.Column>(currentColumns.size());
        var extendedCells = new ArrayList<CdsNativeRowState.Cell>(currentColumns.size());
        int oi = 0;
        var missing = new HashSet<String>();
        for (var column : currentColumns) {
            if (oi < originalColumns.size() && originalColumns.get(oi).equals(column)) {
                extendedColumns.add(column);
                extendedCells.add(original.cells().get(oi++));
            } else {
                if (!ADDED_DRUG_COLUMNS.contains(column.name()) || isUnsupportedAddedType(column)) return null;
                missing.add(column.name());
                extendedColumns.add(column);
                extendedCells.add(new CdsNativeRowState.Cell(true, 0, null));
            }
        }
        if (oi != originalColumns.size()
                || !(missing.equals(ADDED_DRUG_COLUMNS) || missing.equals(Set.of("cds_dispense_unit_copied")))) {
            return null;
        }
        return new CdsNativeRowState(
                original.table(), original.id(), extendedColumns, extendedCells);
    }

    private static boolean matchesCurrentDrugsSchema(CdsNativeRowState current) {
        var expected = CdsExportPatientTableReadSupport.Plan.DRUGS.columns();
        if (current.columns().size() != expected.size()) {
            return false;
        }
        for (int i = 0; i < expected.size(); i++) {
            if (!current.columns().get(i).name().equals(expected.get(i))) {
                return false;
            }
        }
        return true;
    }

    // FindSecBugs IMPROPER_UNICODE: Upper-cases a JDBC column type name to reject TIMESTAMP columns; a schema type keyword, not an identity or authorization decision.
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
            value = "IMPROPER_UNICODE",
            justification =
                    "upper-cases a JDBC column type name to reject TIMESTAMP columns; a schema type keyword, not an identity or authorization decision")
    private static boolean isUnsupportedAddedType(CdsNativeRowDigest.Column column) {
        return CdsExactNumeric.codec(column.type()) != null
                || column.type().toUpperCase(Locale.ROOT).startsWith("TIMESTAMP");
    }
}

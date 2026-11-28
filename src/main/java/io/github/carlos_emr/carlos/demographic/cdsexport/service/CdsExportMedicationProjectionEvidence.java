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
 * nullable lifecycle-snapshot ({@code V1.0.59.51}) and medication-components ({@code V1.0.59.53})
 * columns were added.
 *
 * <p>Callers must verify the original baseline's physical digest against the recorded import
 * receipt before comparing through this adapter. Stored receipts are never rewritten.</p>
 *
 * @since 2026-11-28
 */
final class CdsExportMedicationProjectionEvidence {
    /** Nullable {@code drugs} columns added by V1.0.59.51 and V1.0.59.53 after 2026.08.0-beta9. */
    static final Set<String> ADDED_DRUG_COLUMNS =
            Set.of(
                    "archived_before_lifecycle",
                    "archived_date_before_lifecycle",
                    "archived_reason_before_lifecycle",
                    "medication_components");

    private CdsExportMedicationProjectionEvidence() {}

    /**
     * Compares an import baseline with the current {@code drugs} row state. When {@code original}
     * is an exact pre-upgrade 65-column {@code drugs} baseline missing only
     * {@link #ADDED_DRUG_COLUMNS}, extends {@code original} in memory with SQL {@code NULL} cells
     * for those four columns so untouched rows remain unchanged and post-upgrade lifecycle or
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
        int added = 0;
        for (var column : currentColumns) {
            if (ADDED_DRUG_COLUMNS.contains(column.name())) {
                if (isUnsupportedAddedType(column)
                        || (oi < originalColumns.size()
                                && originalColumns.get(oi).name().equals(column.name()))) {
                    return null;
                }
                extendedColumns.add(column);
                extendedCells.add(new CdsNativeRowState.Cell(true, 0, null));
                added++;
            } else {
                if (oi >= originalColumns.size() || !originalColumns.get(oi).equals(column)) {
                    return null;
                }
                extendedColumns.add(column);
                extendedCells.add(original.cells().get(oi));
                oi++;
            }
        }
        if (oi != originalColumns.size() || added != ADDED_DRUG_COLUMNS.size()) {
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

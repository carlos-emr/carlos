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
package io.github.carlos_emr.carlos.carlosrx;

import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.medication.AllergyAlerts;
import org.apache.commons.lang3.StringUtils;

/** Current chart entries relevant to recording no known drug allergies (NKDA). */
public record CarlosRxAllergyStatus(int nkdaCount, int nkdaId, boolean hasDrugAllergy) {
    /**
     * Counts active NKDA records and ignores archived entries. An unclassified reaction with
     * a drug code or catalogue type requires review before NKDA can be recorded.
     */
    public static CarlosRxAllergyStatus from(Allergy[] entries) {
        int count = 0;
        int id = 0;
        boolean hasDrug = false;
        for (Allergy entry : entries) {
            if (entry.getArchived()) continue;
            if (isNkda(entry)) {
                count++;
                id = entry.getId();
            } else if (isDrug(entry)) {
                hasDrug = true;
            }
        }
        // A single allergy amendment cannot replace multiple NKDA records.
        return new CarlosRxAllergyStatus(count, count == 1 ? id : 0, hasDrug);
    }

    /** The legacy chooser stored the abbreviation, while the chart stored the full label. */
    public static boolean isNkdaLabel(String name) {
        return AllergyAlerts.isNkdaLabel(name);
    }

    /** Only uncoded custom entries with an exact NKDA label qualify, regardless of archive state. */
    public static boolean isNkda(Allergy entry) {
        return AllergyAlerts.isNoKnownDrugAllergies(entry);
    }

    private static boolean isDrug(Allergy entry) {
        // Free-text reactions have type zero even when identified as a reaction to a drug.
        if (entry.isNonDrug() != null) return !entry.isNonDrug();
        // CDS can carry a drug identifier without a catalogue type or classification.
        // Require review before asserting NKDA, without reclassifying the stored entry.
        return (entry.getTypeCode() != null && entry.getTypeCode() > 0)
                || StringUtils.isNotBlank(entry.getAtc()) || StringUtils.isNotBlank(entry.getRegionalIdentifier());
    }

    /** Only the current NKDA entry may be amended while it is active. */
    public boolean canRecordNkda(Integer editingId) {
        return !hasDrugAllergy && (nkdaCount == 0 || (nkdaCount == 1 && Integer.valueOf(nkdaId).equals(editingId)));
    }

    /** Reject duplicate NKDA and any reactivation that would leave NKDA alongside a drug allergy. */
    public boolean canReactivate(Allergy entry) {
        return isNkda(entry) ? canRecordNkda(null) : nkdaCount == 0 || !isDrug(entry);
    }
}

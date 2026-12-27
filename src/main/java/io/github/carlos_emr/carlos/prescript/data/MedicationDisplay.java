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
 *
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.prescript.data;

import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.utility.DoseText;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import java.util.stream.Collectors;
import java.util.stream.Stream;

import static io.github.carlos_emr.carlos.util.StringUtils.filled;

/** Formats the recorded regimen of a single row without consulting its history or changing the prescription. */
final class MedicationDisplay {
    private MedicationDisplay() {
    }

    /** Keep written directions intact. Only reconstruct the regimen when they are missing. */
    static String text(Drug drug) {
        if (filled(drug.getSpecial())) return drug.getSpecial();

        String name = Stream.of(drug.getCustomName(), drug.getBrandName(), drug.getGenericName(),
                drug.getRegionalIdentifier(), drug.getAtc())
                .filter(io.github.carlos_emr.carlos.util.StringUtils::filled).findFirst().orElse("");
        String doseUnit = doseUnit(drug);
        String strength = doseUnit == null ? RxUtil.recordedDoseText(drug.getDosage(), drug.getUnit()) : drug.getDosage();
        String dose = recordedDose(drug, doseUnit);
        return Stream.of(name, strength, dose == null ? null : "Dose: " + dose,
                        drug.getRoute(), drug.getFreqCode(), drug.isPrn() ? "PRN" : null)
                .filter(StringUtils::isNotBlank).collect(Collectors.joining(" "));
    }

    static String importLine(Drug drug) {
        return text(drug).replace('\n', ' ').replace('\r', ' ');
    }

    /** A catalogue product's unit can describe the strength, even when its strength field is blank. */
    private static String doseUnit(Drug drug) {
        String unit = drug.getUnit();
        String form = drug.getDrugForm();
        String explicitDose = drug.getCdsDoseText();
        if (!filled(drug.getCustomName()) && StringUtils.isBlank(explicitDose)
                && !RxUtil.isCountedForm(StringUtils.trimToEmpty(unit))
                && !Strings.CI.equals(StringUtils.trimToNull(unit), StringUtils.trimToNull(form))) {
            return null;
        }
        return RxUtil.recordedDoseUnit(unit, form, drug.getDosage(), explicitDose);
    }

    /** Legacy numeric fields use zero and -1 for missing bounds. Never turn them into a dose. */
    private static String recordedDose(Drug drug, String doseUnit) {
        String explicit = drug.getCdsDoseText();
        if (StringUtils.isNotBlank(explicit)) return RxUtil.recordedDoseText(explicit, doseUnit);
        float low = drug.getTakeMin();
        float high = drug.getTakeMax();
        if (RxUtil.isOnlyRecordedDoseBound(low, high)) return "min " + RxUtil.recordedDoseText(DoseText.of(low), doseUnit);
        if (RxUtil.isOnlyRecordedDoseBound(high, low)) return "max " + RxUtil.recordedDoseText(DoseText.of(high), doseUnit);
        return low > 0 && high >= low && Float.isFinite(high)
                ? RxUtil.recordedDoseText(DoseText.range(low, high), doseUnit) : null;
    }
}

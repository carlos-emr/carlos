/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import cds.MedicationsAndTreatmentsDocument.MedicationsAndTreatments;
import cds.MedicationsAndTreatmentsDocument.MedicationsAndTreatments.Factory;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Exercise the same recorded fields the CDS medication writer receives from a parsed prescription. */
@Tag("unit")
@Tag("prescription")
class Cds4SigInterpretationUnitTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Lasix Norvasc 1 tablet daily x 7 days | TABLET | 5 mg |
            Corvasal Coversyl 5 mg 1 comprimé le matin pendant 3 mois | TABLET | 5 mg |
            1 comprimé le matin 1 comprimé le soir pendant 3 mois en cas d’angoisse | TABLET | 100 mg |
            300 mg/day in 3 divided doses x 10 days | TABLET | 100 mg |
            300 mg/day divided TID x 10 days | TABLET | 100 mg | TID
            10 units SC daily if glucose above 10 mmol/L x 7 days | INJECTION | 100 units/mL |
            en cas d’angoisse prendre 1 comprimé le matin 1 comprimé le soir pendant 3 mois | TABLET | 100 mg |
            """)
    void shouldRetainDirectionsWithoutInventingAnAdministration_whenWritingCds(
            String text, String form, String strength, String frequency) {
        Prescription rx = new Prescription(0, "999998", 1001);
        rx.setDrugForm(form);
        rx.setDosage(strength);
        rx.setSpecial(text);
        RxUtil.instrucParser(rx);
        assertThat(rx.getTakeMin()).isZero();
        assertThat(rx.getTakeMax()).isZero();

        MedicationsAndTreatments medication = Factory.newInstance();
        Cds4MedicationExportSupport.writeMedicationDose(medication, rx);
        Cds4MedicationExportSupport.writeFrequency(medication, rx);
        Cds4MedicationExportSupport.writeRecordedDirectionsFallback(medication, rx.getSpecial());
        assertThat(medication.isSetDosage()).isFalse();
        assertThat(medication.isSetDosageUnitOfMeasure()).isFalse();
        assertThat(medication.getPrescriptionInstructions()).isEqualTo(text);
        assertThat(medication.getFrequency()).isEqualTo(frequency);
    }
}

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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("prescription")
class ConsultationClinicalDataControllerUnitTest extends CarlosUnitTestBase {
    @Test
    void importsOpenEndedMedicationOnceAndOmitsNotesAndStoppedCourses() {
        Drug active = medication(1, "Current");
        Drug renewal = medication(2, "Current");
        Drug note = medication(3, "Note");
        note.setCustomNote(true);
        note.setEndDate(Date.valueOf(LocalDate.now().plusDays(1)));
        Drug stopped = medication(4, "Stopped");
        stopped.setRxStatus("COMPLETED");

        assertThat(ConsultationClinicalDataController.currentMedicationText(List.of(active, renewal, note, stopped)))
                .isEqualTo("Current once daily\n");
    }

    @Test
    void usesTheRenewalFrequencyAndHonoursExplicitStopsOnMaintenanceDrugs() {
        Drug active = medication(1, "Current");
        active.setFreqCode("OD");
        Drug renewal = medication(2, "Current");
        renewal.setFreqCode("OD");
        renewal.setSpecial(null);
        Drug maintenance = medication(3, "Maintenance");
        maintenance.setLongTerm(true);
        maintenance.setEndDate(Date.valueOf(LocalDate.now().minusDays(1)));
        List<Drug> medications = List.of(active, renewal, maintenance);
        assertThat(ConsultationClinicalDataController.currentMedicationText(medications))
                .isEqualTo("Current once daily\nCurrent OD\nMaintenance once daily\n");
        maintenance.setPastMed(true);
        assertThat(ConsultationClinicalDataController.currentMedicationText(medications)).isEqualTo("Current once daily\nCurrent OD\n");
        maintenance.setPastMed(false);
        for (String status : List.of("Completed", "Suspended")) {
            maintenance.setRxStatus(status);
            assertThat(ConsultationClinicalDataController.currentMedicationText(medications))
                    .isEqualTo("Current once daily\nCurrent OD\n");
        }
    }

    @Test
    void preservesTheCaseOfWrittenAndStructuredMedicationUnits() {
        Drug written = medication(1, "Written");
        written.setSpecial("Written 2 mL BID");
        Drug structured = medication(2, "Structured");
        structured.setImportedArchiveRegimen(null, null, " ", null);
        structured.setUnit("mL");
        structured.setTakeMin(2);
        structured.setTakeMax(2);
        structured.setFreqCode("BID");
        assertThat(ConsultationClinicalDataController.currentMedicationText(List.of(written, structured)))
                .isEqualTo("Written 2 mL BID\nStructured Dose: 2 mL BID\n");
    }

    @Test
    void keepsDifferentApplicationSitesEvenWhenTheStructuredFieldsMatch() {
        Drug arm = medication(1, "Topical");
        Drug leg = medication(2, "Topical");
        arm.setFreqCode("OD");
        leg.setFreqCode("OD");
        arm.setSpecial("Topical\nApply daily to left arm");
        leg.setSpecial("Topical\nApply daily to right leg");
        assertThat(ConsultationClinicalDataController.currentMedicationText(List.of(arm, leg)))
                .contains("left arm", "right leg");
    }

    @Test
    void keepsTwoDifferentProductsWithTheSameWrittenDirections() {
        Drug first = medication(1, "First");
        Drug second = medication(2, "Second");
        first.setSpecial("Take one daily");
        second.setSpecial("Take one daily");
        assertThat(ConsultationClinicalDataController.currentMedicationText(List.of(first, second)))
                .isEqualTo("Take one daily\nTake one daily\n");
    }

    private static Drug medication(int id, String name) {
        Drug drug = new Drug();
        drug.setId(id);
        drug.setCustomName(name);
        drug.setSpecial(name + "\nonce daily");
        drug.setRxDate(Date.valueOf(LocalDate.now()));
        drug.setEndDate(null);
        return drug;
    }
}

/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Date;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
@Tag("prescription")
class DrugMedicationHistoryUnitTest {
    @ParameterizedTest
    @ValueSource(strings = {
            Drug.UNKNOWN, Drug.NOT_SELECTED, Drug.DOSE_CHANGE, Drug.ADVERSE_REACTION,
            Drug.ALLERGY, Drug.INEFFECTIVE_TREATMENT, Drug.PRESCRIBING_ERROR,
            Drug.NO_LONGER_NECESSARY, Drug.SIMPLIFYING_TREATMENT, Drug.PATIENT_REQUEST,
            Drug.NEW_SCIENTIFIC_EVIDENCE, Drug.INCREASED_RISK_BENEFIT_RATIO,
            Drug.DISCONTINUED_BY_ANOTHER_PHYSICIAN, Drug.COST, Drug.DRUG_INTERACTION,
            Drug.REPRESCRIBED, "cds:Aborted", Drug.OTHER
    })
    void shouldUseTheDiscontinuationDate_onlyAfterThePrescriptionWasArchived(String reason) {
        var row = new Drug();
        var plannedEnd = new Date(100_000);
        var stopped = new Date(50_000);
        row.setEndDate(plannedEnd);
        row.setArchivedDate(stopped);
        row.setArchivedReason(reason);

        row.setArchived(false);
        assertThat(row.isDiscontinued()).isFalse();
        assertThat(row.getEndDate()).isEqualTo(plannedEnd);

        row.setArchived(true);
        assertThat(row.isDiscontinued()).isTrue();
        assertThat(row.getEndDate()).isEqualTo(stopped);
    }

    @ParameterizedTest
    @ValueSource(strings = {Drug.DELETED, Drug.ARCHIVED_REASON_LT_ENABLED, "cds:Completed", "historical free text"})
    void shouldKeepTheRecordedEndDate_whenTheArchiveReasonDoesNotEstablishDiscontinuation(String reason) {
        var row = new Drug();
        var plannedEnd = new Date(100_000);
        row.setEndDate(plannedEnd);
        row.setArchivedDate(new Date(50_000));
        row.setArchivedReason(reason);
        row.setArchived(true);

        assertThat(row.isDiscontinued()).isFalse();
        assertThat(row.getEndDate()).isEqualTo(plannedEnd);
    }

    @ParameterizedTest
    @CsvSource({"-1,2", "2,-1", "0,2", "2,0", "1,1", "1,2"})
    void shouldAcceptAnOrderedRangeOrASingleRecordedDose_whenIssuingAPrescription(float minimum, float maximum) {
        assertThatCode(() -> Drug.requireOrderableDose(minimum, maximum)).doesNotThrowAnyException();
    }

    @Test
    void shouldAllowIssueWithUnspecifiedBounds_whenBothLegacyDoseAmountsAreZero() {
        var order = new io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription(0, "999998", 1);
        order.setTakeMin(0);
        order.setTakeMax(0);
        assertThatCode(order::requireOrderedDose).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource({"NaN,1", "1,NaN", "Infinity,1", "1,Infinity", "-1,-1", "-2,1", "1,-2", "3,2"})
    void shouldRejectAnUnusableDoseRange_whenIssuingAPrescription(float minimum, float maximum) {
        assertThatThrownBy(() -> Drug.requireOrderableDose(minimum, maximum))
                .isInstanceOf(Drug.InvalidDoseRangeException.class);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldKeepAnUnspecifiedDoseBound_whenTheOtherBoundChangesOnAReplacement(boolean unknownMinimum) {
        var source = new Drug();
        source.setCustomName("FAKE medication");
        source.setTakeMin(unknownMinimum ? -1 : 1);
        source.setTakeMax(unknownMinimum ? 1 : -1);

        var replacement = new Drug();
        replacement.setCustomName(source.getCustomName());
        replacement.recordRestFieldPresence(false, !unknownMinimum, unknownMinimum);
        if (unknownMinimum) replacement.setTakeMax(2);
        else replacement.setTakeMin(2);

        replacement.preserveUnchangedMedicationValues(source);

        assertThatCode(() -> replacement.requireValidRestDoseRange(source)).doesNotThrowAnyException();
        assertThat(replacement.getTakeMin()).isEqualTo(unknownMinimum ? -1 : 2);
        assertThat(replacement.getTakeMax()).isEqualTo(unknownMinimum ? 2 : -1);
    }

    @Test
    void shouldKeepAuthoredQuantityText_whenALegacyRestEditOmitsTheAmount() {
        var source = new Drug();
        source.setCustomName("FAKE medication");
        source.setQuantity("7 as directed");
        var replacement = new Drug();
        replacement.setCustomName(source.getCustomName());
        replacement.recordRestFieldPresence(false, false, false);
        replacement.preserveUnchangedMedicationValues(source);
        assertThat(replacement.getQuantity()).isEqualTo("7 as directed");

        replacement.recordRestFieldPresence(true, false, false);
        replacement.setQuantity("9");
        assertThatThrownBy(() -> replacement.preserveUnchangedMedicationValues(source))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The stored dispense unit could not be determined");
    }

    @Test
    void shouldRetainAlreadyAssignedReplacementIngredients_whenMergingTheOriginalPrescription() {
        var original = new Drug();
        original.setExactMedicationDetails(null, null, "5 mg", "[{\"name\":\"Original ingredient\"}]");
        var replacement = new Drug();
        replacement.setExactMedicationDetails(null, null, "5 mg", null);
        String reviewed = "[{\"name\":\"Reviewed ingredient\"}]";
        replacement.setMedicationComponents(reviewed);

        replacement.preserveUnchangedMedicationValues(original);

        assertThat(replacement.getMedicationComponents()).isEqualTo(reviewed);
    }

    @Test
    void shouldKeepTheExistingUnitAndExactInstructions_whenTheArchiveAddsNoDispensingUnit() {
        var row = new Drug();
        row.setUnit("mg");
        row.setUnitName("bottle");
        row.setImportedArchiveRegimen("1/2", null, "  Written directions  ", null);

        assertThat(row.getUnit()).isEqualTo("mg");
        assertThat(row.getUnitName()).isEqualTo("bottle");
        assertThat(row.getQuantity()).isEqualTo("1/2");
        assertThat(row.getSpecial()).isEqualTo("  Written directions  ");
        assertThat(row.getSpecialInstruction()).isNull();

        row.setImportedArchiveRegimen("10", "mL", null, "  Pharmacy note  ");
        assertThat(row.getUnit()).isEqualTo("mg");
        assertThat(row.getUnitName()).isEqualTo("mL");
        assertThat(row.getSpecial()).isNull();
        assertThat(row.getSpecialInstruction()).isEqualTo("  Pharmacy note  ");
    }
}

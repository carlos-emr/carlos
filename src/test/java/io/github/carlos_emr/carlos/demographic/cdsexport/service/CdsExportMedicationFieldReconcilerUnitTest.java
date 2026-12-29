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

import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.ParameterizedTest;
import static org.assertj.core.api.Assertions.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport;
import io.github.carlos_emr.carlos.commn.dto.CdsExportDemographicRowDto;
import io.github.carlos_emr.carlos.demographic.cds.contract.*;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.*;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsTemporal;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.*;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.*;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportMedicationDto.Field;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportRetainedReceiptVerificationDto.*;
import io.github.carlos_emr.carlos.demographic.cdsexport.validator.CdsExportXmlValidator;
import io.github.carlos_emr.carlos.utility.CdsImportKeys;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("unit")
@Tag("cds-export")
class CdsExportMedicationFieldReconcilerUnitTest {
    private static final ObjectMapper JSON =
            new ObjectMapper()
                    .registerModule(new JavaTimeModule())
                    .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    static final String RUN = "11111111-1111-4111-8111-111111111111",
            UNIT = "a".repeat(64),
            ADDRESS = RUN + ":" + UNIT,
            SOURCE = "b".repeat(64);
    @TempDir Path directory;

    @Test
    void shouldOmitNativeEvidenceAndProtectIdentifiers_whenOnlyStandardFieldsAreExported() {
        var result = new CdsExportMedicationFieldReconciler.Result(SOURCE, ADDRESS, null,
                Set.of("Strength"), Set.of("Quantity"), true);
        assertThat(result.retainedStrengthRequired()).isTrue();
        assertThat(result.currentSource()).isNull();
        assertThat(result.archived()).isNull();
        assertThat(result.supersedesSenderSource()).isFalse();
        assertThat(result.toString()).doesNotContain(SOURCE, ADDRESS);
    }

    @Test
    void
            shouldRetainVerifiedDinStrengthOriginalPrescriberIdentifiersAndClock_whileExportingEditedProviderNotes()
                    throws Exception {
        var fields = baseline();
        fields.put("comment", "Current provider note café 😀");
        var result = reconcile(fixture(fields, numbers(), true));
        assertThat(result.mapping().nativeRowRepresentable()).isTrue();
        assertThat(result.mapping().value().fields().get(Field.Notes))
                .isEqualTo("Current provider note café 😀");
        assertThat(result.mapping().value().fields().get(Field.DrugIdentificationNumber))
                .isEqualTo("00123456");
        assertThat(result.mapping().value().strengthAmount()).isEqualTo("5");
        assertThat(result.mapping().value().strengthUnit()).isEqualTo("mg");
        assertThat(result.mapping().value().prescriber().firstName()).isEqualTo("Original");
        assertThat(result.currentPaths()).containsExactly("Notes");
        var received = roundTrip(result.mapping().value());
        assertThat(received.din()).isEqualTo("00123456");
        assertThat(received.strengthAmount()).isEqualTo("5");
        assertThat(received.dose()).isEqualTo("0.5-1");
        assertThat(received.providerNotes()).isEqualTo("Current provider note café 😀");
        assertThat(received.prescriberFirstName()).isEqualTo("Original");
        assertThat(received.prescriberOhip()).isEqualTo("001234");
        assertThat(received.prescriptionIdentifier()).isEqualTo("rx-source");
        assertThat(received.description()).isEqualTo("Source description");
        assertThat(received.written().original()).isEqualTo("2024-02-29T12:34:56.1200-05:00");
    }

    @Test
    void shouldProveAnImportedMonthDurationByItsUnit_andKeepItWhenUnchangedOrEditedInCarlos()
            throws Exception {
        // #3958: the importer now stores "3 months" as duration 3, durunit M (review M4).
        var months = (com.fasterxml.jackson.databind.node.ObjectNode) JSON.valueToTree(source());
        months.put("duration", "3");
        months.put("durationUnit", "M");
        var source =
                JSON.copy()
                        .disable(
                                com.fasterxml.jackson.databind.DeserializationFeature
                                        .ADJUST_DATES_TO_CONTEXT_TIME_ZONE)
                        .treeToValue(months, CdsMedicationDto.class);
        var stored = baseline();
        stored.put("duration", "3");
        stored.put("durunit", "M");
        var current = new LinkedHashMap<>(stored);
        current.put("comment", "Current provider note");
        var unchanged = reconcile(fixture(current, numbers(), true, source, stored));
        assertThat(unchanged.mapping().nativeRowRepresentable()).isTrue();
        assertThat(unchanged.preparedPaths()).contains("Duration");
        assertThat(unchanged.mapping().value().fields()).containsEntry(Field.Duration, "3 months");
        var edited = new LinkedHashMap<>(stored);
        edited.put("duration", "2");
        edited.put("durunit", "W");
        var changed = reconcile(fixture(edited, numbers(), true, source, stored));
        assertThat(changed.mapping().nativeRowRepresentable()).isTrue();
        assertThat(changed.currentPaths()).contains("Duration");
        assertThat(changed.mapping().value().fields()).containsEntry(Field.Duration, "14");
        var received = roundTrip(unchanged.mapping().value());
        assertThat(received.duration()).isEqualTo("3");
        assertThat(received.durationUnit()).isEqualTo("M");
    }

    @Test
    void shouldReadAnEditedDurationUnitAsCarlosDoes_andCarryOneWithNoCdsMeaning() throws Exception {
        // The same rule as a never-imported prescription: d, w, m and y are the units whatever
        // their case; any other stored unit, an amount with none and a duration typed as text
        // have no Duration and travel exactly in CARLOS.Medication.CurrentSource.v1.
        for (var unit : List.of(List.of("d", "7"), List.of("w", "49"), List.of("m", "7 months"))) {
            var fields = baseline();
            fields.put("duration", "7");
            fields.put("durunit", unit.get(0));
            var mapped = reconcile(fixture(fields, numbers(), true));
            assertThat(mapped.mapping().nativeRowRepresentable()).isTrue();
            assertThat(mapped.mapping().value().fields())
                    .containsEntry(Field.Duration, unit.get(1));
            assertThat(mapped.currentSource()).isNull();
        }
        for (var stored :
                List.of(
                        java.util.Arrays.asList("7", "x"),
                        java.util.Arrays.asList("7", null),
                        java.util.Arrays.asList("10 days", "D"))) {
            var fields = baseline();
            fields.put("duration", stored.get(0));
            fields.put("durunit", stored.get(1));
            var carried = reconcile(fixture(fields, numbers(), true));
            assertThat(carried.mapping().nativeRowRepresentable()).as(stored.toString()).isTrue();
            assertThat(carried.mapping().value().fields()).doesNotContainKey(Field.Duration);
            assertThat(carried.currentPaths()).contains("Duration");
            var row = JSON.readTree(carried.currentSource().replace("\\u0020", " ")).get("fields");
            assertThat(row.get("duration").asText()).isEqualTo(stored.get(0));
            if (stored.get(1) == null) assertThat(row.get("durunit").isNull()).isTrue();
            else assertThat(row.get("durunit").asText()).isEqualTo(stored.get(1));
            assertThat(row.get("freqcode").asText()).isEqualTo("BID");
            assertThat(carried.mapping().fields().get(key("duration")).rule())
                    .isEqualTo(CdsExportMedicationFieldReconciler.CARRIED);
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @org.junit.jupiter.params.provider.ValueSource(strings = "Completed")
    void shouldKeepTheOriginalHistoricalStatus_whenReexportingAnImportedPastMedication(String status)
            throws Exception {
        var original = (com.fasterxml.jackson.databind.node.ObjectNode) JSON.valueToTree(source());
        original.put("currentness", "HISTORICAL");
        original.put("past", true);
        original.put("prescriptionStatus", status);
        var imported = JSON.copy().disable(DeserializationFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE)
                .treeToValue(original, CdsMedicationDto.class);
        var stored = baseline();
        stored.put("cds_currentness", "HISTORICAL");
        stored.put("past_med", "1");
        stored.put("rxStatus", status);
        stored.put("archived", "1");
        stored.put("archived_reason", status == null ? "cds:PastMedications" : "cds:" + status);

        var result = reconcile(fixture(stored, numbers(), true, imported, stored));
        var written = result.mapping().value().fields();
        assertThat(written).containsEntry(Field.PastMedications, "Y");
        if (status == null) assertThat(written).doesNotContainKey(Field.PrescriptionStatus);
        else assertThat(written).containsEntry(Field.PrescriptionStatus, status);
        assertThat(result.currentPaths()).doesNotContain("PrescriptionStatus/PastMedications");
    }

    @Test
    void shouldExportAnImportedPrescriptionArchivedInCarlos_asNoLongerCurrent() throws Exception {
        // RxDeleteRxController.setDrugDelete and Discontinue, RxManagerImpl.discontinue/archiveDrug:
        // archived 1 with its reason and date, on the imported row itself.
        for (var reason :
                List.of(
                        List.of("deleted", "Nullified"),
                        List.of("adverseReaction", "Aborted"),
                        List.of("represcribed", "Obsolete"))) {
            var fields = baseline();
            fields.put("archived", "1");
            fields.put("archived_reason", reason.get(0));
            fields.put("archived_date", "2026-01-02 03:04:05");
            var result = reconcile(fixture(fields, numbers(), true));
            assertThat(result.mapping().nativeRowRepresentable()).as(reason.get(0)).isTrue();
            assertThat(result.mapping().value().fields())
                    .containsEntry(Field.PrescriptionStatus, reason.get(1))
                    .containsEntry(Field.PastMedications, "Y")
                    // Everything the edit did not touch is still the import's own projection.
                    .containsEntry(Field.DrugIdentificationNumber, "00123456")
                    .containsEntry(Field.Notes, "Original provider notes");
            assertThat(result.archived()).isTrue();
            assertThat(result.currentPaths()).containsExactly("PrescriptionStatus/PastMedications");
            var row = JSON.readTree(result.currentSource().replace("\\u0020", " ")).get("fields");
            assertThat(row.get("archived").asText()).isEqualTo("1");
            assertThat(row.get("archived_reason").asText()).isEqualTo(reason.get(0));
            assertThat(row.get("archived_date").asText()).isEqualTo("2026-01-02 03:04:05");
            assertThat(row.get("rxStatus").asText()).isEqualTo("Active");
            for (String column : List.of("archived", "archived_reason", "archived_date"))
                assertThat(result.mapping().fields().get(key(column)).rule())
                        .isEqualTo(CdsExportMedicationFieldReconciler.CARRIED);
        }
    }

    @Test
    void shouldCarryAnOptionSetOnAnImportedPrescription_withoutHoldingOrChangingItsElements()
            throws Exception {
        // RxHideCppController (hide_cpp) and a REST prescribe's script link, on the imported row.
        var unchanged = reconcile(fixture(baseline(), numbers(), true));
        assertThat(unchanged.currentSource()).isNull();
        assertThat(unchanged.archived()).isNull();
        for (var option :
                List.of(
                        Map.of("hide_cpp", "1"),
                        Map.of("script_no", "12"),
                        Map.of("hide_from_drug_profile", "1"))) {
            var fields = baseline();
            fields.putAll(option);
            var result = reconcile(fixture(fields, numbers(), true));
            String column = option.keySet().iterator().next();
            assertThat(result.mapping().nativeRowRepresentable()).as(column).isTrue();
            assertThat(result.currentPaths()).isEmpty();
            assertThat(result.archived()).isNull();
            assertThat(result.mapping().value().fields())
                    .isEqualTo(unchanged.mapping().value().fields());
            assertThat(
                            JSON.readTree(result.currentSource().replace("\\u0020", " "))
                                    .get("fields")
                                    .get(column)
                                    .asText())
                    .isEqualTo(option.get(column));
            assertThat(result.mapping().fields().get(key(column)).destination())
                    .isEqualTo(CdsExportMedicationFieldReconciler.RESIDUAL);
        }
    }

    @Test
    void shouldKeepARestoredQuantityUnitAndAsNeededFlag_whenTheImportedPrescriptionIsUnchanged()
            throws Exception {
        // #6198: the import restored unitName "mL" and prn 1 from the sender's
        // CARLOS.Medication.Source.v1. The sealed baseline proves the import wrote them, so the
        // unchanged prescription keeps its original Quantity ("12.5 mL") and Frequency pages,
        // and the retained carrier stays true.
        var stored = restoredBaseline();
        var result = reconcile(fixture(stored, numbers(), true, restoredSource(), stored));
        assertThat(result.mapping().nativeRowRepresentable()).isTrue();
        assertThat(result.mapping().value().fields())
                .containsEntry(Field.Quantity, "12.5 mL")
                .containsEntry(Field.Frequency, "BID PRN")
                .containsEntry(Field.DosageUnitOfMeasure, "tablet");
        assertThat(result.preparedPaths())
                .contains("Quantity", "Frequency/TreatmentType", "DosageUnitOfMeasure");
        assertThat(result.currentPaths()).isEmpty();
        for (String column : List.of("unitName", "prn", "quantity", "unit")) {
            var decision = result.mapping().fields().get(key(column));
            assertThat(decision.outcome())
                    .as(column)
                    .isEqualTo(CdsExportFieldAssessmentDto.Outcome.MAPPED);
            assertThat(decision.rule()).isEqualTo("VERIFIED_UNCHANGED_PREPARED_FIELD_PROJECTION");
        }
        assertThat(result.mapping().fields().get(key("unitName")).destination())
                .isEqualTo("Quantity");
    }

    @Test
    void shouldSupersedeTheSendersCarrier_whenARestoredQuantityUnitOrAsNeededFlagChanged()
            throws Exception {
        // The retained carrier would restate the imported value beside a changed chart: the
        // current value is exported, the sender's carrier is superseded and the current row
        // travels in CARLOS.Medication.CurrentSource.v1 (a change only the REST service or a
        // direct edit can make; no patient is held for it).
        for (var change :
                List.of(
                        Map.entry("unitName", "L"),
                        Map.entry("quantity", "20"),
                        Map.entry("freqcode", "QID"),
                        Map.entry("eTreatmentType", "ACU"),
                        Map.entry("prn", "0"))) {
            var current = restoredBaseline();
            current.put(change.getKey(), change.getValue());
            var result =
                    reconcile(
                            fixture(
                                    current,
                                    numbers(),
                                    true,
                                    restoredSource(),
                                    restoredBaseline()));
            assertThat(result.mapping().nativeRowRepresentable()).as(change.getKey()).isTrue();
            assertThat(result.supersedesSenderSource()).isTrue();
            assertThat(
                            JSON.readTree(result.currentSource().replace("\\u0020", " "))
                                    .get("fields")
                                    .get(change.getKey())
                                    .asText())
                    .isEqualTo(change.getValue());
        }
        assertThat(
                        reconcile(
                                        fixture(
                                                restoredBaseline(),
                                                numbers(),
                                                true,
                                                restoredSource(),
                                                restoredBaseline()))
                                .supersedesSenderSource())
                .isFalse();
        // A prepared unit the sealed baseline never held is not proven.
        var unproven = restoredBaseline();
        unproven.put("unitName", "tablet");
        var result = reconcile(fixture(unproven, numbers(), true, restoredSource(), unproven));
        assertThat(result.mapping().nativeRowRepresentable()).isFalse();
        assertThat(result.mapping().fields().get(key("unitName")).rule())
                .isEqualTo("PREPARED_NATIVE_PROJECTION_NOT_PROVEN");
    }

    @Test
    void shouldRetainOnlyTheRecordedDispenseUnit_whenReadingAnEarlierImportsDoseCopy() throws Exception {
        var historical = baseline();
        historical.put("unitName", "tablet"); // The earlier importer copied the source dose unit.
        var current = new LinkedHashMap<>(historical);
        current.put("quantity", "20");
        // Changing the dose unit as well must not make a copied unit or the old standard Quantity reappear.
        current.put("unit", "mg");
        var result = reconcile(fixture(current, numbers(), true, source(), historical));
        assertThat(result.mapping().value().fields()).containsEntry(Field.Quantity, "20")
                .containsEntry(Field.DosageUnitOfMeasure, "mg");
        assertThat(JSON.readTree(result.currentSource()).get("quantityUnit").isNull()).isTrue();
        assertThatThrownBy(() -> reconcile(fixture(current, numbers(), false, source(), historical)))
                .hasMessageContaining("CDS_EXPORT_MEDICATION_DISPENSE_UNIT_REQUIRES_REVIEW");
    }

    @Test
    void shouldRetainACopiedDispenseUnitsAbsence_whenOnlyTheAdministrationUnitChanges() throws Exception {
        var historical = baseline();
        historical.put("unitName", "tablet");
        var changed = new LinkedHashMap<>(historical);
        changed.put("unit", "caplet");
        var result = reconcile(fixture(changed, numbers(), true, source(), historical));
        assertThat(result.mapping().value().fields()).containsEntry(Field.Quantity, historical.get("quantity"))
                .containsEntry(Field.DosageUnitOfMeasure, "caplet");
        var carrier = JSON.readTree(result.currentSource());
        assertThat(carrier.get("quantityUnit").isNull()).isTrue();
        assertThat(carrier.path("fields").path("unitName").asText()).isEqualTo("tablet");
        assertThat(carrier.path("fields").path("unit").asText()).isEqualTo("caplet");
    }

    @Test
    void shouldKeepARestoredStrengthText_andExportTheCurrentOneWhenItChangesInPlace()
            throws Exception {
        // The import restored drugs.dosage from a CARLOS sender's carrier for a record with no
        // Strength (a database product whose first ingredient's amount Strength cannot hold).
        // Unchanged, the prescription keeps its elements, with no Strength, beside the retained
        // carrier; a further CARLOS import restores the same text.
        var stored = strengthTextBaseline();
        var result = reconcile(fixture(stored, numbers(), true, strengthTextSource(), stored));
        assertThat(result.mapping().nativeRowRepresentable()).isTrue();
        assertThat(result.mapping().value().strengthAmount()).isNull();
        assertThat(result.mapping().value().fields()).containsEntry(Field.DrugDescription, "0.0mg");
        assertThat(result.preparedPaths()).contains("Strength", "DrugDescription");
        assertThat(result.supersedesSenderSource()).isFalse();
        assertThat(result.mapping().fields().get(key("dosage")).rule())
                .isEqualTo("VERIFIED_UNCHANGED_PREPARED_FIELD_PROJECTION");
        // Changed in place (only the REST service or a direct edit can): the current text is the
        // DrugDescription, the sender's carrier is superseded and the row is carried as current.
        var changed = strengthTextBaseline();
        changed.put("dosage", "0.5mg");
        var edited =
                reconcile(
                        fixture(changed, numbers(), true, strengthTextSource(), strengthTextBaseline()));
        assertThat(edited.mapping().nativeRowRepresentable()).isTrue();
        assertThat(edited.supersedesSenderSource()).isTrue();
        assertThat(edited.mapping().value().fields()).containsEntry(Field.DrugDescription, "0.5mg");
        assertThat(edited.currentPaths()).contains("Strength", "DrugDescription");
        assertThat(edited.preparedPaths()).doesNotContain("DrugDescription");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldPublishEditedStructuredStrength_forVerificationOnTheNextImport(boolean withBaseline) throws Exception {
        var changed = baseline();
        changed.put("dosage", "500 mg / 125 mg");
        var result = reconcile(fixture(changed, numbers(), withBaseline));
        assertThat(result.mapping().value().strengthAmount()).isNull();
        assertThat(result.mapping().value().fields()).containsEntry(Field.DrugDescription, "500 mg / 125 mg");
        var current = JSON.readTree(result.currentSource());
        assertThat(current.at("/fields/dosage").textValue()).isEqualTo("500 mg / 125 mg");
        assertThat(result.currentPaths()).contains("Strength", "DrugDescription");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource(nullValues = "absent", value = {"tablet,tablet", "tablet,bottle", "absent,bottle"})
    void shouldHoldAnUnprovenStoredDispenseUnit_whenTheImportedRowHasNoBaseline(String doseUnit, String unit)
            throws Exception {
        var json = (com.fasterxml.jackson.databind.node.ObjectNode) JSON.valueToTree(source());
        json.put("doseUnit", doseUnit);
        var source = JSON.copy().disable(com.fasterxml.jackson.databind.DeserializationFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE)
                .treeToValue(json, CdsMedicationDto.class);
        var changed = baseline();
        changed.put("unit", doseUnit);
        changed.put("unitName", unit);
        assertThatThrownBy(() -> reconcile(fixture(changed, numbers(), false, source, baseline())))
                .hasMessage("CDS_EXPORT_MEDICATION_DISPENSE_UNIT_REQUIRES_REVIEW");
    }

    @Test
    void shouldRequireTheOriginalDispenseUnit_forAChangedPreBaselineMedication() throws Exception {
        var changed = restoredBaseline();
        changed.put("quantity", "20");
        var verified = reconcile(fixture(changed, numbers(), false, restoredSource(), restoredBaseline()));
        assertThat(JSON.readTree(verified.currentSource()).get("quantityUnit").textValue()).isEqualTo("mL");
        changed.put("unitName", "bottle");
        assertThatThrownBy(() -> reconcile(fixture(changed, numbers(), false, restoredSource(), restoredBaseline())))
                .hasMessage("CDS_EXPORT_MEDICATION_DISPENSE_UNIT_REQUIRES_REVIEW");
    }

    @Test
    void shouldReuseUnchangedIngredientsAndCarryTheExactCurrentValueOnEditOrClear() throws Exception {
        String original = "  [{\"name\":\"Original\",\"strength\":\"5\",\"unit\":\"mg\"}]  ";
        var sourceWithComponents = ingredientSource(original);
        var imported = baseline();
        imported.put("medication_components", original);
        var unchanged = reconcile(fixture(imported, numbers(), true, sourceWithComponents, imported));
        assertThat(unchanged.currentSource()).isNull();
        assertThat(sourceWithComponents.medicationComponents()).isEqualTo(original);
        assertThat(unchanged.supersedesSenderSource()).isFalse();
        assertThat(unchanged.mapping().fields().get(key("medication_components")).rule())
                .isEqualTo("VERIFIED_UNCHANGED_PREPARED_FIELD_PROJECTION");
        for (String edited : new String[] {original.replace("Original", "Changed"), "", null}) {
            var current = new java.util.HashMap<>(imported);
            current.put("medication_components", edited);
            var result = reconcile(fixture(current, numbers(), true, sourceWithComponents, imported));
            assertThat(result.mapping().nativeRowRepresentable()).isTrue();
            assertThat(result.supersedesSenderSource()).isTrue();
            var fields = JSON.readTree(result.currentSource().replace("\\u0020", " ")).get("fields");
            assertThat(fields.has("medication_components")).isTrue();
            assertThat(fields.get("medication_components").asText(null)).isEqualTo(edited);
            assertThat(sourceWithComponents.medicationComponents()).isEqualTo(original);
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldRemoveTheOldDrugDescription_whenTheRestoredStrengthIsCleared(String cleared) throws Exception {
        var stored = strengthTextBaseline();
        var current = new LinkedHashMap<>(stored);
        current.put("dosage", cleared);

        var result = reconcile(fixture(current, numbers(), true, strengthTextSource(), stored));

        assertThat(result.mapping().value().fields()).doesNotContainKey(Field.DrugDescription);
        assertThat(result.currentPaths()).contains("Strength", "DrugDescription");
        assertThat(result.preparedPaths()).doesNotContain("DrugDescription");
        assertThat(result.supersedesSenderSource()).isTrue();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {120, 121, 255})
    void shouldReexportTheNameWrittenByImport_whenAVerifiedArchiveHasNoDin(int length) throws Exception {
        String name = "N".repeat(length - 1) + "𐐀";
        var document = (com.fasterxml.jackson.databind.node.ObjectNode) JSON.valueToTree(source());
        document.put("name", name).putNull("din");
        document.putObject("writtenDirections").put("text", "Take daily.");
        var archive = JSON.copy().disable(DeserializationFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE)
                .treeToValue(document, CdsMedicationDto.class);
        var drugs = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class);
        var dates = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.PartialDateDao.class);
        var captured = org.mockito.ArgumentCaptor.forClass(io.github.carlos_emr.carlos.commn.model.Drug.class);
        org.mockito.Mockito.doAnswer(call -> {
            call.<io.github.carlos_emr.carlos.commn.model.Drug>getArgument(0).setId(51);
            return null;
        }).when(drugs).persist(org.mockito.ArgumentMatchers.any());
        boolean active = org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive();
        try {
            org.springframework.transaction.support.TransactionSynchronizationManager.setActualTransactionActive(true);
            assertThat(new CdsMedicationPersister(drugs, dates, null).write(27, "audit", archive))
                    .containsEntry("drugs", "51");
        } finally {
            org.springframework.transaction.support.TransactionSynchronizationManager.setActualTransactionActive(active);
        }
        org.mockito.Mockito.verify(drugs).persist(captured.capture());
        var stored = captured.getValue();
        assertThat(length <= 120 ? stored.getCustomName() : stored.getBrandName()).isEqualTo(name);
        var nativeFields = baseline();
        nativeFields.put("customName", stored.getCustomName());
        nativeFields.put("BN", stored.getBrandName());
        nativeFields.put("regional_identifier", stored.getRegionalIdentifier());
        nativeFields.put("special", stored.getSpecial());
        nativeFields.put("special_instruction", stored.getSpecialInstruction());
        var result = reconcile(fixture(nativeFields, numbers(), true, archive, nativeFields));
        assertThat(result.mapping().nativeRowRepresentable()).isTrue();
        assertThat(result.mapping().value().fields()).containsEntry(Field.DrugName, name);
        assertThat(result.preparedPaths()).contains("DrugName");
        assertThat(result.currentPaths()).isEmpty();
    }

    @Test
    void shouldKeepTheHistoricalArchiveTextAndFlagConflicts_whenReexportingAnImportedRegimen() throws Exception {
        var document = (com.fasterxml.jackson.databind.node.ObjectNode) JSON.valueToTree(source());
        document.putObject("writtenDirections").put("text", "  Take daily.");
        document.put("pharmacyInstructions", " Keep cold. ");
        var archive = JSON.copy().disable(com.fasterxml.jackson.databind.DeserializationFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE)
                .treeToValue(document, CdsMedicationDto.class);
        var imported = baseline();
        imported.put("special", archive.writtenDirections().text());
        imported.put("special_instruction", archive.pharmacyInstructions());
        var result = reconcile(fixture(imported, numbers(), true, archive, imported));
        assertThat(result.mapping().nativeRowRepresentable()).isTrue();
        assertThat(result.mapping().value().fields()).containsEntry(Field.PrescriptionInstructions, "  Take daily.");
        assertThat(result.currentPaths()).isEmpty();
        for (String column : List.of("quantity", "special", "special_instruction", "BN", "dosage", "drug_form")) {
            var edited = new java.util.HashMap<>(imported);
            edited.put(column, "Changed");
            assertThatThrownBy(() -> reconcile(fixture(edited, numbers(), true, archive, imported)))
                    .hasMessageContaining("CDS_EXPORT_ARCHIVE_REGIMEN_REQUIRES_REVIEW");
        }
    }

    static CdsMedicationDto ingredientSource(String ingredients) throws Exception {
        var json = (com.fasterxml.jackson.databind.node.ObjectNode) JSON.valueToTree(source());
        json.put("medicationComponents", ingredients);
        return JSON.copy().disable(com.fasterxml.jackson.databind.DeserializationFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE)
                .treeToValue(json, CdsMedicationDto.class);
    }

    /** {@link #source()} as imported from a CARLOS sender that wrote no Strength. */
    static CdsMedicationDto strengthTextSource() throws Exception {
        var value = (com.fasterxml.jackson.databind.node.ObjectNode) JSON.valueToTree(source());
        value.putNull("strengthAmount");
        value.putNull("strengthUnit");
        value.put("description", "0.0mg");
        value.put("strengthText", "0.0mg");
        return JSON.copy()
                .disable(
                        com.fasterxml.jackson.databind.DeserializationFeature
                                .ADJUST_DATES_TO_CONTEXT_TIME_ZONE)
                .treeToValue(value, CdsMedicationDto.class);
    }

    /** The drugs row CdsMedicationPersister writes for {@link #strengthTextSource()}. */
    static Map<String, String> strengthTextBaseline() {
        var fields = baseline();
        fields.put("dosage", "0.0mg");
        fields.put("special", "Original café drug 0.0mg\n 0.5-1 tablet PO BID");
        return fields;
    }

    /** {@link #source()} as imported from a CARLOS sender's carrier with "12.5 mL", BID PRN. */
    static CdsMedicationDto restoredSource() throws Exception {
        var value = (com.fasterxml.jackson.databind.node.ObjectNode) JSON.valueToTree(source());
        value.put("frequency", "BID PRN");
        value.put("quantityUnit", "mL");
        value.put("asNeeded", true);
        return JSON.copy()
                .disable(
                        com.fasterxml.jackson.databind.DeserializationFeature
                                .ADJUST_DATES_TO_CONTEXT_TIME_ZONE)
                .treeToValue(value, CdsMedicationDto.class);
    }

    /** The drugs row CdsMedicationPersister writes for {@link #restoredSource()}. */
    static Map<String, String> restoredBaseline() {
        var fields = baseline();
        fields.put("unitName", "mL");
        fields.put("prn", "1");
        fields.put("freqcode", "BID PRN");
        fields.put("special", "Original café drug 5 mg\n 0.5-1 tablet PO BID PRN");
        return fields;
    }

    @Test
    void shouldReuseVerifiedSourceOnlyStrength_whenOnlyProviderNotesChanged() throws Exception {
        assertThatThrownBy(() -> new CdsExportPreparedMedicationMapper().map(sourceOnlyStrength()))
                .hasMessage("CDS_EXPORT_MEDICATION_LARGE_STRENGTH_REQUIRES_RETAINED_CARRIER");
        var current = sourceOnlyStrengthBaseline();
        current.put("comment", "Current provider note");
        var result =
                reconcile(
                        fixture(
                                current,
                                numbers(),
                                true,
                                sourceOnlyStrength(),
                                sourceOnlyStrengthBaseline()));
        assertThat(result.mapping().nativeRowRepresentable()).isTrue();
        assertThat(result.preparedPaths()).contains("Strength");
        assertThat(result.mapping().value().strengthAmount()).isNull();
        assertThat(result.mapping().value().strengthUnit()).isNull();
        assertThat(result.currentPaths()).containsExactly("Notes");
    }

    @Test
    void shouldExportTheCurrentStrength_whenTheSourceOnlyStrengthPlaceholderChangesOrIsCleared()
            throws Exception {
        // Was SOURCE_ONLY_STRENGTH_PROJECTION_CHANGED. The strength a user (or the REST service)
        // put in place of the import's placeholder is the current one: the sender's Strength
        // element no longer stands, and a typed strength travels in the current-source carrier.
        for (String value : Arrays.asList("10 mg", null)) {
            var current = sourceOnlyStrengthBaseline();
            current.put("dosage", value);
            var result =
                    reconcile(
                            fixture(
                                    current,
                                    numbers(),
                                    true,
                                    sourceOnlyStrength(),
                                    sourceOnlyStrengthBaseline()));
            assertThat(result.mapping().nativeRowRepresentable()).isTrue();
            assertThat(result.currentPaths()).contains("Strength");
            assertThat(result.preparedPaths()).doesNotContain("Strength");
            assertThat(result.retainedStrengthRequired()).isFalse();
            assertThat(result.mapping().value().strengthAmount()).isNull();
            if (value != null) {
                assertThat(result.mapping().fields().get(key("dosage")).rule())
                        .isEqualTo(CdsExportMedicationFieldReconciler.CARRIED);
                assertThat(result.currentSource()).contains("\"dosage\":\"10\\u0020mg\"");
            }
        }
    }

    @Test
    void shouldPreserveNativeClearsAndAChangedQuantity_withoutRestoringTheOldValue()
            throws Exception {
        var fields = baseline();
        fields.put("comment", null);
        fields.put("quantity", "21.5");
        var result = reconcile(fixture(fields, numbers(), true));
        assertThat(result.mapping().nativeRowRepresentable()).isTrue();
        assertThat(result.mapping().value().fields())
                .doesNotContainKey(Field.Notes)
                .containsEntry(Field.Quantity, "21.5");
        assertThat(result.currentPaths()).containsExactlyInAnyOrder("Notes", "Quantity");
    }

    @Test
    void shouldCarryAFloatEditHiddenInTheLegacyDisplay_andItsStaleGeneratedInstructions()
            throws Exception {
        var changed = new HashMap<>(numbers());
        changed.put("takemin", numeric("3f000001"));
        var f = fixture(baseline(), changed, true);
        var result = reconcile(f);
        assertThat(f.witness().digest())
                .isEqualTo(f.checked().units().get(ADDRESS).getFirst().expected().digest());
        // The dose text the chart shows is still exported; the changed bounds and the SIG the
        // import generated from the old values travel in the current-source carrier.
        assertThat(result.mapping().nativeRowRepresentable()).isTrue();
        assertThat(result.currentPaths()).contains("Dosage", "generatedInstructions");
        assertThat(result.mapping().value().fields()).containsEntry(Field.Dosage, "0.5-1");
        assertThat(result.mapping().fields().get(key("special")).rule())
                .isEqualTo(CdsExportMedicationFieldReconciler.CARRIED);
        assertThat(result.currentSource()).contains("\"takemin\"");
    }

    @Test
    void shouldDecideALegacyImportWithoutABaseline_fromItsCurrentRowInsteadOfHolding()
            throws Exception {
        // An import made before the native baseline was recorded (2026.08.0-beta7) keeps only
        // its receipt's digest, and the witness of an exact float column cannot stand in for the
        // row the import wrote. No exact historical float is invented: the whole prescription is
        // the current row's, by the rule of a never-imported one, and every element group is
        // current. It held the patient (CDS_EXPORT_MEDICATION_FIELD_BASELINE_REQUIRED).
        var f = fixture(baseline(), numbers(), false);
        var result = reconcile(f);
        assertThat(result.mapping().nativeRowRepresentable()).isTrue();
        assertThat(result.preparedPaths())
                .doesNotContain("Dosage", "DrugName", "PrescriptionStatus/PastMedications");
        assertThat(result.currentPaths())
                .contains("Dosage", "DrugName", "PrescriptionStatus/PastMedications");
    }

    @Test
    void shouldExportAChangedStrengthTextAndDate_asOnANeverImportedPrescription()
            throws Exception {
        // A changed strength text has no typed Strength: the element is removed and the text
        // carried. A changed date is a plain calendar date and supersedes the source clock.
        var fields = baseline();
        fields.put("dosage", "10 mg");
        var strength = reconcile(fixture(fields, numbers(), true));
        assertThat(strength.mapping().nativeRowRepresentable()).isTrue();
        assertThat(strength.mapping().value().strengthAmount()).isNull();
        assertThat(strength.currentSource()).contains("\"dosage\":\"10\\u0020mg\"");
        fields = baseline();
        fields.put("written_date", "2024-03-01");
        var result = reconcile(fixture(fields, numbers(), true));
        assertThat(result.mapping().nativeRowRepresentable()).isTrue();
        assertThat(result.mapping().value().written().lexical()).isEqualTo("2024-03-01");
        assertThat(result.currentPaths()).contains("PrescriptionWrittenDate");
    }

    @Test
    void shouldRequireReviewForDeletedOrAliasedOccurrences_withoutResurrectingOrDuplicatingThem()
            throws Exception {
        var f = fixture(baseline(), numbers(), true);
        var ref = f.checked().units().get(ADDRESS).getFirst();
        var deleted =
                new CdsExportRetainedReceiptVerificationDto(
                        SOURCE,
                        Map.of(
                                ADDRESS,
                                List.of(
                                        new CheckedReference(
                                                ref.expected(), null, Reason.ROW_NOT_IN_CAPTURE))),
                        Set.of(),
                        Set.of(ADDRESS));
        assertThatThrownBy(
                        () ->
                                new CdsExportMedicationFieldReconciler()
                                        .reconcile(
                                                27, f.index(), ADDRESS, deleted, null, null,
                                                List.of(), Map.of()))
                .hasMessage("CDS_EXPORT_MEDICATION_DELETION_REQUIRES_REVIEW");
        String alias = RUN + ":" + "f".repeat(64);
        var references = new LinkedHashMap<>(f.index().references());
        references.put(alias, references.get(ADDRESS));
        var index =
                new CdsExportRetainedIndexDto(
                        SOURCE,
                        3,
                        4096,
                        f.index().tables(),
                        Set.of(ADDRESS, alias),
                        references,
                        Map.of());
        var checked =
                new CdsExportRetainedReceiptVerificationDto(
                        SOURCE,
                        Map.of(ADDRESS, List.of(ref), alias, List.of(ref)),
                        Set.of(ADDRESS, alias),
                        Set.of());
        assertThatThrownBy(
                        () ->
                                new CdsExportMedicationFieldReconciler()
                                        .reconcile(
                                                27,
                                                index,
                                                ADDRESS,
                                                checked,
                                                f.row(),
                                                f.witness(),
                                                List.of(),
                                                Map.of()))
                .hasMessage("CDS_EXPORT_MEDICATION_ALIAS_REQUIRES_REVIEW");
    }

    @Test
    void shouldRejectSubstitutedSqlOrExactNumericRowValues_beforeSelectingAnyClinicalField()
            throws Exception {
        var f = fixture(baseline(), numbers(), true);
        var values = new LinkedHashMap<>(f.row().fields());
        values.put("comment", "Substituted");
        assertThatThrownBy(
                        () ->
                                new CdsExportMedicationFieldReconciler()
                                        .reconcile(
                                                27,
                                                f.index(),
                                                ADDRESS,
                                                f.checked(),
                                                new CdsExportCapturedTextRowDto(
                                                        "drugs",
                                                        f.row().recordKey(),
                                                        values,
                                                        numbers()),
                                                f.witness(),
                                                List.of(),
                                                Map.of()))
                .hasMessage("CDS_EXPORT_MEDICATION_RECONCILIATION_SCOPE_INVALID");
        var numeric = new LinkedHashMap<>(numbers());
        numeric.put("takemin", numeric("3f000001"));
        assertThatThrownBy(
                        () ->
                                new CdsExportMedicationFieldReconciler()
                                        .reconcile(
                                                27,
                                                f.index(),
                                                ADDRESS,
                                                f.checked(),
                                                new CdsExportCapturedTextRowDto(
                                                        "drugs",
                                                        f.row().recordKey(),
                                                        f.row().fields(),
                                                        numeric),
                                                f.witness(),
                                                List.of(),
                                                Map.of()))
                .hasMessage("CDS_EXPORT_MEDICATION_RECONCILIATION_SCOPE_INVALID");
    }

    @Test
    void shouldQualifyNativeDoseBoundsOnlyWithExactValues_andRefuseTheUndocumentedZeroDefault()
            throws Exception {
        var fields = CdsExportMedicationMapperUnitTest.baseline();
        fields.put("takemin", "0.1");
        fields.put("takemax", "0.1");
        fields.put("cds_dose_text", null);
        var low = numeric("3dcccccd");
        var high = numeric("3dccccce");
        var row =
                new CdsExportCapturedTextRowDto(
                        "drugs",
                        CdsExportPatientTableSourceReader.key(51),
                        fields,
                        Map.of("takemin", low, "takemax", high));
        var result = new CdsExportMedicationMapper().map(27, row, List.of());
        assertThat(result.nativeRowRepresentable()).isTrue();
        assertThat(result.value().fields().get(Field.Dosage)).isEqualTo("0.1-0.10000001");
        var zeros = Map.of("takemin", numeric("00000000"), "takemax", numeric("00000000"));
        fields.put("takemin", "0");
        fields.put("takemax", "0");
        assertThat(
                        new CdsExportMedicationMapper()
                                .map(
                                        27,
                                        new CdsExportCapturedTextRowDto(
                                                "drugs", row.recordKey(), fields, zeros),
                                        List.of())
                                .nativeRowRepresentable())
                .isFalse();
        fields.put("takemax", "1");
        var signedZero = Map.of("takemin", numeric("80000000"), "takemax", numeric("3f800000"));
        assertThat(
                        new CdsExportMedicationMapper()
                                .map(
                                        27,
                                        new CdsExportCapturedTextRowDto(
                                                "drugs", row.recordKey(), fields, signedZero),
                                        List.of())
                                .nativeRowRepresentable())
                .isFalse();
    }

    @Test
    void shouldRefuseToReconcileAnImportedPrescription_whenItsRetainedNativeBaselineCannotBeRead() throws Exception {
        var recorded = fixture(baseline(), numbers(), true);
        var original = recorded.index();
        var tables = new java.util.HashMap<>(original.tables());
        var item = tables.get("cds_import_unit").entrySet().iterator().next();
        var properties = new java.util.HashMap<>(item.getValue().fields());
        properties.put("native_baseline", "");
        tables.put("cds_import_unit", Map.of(item.getKey(),
                new CdsExportCapturedTextRowDto("cds_import_unit", item.getValue().recordKey(), properties)));
        var index = new CdsExportRetainedIndexDto(original.sourceManifestSha256(), original.metadataRows(), original.metadataBytes(),
                tables, original.appliedUnits(), original.references(), original.nativeParents(), original.effectiveOptionsByUnit());
        var incomplete = new Fixture(index, recorded.checked(), recorded.row(), recorded.witness());

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> reconcile(incomplete))
                .isInstanceOf(java.io.IOException.class)
                .hasMessage("CDS_EXPORT_MEDICATION_RECONCILIATION_SCOPE_INVALID");
    }

    record Fixture(
            CdsExportRetainedIndexDto index,
            CdsExportRetainedReceiptVerificationDto checked,
            CdsExportCapturedTextRowDto row,
            CdsExportNativeRowReceiptDto witness) {}

    @Test
    void shouldReconcilePreUpgradeBeta9DrugsBaseline_whenUntouchedArchivedOrComponentsAdded()
            throws Exception {
        // 1. Untouched beta8/beta9 import (65-column baseline vs 69-column current drugs row):
        // must not hold the patient and must preserve all original source fields.
        var untouchedCurrent = baseline();
        var untouchedResult =
                reconcile(
                        fixtureWithBaselineColumns(
                                untouchedCurrent,
                                numbers(),
                                true,
                                source(),
                                baseline(),
                                preUpgradeDrugsColumns()));
        assertThat(untouchedResult.mapping().nativeRowRepresentable()).isTrue();
        assertThat(untouchedResult.currentPaths()).isEmpty();
        assertThat(untouchedResult.currentSource()).isNull();
        assertThat(untouchedResult.mapping().value().fields().get(Field.DrugIdentificationNumber))
                .isEqualTo("00123456");

        // The next released schema had lifecycle snapshots and lacked only the ingredient column.
        var beforeIngredients = new ArrayList<>(CdsExportPatientTableReadSupport.Plan.DRUGS.columns());
        beforeIngredients.remove("medication_components");
        var preIngredients = reconcile(fixtureWithBaselineColumns(baseline(), numbers(), true, source(), baseline(), beforeIngredients));
        assertThat(preIngredients.mapping().nativeRowRepresentable()).isTrue();
        assertThat(preIngredients.currentPaths()).isEmpty();
        assertThat(preIngredients.currentSource()).isNull();

        // A pre-upgrade receipt predates the ingredient column. It cannot prove a non-empty projection.
        var unproven = reconcile(fixtureWithBaselineColumns(baseline(), numbers(), true,
                ingredientSource("retained ingredients"), baseline(), preUpgradeDrugsColumns()));
        assertThat(unproven.mapping().fields().get(key("medication_components")).rule())
                .isEqualTo("PREPARED_NATIVE_PROJECTION_NOT_PROVEN");

        // 2. Discontinued/archived after upgrade: V1.0.59.56 lifecycle columns become non-NULL.
        var archivedCurrent = baseline();
        archivedCurrent.put("archived", "1");
        archivedCurrent.put("archived_reason", "allergy");
        archivedCurrent.put("archived_date", "2026-11-28 10:00:00");
        archivedCurrent.put("archived_before_lifecycle", "0");
        archivedCurrent.put("archived_date_before_lifecycle", null);
        archivedCurrent.put("archived_reason_before_lifecycle", null);
        var archivedResult =
                reconcile(
                        fixtureWithBaselineColumns(
                                archivedCurrent,
                                numbers(),
                                true,
                                source(),
                                baseline(),
                                preUpgradeDrugsColumns()));
        assertThat(archivedResult.mapping().nativeRowRepresentable()).isTrue();
        assertThat(archivedResult.archived()).isTrue();
        assertThat(archivedResult.currentPaths()).contains("PrescriptionStatus/PastMedications");
        assertThat(archivedResult.preparedPaths()).contains("DrugIdentificationNumber", "Strength");
        assertThat(archivedResult.currentSource()).contains("archived_before_lifecycle");

        // 3. Post-upgrade medication_components populated on a beta8/beta9 imported row.
        var withComponents = baseline();
        withComponents.put(
                "medication_components", "[{\"name\":\"Amoxicillin\",\"strength\":\"5\",\"unit\":\"mg\"}]");
        var componentsResult =
                reconcile(
                        fixtureWithBaselineColumns(
                                withComponents,
                                numbers(),
                                true,
                                source(),
                                baseline(),
                                preUpgradeDrugsColumns()));
        assertThat(componentsResult.mapping().nativeRowRepresentable()).isTrue();
        assertThat(componentsResult.currentSource()).contains("medication_components");

        // 4. A baseline missing an unrelated column (e.g., comment) must still hold for review.
        var missingUnrelated = new ArrayList<>(preUpgradeDrugsColumns());
        missingUnrelated.remove("comment");
        assertThatThrownBy(
                        () ->
                                reconcile(
                                        fixtureWithBaselineColumns(
                                                baseline(),
                                                numbers(),
                                                true,
                                                source(),
                                                baseline(),
                                                missingUnrelated)))
                .hasMessage("CDS_EXPORT_MEDICATION_FIELD_CODEC_REQUIRES_REVIEW");

        // 5. Untouched beta7 import (native_baseline == null, 65-column digest) reconciles from
        // current row without holding.
        var beta7Result =
                reconcile(
                        fixtureWithBaselineColumns(
                                baseline(),
                                numbers(),
                                false,
                                source(),
                                baseline(),
                                preUpgradeDrugsColumns()));
        assertThat(beta7Result.mapping().nativeRowRepresentable()).isTrue();
        assertThat(beta7Result.preparedPaths())
                .doesNotContain("Dosage", "DrugIdentificationNumber", "Strength");
        assertThat(beta7Result.currentPaths())
                .contains("Dosage", "DrugIdentificationNumber", "Strength");
    }

    @Test
    void shouldRejectNonDrugMismatchedOrUnsupportedSchemaEvolution_inProjectionEvidence() {
        var current = state(baseline(), numbers());
        var preUpgrade = state(baseline(), numbers(), preUpgradeDrugsColumns());

        // Different table or different row id refuses schema-evolution extension.
        var nonDrugOriginal = new CdsNativeRowState("allergies", "51", preUpgrade.columns(), preUpgrade.cells());
        assertThatThrownBy(() -> CdsExportMedicationProjectionEvidence.compare(nonDrugOriginal, current))
                .isInstanceOf(IllegalArgumentException.class);
        var nonDrugCurrent = new CdsNativeRowState("allergies", "51", current.columns(), current.cells());
        assertThatThrownBy(() -> CdsExportMedicationProjectionEvidence.compare(preUpgrade, nonDrugCurrent))
                .isInstanceOf(IllegalArgumentException.class);
        var otherIdCurrent = new CdsNativeRowState("drugs", "52", current.columns(), current.cells());
        assertThatThrownBy(() -> CdsExportMedicationProjectionEvidence.compare(preUpgrade, otherIdCurrent))
                .isInstanceOf(IllegalArgumentException.class);

        // Current state with wrong column count or renamed column refuses extension.
        var shortCurrent = new CdsNativeRowState(
                "drugs", "51", current.columns().subList(0, 2), current.cells().subList(0, 2));
        assertThat(CdsExportMedicationProjectionEvidence.compare(preUpgrade, shortCurrent).schemaChanged()).isTrue();
        var renamedCols = new ArrayList<>(current.columns());
        renamedCols.set(0, new CdsNativeRowDigest.Column("unexpected_id", "VARCHAR", 128, 0));
        var renamedCurrent = new CdsNativeRowState("drugs", "51", renamedCols, current.cells());
        assertThat(CdsExportMedicationProjectionEvidence.compare(preUpgrade, renamedCurrent).schemaChanged()).isTrue();

        // Unsupported added column types (exact numeric or TIMESTAMP) refuse extension.
        for (String badType : List.of("FLOAT", "TIMESTAMP", "tImEsTaMp", "TİMESTAMP")) {
            var badCols = new ArrayList<>(current.columns());
            int idx = CdsExportPatientTableReadSupport.Plan.DRUGS.columns().indexOf("medication_components");
            badCols.set(idx, new CdsNativeRowDigest.Column("medication_components", badType, 128, 0));
            var badCurrent = new CdsNativeRowState("drugs", "51", badCols, current.cells());
            assertThat(CdsExportMedicationProjectionEvidence.compare(preUpgrade, badCurrent).schemaChanged()).isTrue();
        }

        // Baseline that already includes one added column, or has an extra trailing column, refuses extension.
        var partialCols = new ArrayList<>(preUpgradeDrugsColumns());
        partialCols.add("medication_components");
        var partialBaseline = state(baseline(), numbers(), partialCols);
        assertThat(CdsExportMedicationProjectionEvidence.compare(partialBaseline, current).schemaChanged()).isTrue();

        var extraCols = new ArrayList<>(preUpgrade.columns());
        extraCols.add(new CdsNativeRowDigest.Column("extra_col", "VARCHAR", 128, 0));
        var extraCells = new ArrayList<>(preUpgrade.cells());
        extraCells.add(new CdsNativeRowState.Cell(true, 0, null));
        var extraBaseline = new CdsNativeRowState("drugs", "51", extraCols, extraCells);
        assertThat(CdsExportMedicationProjectionEvidence.compare(extraBaseline, current).schemaChanged()).isTrue();

        // Baseline with wrong type on an existing column refuses extension.
        var wrongTypeCols = new ArrayList<>(preUpgrade.columns());
        wrongTypeCols.set(0, new CdsNativeRowDigest.Column(wrongTypeCols.get(0).name(), "INT", 10, 0));
        var wrongTypeBaseline = new CdsNativeRowState("drugs", "51", wrongTypeCols, preUpgrade.cells());
        assertThat(CdsExportMedicationProjectionEvidence.compare(wrongTypeBaseline, current).schemaChanged()).isTrue();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "archived_before_lifecycle,BIT,1,0,false", "archived_before_lifecycle,TINYINT,1,0,false",
            "archived_before_lifecycle,TINYINT,3,0,true", "archived_before_lifecycle,TINYINT,1,1,true",
            "archived_before_lifecycle,VARCHAR,1,0,true",
            "archived_before_lifecycle,BOOLEAN,3,0,true", "archived_date_before_lifecycle,DATETIME,26,6,true",
            "archived_date_before_lifecycle,DATE,19,0,true", "archived_date_before_lifecycle,DATETIME,26,0,true",
            "archived_reason_before_lifecycle,TEXT,100,0,true",
            "archived_reason_before_lifecycle,VARCHAR,99,0,true", "medication_components,MEDIUMTEXT,4194303,0,false",
            "medication_components,TEXT,65535,0,true", "medication_components,MEDIUMTEXT,256,0,true"
    })
    void shouldVerifyThePhysicalColumnDefinition_beforeExtendingAnOldReceipt(
            String field, String type, int precision, int scale, boolean drift) {
        assertThat(preUpgradeSchemaChangedWith(new CdsNativeRowDigest.Column(field, type, precision, scale)))
                .isEqualTo(drift);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "medication_components,false", "archived_before_lifecycle,true", "archived_reason_before_lifecycle,true"
    })
    void shouldDistinguishTheReleasedPreIngredientSchema_fromAPartialLifecycleMigration(
            String absent, boolean requiresReview) {
        var installedNames = new ArrayList<>(CdsExportPatientTableReadSupport.Plan.DRUGS.columns());
        installedNames.remove("medication_components");
        installedNames.add("medication_components");
        var previousNames = installedNames.stream().filter(name -> !name.equals(absent)).toList();
        var previous = state(baseline(), numbers(), previousNames);
        var installed = state(baseline(), numbers(), installedNames);
        assertThat(CdsExportMedicationProjectionEvidence.compare(previous, installed).schemaChanged())
                .isEqualTo(requiresReview);
    }

    @Test
    void shouldRecognizeAWidenedAdministrationMethod_whenTheReceiptAlreadyContainsEveryColumn() {
        var installed = state(baseline(), numbers());
        var oldColumns = new ArrayList<>(installed.columns());
        int method = CdsExportPatientTableReadSupport.Plan.DRUGS.columns().indexOf("method");
        oldColumns.set(method, new CdsNativeRowDigest.Column("method", "CHAR", 5, 0));
        var previous = new CdsNativeRowState("drugs", "51", oldColumns, installed.cells());
        assertThat(CdsExportMedicationProjectionEvidence.compare(previous, installed).schemaChanged()).isFalse();
    }

    static boolean preUpgradeSchemaChangedWith(CdsNativeRowDigest.Column addedColumn) {
        var before = state(baseline(), numbers(), preUpgradeDrugsColumns());
        var current = state(baseline(), numbers());
        var columns = new ArrayList<>(current.columns());
        int index = CdsExportPatientTableReadSupport.Plan.DRUGS.columns().indexOf(addedColumn.name());
        columns.set(index, addedColumn);
        var installed = new CdsNativeRowState("drugs", "51", columns, current.cells());
        return CdsExportMedicationProjectionEvidence.compare(before, installed).schemaChanged();
    }

    private static List<String> preUpgradeDrugsColumns() {
        return CdsExportPatientTableReadSupport.Plan.DRUGS.columns().stream()
                .filter(c -> !CdsExportMedicationProjectionEvidence.ADDED_DRUG_COLUMNS.contains(c))
                .toList();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "cHaR,5,0,vArChAr,50,0,false", "vArChAr,5,0,VARCHAR,50,0,false", "VARCHAR,5,0,CHAR,50,0,true",
            "VARCHＡR,5,0,VARCHAR,50,0,true", "CHAR,5,0,VARCHＡR,50,0,true",
            "CHAR,0,0,VARCHAR,50,0,true", "CHAR,60,0,VARCHAR,50,0,true",
            "CHAR,5,0,VARCHAR,49,0,true", "CHAR,5,0,VARCHAR,50,1,true"
    })
    void shouldRecognizeOnlyCompatibleSqlColumns_whenReconcilingAWidenedMethod(
            String previousType, int previousWidth, int previousScale, String installedType,
            int installedWidth, int installedScale, boolean requiresReview) {
        var oldRow = state(baseline(), numbers(), preUpgradeDrugsColumns());
        var installedRow = state(baseline(), numbers());
        var oldColumns = new ArrayList<>(oldRow.columns());
        var installedColumns = new ArrayList<>(installedRow.columns());
        oldColumns.set(preUpgradeDrugsColumns().indexOf("method"), new CdsNativeRowDigest.Column("method", previousType, previousWidth, previousScale));
        installedColumns.set(CdsExportPatientTableReadSupport.Plan.DRUGS.columns().indexOf("method"),
                new CdsNativeRowDigest.Column("method", installedType, installedWidth, installedScale));
        var before = new CdsNativeRowState("drugs", "51", oldColumns, oldRow.cells());
        var now = new CdsNativeRowState("drugs", "51", installedColumns, installedRow.cells());
        assertThat(CdsExportMedicationProjectionEvidence.compare(before, now).schemaChanged()).isEqualTo(requiresReview);
    }

    static CdsExportMedicationFieldReconciler.Result reconcile(Fixture f) throws Exception {
        return new CdsExportMedicationFieldReconciler()
                .reconcile(
                        27,
                        f.index(),
                        ADDRESS,
                        f.checked(),
                        f.row(),
                        f.witness(),
                        List.of(),
                        Map.of());
    }

    static Fixture fixture(
            Map<String, String> fields,
            Map<String, CdsExactNumeric> numeric,
            boolean includeBaseline)
            throws Exception {
        return fixture(fields, numeric, includeBaseline, source(), baseline());
    }

    static Fixture fixture(
            Map<String, String> fields,
            Map<String, CdsExactNumeric> numeric,
            boolean includeBaseline,
            CdsMedicationDto source,
            Map<String, String> original)
            throws Exception {
        return fixtureWithBaselineColumns(
                fields,
                numeric,
                includeBaseline,
                source,
                original,
                CdsExportPatientTableReadSupport.Plan.DRUGS.columns());
    }

    private static Fixture fixtureWithBaselineColumns(
            Map<String, String> fields,
            Map<String, CdsExactNumeric> numeric,
            boolean includeBaseline,
            CdsMedicationDto source,
            Map<String, String> original,
            List<String> baselineColumns)
            throws Exception {
        var oldNumbers =
                original.get("takemin") == null && original.get("takemax") == null
                        ? Map.<String, CdsExactNumeric>of()
                        : numbers();
        var old = state(original, oldNumbers, baselineColumns);
        var now = state(fields, numeric);
        String id = CdsImportKeys.hash(RUN, UNIT);
        String sourceDigest = "c".repeat(64), options = "d".repeat(64), ruleset = "e".repeat(64);
        var ref = new CdsExportRetainedIndexDto.Reference("drugs", "51", old.digest());
        String references = JSON.writeValueAsString(Map.of("protocol", 2, "refs", List.of(ref))),
                target = sha(references);
        var prepared =
                new CdsMedicationNativeDto(
                        source,
                        new CdsProviderMatchDto(
                                null, CdsProviderMatchDto.Outcome.UNMATCHED_IDENTIFIER));
        String payload = JSON.writeValueAsString(prepared);
        var unit =
                new LinkedHashMap<String, String>(
                        Map.of(
                                "id",
                                id,
                                "run_id",
                                RUN,
                                "unit_key",
                                UNIT,
                                "category",
                                "MedicationsAndTreatments",
                                "state",
                                "COMMITTED",
                                "source_digest",
                                sourceDigest,
                                "target_references",
                                references,
                                "target_digest",
                                target));
        unit.put(
                "native_baseline",
                includeBaseline
                        ? CdsNativeBaselineCodec.encode(references, target, List.of(old))
                        : null);
        var prep =
                Map.of(
                        "id",
                        id,
                        "run_id",
                        RUN,
                        "unit_key",
                        UNIT,
                        "source_digest",
                        sourceDigest,
                        "options_digest",
                        options,
                        "ruleset_digest",
                        ruleset,
                        "payload_type",
                        CdsMedicationNativeDto.class.getName(),
                        "payload",
                        payload,
                        "digest",
                        CdsPreparationSeal.digest(
                                CdsMedicationNativeDto.class.getName(),
                                sourceDigest,
                                options,
                                ruleset,
                                payload));
        var tables =
                Map.of(
                        "cds_import_unit",
                        Map.of(id, new CdsExportCapturedTextRowDto("cds_import_unit", id, unit)),
                        "cds_import_preparation",
                        Map.of(
                                id,
                                new CdsExportCapturedTextRowDto(
                                        "cds_import_preparation", id, prep)),
                        "cds_import_run",
                        Map.of(
                                RUN,
                                new CdsExportCapturedTextRowDto(
                                        "cds_import_run",
                                        RUN,
                                        Map.of(
                                                "id",
                                                RUN,
                                                "options_digest",
                                                options,
                                                "ruleset_digest",
                                                ruleset))));
        var index =
                new CdsExportRetainedIndexDto(
                        SOURCE,
                        3,
                        4096,
                        tables,
                        Set.of(ADDRESS),
                        Map.of(ADDRESS, List.of(ref)),
                        Map.of());
        var difference = CdsNativeRowComparison.compare(old, now);
        boolean same = old.digest().equals(now.digest()) && difference.unchangedProjection();
        Reason reason =
                difference.schemaChanged()
                        ? Reason.RECEIPT_FIELD_CODEC_UNQUALIFIED
                        : same ? Reason.UNCHANGED_ROW : Reason.CHANGED_ROW;
        var checked =
                new CdsExportRetainedReceiptVerificationDto(
                        SOURCE,
                        Map.of(
                                ADDRESS,
                                List.of(
                                        new CheckedReference(
                                                ref,
                                                now.digest(),
                                                reason,
                                                difference))),
                        same ? Set.of(ADDRESS) : Set.of(),
                        same ? Set.of() : Set.of(ADDRESS));
        var row =
                new CdsExportCapturedTextRowDto(
                        "drugs", CdsExportPatientTableSourceReader.key(51), fields, numeric);
        return new Fixture(
                index,
                checked,
                row,
                new CdsExportNativeRowReceiptDto(
                        "drugs", "51", row.recordKey(), now.digest(), now));
    }

    @Test
    void shouldKeepSourceValues_whenAnOlderCallerRestoresDispensingWithoutIngredients() {
        var original = source();
        var restored = legacyDispensing(original, "bottle", "5 mg", false, false);
        assertThat(restored).usingRecursiveComparison().ignoringFields("quantityUnit", "asNeeded", "strengthText")
                .isEqualTo(original);
        assertThat(restored.quantityUnit()).isEqualTo("bottle");
        assertThat(restored.asNeeded()).isFalse();
        assertThat(restored.strengthText()).isEqualTo("5 mg");
        assertThat(restored.medicationComponents()).isNull();
        assertThat(restored.writtenDirections()).isNull();
    }

    @Test
    void shouldRefuseInvalidRestoredFields_whenAnOlderCallerSuppliesConflictingStrengthOrAnEmptyUnit() {
        var original = source();
        assertThatThrownBy(() -> legacyDispensing(original, "", null, false, false))
                .hasMessage("CDS_MEDICATION_QUANTITY_UNIT_INVALID");
        assertThatThrownBy(() -> legacyDispensing(original, null, "", false, false))
                .hasMessage("CDS_MEDICATION_STRENGTH_TEXT_INVALID");
        assertThatThrownBy(() -> legacyDispensing(original, null, "5 mg", true, true))
                .hasMessage("CDS_MEDICATION_STRENGTH_TEXT_INVALID");
        assertThatThrownBy(() -> legacyDispensing(original, null, null, true, false))
                .hasMessage("A source-only medication strength requires clinical reconciliation");
    }

    @Test
    void shouldProtectTheOriginalDirectionText_whenAStoredMarkerIsLogged() {
        var directions = new CdsMedicationDto.WrittenDirections("Original patient directions");
        assertThat(directions.text()).isEqualTo("Original patient directions");
        assertThat(directions.toString()).isEqualTo("WrittenDirections[protected]");
    }

    private static CdsMedicationDto legacyDispensing(CdsMedicationDto source, String unit, String strength,
            boolean strengthSourceOnly, boolean requiresReconciliation) {
        return new CdsMedicationDto(source.name(), source.din(), source.description(), source.strengthAmount(),
                source.strengthUnit(), source.dose(), source.doseUnit(), source.form(), source.route(), source.frequency(),
                source.duration(), source.durationUnit(), source.refillDurationDays(), source.quantity(),
                source.refillQuantity(), source.repeats(), source.longTerm(), source.past(), source.compliance(),
                source.substitutionNotAllowed(), source.nonAuthoritative(), source.treatmentType(), source.prescriptionStatus(),
                source.currentness(), source.prescriberName(), source.prescriberOhip(), source.prescriberFirstName(),
                source.prescriberLastName(), source.providerNotes(), source.pharmacyInstructions(), source.dispenseInterval(),
                source.protocol(), source.priorPrescription(), source.prescriptionIdentifier(), source.written(), source.start(),
                strengthSourceOnly, requiresReconciliation, source.diagnostics(), unit, false, strength);
    }

    static CdsMedicationDto source() {
        return new CdsMedicationDto(
                "Original café drug",
                "00123456",
                "Source description",
                "5",
                "mg",
                "0.5-1",
                "tablet",
                "tablet",
                "PO",
                "BID",
                "030",
                "D",
                30,
                "12.5",
                12,
                2,
                true,
                false,
                false,
                true,
                false,
                "CHRON",
                "Active",
                CdsMedicationDto.Currentness.CURRENT,
                "Original Physician",
                "001234",
                "Original",
                "Physician",
                "Original provider notes",
                "Original instructions",
                "7",
                "proto",
                "prior",
                "rx-source",
                CdsTemporal.parse(null, null, null, "2024-02-29T12:34:56.1200-05:00", "Date"),
                CdsTemporal.parse(null, null, "2020-02-29", null, "Date"),
                false,
                false,
                List.of());
    }

    /** {@link #source()} whose imported Notes are {@code notes}. */
    static CdsMedicationDto sourceWithNotes(String notes) throws Exception {
        var value = (com.fasterxml.jackson.databind.node.ObjectNode) JSON.valueToTree(source());
        value.put("providerNotes", notes);
        return JSON.copy()
                .disable(
                        com.fasterxml.jackson.databind.DeserializationFeature
                                .ADJUST_DATES_TO_CONTEXT_TIME_ZONE)
                .treeToValue(value, CdsMedicationDto.class);
    }

    static CdsMedicationDto sourceOnlyStrength() throws Exception {
        var value = (com.fasterxml.jackson.databind.node.ObjectNode) JSON.valueToTree(source());
        value.putNull("strengthAmount");
        value.putNull("strengthUnit");
        value.put("strengthSourceOnly", true);
        value.put("sourceRequiresReconciliation", true);
        return JSON.copy()
                .disable(
                        com.fasterxml.jackson.databind.DeserializationFeature
                                .ADJUST_DATES_TO_CONTEXT_TIME_ZONE)
                .treeToValue(value, CdsMedicationDto.class);
    }

    static Map<String, String> sourceOnlyStrengthBaseline() {
        var fields = baseline();
        String placeholder = "[Source strength: see imported medication details]";
        fields.put("dosage", placeholder);
        fields.put("special", "Original café drug " + placeholder + "\n 0.5-1 tablet PO BID");
        fields.put("cds_projection_incomplete", "1");
        return fields;
    }

    static Map<String, String> baseline() {
        var fields = new LinkedHashMap<String, String>();
        CdsExportPatientTableReadSupport.Plan.DRUGS
                .columns()
                .forEach(column -> fields.put(column, null));
        fields.putAll(
                Map.of(
                        "drugid",
                        "51",
                        "demographic_no",
                        "27",
                        "provider_no",
                        "",
                        "GCN_SEQNO",
                        "0",
                        "BN",
                        "Original café drug",
                        "regional_identifier",
                        "00123456",
                        "written_date",
                        "2024-02-29",
                        "rx_date",
                        "2020-02-29",
                        "start_date_unknown",
                        "0"));
        fields.putAll(
                Map.of(
                        "duration",
                        "030",
                        "durunit",
                        "D",
                        "quantity",
                        "12.5",
                        "repeat",
                        "2",
                        "refill_duration",
                        "30",
                        "refill_quantity",
                        "12",
                        "freqcode",
                        "BID",
                        "route",
                        "PO",
                        "drug_form",
                        "tablet"));
        fields.putAll(
                Map.of(
                        "unit",
                        "tablet",
                        "cds_dose_text",
                        "0.5-1",
                        "takemin",
                        "0.5",
                        "takemax",
                        "1",
                        "dosage",
                        "5 mg",
                        "long_term",
                        "1",
                        "short_term",
                        "0",
                        "past_med",
                        "0",
                        "patient_compliance",
                        "0"));
        fields.putAll(
                Map.of(
                        "nosubs",
                        "1",
                        "non_authoritative",
                        "0",
                        "eTreatmentType",
                        "CHRON",
                        "rxStatus",
                        "Active",
                        "cds_currentness",
                        "CURRENT",
                        "cds_projection_incomplete",
                        "0",
                        "prn",
                        "0",
                        "archived",
                        "0",
                        "dispense_interval",
                        "7",
                        "protocol",
                        "proto"));
        fields.putAll(
                Map.of(
                        "priorRxProtocol",
                        "prior",
                        "comment",
                        "Original provider notes",
                        "special_instruction",
                        "Original instructions",
                        "custom_instructions",
                        "1",
                        "custom_note",
                        "0",
                        "outside_provider_name",
                        "Original Physician",
                        "outside_provider_ohip",
                        "001234",
                        "special",
                        "Original café drug 5 mg\n 0.5-1 tablet PO BID",
                        "position",
                        "0",
                        "dispenseInternal",
                        "0"));
        fields.put("hide_cpp", "0");
        fields.put("create_date", "2024-02-29 01:02:03");
        fields.put("lastUpdateDate", "2024-02-29 01:02:03");
        return fields;
    }

    static Map<String, CdsExactNumeric> numbers() {
        return Map.of("takemin", numeric("3f000000"), "takemax", numeric("3f800000"));
    }

    static CdsExactNumeric numeric(String bits) {
        return new CdsExactNumeric(CdsExactNumeric.Codec.IEEE754_BINARY32_V1, bits);
    }

    private static CdsNativeRowState state(
            Map<String, String> values, Map<String, CdsExactNumeric> numeric) {
        return state(values, numeric, CdsExportPatientTableReadSupport.Plan.DRUGS.columns());
    }

    private static CdsNativeRowState state(
            Map<String, String> values,
            Map<String, CdsExactNumeric> numeric,
            List<String> columnNames) {
        var columns = new ArrayList<CdsNativeRowDigest.Column>();
        var cells = new ArrayList<CdsNativeRowState.Cell>();
        for (String column : columnNames) {
            columns.add(switch (column) {
                case "archived_before_lifecycle" -> new CdsNativeRowDigest.Column(column, "BOOLEAN", 1, 0);
                case "archived_date_before_lifecycle" -> new CdsNativeRowDigest.Column(column, "DATETIME", 19, 0);
                case "archived_reason_before_lifecycle" -> new CdsNativeRowDigest.Column(column, "VARCHAR", 100, 0);
                case "medication_components" -> new CdsNativeRowDigest.Column(column, "MEDIUMTEXT", 16_777_215, 0);
                default -> new CdsNativeRowDigest.Column(column,
                        Set.of("takemin", "takemax").contains(column) ? "FLOAT" : "VARCHAR", 128, 0);
            });
            String value = values.get(column);
            cells.add(
                    value == null
                            ? new CdsNativeRowState.Cell(true, 0, null)
                            : new CdsNativeRowState.Cell(
                                    false,
                                    value.getBytes(StandardCharsets.UTF_8).length,
                                    sha(value),
                                    numeric.containsKey(column)
                                            ? numeric.get(column).witness()
                                            : null));
        }
        return new CdsNativeRowState("drugs", "51", columns, cells);
    }

    static CdsExportNativeFieldKeyDto key(String field) {
        return new CdsExportNativeFieldKeyDto(
                "drugs", CdsExportPatientTableSourceReader.key(51), field);
    }

    private static String sha(String value) {
        return HexFormat.of()
                .formatHex(CdsImportKeys.digest().digest(value.getBytes(StandardCharsets.UTF_8)));
    }

    private CdsMedicationDto roundTrip(CdsExportMedicationDto value) throws Exception {
        var patient = new LinkedHashMap<String, String>();
        CdsExportDemographicRowDto.COLUMNS.forEach(column -> patient.put(column, null));
        patient.putAll(
                Map.of(
                        "first_name",
                        "Synthetic",
                        "last_name",
                        "Fixture",
                        "year_of_birth",
                        "1980",
                        "month_of_birth",
                        "01",
                        "date_of_birth",
                        "01",
                        "patient_status",
                        "AC",
                        "sex",
                        "U"));
        var demographics =
                new CdsExportDemographicMapper().map(new CdsExportDemographicRowDto(27, patient));
        var selected = Set.of(CdsCategory.DEMOGRAPHICS, CdsCategory.MEDICATIONS_AND_TREATMENTS);
        var sections =
                List.of(
                        new CdsExportXmlComposer.Section(
                                new CdsExportIdentityDto(
                                        "a".repeat(64), CdsCategory.DEMOGRAPHICS, "b".repeat(64)),
                                xml ->
                                        new CdsExportDemographicXmlWriter()
                                                .write(demographics, xml)),
                        new CdsExportXmlComposer.Section(
                                new CdsExportIdentityDto(
                                        "a".repeat(64),
                                        CdsCategory.MEDICATIONS_AND_TREATMENTS,
                                        "c".repeat(64)),
                                xml -> new CdsExportMedicationXmlWriter().write(value, xml)));
        var output = new ByteArrayOutputStream();
        new CdsExportXmlComposer()
                .compose(
                        output,
                        "d".repeat(64),
                        "a".repeat(64),
                        "2026.08.0-test",
                        CdsLogicalProfile.ONTARIO_MD_5_2,
                        selected,
                        sections.iterator(),
                        ignored -> {},
                        1L << 20,
                        () -> {});
        new CdsExportXmlValidator()
                .validate(
                        new ByteArrayInputStream(output.toByteArray()),
                        "27",
                        selected,
                        "2026.08.0-test",
                        CdsLogicalProfile.ONTARIO_MD_5_2,
                        ignored -> {},
                        () -> {});
        var file = Files.write(directory.resolve("medication.xml"), output.toByteArray());
        var records = new ArrayList<CdsRecordDto>();
        new CdsXmlParser()
                .parse(
                        file,
                        directory.resolve("parsed"),
                        CdsInputLimitsDto.defaults(),
                        () -> false,
                        records::add);
        return new CdsClinicalNormalizationService(new CdsFieldParser()).medication(records.get(1));
    }
}

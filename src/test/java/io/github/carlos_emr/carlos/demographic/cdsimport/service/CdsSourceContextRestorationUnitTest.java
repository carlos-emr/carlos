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
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDao;
import io.github.carlos_emr.carlos.commn.model.CdsClinicalException;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.PreventionExt;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeExtensionContract;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsPreparedImmunizationDefaults;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsPreparedMedicationDefaults;
import io.github.carlos_emr.carlos.demographic.cdsimport.command.CdsImportCommand;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsClinicalDiagnosticDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsImmunizationDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsMedicationNativeDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsRecordDto;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Restoring the native values a CARLOS sender carries only in its {@code *.Source.v1} residuals
 * (#6198): the medication quantity unit and as-needed flag, and the vaccine's free-text "Other"
 * provider and reminder date. Each is restored only from a well-formed carrier that agrees with
 * the standard elements the exporter wrote from the same row; anything else requires review.
 */
@Tag("unit")
class CdsSourceContextRestorationUnitTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String ESCAPED_SPACE = "\\u0020";
    @TempDir Path directory;
    private final CdsClinicalNormalizationService normalization =
            new CdsClinicalNormalizationService(new CdsFieldParser());

    @AfterEach
    void endTransaction() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    @Test
    void shouldRestoreTheQuantityUnitAndAsNeededFlag_fromAMatchingCarlosCarrier() throws Exception {
        // The Rx page's "100 mL" of a custom liquid with the as-needed box ticked beside BID: the
        // exporter wrote Quantity "100 mL" and Frequency "BID PRN".
        var record =
                medication(
                        Map.of("Quantity", "100 mL", "Frequency", "BID PRN"),
                        medicationCarrier(drug("100", "", "mL", "1")));
        var value = normalization.medication(record);
        assertThat(value.quantity()).isEqualTo("100");
        assertThat(value.quantityUnit()).isEqualTo("mL");
        assertThat(value.asNeeded()).isTrue();
        assertThat(value.frequency()).isEqualTo("BID PRN");
        var drug =
                new CdsMedicationPersister(
                                mock(DrugDao.class), mock(PartialDateDao.class), normalization)
                        .candidate(27, value);
        assertThat(drug.getQuantity()).isEqualTo("100");
        assertThat(drug.getUnitName()).isEqualTo("mL");
        assertThat(drug.isPrn()).isTrue();
        assertThat(drug.getFreqCode()).isEqualTo("BID PRN");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"BID PRN,1,false", "QID,1,true", "QID,0,false"})
    void shouldPreserveTheCurrentAsNeededFlag_whenImportingEditedRegimens(String frequency, String prn, boolean conflict)
            throws Exception {
        var standard = new LinkedHashMap<>(Map.of("DrugName", "Recorded product", "Frequency", frequency, "Quantity", "20"));
        var current = (com.fasterxml.jackson.databind.node.ObjectNode) JSON.readTree(medicationCarrier(drug("20", null, null, prn)));
        current.putNull("quantityUnit");
        residual(standard, 1, CdsNativeExtensionContract.MEDICATION_CURRENT_SOURCE, current.toString(), "string");
        var parsed = normalization.medication(CdsClinicalFixture.record(directory, "MedicationsAndTreatments", standard));
        var stored = new CdsMedicationPersister(mock(DrugDao.class), mock(PartialDateDao.class), normalization).candidate(27, parsed);
        assertThat(stored.isPrn()).isEqualTo("1".equals(prn));
        assertThat(stored.getFreqCode()).isEqualTo(frequency);
        assertThat(parsed.diagnostics().stream().anyMatch(d -> "CDS_MEDICATION_NATIVE_FIELD_REQUIRES_REVIEW".equals(d.code())
                && "Frequency".equals(d.field()))).isEqualTo(conflict);
        if (conflict) assertThat(stored.getCdsProjectionIncomplete()).isTrue();
    }

    @Test
    void shouldRestoreAnAuthenticatedCurrentCarrierWithNoDispenseUnit_afterTheDoseUnitChanged() throws Exception {
        var standard = new LinkedHashMap<>(Map.of("DrugName", "Test medication", "Quantity", "10", "DosageUnitOfMeasure", "caplet"));
        var previous = drug("10", "tablet", "tablet", "0");
        var current = (com.fasterxml.jackson.databind.node.ObjectNode) JSON.readTree(medicationCarrier(drug("10", "caplet", "tablet", "0")));
        current.putNull("quantityUnit");
        residual(standard, 1, CdsNativeExtensionContract.MEDICATION_SOURCE_CONTEXT, medicationCarrier(previous), "string");
        residual(standard, 2, CdsNativeExtensionContract.MEDICATION_CURRENT_SOURCE, current.toString(), "string");
        var source = normalization.medication(CdsClinicalFixture.record(directory, "MedicationsAndTreatments", standard));
        assertThat(source.doseUnit()).isEqualTo("caplet");
        assertThat(source.quantityUnit()).isNull();
        assertThat(source.diagnostics()).noneMatch(issue -> "CDS_MEDICATION_NATIVE_STATE_REQUIRES_REVIEW".equals(issue.code()));
        var stored = new CdsMedicationPersister(mock(DrugDao.class), mock(PartialDateDao.class), normalization).candidate(27, source);
        assertThat(stored.getUnit()).isEqualTo("caplet");
        assertThat(stored.getUnitName()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"10,100", "10,0", "0,10"})
    void shouldRequireQuantityReview_whenAUnitlessCurrentAmountContradictsTheStandard(
            String carriedAmount, String standardAmount) throws Exception {
        var values = new LinkedHashMap<>(Map.of("Quantity", standardAmount, "DosageUnitOfMeasure", "caplet"));
        var current = (ObjectNode) JSON.readTree(medicationCarrier(drug(carriedAmount, "caplet", "tablet", "0")));
        current.putNull("quantityUnit");
        residual(values, 1, CdsNativeExtensionContract.MEDICATION_CURRENT_SOURCE, current.toString(), "string");
        var record = medication(values);
        assertThatThrownBy(() -> normalization.medication(record))
                .isInstanceOfSatisfying(CdsClinicalException.class, error -> {
                    assertThat(error.code()).isEqualTo("CDS_MEDICATION_NATIVE_FIELD_REQUIRES_REVIEW");
                    assertThat(error.field()).isEqualTo("Quantity");
                });
    }

    @Test
    void shouldUseTheRecordedDispenseOriginOrAnUnambiguousOlderQuantity_whenTheDoseAndDispenseUnitsMatch() throws Exception {
        var source = drug("10", "tablet", "tablet", "0");
        var standard = Map.of("Quantity", "10 tablet", "DosageUnitOfMeasure", "tablet");
        assertThat(normalization.medication(medication(standard, medicationCarrier(source))).quantityUnit()).isEqualTo("tablet");
        var historical = normalization.medication(medication(Map.of("Quantity", "10", "DosageUnitOfMeasure", "tablet"), medicationCarrier(source)));
        assertThat(historical.quantityUnit()).isNull();
        assertThat(historical.diagnostics()).extracting(diagnostic -> diagnostic.code())
                .contains(io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsMedicationDto.UNCONFIRMED_DISPENSE_UNIT);
        assertThat(historical.sourceRequiresReconciliation()).isTrue();
        var persisted = new CdsMedicationPersister(mock(DrugDao.class), mock(PartialDateDao.class), normalization).candidate(27, historical);
        assertThat(persisted.getUnit()).isEqualTo("tablet");
        assertThat(persisted.getUnitName()).isNull();
        assertThat(persisted.getCdsProjectionIncomplete()).isTrue();
        source.put("cds_dispense_unit_copied", "0");
        assertThat(normalization.medication(medication(standard, medicationCarrier(source))).quantityUnit()).isEqualTo("tablet");
        source.put("cds_dispense_unit_copied", "1");
        assertThat(normalization.medication(medication(Map.of("Quantity", "10"), medicationCarrier(source))).quantityUnit()).isNull();
    }

    @Test
    void shouldPersistOnlyTheWrittenDispensingUnit_whenTheSenderUsesStandardQuantity() throws Exception {
        var writer = new CdsMedicationPersister(mock(DrugDao.class), mock(PartialDateDao.class), normalization);
        for (String unit : new String[] {null, "mL", "bottle"}) {
            String quantity = unit == null ? "1" : "1 " + unit;
            var value = normalization.medication(medication(Map.of("Quantity", quantity, "Dosage", "5", "DosageUnitOfMeasure", "mL")));
            var row = writer.candidate(27, value);
            assertThat(row.getUnit()).isEqualTo("mL");
            assertThat(row.getQuantity()).isEqualTo("1");
            assertThat(row.getUnitName()).isEqualTo(unit);
        }
        assertThatThrownBy(() -> normalization.medication(medication(Map.of("Quantity", "1 or 2 bottles"))))
                .isInstanceOf(CdsClinicalException.class);
    }

    @ParameterizedTest
    @CsvSource({
            "ACU,BID,false", "ONET,PRN,true", "PRN Short-term,BID,true", "PRN Long-term,QID,true"
    })
    void shouldStoreTheSourceTreatmentAndAsNeededFlag_whenThereIsNoNativeCarrier(
            String treatment, String frequency, boolean asNeeded) throws Exception {
        var standard = Map.of("TreatmentType", treatment, "Frequency", frequency, "PrescriptionStatus", "Active");
        var source = normalization.medication(medication(standard));
        var writer = new CdsMedicationPersister(mock(DrugDao.class), mock(PartialDateDao.class), normalization);
        var row = writer.candidate(27, source);

        assertThat(row.getETreatmentType()).isEqualTo(treatment);
        assertThat(row.getFreqCode()).isEqualTo(frequency);
        assertThat(row.isPrn()).isEqualTo(asNeeded);
        assertThat(row.isArchived()).isFalse();
        assertThat(row.getArchivedReason()).isNull();
    }

    @ParameterizedTest
    @CsvSource(value = {"absent,cds:PastMedications", "Completed,cds:Completed"}, nullValues = "absent")
    void shouldKeepTheReasonTheImportedPrescriptionIsHistorical_whenItsPastFlagIsSet(
            String status, String expectedReason) throws Exception {
        var standard = new LinkedHashMap<String, String>();
        standard.put("PastMedications/boolean", "true");
        if (status != null) standard.put("PrescriptionStatus", status);
        var source = normalization.medication(medication(standard));
        var writer = new CdsMedicationPersister(mock(DrugDao.class), mock(PartialDateDao.class), normalization);
        var row = writer.candidate(27, source);

        assertThat(row.isArchived()).isTrue();
        assertThat(row.getRxStatus()).isEqualTo(status);
        assertThat(row.getArchivedReason()).isEqualTo(expectedReason);
        assertThat(row.getArchivedDate()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"quantity,1025", "dispenseUnit,51", "unconfirmedDispenseUnit,51"})
    void shouldFlagTheArchiveForReview_whenAStoredDispensingFieldExceedsItsReceivingCapacity(
            String field, int length) throws Exception {
        var original = new CdsNativeExtensionContract.ArchiveRegimen("Synthetic source medicine", null, "10", null, null, null);
        var archive = (ObjectNode) JSON.readTree(original.encode());
        ((ObjectNode) archive.get("fields")).put(field, "x".repeat(length));
        var record = medicationResidual(Map.of("Quantity", "10"), CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN,
                archive.toString(), "string");
        assertThatThrownBy(() -> normalization.medication(record))
                .isInstanceOfSatisfying(CdsClinicalException.class, error -> {
                    assertThat(error.code()).isEqualTo("CDS_MEDICATION_NATIVE_STATE_REQUIRES_REVIEW");
                    assertThat(error.field()).isEqualTo("ResidualInfo");
                });
    }

    @ParameterizedTest
    @CsvSource(value = {"mL,mL", "NULL,''"}, nullValues = "NULL")
    void shouldRequireReview_whenAnArchiveClaimsBothUnitOriginsOrHasAnEmptyUnconfirmedUnit(
            String confirmed, String unconfirmed) throws Exception {
        var original = new CdsNativeExtensionContract.ArchiveRegimen("Synthetic source medicine", null, "10",
                confirmed, null, null, unconfirmed);
        var record = medicationResidual(Map.of("Quantity", "10"), CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN,
                original.encode(), "string");
        assertThatThrownBy(() -> normalization.medication(record))
                .isInstanceOfSatisfying(CdsClinicalException.class, error -> {
                    assertThat(error.code()).isEqualTo("CDS_MEDICATION_NATIVE_STATE_REQUIRES_REVIEW");
                    assertThat(error.field()).isEqualTo("ResidualInfo");
                });
    }

    @ParameterizedTest
    @CsvSource({",,true", "' ',,true", "tablet,,true", "bottle,,false", "bottle,bottle,false"})
    void shouldKeepAnUnconfirmedArchiveUnitForReview_whenTheCurrentRowAlsoDescribesDispensing(
            String currentUnit, String declaredDispenseUnit, boolean consistent) throws Exception {
        var archive = new CdsNativeExtensionContract.ArchiveRegimen("Synthetic medicine", null, "10",
                null, "Take one", null, "tablet");
        var current = (ObjectNode) JSON.readTree(medicationCarrier(drug("10", "tablet", currentUnit, "0")));
        current.put("quantityUnit", declaredDispenseUnit);
        var values = new LinkedHashMap<>(Map.of("DrugName", "Synthetic medicine", "Quantity", "10",
                "DosageUnitOfMeasure", "tablet", "PrescriptionInstructions", "Take one"));
        residual(values, 1, CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN, archive.encode(), "string");
        residual(values, 2, CdsNativeExtensionContract.MEDICATION_CURRENT_SOURCE, current.toString(), "string");
        var medicationRecord = CdsClinicalFixture.record(directory, "MedicationsAndTreatments", values);

        if (consistent) {
            var source = normalization.medication(medicationRecord);
            assertThat(source.doseUnit()).isEqualTo("tablet");
            assertThat(source.quantityUnit()).isNull();
            assertThat(source.sourceRequiresReconciliation()).isTrue();
            assertThat(source.diagnostics()).extracting(CdsClinicalDiagnosticDto::code)
                    .contains(io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsMedicationDto.UNCONFIRMED_DISPENSE_UNIT);
            assertThat(source.writtenDirections().text()).isEqualTo("Take one");
        } else {
            assertThatThrownBy(() -> normalization.medication(medicationRecord))
                    .isInstanceOfSatisfying(CdsClinicalException.class, error -> {
                        assertThat(error.code()).isEqualTo("CDS_MEDICATION_NATIVE_STATE_REQUIRES_REVIEW");
                        assertThat(error.field()).isEqualTo("ResidualInfo");
                    });
        }
    }

    @ParameterizedTest
    @CsvSource({"cds_dispense_unit_copied,2", "cds_dispense_unit_copied,1",
            "cds_projection_incomplete,unknown"})
    void shouldFlagContradictoryDispensingEvidence_whenAnOlderSenderIncludesOriginFlags(
            String flag, String value) throws Exception {
        var row = new LinkedHashMap<String, String>();
        row.put("quantity", "10");
        row.put("unit", "tablet");
        row.put("unitName", "mL");
        row.put("prn", "0");
        row.put(flag, value);
        var carrier = (ObjectNode) JSON.readTree(medicationCarrier(row));
        carrier.put("quantityUnit", "mL");
        var record = medication(Map.of("Quantity", "10 mL"), carrier.toString());
        assertThatThrownBy(() -> normalization.medication(record))
                .isInstanceOfSatisfying(CdsClinicalException.class, error -> {
                    assertThat(error.code()).isEqualTo("CDS_MEDICATION_NATIVE_STATE_REQUIRES_REVIEW");
                    assertThat(error.field()).isEqualTo("ResidualInfo");
                });
    }

    @Test
    void shouldRequireMatchingProductQuantityAndDirections_beforeRestoringAnArchiveRegimen() throws Exception {
        var regimen = new CdsNativeExtensionContract.ArchiveRegimen("Synthetic source medicine", null, "1/2", "bottle",
                "Take as directed", "Keep refrigerated");
        var supplied = Map.of("Quantity", "1/2 bottle", "PrescriptionInstructions", "Take as directed");
        var value = normalization.medication(medicationResidual(supplied, CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN,
                regimen.encode(), "string"));
        assertThat(value.pharmacyInstructions()).isEqualTo("Keep refrigerated");
        assertThat(value.writtenDirections().text()).isEqualTo("Take as directed");
        var emptyDirections = new CdsNativeExtensionContract.ArchiveRegimen("Synthetic source medicine", null, "10", null,
                null, "For the pharmacy", "tablet");
        var historical = normalization.medication(medicationResidual(Map.of("Quantity", "10", "DosageUnitOfMeasure", "tablet"),
                CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN, emptyDirections.encode(), "string"));
        assertThat(historical.writtenDirections().text()).isNull();
        assertThat(historical.diagnostics()).extracting(diagnostic -> diagnostic.code())
                .contains(io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsMedicationDto.UNCONFIRMED_DISPENSE_UNIT);
        assertThat(historical.sourceRequiresReconciliation()).isTrue();
        var prepared = JSON.valueToTree(new CdsMedicationNativeDto(historical, null));
        assertThat(CdsPreparedMedicationDefaults.apply(prepared).path("source").path("writtenDirections").has("text")).isTrue();
        for (var changed : List.of(Map.of("Quantity", "2 bottles"), Map.of("DrugName", "Another medication"),
                Map.of("PrescriptionInstructions", "Different directions"))) {
            var altered = new LinkedHashMap<>(supplied);
            altered.putAll(changed);
            var record = medicationResidual(altered, CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN, regimen.encode(), "string");
            assertThatThrownBy(() -> normalization.medication(record)).isInstanceOf(CdsClinicalException.class);
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"utf16", "codePoints", "fitsToday"})
    void shouldRestoreTheFullHistoricalBrand_whenBothShortNamesMatchTheWriter(String writer) throws Exception {
        String original = "fitsToday".equals(writer) ? "𐐀".repeat(70) : "A𐐀" + "x".repeat(125);
        int end = "codePoints".equals(writer) ? original.offsetByCodePoints(0, 100) : 100;
        String abbreviated = original.substring(0, end) + "... (see residual)";
        var received = normalization.medication(historicalBrand(original, abbreviated, abbreviated));
        assertThat(received.name()).isEqualTo(original);
        assertThat(received.quantity()).isEqualTo("1");
        assertThat(received.writtenDirections().text()).isEqualTo("Use once daily");
    }

    @ParameterizedTest
    @MethodSource("ambiguousHistoricalBrands")
    void shouldRequireReview_whenTheHistoricalBrandCannotBeProven(
            String original, String archived, String displayed, String field) throws Exception {
        var record = historicalBrand(original, archived, displayed);
        assertThatThrownBy(() -> normalization.medication(record)).isInstanceOfSatisfying(CdsClinicalException.class, failure -> {
            assertThat(failure.field()).isEqualTo(field);
            assertThat(failure.code()).isEqualTo("DrugName".equals(field)
                    ? "CDS_MEDICATION_NATIVE_FIELD_REQUIRES_REVIEW" : "CDS_MEDICATION_NATIVE_STATE_REQUIRES_REVIEW");
        });
    }

    private static List<Arguments> ambiguousHistoricalBrands() {
        String suffix = "... (see residual)";
        String name = "A𐐀" + "x".repeat(125);
        String utf16 = name.substring(0, 100) + suffix;
        String codePoints = name.substring(0, name.offsetByCodePoints(0, 100)) + suffix;
        // The old cut fell inside a surrogate pair. Neither replacement identifies the lost character.
        String split = "x".repeat(99) + "𐐀" + "x".repeat(30);
        String replacement = "x".repeat(99) + "\uFFFD" + suffix;
        String questionMark = "x".repeat(99) + "?" + suffix;
        String forged = "A".repeat(100) + suffix;
        return List.of(Arguments.of(name, utf16, codePoints, "DrugName"),
                Arguments.of(name, codePoints, utf16, "DrugName"),
                Arguments.of(split, replacement, replacement, "ResidualInfo"),
                Arguments.of(split, questionMark, questionMark, "ResidualInfo"),
                Arguments.of("A".repeat(120), forged, forged, "ResidualInfo"));
    }

    private CdsRecordDto historicalBrand(String original, String archived, String displayed) throws Exception {
        var values = new LinkedHashMap<>(Map.of("DrugName", displayed, "Quantity", "1",
                "PrescriptionInstructions", "Use once daily"));
        var regimen = new CdsNativeExtensionContract.ArchiveRegimen(archived, null, "1", null, "Use once daily", null);
        residual(values, 1, CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN, regimen.encode(), "string");
        residual(values, 2, "DrugName", original, "string");
        return medication(values);
    }

    @ParameterizedTest
    @CsvSource({"00012345,00012345,true", ",,true", "00012345,00012346,false",
            "00012345,12345,false", "00012345,,false", ",00012345,false"})
    void shouldRestoreArchiveDirectionsOnlyWhenTheDrugIdentifiersAgree(
            String recordedDin, String displayedDin, boolean sameIdentity) throws Exception {
        var archive = new CdsNativeExtensionContract.ArchiveRegimen(
                "Synthetic source medicine", recordedDin, "1", "bottle", "Use once daily", "Keep refrigerated");
        var standard = new LinkedHashMap<>(Map.of("Quantity", "1 bottle", "PrescriptionInstructions", "Use once daily"));
        if (displayedDin != null) standard.put("DrugIdentificationNumber", displayedDin);
        var record = medicationResidual(standard, CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN,
                archive.encode(), "string");

        if (sameIdentity) {
            var restored = normalization.medication(record);
            assertThat(restored.din()).isEqualTo(recordedDin);
            assertThat(restored.quantityUnit()).isEqualTo("bottle");
            assertThat(restored.writtenDirections().text()).isEqualTo("Use once daily");
            assertThat(restored.pharmacyInstructions()).isEqualTo("Keep refrigerated");
        } else {
            assertThatThrownBy(() -> normalization.medication(record))
                    .isInstanceOfSatisfying(CdsClinicalException.class, error -> {
                        assertThat(error.code()).isEqualTo("CDS_MEDICATION_NATIVE_FIELD_REQUIRES_REVIEW");
                        assertThat(error.field()).isEqualTo("DrugIdentificationNumber");
                    });
        }
    }

    @ParameterizedTest
    @CsvSource({",false,,", "Unverified name,false,CDS_MEDICATION_NATIVE_FIELD_REQUIRES_REVIEW,DrugName",
            ",true,CDS_MEDICATION_NATIVE_STATE_REQUIRES_REVIEW,ResidualInfo"})
    void shouldKeepAnArchiveIdentifiedOnlyByDin_whenTheStandardRecordSuppliesNoName(
            String displayedName, boolean claimsLongBrand, String expectedCode, String expectedField) throws Exception {
        var archive = new CdsNativeExtensionContract.ArchiveRegimen(null, "00012345", "1", "bottle",
                "Use once daily", null, null, false, null, claimsLongBrand, null);
        var values = new LinkedHashMap<>(Map.of("DrugIdentificationNumber", "00012345",
                "Quantity", "1 bottle", "PrescriptionInstructions", "Use once daily"));
        if (displayedName != null) values.put("DrugName", displayedName);
        residual(values, 1, CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN, archive.encode(), "string");
        var medicationRecord = CdsClinicalFixture.record(directory, "MedicationsAndTreatments", values);

        if (expectedCode == null) {
            var source = normalization.medication(medicationRecord);
            var writer = new CdsMedicationPersister(mock(DrugDao.class), mock(PartialDateDao.class), normalization);
            var nativeDrug = writer.candidate(27, source);
            assertThat(nativeDrug.getRegionalIdentifier()).isEqualTo("00012345");
            assertThat(nativeDrug.getBrandName()).isNull();
            assertThat(nativeDrug.getCustomName()).isNull();
            assertThat(source.writtenDirections().text()).isEqualTo("Use once daily");
        } else {
            assertThatThrownBy(() -> normalization.medication(medicationRecord))
                    .isInstanceOfSatisfying(CdsClinicalException.class, error -> {
                        assertThat(error.code()).isEqualTo(expectedCode);
                        assertThat(error.field()).isEqualTo(expectedField);
                    });
        }
    }

    @Test
    void shouldKeepMedicationTextOutOfDiagnostics_whenReadingAnArchivedSchedule() throws Exception {
        var frequency = new CdsNativeExtensionContract.ArchiveFrequency("Every evening as needed", true);
        var archive = new CdsNativeExtensionContract.ArchiveRegimen("Synthetic source medicine", "00012345", "4",
                "tablet", "Take one every evening", "Send to the usual pharmacy", null, false, null, false, frequency);
        var standard = Map.of("DrugIdentificationNumber", "00012345", "Quantity", "4 tablet",
                "Frequency", frequency.standard(), "PrescriptionInstructions", archive.patientDirections());
        var medicationRecord = medicationResidual(standard, CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN, archive.encode(), "string");

        var received = new CdsMedicationResidualReader(new CdsFieldParser()).read(medicationRecord).archiveRegimen();

        assertThat(received.patientDirections()).isEqualTo("Take one every evening");
        assertThat(received.frequency().recorded()).isEqualTo("Every evening as needed");
        assertThat(received.frequency().asNeeded()).isTrue();
        assertThat(received).hasToString("ArchiveRegimen[protected]");
        assertThat(received.frequency()).hasToString("ArchiveFrequency[protected]");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldKeepTheOriginalCommentAfterTheLongBrandName_whenTheCurrentRowProvesItsExactText(boolean controlInName)
            throws Exception {
        String name = "Long brand ".repeat(12) + (controlInName ? "A\u000bB" : "AB");
        String comment = "Take with food\u000bafter lunch";
        String heading = CdsNativeExtensionContract.MEDICATION_LONG_NAME_LABEL + name;
        var values = new LinkedHashMap<>(Map.of("DrugName", CdsNativeExtensionContract.MEDICATION_LONG_NAME, "Quantity", "1",
                "Notes", CdsNativeExtensionContract.xmlElementText(heading + "\n" + comment)));
        var archive = new CdsNativeExtensionContract.ArchiveRegimen(name, null, "1", null, null, null,
                null, false, null, true, null);
        residual(values, 1, CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN, archive.encode(), "string");
        residual(values, 2, "DrugName", java.util.Base64.getEncoder().encodeToString(
                name.getBytes(java.nio.charset.StandardCharsets.UTF_8)), "base64Binary");
        var row = drug("1", null, null, "0");
        row.put("BN", name);
        row.put("comment", comment);
        residual(values, 3, CdsNativeExtensionContract.MEDICATION_CURRENT_SOURCE, medicationCarrier(row), "string");

        var received = normalization.medication(medication(values));
        assertThat(received.name()).isEqualTo(name);
        assertThat(received.providerNotes()).isEqualTo(comment);
    }

    @Test
    void shouldRestoreArchivedDirectionsAndQuantity_whenTheCurrentCarrierOnlyChangesLifecycle() throws Exception {
        var archive = new CdsNativeExtensionContract.ArchiveRegimen("  Test medicine ", " 01234 ", " 1/2 ", "bottle",
                " Take once ", "For the pharmacy");
        var values = new LinkedHashMap<>(Map.of("DrugName", "Test medicine", "DrugIdentificationNumber", "01234",
                "Quantity", "1/2 bottle", "PrescriptionInstructions", "Take once",
                "PrescriptionStatus", "Completed", "PastMedications/boolean", "true"));
        residual(values, 1, CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN, archive.encode(), "string");
        var row = drug(" 1/2 ", "tablet", "bottle", "0");
        row.put("medication_components", "");
        var current = (ObjectNode) JSON.readTree(medicationCarrier(row));
        current.put("quantityUnit", "bottle");
        residual(values, 2, CdsNativeExtensionContract.MEDICATION_CURRENT_SOURCE, current.toString(), "string");
        var result = normalization.medication(medication(values));
        assertThat(result.name()).isEqualTo("  Test medicine ");
        assertThat(result.din()).isEqualTo(" 01234 ");
        assertThat(result.quantity()).isEqualTo(" 1/2 ");
        assertThat(result.quantityUnit()).isEqualTo("bottle");
        assertThat(result.writtenDirections().text()).isEqualTo(" Take once ");
        assertThat(result.pharmacyInstructions()).isEqualTo("For the pharmacy");
        assertThat(result.medicationComponents()).isNull();
        assertThat(result.diagnostics()).extracting(diagnostic -> diagnostic.code()).doesNotContain("CDS_RX_COMPONENTS_REQUIRE_REVIEW");
        ((ObjectNode) current.get("fields")).put("quantity", "2");
        residual(values, 2, CdsNativeExtensionContract.MEDICATION_CURRENT_SOURCE, current.toString(), "string");
        assertThatThrownBy(() -> normalization.medication(medication(values))).isInstanceOf(CdsClinicalException.class);
        residual(values, 2, CdsNativeExtensionContract.MEDICATION_SOURCE_CONTEXT, medicationCarrier(row), "string");
        assertThatThrownBy(() -> normalization.medication(medication(values))).isInstanceOf(CdsClinicalException.class);
    }

    @Test
    void shouldRestoreOnlyUnrepresentableCarriedAmounts_whenStandardQuantityIsAbsent() throws Exception {
        for (String amount : List.of("1/2", "Two half-bottles", "9".repeat(1000), "9".repeat(1024))) {
            var carrier = (ObjectNode) JSON.readTree(medicationCarrier(drug(amount, "tablet", "bottle", "0")));
            carrier.put("quantityUnit", "bottle");
            var source = normalization.medication(medication(Map.of(), carrier.toString()));
            assertThat(source.quantity()).isEqualTo(amount);
            assertThat(source.quantityUnit()).isEqualTo("bottle");
        }
        var textual = drug("half a bottle", "tablet", null, "0");
        var source = normalization.medication(medication(Map.of(), medicationCarrier(textual)));
        assertThat(source.quantity()).isEqualTo("half a bottle");
        assertThat(source.quantityUnit()).isNull();
        for (String amount : List.of("7", "9".repeat(1025))) {
            var carrier = medicationCarrier(drug(amount, "tablet", "bottle", "0"));
            assertThatThrownBy(() -> normalization.medication(medication(Map.of(), carrier))).isInstanceOf(CdsClinicalException.class);
        }
        var fractional = medicationCarrier(drug("1/2", "tablet", "bottle", "0"));
        assertThatThrownBy(() -> normalization.medication(medication(Map.of("Quantity", "2 bottle"), fractional)))
                .isInstanceOf(CdsClinicalException.class);
    }

    @Test
    void shouldRestoreTheStoredStrengthText_whenTheRecordHasNoStrengthAndDrugDescriptionProvesIt()
            throws Exception {
        // A CARLOS sender writes no Strength for a custom drug, or for a database product whose
        // first ingredient's amount Strength cannot hold; its drugs.dosage is the DrugDescription.
        var row = drug("30", "tab", "tab", "0");
        row.put("dosage", "0.0mg 125.0mg");
        var value =
                normalization.medication(
                        medication(
                                Map.of("Quantity", "30", "DrugDescription", "0.0mg 125.0mg"),
                                medicationCarrier(row)));
        assertThat(value.strengthText()).isEqualTo("0.0mg 125.0mg");
        assertThat(value.strengthAmount()).isNull();
        var drug =
                new CdsMedicationPersister(
                                mock(DrugDao.class), mock(PartialDateDao.class), normalization)
                        .candidate(27, value);
        assertThat(drug.getDosage()).isEqualTo("0.0mg 125.0mg");
        // The generated outline names the restored strength, as it names a Strength element.
        assertThat(drug.getSpecial()).isEqualTo("Synthetic source medicine 0.0mg 125.0mg");
        // A DrugDescription that is not the carried text proves nothing: nothing is restored and
        // the report says so; a carrier holding no strength text restores nothing silently.
        var other =
                normalization.medication(
                        medication(
                                Map.of("Quantity", "30", "DrugDescription", "5 mg tablet"),
                                medicationCarrier(row)));
        assertThat(other.strengthText()).isNull();
        assertThat(other.diagnostics())
                .contains(
                        new io.github.carlos_emr.carlos.demographic.cdsimport.dto
                                .CdsClinicalDiagnosticDto(
                                CdsCarriedTextResolver.MEDICATION_NOT_APPLIED, "DrugDescription"));
        row.put("dosage", null);
        var none =
                normalization.medication(
                        medication(Map.of("Quantity", "30"), medicationCarrier(row)));
        assertThat(none.strengthText()).isNull();
        assertThat(none.diagnostics())
                .noneMatch(notice -> notice.code().equals(CdsCarriedTextResolver.MEDICATION_NOT_APPLIED));
        // A Strength element is the stored strength, as from any sender.
        row.put("dosage", "0.0mg 125.0mg");
        var standard =
                normalization.medication(
                        medication(
                                Map.of(
                                        "Quantity",
                                        "30",
                                        "Strength/Amount",
                                        "5",
                                        "Strength/UnitOfMeasure",
                                        "mg",
                                        "DrugDescription",
                                        "0.0mg 125.0mg"),
                                medicationCarrier(row)));
        assertThat(standard.strengthText()).isNull();
        assertThat(standard.strengthAmount()).isEqualTo("5");
    }

    @Test
    void shouldRestoreAnUnsetAsNeededFlag_besideAPrnFrequency() throws Exception {
        // The box left unticked beside a PRN frequency is an ordinary saved prescription: the
        // exporter wrote both as chosen, and the importer restores the flag as recorded.
        var value =
                normalization.medication(
                        medication(
                                Map.of("Quantity", "30", "Frequency", "PRN"),
                                medicationCarrier(drug("30", "tab", "tab", "0"))));
        assertThat(value.asNeeded()).isFalse();
        assertThat(value.quantityUnit()).isNull();
        var drug =
                new CdsMedicationPersister(
                                mock(DrugDao.class), mock(PartialDateDao.class), normalization)
                        .candidate(27, value);
        assertThat(drug.isPrn()).isFalse();
    }

    @Test
    void shouldKeepTheEarlierDerivation_withoutACarlosCarrier() throws Exception {
        var value =
                normalization.medication(
                        medication(
                                Map.of(
                                        "Quantity",
                                        "30",
                                        "Frequency",
                                        "PRN",
                                        "DosageUnitOfMeasure",
                                        "tablet")));
        assertThat(value.quantityUnit()).isNull();
        assertThat(value.asNeeded()).isNull();
        var drug =
                new CdsMedicationPersister(
                                mock(DrugDao.class), mock(PartialDateDao.class), normalization)
                        .candidate(27, value);
        assertThat(drug.getUnit()).isEqualTo("tablet");
        assertThat(drug.getUnitName()).isNull();
        assertThat(drug.isPrn()).isTrue();
        // An unrelated residual element stays opaque source and restores nothing.
        var unrelated =
                normalization.medication(
                        medicationResidual(
                                Map.of("Quantity", "30"), "Vendor.Unrelated", "{", "string"));
        assertThat(unrelated.quantityUnit()).isNull();
        assertThat(unrelated.asNeeded()).isNull();
    }

    @Test
    void shouldRefuseAMedicationCarrier_thatContradictsTheStandardQuantityOrFrequency()
            throws Exception {
        String liquid = medicationCarrier(drug("100", "", "mL", "0"));
        for (var standard :
                List.of(
                        Map.of("Quantity", "100"),
                        Map.of("Quantity", "50 mL"),
                        Map.of("Quantity", "100 L"),
                        Map.<String, String>of())) {
            var record = medication(standard, liquid);
            assertThatThrownBy(() -> normalization.medication(record))
                    .as(standard.toString())
                    .isInstanceOf(CdsClinicalException.class)
                    .hasMessageContaining("CDS_MEDICATION_NATIVE_FIELD_REQUIRES_REVIEW");
        }
        // A set as-needed flag is always shown in the standard elements the exporter writes.
        var hidden =
                medication(
                        Map.of("Quantity", "30", "Frequency", "BID"),
                        medicationCarrier(drug("30", "tab", "tab", "1")));
        assertThatThrownBy(() -> normalization.medication(hidden))
                .hasMessageContaining("CDS_MEDICATION_NATIVE_FIELD_REQUIRES_REVIEW");
        var treatment =
                normalization.medication(
                        medication(
                                Map.of(
                                        "Quantity",
                                        "30",
                                        "Frequency",
                                        "BID",
                                        "TreatmentType",
                                        "PRN Long-term"),
                                medicationCarrier(drug("30", "tab", "tab", "1"))));
        assertThat(treatment.asNeeded()).isTrue();
    }

    @Test
    void shouldRefuseAMalformedOrDuplicatedMedicationCarrier_insteadOfGuessing() throws Exception {
        var unflagged = drug("30", "tab", "tab", "yes");
        var missing = drug("30", "tab", "tab", "0");
        missing.remove("prn");
        String valid = medicationCarrier(drug("30", "tab", "tab", "0"));
        for (String content :
                List.of(
                        "{",
                        "not json",
                        valid + "x",
                        valid.replace("\"version\":1", "\"version\":2"),
                        valid.replace("\"version\":1", "\"version\":\"1\""),
                        "{\"version\":1,\"version\":1,\"fields\":{}}",
                        "{\"version\":1,\"fields\":{\"quantity\":\"1\",\"quantity\":\"2\","
                                + "\"unit\":null,\"unitName\":null,\"prn\":\"0\"}}",
                        "{\"version\":1,\"fields\":{\"quantity\":1,\"unit\":null,"
                                + "\"unitName\":null,\"prn\":\"0\"}}",
                        "{\"version\":1,\"fields\":[]}",
                        medicationCarrier(missing),
                        medicationCarrier(unflagged))) {
            var record = medication(Map.of("Quantity", "30"), content);
            assertThatThrownBy(() -> normalization.medication(record))
                    .as(content)
                    .hasMessageContaining("CDS_MEDICATION_NATIVE_STATE_REQUIRES_REVIEW");
        }
        var duplicated = medication(Map.of("Quantity", "30"), valid, valid);
        assertThatThrownBy(() -> normalization.medication(duplicated))
                .hasMessageContaining("CDS_MEDICATION_NATIVE_STATE_REQUIRES_REVIEW");
        var boolType =
                medicationResidual(
                        Map.of("Quantity", "30"),
                        CdsNativeExtensionContract.MEDICATION_SOURCE_CONTEXT,
                        valid,
                        "boolean");
        assertThatThrownBy(() -> normalization.medication(boolType))
                .hasMessageContaining("CDS_MEDICATION_NATIVE_STATE_REQUIRES_REVIEW");
    }

    @Test
    void shouldRestoreTheOtherProviderAndReminderDate_fromAMatchingCarlosCarrier()
            throws Exception {
        String name = "FAKE-Other  Clinician café";
        var record =
                immunization(
                        "N",
                        preventionCarrier(
                                prevention("-1", "2025-02-28", "0"),
                                extension(30, "providerName", ""),
                                extension(31, "providerName", name),
                                extension(32, "lot", "AB123")));
        var value = normalization.immunization(record);
        assertThat(value.providerName()).isEqualTo(name);
        assertThat(value.reminderDate()).isEqualTo("2025-02-28");
        var preventions = mock(PreventionDao.class);
        var extensions = mock(PreventionExtDao.class);
        doAnswer(
                        call -> {
                            Prevention written = call.getArgument(0);
                            ReflectionTestUtils.setField(written, "id", 73);
                            return null;
                        })
                .when(preventions)
                .persist(any());
        var extensionIds = new java.util.concurrent.atomic.AtomicInteger(900);
        doAnswer(
                        call -> {
                            ReflectionTestUtils.setField(
                                    (Object) call.getArgument(0), "id", extensionIds.incrementAndGet());
                            return null;
                        })
                .when(extensions)
                .persist(any());
        var writer =
                new CdsImmunizationPersister(
                        preventions, extensions, mock(PartialDateDao.class), normalization, "");
        TransactionSynchronizationManager.setActualTransactionActive(true);
        writer.write(42, "999998", value);
        var saved = ArgumentCaptor.forClass(Prevention.class);
        verify(preventions).persist(saved.capture());
        assertThat(saved.getValue().getProviderNo()).isEqualTo("-1");
        assertThat(saved.getValue().getCreatorProviderNo()).isEqualTo("999998");
        assertThat(
                        new java.sql.Date(saved.getValue().getNextDate().getTime())
                                .toLocalDate()
                                .toString())
                .isEqualTo("2025-02-28");
        var extra = ArgumentCaptor.forClass(PreventionExt.class);
        verify(extensions, atLeastOnce()).persist(extra.capture());
        assertThat(extra.getAllValues())
                .filteredOn(ext -> "providerName".equals(ext.getkeyval()))
                .singleElement()
                .satisfies(ext -> assertThat(ext.getVal()).isEqualTo(name));
    }

    @Test
    void shouldRestoreTheSendersPreventionType_insteadOfFilingAnUntypedEntryAsTheCatchAll()
            throws Exception {
        // A CARLOS sender exports a type its configuration does not define (OSCAR 19 data), an
        // Rh injection or a type outside CT-020 without ImmunizationType; the importer filed it
        // under OtherA. The sender's own type is restored from CARLOS.Prevention.Source.v1.
        var row = prevention(null, null, "0");
        row.put("prevention_type", "Pertussis (O19)");
        var value = normalization.immunization(immunization("N", preventionCarrier(row)));
        assertThat(value.nativeType()).isEqualTo("Pertussis (O19)");
        var writer =
                new CdsImmunizationPersister(
                        mock(PreventionDao.class),
                        mock(PreventionExtDao.class),
                        mock(PartialDateDao.class),
                        normalization,
                        "");
        assertThat(writer.candidate(42, "999998", value).getPreventionType())
                .isEqualTo("Pertussis (O19)");
        // Any other sender files the untyped entry under the catch-all, as before.
        var plain = normalization.immunization(immunization("N"));
        assertThat(plain.nativeType()).isNull();
        assertThat(writer.candidate(42, "999998", plain).getPreventionType()).isEqualTo("OtherA");
        // A type longer than the receiving column is not restored.
        row.put("prevention_type", "x".repeat(CdsImmunizationDto.NATIVE_TYPE_CAPACITY + 1));
        var longer = normalization.immunization(immunization("N", preventionCarrier(row)));
        assertThat(longer.nativeType()).isNull();
        assertThat(writer.candidate(42, "999998", longer).getPreventionType()).isEqualTo("OtherA");
    }

    @Test
    void shouldNotRestoreTheSendersProviderNumberOrHiddenName_forAChosenCarlosProvider()
            throws Exception {
        // A CARLOS provider number belongs to the sender; the name box is hidden and unused for a
        // chosen provider. Neither is restored and the import attributes no clinician.
        var value =
                normalization.immunization(
                        immunization(
                                "N",
                                preventionCarrier(
                                        prevention("999998", null, "0"),
                                        extension(30, "providerName", "Stale typed name"))));
        assertThat(value.providerName()).isNull();
        assertThat(value.reminderDate()).isNull();
        var candidate =
                new CdsImmunizationPersister(
                                mock(PreventionDao.class),
                                mock(PreventionExtDao.class),
                                mock(PartialDateDao.class),
                                normalization,
                                "")
                        .candidate(42, "999998", value);
        assertThat(candidate.getProviderNo()).isEmpty();
        assertThat(candidate.getNextDate()).isNull();
        // The other-provider choice with no typed name restores nothing either.
        assertThat(
                        normalization
                                .immunization(
                                        immunization(
                                                "N",
                                                preventionCarrier(
                                                        prevention("-1", "0000-00-00", "3"),
                                                        extension(30, "providerName", ""))))
                                .providerName())
                .isNull();
    }

    @Test
    void shouldShiftTheRestoredReminderDate_withTheAuthorizedSyntheticDateShift() throws Exception {
        var record =
                immunization(
                        "Y",
                        preventionCarrier(
                                prevention("-1", "2024-02-28", "1"),
                                extension(30, "providerName", "FAKE-Clinician")));
        assertThat(normalization.immunization(record, command(2)).reminderDate())
                .isEqualTo("2024-03-01");
        assertThat(normalization.immunization(record, command(0)).reminderDate())
                .isEqualTo("2024-02-28");
    }

    @Test
    void shouldRefuseAnImmunizationCarrier_thatContradictsRefusedFlagOrIsMalformed()
            throws Exception {
        // Refused (1) and ineligible (2) were exported as RefusedFlag Y; given (0) and completed
        // externally (3) as N.
        for (var pair : List.of(List.of("1", "N"), List.of("2", "N"), List.of("0", "Y"))) {
            var record =
                    immunization(
                            pair.get(1),
                            preventionCarrier(prevention("-1", null, pair.getFirst())));
            assertThatThrownBy(() -> normalization.immunization(record))
                    .as(pair.toString())
                    .hasMessageContaining("CDS_IMMUNIZATION_NATIVE_FIELD_REQUIRES_REVIEW");
        }
        String valid = preventionCarrier(prevention("-1", "2025-02-28", "0"));
        var badExtension = new LinkedHashMap<String, Object>();
        badExtension.put("version", 1);
        badExtension.put("prevention", prevention("-1", null, "0"));
        badExtension.put("extensions", List.of("providerName"));
        badExtension.put("precision", List.of());
        for (String content :
                List.of(
                        "[]",
                        valid + "{}",
                        valid.replace("\"version\":1", "\"version\":3"),
                        preventionCarrier(prevention("-1", "2025-02-30", "0")),
                        preventionCarrier(prevention("-1", "28/02/2025", "0")),
                        preventionCarrier(prevention("-1", null, "4")),
                        preventionCarrier(prevention("-1", null, null)),
                        preventionCarrier(
                                prevention("-1", null, "0"),
                                extension(30, "providerName", "First"),
                                extension(31, "providerName", "Second")),
                        JSON.writeValueAsString(badExtension))) {
            var record = immunization("N", content);
            assertThatThrownBy(() -> normalization.immunization(record))
                    .as(content)
                    .hasMessageContaining("CDS_IMMUNIZATION_NATIVE_STATE_REQUIRES_REVIEW");
        }
        var duplicated = immunization("N", valid, valid);
        assertThatThrownBy(() -> normalization.immunization(duplicated))
                .hasMessageContaining("CDS_IMMUNIZATION_NATIVE_STATE_REQUIRES_REVIEW");
    }

    @Test
    void shouldKeepPreparedBytesOfUnrestoredValues_andDecodeEarlierPayloads() throws Exception {
        var mapper =
                new ObjectMapper()
                        .registerModule(new JavaTimeModule())
                        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        var plain =
                normalization.immunization(
                        CdsClinicalFixture.record(
                                directory,
                                "Immunizations",
                                Map.of(
                                        "ImmunizationName",
                                        "Synthetic vaccine",
                                        "RefusedFlag/ynIndicatorsimple",
                                        "N")));
        String legacy = mapper.writeValueAsString(plain);
        assertThat(legacy)
                .doesNotContain("providerName")
                .doesNotContain("reminderDate")
                .doesNotContain("nativeType");
        var decoded =
                mapper.treeToValue(
                        CdsPreparedImmunizationDefaults.apply(mapper.readTree(legacy)),
                        CdsImmunizationDto.class);
        assertThat(decoded).isEqualTo(plain);
        assertThatThrownBy(
                        () ->
                                CdsPreparedImmunizationDefaults.apply(
                                        mapper.readTree("{\"providerName\":1}")))
                .hasMessage("CDS_PREPARED_IMMUNIZATION_DEFAULTS_INVALID");
        var medication = normalization.medication(medication(Map.of("Quantity", "30")));
        String medicationLegacy =
                mapper.writeValueAsString(new CdsMedicationNativeDto(medication, null));
        assertThat(medicationLegacy)
                .doesNotContain("quantityUnit")
                .doesNotContain("asNeeded")
                .doesNotContain("strengthText");
        var tree = CdsPreparedMedicationDefaults.apply(mapper.readTree(medicationLegacy));
        assertThat(tree.path("source").get("quantityUnit").isNull()).isTrue();
        assertThat(tree.path("source").get("asNeeded").isNull()).isTrue();
        assertThat(tree.path("source").get("strengthText").isNull()).isTrue();
        var wrongType = (com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree(medicationLegacy);
        ((com.fasterxml.jackson.databind.node.ObjectNode) wrongType.get("source")).put("strengthText", 5);
        assertThatThrownBy(() -> CdsPreparedMedicationDefaults.apply(wrongType))
                .hasMessage("CDS_PREPARED_MEDICATION_DEFAULTS_INVALID");
        var strengthRow = drug("30", "tab", "tab", "0");
        strengthRow.put("BN", "Synthetic source medicine");
        strengthRow.put("dosage", "0.0mg");
        String components = "[{\"name\":\"A\",\"strength\":\"1\",\"unit\":\"g/100 g\"}]";
        strengthRow.put("medication_components", components);
        var withText =
                normalization.medication(
                        medication(
                                Map.of("Quantity", "30", "DrugDescription", "0.0mg"),
                                medicationCarrier(strengthRow)));
        assertThat(withText.medicationComponents()).isEqualTo(components);
        String sealedText = mapper.writeValueAsString(new CdsMedicationNativeDto(withText, null));
        assertThat(sealedText).contains("\"strengthText\":\"0.0mg\"");
        assertThat(
                        mapper.treeToValue(
                                        CdsPreparedMedicationDefaults.apply(mapper.readTree(sealedText)),
                                        CdsMedicationNativeDto.class)
                                .source())
                .isEqualTo(withText);
        var restored =
                normalization.medication(
                        medication(
                                Map.of("Quantity", "100 mL", "Frequency", "BID PRN"),
                                medicationCarrier(drug("100", "", "mL", "1"))));
        String sealed = mapper.writeValueAsString(new CdsMedicationNativeDto(restored, null));
        assertThat(sealed).contains("\"quantityUnit\":\"mL\"", "\"asNeeded\":true");
        var again =
                mapper.treeToValue(
                        CdsPreparedMedicationDefaults.apply(mapper.readTree(sealed)),
                        CdsMedicationNativeDto.class);
        assertThat(again.source()).isEqualTo(restored);
    }

    private static Map<String, String> drug(
            String quantity, String unit, String unitName, String prn) {
        var row = new LinkedHashMap<String, String>();
        row.put("drugid", "51");
        row.put("BN", "Synthetic  brand");
        row.put("quantity", quantity);
        row.put("unit", unit);
        row.put("unitName", unitName);
        row.put("prn", prn);
        row.put("special", null);
        return row;
    }

    /** As CdsExportNativeMedicationMapper writes it: fixed key order, every space escaped. */
    private static String medicationCarrier(Map<String, String> fields) throws Exception {
        var document = new LinkedHashMap<String, Object>();
        document.put("version", 1);
        document.put("fields", fields);
        document.put("exactNumbers", Map.of());
        document.put("precision", List.of());
        document.put("regionalIdentifierAuthority", "UNQUALIFIED");
        document.put("currentness", "Active");
        return JSON.writeValueAsString(document).replace(" ", ESCAPED_SPACE);
    }

    private static Map<String, String> prevention(
            String providerNo, String nextDate, String refused) {
        var row = new LinkedHashMap<String, String>();
        row.put("id", "17");
        row.put("demographic_no", "27");
        row.put("prevention_type", "Td");
        row.put("provider_no", providerNo);
        row.put("provider_name", null);
        row.put("next_date", nextDate);
        row.put("never", "0");
        row.put("refused", refused);
        return row;
    }

    private static Map<String, String> extension(int id, String key, String value) {
        var row = new LinkedHashMap<String, String>();
        row.put("id", Integer.toString(id));
        row.put("keyval", key);
        row.put("prevention_id", "17");
        row.put("val", value);
        return row;
    }

    /** As CdsExportImmunizationMapper writes it: fixed key order, every space escaped. */
    @SafeVarargs
    private static String preventionCarrier(
            Map<String, String> prevention, Map<String, String>... extensions) throws Exception {
        var document = new LinkedHashMap<String, Object>();
        document.put("version", 1);
        document.put("prevention", prevention);
        document.put("extensions", Arrays.asList(extensions));
        document.put("precision", List.of());
        return JSON.writeValueAsString(document).replace(" ", ESCAPED_SPACE);
    }

    private CdsRecordDto medication(Map<String, String> standard, String... carriers)
            throws Exception {
        var values = new LinkedHashMap<String, String>();
        int element = 1;
        for (String carrier : carriers)
            residual(
                    values,
                    element++,
                    CdsNativeExtensionContract.MEDICATION_SOURCE_CONTEXT,
                    carrier,
                    "string");
        values.put("DrugName", "Synthetic source medicine");
        values.putAll(standard);
        return CdsClinicalFixture.record(directory, "MedicationsAndTreatments", values);
    }

    private CdsRecordDto medicationResidual(
            Map<String, String> standard, String name, String content, String type)
            throws Exception {
        var values = new LinkedHashMap<String, String>();
        residual(values, 1, name, content, type);
        values.put("DrugName", "Synthetic source medicine");
        values.putAll(standard);
        return CdsClinicalFixture.record(directory, "MedicationsAndTreatments", values);
    }

    private CdsRecordDto immunization(String refused, String... carriers) throws Exception {
        var values = new LinkedHashMap<String, String>();
        int element = 1;
        for (String carrier : carriers)
            residual(
                    values,
                    element++,
                    CdsNativeExtensionContract.PREVENTION_SOURCE_CONTEXT,
                    carrier,
                    "string");
        values.put("ImmunizationName", "Synthetic vaccine");
        values.put("RefusedFlag/ynIndicatorsimple", refused);
        return CdsClinicalFixture.record(directory, "Immunizations", values);
    }

    private static void residual(
            Map<String, String> values, int element, String name, String content, String type) {
        String prefix = "ResidualInfo/DataElement[" + element + "]/";
        values.put(prefix + "Name", name);
        values.put(prefix + "DataType", type);
        values.put(prefix + "Content", content);
    }

    private CdsImportCommand command(int days) {
        return new CdsImportCommand(
                directory,
                "synthetic-date-test",
                "999998",
                null,
                null,
                "synthetic-fixture",
                "cds-5.2",
                false,
                false,
                false,
                days,
                1,
                true);
    }

    @Test
    void shouldRequireCurrentMatchingProduct_whenRestoringIngredientsFromAnExchange() throws Exception {
        var row = drug("2", "tab", "tab", "0");
        row.put("BN", "Synthetic source medicine");
        row.put("dosage", "5 mg");
        row.put("regional_identifier", "09876543");
        row.put("medication_components", "[{\"name\":\"Example\",\"strength\":\"5\",\"unit\":\"mg\"}]");
        var standard = new LinkedHashMap<String, String>();
        standard.put("DrugName", "Synthetic source medicine");
        standard.put("DrugIdentificationNumber", "09876543");
        standard.put("DrugDescription", "5 mg");
        standard.put("Strength/Amount", "5");
        standard.put("Strength/UnitOfMeasure", "mg");
        assertThat(normalization.medication(medication(standard, medicationCarrier(row))).medicationComponents()).isNotNull();
        var bound = (com.fasterxml.jackson.databind.node.ObjectNode) JSON.readTree(medicationCarrier(row));
        String fingerprint = CdsNativeExtensionContract.ingredientFingerprint(
                standard.get("DrugName"), standard.get("DrugIdentificationNumber"), standard.get("DrugDescription"),
                standard.get("Strength/Amount"), standard.get("Strength/UnitOfMeasure"), row.get("medication_components"));
        bound.putObject("medicationProduct").put("fingerprint", fingerprint);
        String carrier = JSON.writeValueAsString(bound).replace(" ", ESCAPED_SPACE);
        assertThat(normalization.medication(medication(standard, carrier)).medicationComponents()).isEqualTo(row.get("medication_components"));
        for (String changed : List.of("DrugName", "DrugIdentificationNumber", "DrugDescription", "Strength/Amount", "Strength/UnitOfMeasure")) {
            var edited = new LinkedHashMap<>(standard);
            edited.put(changed, switch (changed) {
                case "DrugIdentificationNumber" -> "12345678";
                case "Strength/Amount" -> "10";
                default -> "Changed";
            });
            var result = normalization.medication(medication(edited, medicationCarrier(row)));
            assertThat(result.medicationComponents()).as(changed).isNull();
            var mismatched = normalization.medication(medication(edited, carrier));
            assertThat(mismatched.medicationComponents()).as(changed).isNull();
            assertThat(mismatched.diagnostics()).anyMatch(issue -> "CDS_RX_COMPONENTS_REQUIRE_REVIEW".equals(issue.code()));
            assertThat(result.diagnostics()).anyMatch(issue -> "CDS_RX_COMPONENTS_REQUIRE_REVIEW".equals(issue.code()));
        }
        var historical = new LinkedHashMap<>(standard);
        residual(historical, 1, CdsNativeExtensionContract.MEDICATION_SOURCE_CONTEXT, medicationCarrier(row), "string");
        var current = (com.fasterxml.jackson.databind.node.ObjectNode) JSON.readTree(medicationCarrier(row));
        var currentFields = (com.fasterxml.jackson.databind.node.ObjectNode) current.get("fields");
        currentFields.putArray("medication_components").add("unexpected array");
        residual(historical, 2, CdsNativeExtensionContract.MEDICATION_CURRENT_SOURCE, current.toString(), "string");
        var malformed = normalization.medication(CdsClinicalFixture.record(directory, "MedicationsAndTreatments", historical));
        assertThat(malformed.medicationComponents()).isNull();
        assertThat(malformed.diagnostics()).anyMatch(issue -> "CDS_RX_COMPONENTS_REQUIRE_REVIEW".equals(issue.code()));
        currentFields.putNull("medication_components");
        residual(historical, 2, CdsNativeExtensionContract.MEDICATION_CURRENT_SOURCE, current.toString(), "string");
        var cleared = normalization.medication(CdsClinicalFixture.record(directory, "MedicationsAndTreatments", historical));
        assertThat(cleared.medicationComponents()).isNull();
        assertThat(cleared.diagnostics()).noneMatch(issue -> "CDS_RX_COMPONENTS_REQUIRE_REVIEW".equals(issue.code()));

        var nameOnlyRow = new LinkedHashMap<>(row);
        nameOnlyRow.remove("dosage");
        nameOnlyRow.remove("regional_identifier");
        var nameOnly = Map.of("DrugName", "Synthetic source medicine");
        var withoutReference = (com.fasterxml.jackson.databind.node.ObjectNode) JSON.readTree(medicationCarrier(nameOnlyRow));
        withoutReference.remove("reference");
        assertThat(normalization.medication(medication(nameOnly, withoutReference.toString())).medicationComponents())
                .isEqualTo(row.get("medication_components"));
        withoutReference.putObject("reference").put("regional_identifier", "A".repeat(101));
        var unproven = normalization.medication(medication(nameOnly, withoutReference.toString()));
        assertThat(unproven.medicationComponents()).isNull();
        assertThat(unproven.diagnostics()).anyMatch(issue -> "CDS_RX_COMPONENTS_REQUIRE_REVIEW".equals(issue.code()));

        row.put("medication_components", "not JSON");
        assertThat(normalization.medication(medication(standard, medicationCarrier(row))).medicationComponents()).isNull();
    }

}

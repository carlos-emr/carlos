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

import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsMedicationDto.Currentness;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsTemporalDto.Precision;
import io.github.carlos_emr.carlos.commn.model.CdsClinicalException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.*;

@Tag("unit")
class CdsClinicalNormalizationServiceUnitTest {
    @TempDir Path directory;
    private final CdsClinicalNormalizationService service = new CdsClinicalNormalizationService(new CdsFieldParser());

    @Test
    void shouldRequireDoseUnitReview_whenAStandardOnlyMedicationUsesTheLegacyNullMarker() throws Exception {
        var fields = new LinkedHashMap<>(Map.of("Strength/Amount", "5", "Strength/UnitOfMeasure", "mg",
                "Dosage", "1", "Route", "PO", "Frequency", "BID", "Quantity", "30", "NumberOfRefills", "0"));
        fields.put("DosageUnitOfMeasure", "tablet");
        assertThat(service.medication(medication(fields)).sourceRequiresReconciliation()).isFalse();
        for (String raw : java.util.List.of("null", " NuLl ", "  ")) {
            fields.put("DosageUnitOfMeasure", raw);
            var received = service.medication(medication(fields));
            assertThat(received.doseUnit()).isNull();
            assertThat(received.sourceRequiresReconciliation()).isTrue();
            assertThat(received.diagnostics()).extracting(diagnostic -> diagnostic.code())
                    .contains("CDS_RX_RECONCILIATION_REQUIRED");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"10.50 mL", "10.50\tmL", "10.50\u00a0mL"})
    void shouldKeepTheRecordedDecimalAndUnit_whenTheStandardQuantityNamesAKnownUnit(String written) throws Exception {
        var value = service.medication(medication(Map.of("Quantity", written)));
        assertThat(value.quantity()).isEqualTo("10.50");
        assertThat(value.quantityUnit()).isEqualTo("mL");
    }

    @ParameterizedTest
    @ValueSource(strings = {".5", "5.", "2.3.4", "+1", "-1", "1e2", "١٢", "1 2"})
    void shouldFlagQuantityForReview_whenItsTextHasNonstandardNumberSyntax(String written) throws Exception {
        var record = medication(Map.of("Quantity", written));
        assertThatThrownBy(() -> service.medication(record))
                .isInstanceOfSatisfying(CdsClinicalException.class, error -> {
                    assertThat(error.code()).isEqualTo("CDS_NUMERIC_VALUE_REQUIRES_REVIEW");
                    assertThat(error.field()).isEqualTo("Quantity");
                });
    }

    @Test
    void shouldPreserveDecimalQuantityText_whenCheckingForWholeRefills() throws Exception {
        var accepted = service.medication(medication(Map.of("Quantity", "00.50", "NumberOfRefills", "0")));
        assertThat(accepted.quantity()).isEqualTo("00.50");
        assertThat(accepted.repeats()).isZero();
        var fractionalRefills = medication(Map.of("NumberOfRefills", "1.0"));
        assertThatThrownBy(() -> service.medication(fractionalRefills))
                .isInstanceOfSatisfying(CdsClinicalException.class, error -> {
                    assertThat(error.code()).isEqualTo("CDS_NUMERIC_VALUE_REQUIRES_REVIEW");
                    assertThat(error.field()).isEqualTo("NumberOfRefills");
                });
    }

    @Test
    void shouldRequireReview_whenAStandardQuantityHasAnUnknownUnit() throws Exception {
        var unknown = medication(Map.of("Quantity", "10.50 as directed"));
        assertThatThrownBy(() -> service.medication(unknown))
                .isInstanceOf(CdsClinicalException.class).hasMessageContaining("CDS_NUMERIC_VALUE_REQUIRES_REVIEW");
    }

    @Test
    void shouldIdentifyTheQuantityField_whenTheStandardQuantityExceedsStorage() throws Exception {
        var oversized = medication(Map.of("Quantity", "x".repeat(1025)));
        assertThatThrownBy(() -> service.medication(oversized)).isInstanceOfSatisfying(
                io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsInputException.class, error -> {
            assertThat(error.code()).isEqualTo("CDS_TARGET_TEXT_CAPACITY_EXCEEDED");
            assertThat(error.sourceXPath()).isEqualTo("MedicationsAndTreatments/Quantity");
        });
    }

    @ParameterizedTest
    @CsvSource({"New,NEW", "Active,CURRENT", "Suspended,SUSPENDED", "Aborted,HISTORICAL",
            "Completed,HISTORICAL", "Obsolete,HISTORICAL", "Nullified,HISTORICAL"})
    void shouldRetainEachLifecycleMeaning_whenStatusIsSupplied(String status, Currentness expected) throws Exception {
        var value = service.medication(medication(Map.of("PrescriptionStatus", status)));
        assertThat(value.prescriptionStatus()).isEqualTo(status);
        assertThat(value.currentness()).isEqualTo(expected);
        assertThat(value.start().precision()).isEqualTo(Precision.UNKNOWN);
        assertThat(value.past()).isNull();
    }

    @Test
    void shouldKeepUnknownCurrentness_whenDatesAndHistoryAreMissing() throws Exception {
        var value = service.medication(medication(Map.of()));
        assertThat(value.currentness()).isEqualTo(Currentness.UNKNOWN);
        assertThat(value.longTerm()).isNull();
        assertThat(value.compliance()).isNull();
        assertThat(value.substitutionNotAllowed()).isNull();
        assertThat(value.nonAuthoritative()).isNull();
        assertThat(value.diagnostics()).extracting("code").contains("CDS_RX_CURRENTNESS_UNKNOWN");
    }

    @Test
    void shouldRefuseContradictoryHistory_whenActiveAndPastAreBothAsserted() throws Exception {
        var source = medication(Map.of("PrescriptionStatus", "Active", "PastMedications/ynIndicatorsimple", "Y"));
        assertThatThrownBy(() -> service.medication(source)).isInstanceOf(CdsClinicalException.class)
                .hasMessageContaining("CDS_MEDICATION_STATE_CONFLICT");
    }

    @ParameterizedTest
    @CsvSource({"PrescriptionStatus,Pending,CDS_RX_STATUS_UNRECOGNIZED",
            "TreatmentType,Intermittent,CDS_TREATMENT_TYPE_UNRECOGNIZED"})
    void shouldFlagTheSuppliedField_whenMedicationClassificationIsUnrecognized(
            String field, String value, String code) throws Exception {
        var source = medication(Map.of(field, value));
        assertThatThrownBy(() -> service.medication(source))
                .isInstanceOfSatisfying(CdsClinicalException.class, error -> {
                    assertThat(error.code()).isEqualTo(code);
                    assertThat(error.field()).isEqualTo(field);
                });
    }

    @ParameterizedTest
    @ValueSource(strings = {"Aborted", "Completed", "Obsolete", "Nullified"})
    void shouldFlagConflictingHistory_whenAHistoricalStatusExplicitlyDeniesPastUse(String status) throws Exception {
        var source = medication(Map.of("PrescriptionStatus", status, "PastMedications/boolean", "false"));
        assertThatThrownBy(() -> service.medication(source))
                .isInstanceOfSatisfying(CdsClinicalException.class, error -> {
                    assertThat(error.code()).isEqualTo("CDS_MEDICATION_STATE_CONFLICT");
                    assertThat(error.field()).isEqualTo("PastMedications");
                });
    }

    @Test
    void shouldRequireAnIdentity_whenMedicationNameAndIdentifierAreBothMissing() throws Exception {
        var missing = CdsClinicalFixture.record(directory, "MedicationsAndTreatments", Map.of("Quantity", "3"));
        assertThatThrownBy(() -> service.medication(missing))
                .isInstanceOfSatisfying(CdsClinicalException.class, error -> {
                    assertThat(error.code()).isEqualTo("CDS_RX_IDENTITY_REQUIRES_REVIEW");
                    assertThat(error.field()).isEqualTo("DrugName");
                });
        var identified = CdsClinicalFixture.record(directory, "MedicationsAndTreatments",
                Map.of("DrugIdentificationNumber", "01234567"));
        assertThat(service.medication(identified).din()).isEqualTo("01234567");
    }

    @Test
    void shouldFlagConflictingRepresentations_whenPastUseHasBothIndicatorChoices() throws Exception {
        var source = medication(Map.of("PastMedications/ynIndicatorsimple", "Y", "PastMedications/boolean", "false"));
        assertThatThrownBy(() -> service.medication(source))
                .isInstanceOfSatisfying(CdsClinicalException.class, error -> {
                    assertThat(error.code()).isEqualTo("CDS_INDICATOR_CHOICE_CONFLICT");
                    assertThat(error.field()).isEqualTo("PastMedications");
                });
    }

    @Test
    void shouldRejectAnUnrecognizedBoolean_whenPastUseHasAnExplicitValue() throws Exception {
        var source = medication(Map.of("PastMedications/boolean", "maybe"));
        assertThatThrownBy(() -> service.medication(source))
                .isInstanceOfSatisfying(CdsClinicalException.class, error -> {
                    assertThat(error.code()).isEqualTo("CDS_INDICATOR_INVALID");
                    assertThat(error.field()).isEqualTo("PastMedications");
                });
    }

    @Test
    void shouldPreserveIndependentMedicationDimensions_whenSeveralIndicatorsAreSupplied() throws Exception {
        var value = service.medication(medication(Map.of("PrescriptionStatus", "Active",
                "PatientCompliance/boolean", "false", "NonAuthoritativeIndicator", "y",
                "LongTermMedication/ynIndicatorsimple", "Y", "TreatmentType", "PRN Long-term")));
        assertThat(value.currentness()).isEqualTo(Currentness.CURRENT);
        assertThat(value.compliance()).isFalse();
        assertThat(value.nonAuthoritative()).isTrue();
        assertThat(value.longTerm()).isTrue();
        assertThat(value.treatmentType()).isEqualTo("PRN Long-term");
    }

    @Test
    void shouldNotExtendAuthorityToBooleanLexicals_whenIndicatorIsPlainText() throws Exception {
        assertThatThrownBy(() -> service.medication(medication(Map.of("NonAuthoritativeIndicator", "1"))))
                .isInstanceOf(CdsClinicalException.class).hasMessageContaining("CDS_INDICATOR_INVALID");
    }

    @Test
    void shouldRetainDoseAndDurationsIndependently_whenFractionsAndRefillsAreSupplied() throws Exception {
        var value = service.medication(medication(Map.of("Dosage", "1/2–1", "DosageUnitOfMeasure", "tablet",
                "Duration", "30", "RefillDuration", "15", "Quantity", "12.5", "RefillQuantity", "12",
                "NumberOfRefills", "3", "Strength/Amount", "10/5", "Strength/UnitOfMeasure", "mg/mL")));
        assertThat(value.dose()).isEqualTo("1/2–1");
        assertThat(value.strengthAmount()).isEqualTo("10/5");
        assertThat(value.quantity()).isEqualTo("12.5");
        assertThat(value.duration()).isEqualTo("30");
        assertThat(value.durationUnit()).isEqualTo("D");
        assertThat(value.refillDurationDays()).isEqualTo(15);
        assertThat(value.refillQuantity()).isEqualTo(12);
    }

    @ParameterizedTest
    @ValueSource(strings = {"10mg", "1-2", "-1", "1.5 weeks", "2 weeks extra", "weeks"})
    void shouldRefuseAmbiguousDuration_withoutTruncatingItsMeaning(String duration) throws Exception {
        assertThatThrownBy(() -> service.medication(medication(Map.of("Duration", duration))))
                .isInstanceOf(CdsClinicalException.class).hasMessageContaining("CDS_NUMERIC_VALUE_REQUIRES_REVIEW");
    }

    @Test
    void shouldRefuseNumericOverflow_whenTargetCannotRepresentRefills() throws Exception {
        assertThatThrownBy(() -> service.medication(medication(Map.of("NumberOfRefills", "99999999999999999999"))))
                .isInstanceOf(CdsClinicalException.class).hasMessageContaining("CDS_TARGET_NUMBER_CAPACITY_EXCEEDED");
    }

    @ParameterizedTest
    @CsvSource({"AL,DR", "AR,ND", "AR,UK"})
    void shouldRetainReactionAndPropertySeparately_whenAllergySemanticsAreSupplied(String type, String property) throws Exception {
        var source = CdsClinicalFixture.record(directory, "AllergiesAndAdverseReactions", Map.of(
                "OffendingAgentDescription", "Synthetic agent", "ReactionType", type,
                "PropertyOfOffendingAgent", property, "Severity", "MI", "Code/CodeType", "DIN", "Code/CodeValue", "01234567"));
        var value = service.allergy(source);
        assertThat(value.reactionType()).isEqualTo(type);
        assertThat(value.property()).isEqualTo(property);
        assertThat(value.severity()).isEqualTo("MI");
        assertThat(value.code()).isEqualTo("01234567");
        assertThat(value.codeSystem()).isEqualTo("DIN");
    }

    @Test
    void shouldNotDefaultReactionType_whenSourceOmitsIt() throws Exception {
        var value = service.allergy(CdsClinicalFixture.record(directory, "AllergiesAndAdverseReactions",
                Map.of("OffendingAgentDescription", "Synthetic agent")));
        assertThat(value.reactionType()).isNull();
        assertThat(value.property()).isNull();
        assertThat(value.start().precision()).isEqualTo(Precision.UNKNOWN);
    }

    @Test
    void shouldRejectSeverityAsProperty_whenWorkbookCrossReferenceIsWrong() throws Exception {
        var source = CdsClinicalFixture.record(directory, "AllergiesAndAdverseReactions", Map.of(
                "OffendingAgentDescription", "Synthetic agent", "PropertyOfOffendingAgent", "MI"));
        assertThatThrownBy(() -> service.allergy(source)).isInstanceOf(CdsClinicalException.class)
                .hasMessageContaining("CDS_CODE_INVALID");
    }

    @ParameterizedTest
    @CsvSource({"N,false", "false,false", "0,false", "Y,true", "true,true", "1,true"})
    void shouldRetainAdministrationAssertion_whenDateIsUnknown(String value, boolean refused) throws Exception {
        String branch = value.equals("Y") || value.equals("N") ? "ynIndicatorsimple" : "boolean";
        var source = CdsClinicalFixture.record(directory, "Immunizations", Map.of(
                "ImmunizationName", "Synthetic vaccine", "RefusedFlag/" + branch, value));
        var normalized = service.immunization(source);
        assertThat(normalized.refused()).isEqualTo(refused);
        assertThat(normalized.date().precision()).isEqualTo(Precision.UNKNOWN);
    }

    @Test
    void shouldRefuseMissingAdministrationFlag_whenDateIsPresent() throws Exception {
        var source = CdsClinicalFixture.record(directory, "Immunizations", Map.of(
                "ImmunizationName", "Synthetic vaccine", "Date/FullDate", "2020-01-01"));
        assertThatThrownBy(() -> service.immunization(source)).isInstanceOf(CdsClinicalException.class)
                .hasMessageContaining("CDS_INDICATOR_REQUIRED");
    }

    @Test
    void shouldCollapseOnlyTokenWhitespace_whenIndicatorAndDateUseTokenTypes() throws Exception {
        var source = CdsClinicalFixture.record(directory, "Immunizations", Map.of(
                "ImmunizationName", "Synthetic  vaccine", "RefusedFlag/ynIndicatorsimple", " \tN\n ",
                "Date/YearOnly", " 2020\n"));
        var value = service.immunization(source);
        assertThat(value.refused()).isFalse();
        assertThat(value.name()).isEqualTo("Synthetic  vaccine");
        assertThat(value.date().original()).isEqualTo("2020");
        assertThat(value.date().precision()).isEqualTo(Precision.YEAR);
    }

    @Test
    void shouldRetainValidUnicodeCapacity_whenNotesContainSupplementaryCharacters() throws Exception {
        String notes = "\uD83D\uDE00".repeat(32768);
        var value = service.medication(medication(Map.of("Notes", notes)));
        assertThat(value.providerNotes()).isEqualTo(notes);
        assertThat(value.providerNotes().codePointCount(0, value.providerNotes().length())).isEqualTo(32768);
    }

    @Test
    void shouldRequireReconciliation_whenTheDescriptionNamesAnotherStrengthThanTheStandardOne()
            throws Exception {
        // M6: a combination product's Strength is its first ingredient; the native strength
        // column would hold only that, so the prescription must not look complete and renewable.
        Map<String, String> complete = new LinkedHashMap<>();
        complete.put("Strength/Amount", "875");
        complete.put("Strength/UnitOfMeasure", "MG");
        complete.put("Dosage", "1");
        complete.put("DosageUnitOfMeasure", "tablet");
        complete.put("Route", "PO");
        complete.put("Frequency", "BID");
        complete.put("Quantity", "20");
        complete.put("NumberOfRefills", "0");
        var plain = service.medication(medication(complete));
        assertThat(plain.sourceRequiresReconciliation()).isFalse();
        for (String same :
                java.util.List.of("Amoxicillin 875 mg tablet", "AMOXICILLIN 875MG", "875.0 mg")) {
            var values = new LinkedHashMap<>(complete);
            values.put("DrugDescription", same);
            assertThat(service.medication(medication(values)).sourceRequiresReconciliation())
                    .as(same)
                    .isFalse();
        }
        for (String combination :
                java.util.List.of("875 mg / 125 mg", "Amoxicillin 875 mg and clavulanate 125 mg")) {
            var values = new LinkedHashMap<>(complete);
            values.put("DrugDescription", combination);
            var value = service.medication(medication(values));
            assertThat(value.sourceRequiresReconciliation()).as(combination).isTrue();
            assertThat(value.description()).isEqualTo(combination);
            assertThat(value.diagnostics())
                    .extracting(io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsClinicalDiagnosticDto::code)
                    .contains("CDS_RX_DESCRIPTION_NAMES_OTHER_STRENGTHS");
        }
        var liquid = new LinkedHashMap<>(complete);
        liquid.put("Strength/Amount", "250");
        liquid.put("Strength/UnitOfMeasure", "mg/5 mL");
        liquid.put("DrugDescription", "Amoxicillin 250mg/5mL suspension");
        assertThat(service.medication(medication(liquid)).sourceRequiresReconciliation()).isFalse();
    }

    @Test
    void shouldNotRequireReconciliation_whenTheDescriptionRestatesTheStrengthPerDosageUnit()
            throws Exception {
        // #6197: a single-strength product described per dosage unit names no other strength,
        // so the imported prescription stays renewable.
        Map<String, String> complete = new LinkedHashMap<>();
        complete.put("Strength/Amount", "500");
        complete.put("Strength/UnitOfMeasure", "mg");
        complete.put("Dosage", "1");
        complete.put("DosageUnitOfMeasure", "capsule");
        complete.put("Route", "PO");
        complete.put("Frequency", "TID");
        complete.put("Quantity", "30");
        complete.put("NumberOfRefills", "0");
        for (String perUnit :
                java.util.List.of(
                        "500 mg/capsule",
                        "500 mg per tablet",
                        "500mg / tab",
                        "Amoxicillin 500 MG/CAPSULE",
                        "500 mg/1 tablet",
                        "500.0 mg/caps")) {
            var values = new LinkedHashMap<>(complete);
            values.put("DrugDescription", perUnit);
            var value = service.medication(medication(values));
            assertThat(value.sourceRequiresReconciliation()).as(perUnit).isFalse();
            assertThat(value.diagnostics())
                    .extracting(io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsClinicalDiagnosticDto::code)
                    .as(perUnit)
                    .doesNotContain(
                            "CDS_RX_DESCRIPTION_NAMES_OTHER_STRENGTHS",
                            "CDS_RX_RECONCILIATION_REQUIRED");
        }
        // A standard unit written per dosage unit is the same strength as a plain description.
        var perUnitStandard = new LinkedHashMap<>(complete);
        perUnitStandard.put("Strength/UnitOfMeasure", "mg/tab");
        perUnitStandard.put("DrugDescription", "Amoxicillin 500 mg capsule");
        assertThat(service.medication(medication(perUnitStandard)).sourceRequiresReconciliation())
                .isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"25 mcg per hour patch", "25 mcg per mL", "25 mcg PER 2 tablets", "25 mcg per 5 mL"})
    void shouldRequireReconciliation_whenBareStrengthWouldLoseWrittenDenominator(String description)
            throws Exception {
        var values = new LinkedHashMap<>(Map.of(
                "Strength/Amount", "25", "Strength/UnitOfMeasure", "mcg",
                "Dosage", "1", "DosageUnitOfMeasure", "tablet", "Route", "PO",
                "Frequency", "OD", "Quantity", "10", "NumberOfRefills", "0"));
        assertThat(service.medication(medication(values)).sourceRequiresReconciliation()).isFalse();
        values.put("DrugDescription", description);
        var value = service.medication(medication(values));
        assertThat(value.sourceRequiresReconciliation()).isTrue();
        assertThat(value.diagnostics()).extracting(diagnostic -> diagnostic.code())
                .contains("CDS_RX_DESCRIPTION_NAMES_OTHER_STRENGTHS");
    }

    @Test
    void shouldStillNameOtherStrengths_forCombinationsConcentrationsAndMultiUnitStrengths() {
        // #6197 decision: only the same amount and unit per ONE dosage unit is the same strength.
        // A second ingredient, a concentration (its volume is lost from a "250 mg" strength), a
        // strength per several units or a rate still names another strength.
        assertThat(
                        CdsClinicalNormalizationService.describesOtherStrengths(
                                "875 mg / 125 mg", "875", "mg"))
                .isTrue();
        assertThat(
                        CdsClinicalNormalizationService.describesOtherStrengths(
                                "250 mg/5 mL", "250", "mg"))
                .isTrue();
        assertThat(
                        CdsClinicalNormalizationService.describesOtherStrengths(
                                "5 mg/5 mL", "5", "mg"))
                .isTrue();
        assertThat(
                        CdsClinicalNormalizationService.describesOtherStrengths(
                                "250 mg per 5 mL", "250", "mg"))
                .isTrue();
        assertThat(
                        CdsClinicalNormalizationService.describesOtherStrengths(
                                "500 mg/2 tablets", "500", "mg"))
                .isTrue();
        assertThat(
                        CdsClinicalNormalizationService.describesOtherStrengths(
                                "25 mcg/h patch", "25", "mcg"))
                .isTrue();
        assertThat(
                        CdsClinicalNormalizationService.describesOtherStrengths(
                                "500 mg/capsule", "250", "mg"))
                .isTrue();
        // A concentration is the same strength only when the standard Strength names it too.
        assertThat(
                        CdsClinicalNormalizationService.describesOtherStrengths(
                                "250 mg/5 mL", "250", "mg/5mL"))
                .isFalse();
        assertThat(CdsClinicalNormalizationService.describesOtherStrengths(
                "250 mg per 5 mL", "250", "mg/5mL")).isFalse();
        assertThat(CdsClinicalNormalizationService.describesOtherStrengths(
                "25 mcg/mL", "25", "mcg per mL")).isFalse();
        assertThat(CdsClinicalNormalizationService.describesOtherStrengths(
                "500 mg peritoneal solution", "500", "mg")).isFalse();
        assertThat(
                        CdsClinicalNormalizationService.describesOtherStrengths(
                                "500 mg/capsule", "500", "mg"))
                .isFalse();
        assertThat(
                        CdsClinicalNormalizationService.describesOtherStrengths(
                                "500 mg per tablet", "500", "mg"))
                .isFalse();
        assertThat(
                        CdsClinicalNormalizationService.describesOtherStrengths(
                                "500mg / tab", "500", "mg"))
                .isFalse();
    }

    @Test
    void shouldDecideOtherStrengthsInLinearTime_forLongRunsOfDigitsAndSpaces() {
        // ReDoS review (#5706): before the strength patterns were made linear each of these cost
        // the square of its length (a 32,768-character Strength/UnitOfMeasure took seconds, and
        // these would take minutes); they now take milliseconds.
        String digits = "1".repeat(200_000);
        String spaces = " ".repeat(200_000);
        org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(
                java.time.Duration.ofSeconds(20),
                () -> {
                    assertThat(
                                    CdsClinicalNormalizationService.describesOtherStrengths(
                                            digits, "500", "mg"))
                            .isFalse();
                    assertThat(
                                    CdsClinicalNormalizationService.describesOtherStrengths(
                                            "500 mg/" + spaces + "!", "500", "mg"))
                            .isFalse();
                    assertThat(
                                    CdsClinicalNormalizationService.describesOtherStrengths(
                                            "500 mg", "500", "mg/" + spaces + "!"))
                            .isTrue();
                });
    }

    @Test
    void shouldReadSameStrengthTokens_afterLinearRewrite() {
        // A token still starts at the first digit of its run: "12 mg" is never read as "2 mg".
        assertThat(CdsClinicalNormalizationService.describesOtherStrengths("12 mg", "2", "mg"))
                .isTrue();
        assertThat(CdsClinicalNormalizationService.describesOtherStrengths("12 mg", "12", "mg"))
                .isFalse();
        // A dotted run still yields its last amount ("1.5.2 mg" names 5.2 mg), as before.
        assertThat(
                        CdsClinicalNormalizationService.describesOtherStrengths(
                                "1.5.2 mg", "5.2", "mg"))
                .isFalse();
        // The per-quantity amount and the whitespace around it are read as before.
        assertThat(
                        CdsClinicalNormalizationService.describesOtherStrengths(
                                "250 mg / 5 mL", "250", "mg/5 mL"))
                .isFalse();
        assertThat(
                        CdsClinicalNormalizationService.describesOtherStrengths(
                                "250mg/5mL", "250", "mg /  5  mL"))
                .isFalse();
        assertThat(
                        CdsClinicalNormalizationService.describesOtherStrengths(
                                "250 mg/  capsule", "250", "mg"))
                .isFalse();
        assertThat(
                        CdsClinicalNormalizationService.describesOtherStrengths(
                                "250 mg/10 mL", "250", "mg/5 mL"))
                .isTrue();
    }

    private io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsRecordDto medication(Map<String, String> extra)
            throws Exception {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("DrugName", "Synthetic source medicine");
        values.putAll(extra);
        return CdsClinicalFixture.record(directory, "MedicationsAndTreatments", values);
    }
}

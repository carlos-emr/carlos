/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import cds.MedicationsAndTreatmentsDocument.MedicationsAndTreatments;
import cds.OmdCdsDocument;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.DrugReasonDao;
import io.github.carlos_emr.carlos.commn.model.CdsClinicalException;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeExtensionContract;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsInputLimitsDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsRecordDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsClinicalNormalizationService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsFieldParser;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsXmlParser;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.utility.LegacyXmlBeans;

/** Exercises the dosage written by the legacy CDS 4.2 medication export loop. */
@Tag("unit")
@Tag("demographic")
class DemographicExportControllerDosageXmlUnitTest extends DemographicExportExecuteUnitTestBase {

    @ParameterizedTest
    @CsvSource(value = {"PRNL,PRN Long-term", "PRNS,PRN Short-term", "--,NULL"}, nullValues = "NULL")
    void shouldPublishTheStandardTreatment_whenExportingAnArchivedPrescription(String stored, String expected) throws Exception {
        Drug drug = new Drug();
        drug.setId(31);
        drug.setBrandName("Synthetic treatment");
        drug.setETreatmentType(stored);
        drug.setRxStatus("Active");
        drug.setPastMed(false);
        drug.setArchived(true);
        var medication = exportMedication(drug);
        assertThat(medication.getTreatmentType()).isEqualTo(expected);
        assertThat(medication.getPrescriptionStatus()).isEqualTo("Active");
        assertThat(medication.getPastMedications().getBoolean()).isFalse();
        assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(element -> {
            assertThat(element.getName()).isEqualTo("CARLOS.Medication.Archived.v1");
            assertThat(element.getContent()).isEqualTo("true");
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"Actıve", "ſuspended"})
    void shouldRetainUnrecognizedStatusForReview_whenItResemblesAStandardStatus(String recorded) throws Exception {
        var drug = new Drug();
        drug.setId(31);
        drug.setBrandName("Synthetic archive medication");
        drug.setRxStatus(recorded);
        var medication = exportMedication(drug);
        assertThat(medication.isSetPrescriptionStatus()).isFalse();
        assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(element -> {
            assertThat(element.getName()).isEqualTo("Recorded prescription status");
            assertThat(element.getContent()).isEqualTo(recorded);
        }).anySatisfy(element -> {
            assertThat(element.getName()).isEqualTo(CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN);
            assertThat(element.getContent()).contains("\"requiresReconciliation\":true");
        });
    }

    @Test
    void shouldExposeConflictingStateWithoutIssuingAnActiveStatus_whenTheArchiveDisagrees() throws Exception {
        Drug drug = new Drug();
        drug.setId(31);
        drug.setBrandName("Synthetic treatment");
        drug.setRxStatus("Active");
        drug.setPastMed(true);
        var medication = exportMedication(drug);
        assertThat(medication.isSetPrescriptionStatus()).isFalse();
        assertThat(medication.isSetPastMedications()).isFalse();
        assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(element -> {
            assertThat(element.getName()).isEqualTo("Conflicting recorded prescription status");
            assertThat(element.getContent()).isEqualTo("Active");
        }).anySatisfy(element -> assertThat(element.getContent()).contains("\"requiresReconciliation\":true"));
    }

    @Test
    void shouldPreserveSupplementaryCharacters_whenShorteningAnExportValue() {
        String text = "🧪".repeat(121);
        assertThat(io.github.carlos_emr.carlos.util.StringUtils.maxLenString(text, 120, 99, "..."))
                .isEqualTo("🧪".repeat(99) + "...");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"mL", "L"})
    void shouldKeepTheUnconfirmedChartUnitInAnEligibleCds4Archive(String rawUnit) throws Exception {
        var drug = new Drug();
        drug.setId(31);
        drug.setBrandName("Synthetic oral solution");
        drug.setDrugForm("oral solution");
        drug.setDosage("10 mg");
        drug.setUnit(rawUnit);
        drug.setTakeMin(2f);
        drug.setTakeMax(2f);
        var medication = exportMedication(drug);
        assertThat(medication.isSetDosageUnitOfMeasure()).isFalse();
        assertThat(medication.isSetDosage()).isFalse();
        assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(element -> {
            assertThat(element.getName()).isEqualTo("Recorded chart unit (role unconfirmed)");
            assertThat(element.getContent()).isEqualTo(rawUnit);
        }).anySatisfy(element -> {
            assertThat(element.getName()).isEqualTo("Recorded dose");
            assertThat(element.getContent()).isEqualTo("2");
        });
    }

    @ParameterizedTest
    @CsvSource({
            "1/2,bottle,,1/2 bottle", "1/2 bottle,bottle,,1/2 bottle", ",bottle,,",
            "10,tablet,,10 tablet", "10,tablet,CURRENT,10", "1/2,bottle,CURRENT,1/2", "10,,CURRENT,10"
    })
    void shouldExportRecordedDispenseTextAndWholeDose_whenWritingPatientArchive(
            String quantity, String unit, String currentness, String expected) throws Exception {
        Drug drug = new Drug();
        drug.setId(31);
        drug.setBrandName("FAKE Example");
        drug.setDosage("5 mg");
        drug.setUnit("tablet");
        drug.setCdsCurrentness(currentness);
        drug.setQuantity(quantity);
        drug.setUnitName(unit);
        drug.setSpecial("Take as recorded\nPharmacy copy follows");
        drug.setSpecialInstruction("Keep refrigerated.\nDispense weekly.");
        drug.setTakeMin(1.0f);
        drug.setTakeMax(1.0f);
        drug.setComment("FAKE medication note");

        MedicationsAndTreatments medication = exportMedication(drug);
        assertThat(medication.getDosage()).isEqualTo("1");
        assertThat(medication.getDosageUnitOfMeasure()).isEqualTo("tablet");
        assertThat(medication.getQuantity()).isEqualTo(expected);
        assertThat(medication.isSetQuantity()).isEqualTo(expected != null);
        if (currentness != null && unit != null) {
            assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(element -> {
                assertThat(element.getName()).isEqualTo(CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN);
                assertThat(element.getContent()).contains("\"unconfirmedDispenseUnit\":\"" + unit + "\"");
            });
        }
        assertThat(medication.getPrescriptionInstructions()).isEqualTo(drug.getSpecial()
                + CdsNativeExtensionContract.MEDICATION_PHARMACY_INSTRUCTIONS_LABEL + drug.getSpecialInstruction());
        assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(element -> {
            assertThat(element.getName()).isEqualTo("Pharmacy instructions");
            assertThat(element.getDataType()).isEqualTo("base64Binary");
            assertThat(new String(java.util.Base64.getDecoder().decode(element.getContent()), StandardCharsets.UTF_8))
                    .isEqualTo(drug.getSpecialInstruction());
        });
    }

    @ParameterizedTest
    @CsvSource({
            "50mg / 2tablet,50/2,mg/tablet,2,w,14,Refrigerate",
            "50mg / tablet,50/1,mg/tablet,3,M,90,",
            "5 mg,5,mg,1,y,365,Refrigerate",
            "5mg,5,mg,3,d,3,",
            "5,,,as needed,D,,Refrigerate",
            "250 / 5 mL,,,as needed,D,,Refrigerate",
            "875 mg / 125 mg,,,7,D,7,",
            "100 mcg / 6 mcg,,,7,D,7,",
            "0 mg,,,7,D,7,", "0/2 mg,,,7,D,7,", "1/0 mg,,,7,D,7,",
            "100 mg / 5 mL,100/5,mg/mL,7,D,7,"
    })
    void shouldPreserveStrengthCourseAndSeparatePharmacyNotes_whenPatientDirectionsAreAbsent(
            String strength, String amount, String unit, String duration, String durationUnit,
            String expectedDays, String pharmacyNote) throws Exception {
        Drug drug = new Drug();
        drug.setId(32);
        drug.setBrandName("FAKE Example");
        drug.setComment("FAKE medication note");
        drug.setDosage(strength);
        drug.setDrugForm("tablet");
        drug.setRoute("oral");
        drug.setFreqCode("BID");
        drug.setNoSubs(true);
        drug.setRepeat(2);
        drug.setETreatmentType("ACU");
        drug.setRxStatus("active");
        drug.setDuration(duration);
        drug.setDurUnit(durationUnit);
        drug.setSpecialInstruction(pharmacyNote);

        MedicationsAndTreatments medication = exportMedication(drug);
        if (unit == null) {
            assertThat(medication.isSetStrength()).isFalse();
            assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(note -> {
                assertThat(note.getName()).isEqualTo("Recorded product strength");
                assertThat(note.getContent()).isEqualTo(strength);
            });
        } else {
            assertThat(medication.getStrength().getAmount()).isEqualTo(amount);
            assertThat(medication.getStrength().getUnitOfMeasure()).isEqualTo(unit);
        }
        assertThat(medication.getForm()).isEqualTo("tablet");
        assertThat(medication.getRoute()).isEqualTo("oral");
        assertThat(medication.getFrequency()).isEqualTo("BID");
        assertThat(medication.getSubstitutionNotAllowed()).isEqualTo("Y");
        assertThat(medication.getNumberOfRefills()).isEqualTo("2");
        assertThat(medication.getTreatmentType()).isEqualTo("ACU");
        assertThat(medication.getPrescriptionStatus()).isEqualTo("Active");
        assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(entry -> {
            assertThat(entry.getName()).isEqualTo("Recorded prescription status spelling");
            assertThat(entry.getContent()).isEqualTo("active");
        });
        assertThat(medication.getDuration()).isEqualTo(expectedDays);
        assertThat(medication.isSetPrescriptionInstructions()).isFalse();
        if (unit == null || !strength.equals(amount + " " + unit)) {
            assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(entry -> {
                assertThat(entry.getName()).isEqualTo("Recorded product strength");
                assertThat(entry.getContent()).isEqualTo(strength);
            });
        }
        if (pharmacyNote != null) {
            assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(note -> {
                assertThat(note.getName()).isEqualTo("Pharmacy instructions");
                assertThat(note.getContent()).isEqualTo(pharmacyNote);
            });
        }
    }

    @ParameterizedTest
    @CsvSource({"10,tablet,875 mg / 125 mg", "1/2,bottle,100 mg / 5 mL", "7,tablet,5mg"})
    void shouldRestoreTheOriginalDispensingAndSeparateInstructions_whenImportingThePatientArchive(
            String amount, String dispenseUnit, String strength, @TempDir Path directory) throws Exception {
        var original = new Drug();
        original.setId(92);
        original.setBrandName("Synthetic archive medication");
        original.setRegionalIdentifier("12345678");
        original.setUnit("tablet");
        original.setDrugForm("tablet");
        original.setTakeMin(1);
        original.setTakeMax(1);
        original.setQuantity(amount);
        original.setUnitName(dispenseUnit);
        original.setRepeat(null);
        original.setDosage(strength);
        original.setSpecial("  Take one tablet daily.\r\nHold if directed.  ");
        original.setSpecialInstruction(" Keep refrigerated.\r\nSupply in original packaging. ");
        var exported = exportMedication(original);
        assertThat(exported.isSetNumberOfRefills()).isFalse();
        var file = Files.write(directory.resolve("patient.xml"), streamedArchive().get(patientXml(101, "FAKE-Ann")));
        var record = parseArchiveMedication(file);
        Drug saved = importMedication(record);
        assertThat(saved.getDosage()).isEqualTo(strength);
        assertThat(saved.getQuantity()).isEqualTo(amount);
        assertThat(saved.getUnitName()).isEqualTo(dispenseUnit);
        assertThat(saved.getSpecial()).isEqualTo(original.getSpecial());
        assertThat(saved.getSpecialInstruction()).isEqualTo(original.getSpecialInstruction());
        assertThat(saved.getRepeat()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"amount,Strength", "unit,Strength", "directions,PrescriptionInstructions"})
    void shouldRequireReview_whenArchivedInstructionsOrStrengthDisagreeWithTheStandardField(
            String changedField, String diagnosticField, @TempDir Path directory)
            throws Exception {
        Drug original = new Drug();
        original.setId(92);
        original.setBrandName("Synthetic archive prescription");
        original.setRegionalIdentifier("12345678");
        original.setDrugForm("tablet");
        original.setQuantity("10");
        original.setDosage("5mg");
        original.setSpecial("Take one tablet each morning.");
        exportMedication(original);
        var xml = new String(streamedArchive().get(patientXml(101, "FAKE-Ann")), StandardCharsets.UTF_8);
        var document = LegacyXmlBeans.parse(OmdCdsDocument.class, OmdCdsDocument.type, xml);
        var medication = document.getOmdCds().getPatientRecord().getMedicationsAndTreatmentsArray(0);
        switch (changedField) {
            case "amount" -> medication.getStrength().setAmount("10");
            case "unit" -> medication.getStrength().setUnitOfMeasure("g");
            case "directions" -> medication.setPrescriptionInstructions("Take two tablets each evening.");
            default -> throw new AssertionError(changedField);
        }
        var file = directory.resolve("changed.xml");
        document.save(file.toFile());
        var record = parseArchiveMedication(file);
        var normalizer = new CdsClinicalNormalizationService(
                new CdsFieldParser());
        assertThatThrownBy(() -> normalizer.medication(record))
                .isInstanceOfSatisfying(CdsClinicalException.class, error -> {
                    assertThat(error.code()).isEqualTo("CDS_MEDICATION_NATIVE_FIELD_REQUIRES_REVIEW");
                    assertThat(error.field()).isEqualTo(diagnosticField);
                });
    }

    private static CdsRecordDto parseArchiveMedication(
            Path file) throws Exception {
        var records = new ArrayList<CdsRecordDto>();
        new CdsXmlParser().parse(file, file.resolveSibling("parsed"),
                CdsInputLimitsDto.defaults(), () -> false, records::add);
        return records.stream().filter(entry -> entry.section().equals("MedicationsAndTreatments")).findFirst().orElseThrow();
    }

    @Test
    void shouldProjectOnlyCompletePositiveStrengths_whenTheArchiveTextFitsItsLimit() {
        var fraction = new CdsNativeExtensionContract.ArchiveStrength("1/2", "mg");
        assertThat(CdsNativeExtensionContract.ArchiveStrength.from("1/2 mg", null)).isEqualTo(fraction);
        var concentration = new CdsNativeExtensionContract.ArchiveStrength("10/1", "mg/mL");
        assertThat(CdsNativeExtensionContract.ArchiveStrength.from("10 mg / mL", null)).isEqualTo(concentration);
        assertThat(CdsNativeExtensionContract.ArchiveStrength.from("875 mg / 125 mg", null)).isNull();
        assertThat(CdsNativeExtensionContract.ArchiveStrength.from("0 mg", null)).isNull();
        String atLimit = "1/2 mg" + " ".repeat(1018);
        assertThat(CdsNativeExtensionContract.ArchiveStrength.from(atLimit, null)).isEqualTo(fraction);
        assertThat(CdsNativeExtensionContract.ArchiveStrength.from(atLimit + " ", null)).isNull();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "missing", value = {
            "missing,true,PRN", "missing,false,missing", "PRN,true,PRN", "BID PRN,true,BID PRN",
            "BID prn,true,BID prn", "as needed,true,as needed", "PRNoxide,true,PRNoxide PRN",
            "BID,true,BID PRN", "PRN,false,PRN", "limit,true,limit", "room,true,qualified"
    })
    void shouldPreserveFrequencyAndAsNeeded_whenAScheduleIsEmptyQualifiedOrAtItsLimit(
            String recorded, boolean asNeeded, String expected, @TempDir Path directory) throws Exception {
        if ("limit".equals(recorded)) recorded = "x".repeat(119) + "😀";
        else if ("room".equals(recorded)) recorded = "x".repeat(116);
        if ("limit".equals(expected)) expected = recorded;
        else if ("qualified".equals(expected)) expected = recorded + " PRN";
        Drug original = new Drug();
        original.setId(94);
        original.setBrandName("Frequency test");
        original.setFreqCode(recorded);
        original.setPrn(asNeeded);
        var exported = exportMedication(original);
        assertThat(exported.getFrequency()).isEqualTo(expected);
        if (recorded != null && recorded.endsWith("😀")) {
            assertThat(exported.getResidualInfo().getDataElementArray()).anyMatch(row -> "Recorded as-needed flag".equals(row.getName()));
        }
        var imported = new CdsClinicalNormalizationService(new CdsFieldParser()).medication(
                parseArchiveMedication(Files.write(directory.resolve("rx.xml"), streamedArchive().get(patientXml(101, "FAKE-Ann")))));
        assertThat(imported.frequency()).isEqualTo(recorded);
        if (asNeeded || "PRN".equals(recorded)) assertThat(imported.asNeeded()).isEqualTo(asNeeded);
        if (!asNeeded && "PRN".equals(recorded)) {
            assertThat(imported.sourceRequiresReconciliation()).isTrue();
            assertThat(exported.getResidualInfo().getDataElementArray()).anyMatch(row -> row.getContent().contains("\"requiresReconciliation\":true"));
        }
    }

    @ParameterizedTest
    @CsvSource(nullValues = "missing", value = {"2,D,2", "2,w,14", "2,m,60", "2,y,730", "2,H,missing",
            "2,missing,missing","until review,W,missing", "0,D,missing"})
    void shouldPublishDaysOnlyForRecordedCourseUnits_whenArchivingDuration(
            String duration, String unit, String days) throws Exception {
        Drug drug = new Drug();
        drug.setId(95);
        drug.setBrandName("Synthetic duration");
        drug.setDuration(duration);
        drug.setDurUnit(unit);
        var medication = exportMedication(drug);
        assertThat(medication.getDuration()).isEqualTo(days);
        if (days == null && !"0".equals(duration)) {
            assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(row -> {
                assertThat(row.getName()).isEqualTo("Recorded duration");
                assertThat(row.getContent()).isEqualTo(unit == null ? duration : duration + " " + unit);
            }).anyMatch(row -> row.getContent().contains("\"requiresReconciliation\":true"));
        }
    }

    @Test
    void shouldRetainUnsafeOrOversizedScalars_whenAnEligibleChartIsArchived() throws Exception {
        Drug drug = new Drug();
        drug.setId(96);
        drug.setBrandName("Synthetic");
        drug.setRegionalIdentifier("d".repeat(21));
        drug.setDrugForm("t\u0007b");
        drug.setRoute("r".repeat(121));
        drug.setFreqCode("f\u0007q");
        drug.setProtocol("p".repeat(21));
        drug.setPriorRxProtocol("r\u0007x");
        drug.setDispenseInterval("i".repeat(11));
        drug.setComment("n".repeat(32769));
        var med = exportMedication(drug);
        assertThat(med.getDrugIdentificationNumber()).isNull();
        assertThat(med.getForm()).isNull();
        assertThat(med.getRoute()).isNull();
        assertThat(med.getFrequency()).isNull();
        assertThat(med.getDispenseInterval()).isNull();
        assertThat(med.getProtocolIdentifier()).isNull();
        assertThat(med.getPriorPrescriptionReferenceIdentifier()).isNull();
        assertThat(med.getNotes()).isNull();
        assertThat(med.getResidualInfo().getDataElementArray()).extracting(row -> row.getName())
                .contains("Recorded DIN", "Recorded drug form", "Recorded route", "Recorded frequency", "Recorded dispense interval",
                        "Recorded protocol identifier", "Recorded prior prescription reference", "Recorded notes");
    }

    @ParameterizedTest
    @CsvSource({"5,mg,true", "5.0,mg,true", "10,mg,false", "5,mcg,false"})
    void shouldVerifyIngredientsAgainstAStandardStrength_whenTheArchiveHasNoDosage(
            String amount, String unit, boolean matches, @TempDir Path directory) throws Exception {
        Drug source = new Drug();
        source.setId(96);
        source.setBrandName("Synthetic combination");
        String ingredients = "[{\"name\":\"First\",\"strength\":\"5\",\"unit\":\"mg\"},"
                + "{\"name\":\"Second\",\"strength\":\"10\",\"unit\":\"mg\"}]";
        source.setMedicationComponents(ingredients);
        exportMedication(source);
        var xml = new String(streamedArchive().get(patientXml(101, "FAKE-Ann")), StandardCharsets.UTF_8);
        var archive = LegacyXmlBeans.parse(OmdCdsDocument.class, OmdCdsDocument.type, xml);
        var strength = archive.getOmdCds().getPatientRecord().getMedicationsAndTreatmentsArray(0).addNewStrength();
        strength.setAmount(amount);
        strength.setUnitOfMeasure(unit);
        var file = directory.resolve("standard-strength.xml");
        archive.save(file.toFile());

        var record = parseArchiveMedication(file);
        var medication = new CdsClinicalNormalizationService(new CdsFieldParser()).medication(record);
        assertThat(medication.medicationComponents()).isEqualTo(matches ? ingredients : null);
        if (!matches) {
            assertThat(medication.sourceRequiresReconciliation()).isTrue();
            assertThat(medication.diagnostics()).anyMatch(diagnostic -> "CDS_RX_COMPONENTS_REQUIRE_REVIEW".equals(diagnostic.code()));
        }
    }

    @Test
    void shouldRetainTheRecordedDoseAndUnit_whenBothFitTheArchive() throws Exception {
        Drug source = new Drug();
        source.setId(96);
        source.setBrandName("Synthetic liquid");
        source.setCdsDoseText("1.5");
        source.setUnit("mL");

        var medication = exportMedication(source);

        assertThat(medication.getDosage()).isEqualTo("1.5");
        assertThat(medication.getDosageUnitOfMeasure()).isEqualTo("mL");
    }

    @ParameterizedTest
    @ValueSource(strings = {"[invalid", "old\ncomponent\u0007"})
    void shouldRequestReview_whenTheStoredIngredientListIsUnreadable(String rawIngredients, @TempDir Path directory) throws Exception {
        Drug source = new Drug();
        source.setId(96);
        source.setBrandName("Synthetic combination");
        source.setDosage("5 mg");
        source.setMedicationComponents(rawIngredients);

        var exported = exportMedication(source);
        assertThat(exported.getResidualInfo().getDataElementArray()).anySatisfy(field -> {
            assertThat(field.getName()).isEqualTo(CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN);
            assertThat(field.getContent()).contains("\"requiresReconciliation\":true").doesNotContain("medication_components");
        });
        assertThat(exported.getResidualInfo().getDataElementArray()).anySatisfy(field -> {
            assertThat(field.getName()).isEqualTo("Recorded medication ingredients");
            String recovered = "base64Binary".equals(field.getDataType())
                    ? new String(java.util.Base64.getDecoder().decode(field.getContent()), StandardCharsets.UTF_8)
                    : field.getContent();
            assertThat(recovered).isEqualTo(rawIngredients);
        });
        var file = Files.write(directory.resolve("unreadable-ingredients.xml"), streamedArchive().get(patientXml(101, "FAKE-Ann")));
        var medication = new CdsClinicalNormalizationService(new CdsFieldParser()).medication(parseArchiveMedication(file));
        assertThat(medication.sourceRequiresReconciliation()).isTrue();
        assertThat(source.getMedicationComponents()).isEqualTo(rawIngredients);
    }

    @Test
    void shouldKeepNotesAndRequestReview_whenTheFullDrugNameExceedsTheRemainingNoteSpace() throws Exception {
        String name = "b".repeat(121);
        String note = "n".repeat(32768);
        Drug source = new Drug();
        source.setId(97);
        source.setBrandName(name);
        source.setComment(note);

        var medication = exportMedication(source);

        assertThat(medication.getNotes()).isEqualTo(CdsNativeExtensionContract.MEDICATION_LONG_NAME_LABEL + name);
        assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(field -> {
            assertThat(field.getName()).isEqualTo("Recorded notes");
            assertThat(field.getContent()).isEqualTo(note);
        }).anySatisfy(field -> {
            assertThat(field.getName()).isEqualTo(CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN);
            assertThat(field.getContent()).contains("\"requiresReconciliation\":true");
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRestoreOrderedIngredients_whenReimportingANativeCombinationArchive(boolean longNames, @TempDir Path directory) throws Exception {
        Drug original = new Drug();
        original.setId(96);
        original.setBrandName("Synthetic combination");
        original.setDosage("5 mg");
        String components = "[{\"name\":\"Ingredient A\",\"strength\":\"5\",\"unit\":\"mg\"},"
                + "{\"name\":\"Ingredient B\",\"strength\":\"10\",\"unit\":\"mg\"}]";
        if (longNames) components = components.replace("Ingredient B", "B".repeat(72000));
        original.setMedicationComponents(components);
        exportMedication(original);
        var file = Files.write(directory.resolve("ordered-ingredients.xml"), streamedArchive().get(patientXml(101, "FAKE-Ann")));
        Drug imported = importMedication(parseArchiveMedication(file));
        assertThat(imported.getMedicationComponents()).isEqualTo(components);
        assertThat(imported.getDosage()).isEqualTo("5 mg");
    }

    @ParameterizedTest
    @ValueSource(strings = {"brand", "brandDin", "custom", "longCustom", "oldBrand", "oldUtf16Brand",
            "unmarkedOldBrand", "missingOriginal", "staleName", "staleFrequency"})
    void shouldBindFullMedicationIdentityAndSeparatePharmacyNotes_whenAnArchiveIsReadAgain(
            String scenario, @TempDir Path directory) throws Exception {
        Drug original = new Drug();
        original.setId(97);
        String name = switch (scenario) {
            case "custom" -> "Compound 5 mg/mL";
            case "longCustom" -> "x".repeat(121);
            case "oldUtf16Brand" -> "A𐐀" + "b".repeat(124);
            default -> "β".repeat(119) + "😀 XR";
        };
        if (scenario.equals("custom") || scenario.equals("longCustom")) original.setCustomName(name);
        else original.setBrandName(name);
        if ("brandDin".equals(scenario)) original.setRegionalIdentifier("12345678");
        original.setSpecialInstruction("Max 20 mg daily");
        original.setDosage("5 mg/mL");
        original.setFreqCode("BID");
        original.setPrn(true);
        var med = exportMedication(original);
        if ("custom".equals(scenario)) assertThat(med.getDrugDescription()).isEqualTo(name);
        String xml = new String(streamedArchive().get(patientXml(101, "FAKE-Ann")), StandardCharsets.UTF_8);
        var doc = LegacyXmlBeans.parse(OmdCdsDocument.class, OmdCdsDocument.type, xml);
        med = doc.getOmdCds().getPatientRecord().getMedicationsAndTreatmentsArray(0);
        if ("oldBrand".equals(scenario) || "oldUtf16Brand".equals(scenario) || "unmarkedOldBrand".equals(scenario)) {
            String old = name.substring(0,100) + "... (see residual)";
            med.setDrugName(old);
            if (med.isSetNotes()) med.unsetNotes();
            for (var field : med.getResidualInfo().getDataElementArray()) {
                if (CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN.equals(field.getName()))
                    field.setContent(new CdsNativeExtensionContract.ArchiveRegimen(old, null, null, null, null, "Max 20 mg daily").encode());
            }
            if ("unmarkedOldBrand".equals(scenario)) {
                var residual = med.getResidualInfo();
                for (int i = residual.sizeOfDataElementArray() - 1; i >= 0; i--) {
                    if (CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN.equals(residual.getDataElementArray(i).getName()))
                        residual.removeDataElement(i);
                }
            }
        } else if ("missingOriginal".equals(scenario)) {
            var residual = med.getResidualInfo();
            for (int i = residual.sizeOfDataElementArray() - 1; i >= 0; i--) {
                if ("DrugName".equals(residual.getDataElementArray(i).getName())) residual.removeDataElement(i);
            }
        } else if ("staleName".equals(scenario)) med.setDrugName("Another product");
        else if ("staleFrequency".equals(scenario)) med.setFrequency("TID");
        var file = directory.resolve("returned.xml");
        doc.save(file.toFile());
        var record = parseArchiveMedication(file);
        var normalizer = new CdsClinicalNormalizationService(new CdsFieldParser());
        if (scenario.equals("missingOriginal")) {
            assertThatThrownBy(() -> normalizer.medication(record)).isInstanceOfSatisfying(CdsClinicalException.class,
                    e -> assertThat(e.field()).isEqualTo("ResidualInfo"));
        } else if (scenario.equals("staleName") || scenario.equals("longCustom") || scenario.equals("unmarkedOldBrand")
                || scenario.equals("staleFrequency")) {
            assertThatThrownBy(() -> normalizer.medication(record)).isInstanceOfSatisfying(CdsClinicalException.class,
                    e -> assertThat(e.field()).isEqualTo("staleFrequency".equals(scenario) ? "Frequency" : "DrugName"));
        } else {
            var result = normalizer.medication(record);
            assertThat(result.name()).isEqualTo(name);
            Drug saved = importMedication(record);
            if ("custom".equals(scenario)) assertThat(saved.getCustomName()).isEqualTo(name);
            else assertThat(saved.getBrandName()).isEqualTo(name);
            assertThat(result.pharmacyInstructions()).isEqualTo("Max 20 mg daily");
            assertThat(result.diagnostics()).noneMatch(d -> "CDS_RX_DESCRIPTION_NAMES_OTHER_STRENGTHS".equals(d.code()));
        }
    }

    @Test
    void shouldCarryTheOriginalBrand_whenTheMedicationOtherwiseHasNoRegimenFacts() {
        String name = "b".repeat(120) + " XR";
        var prescription = mock(RxPrescriptionData.Prescription.class);
        when(prescription.getBrandName()).thenReturn(name);
        var medication = LegacyXmlBeans.newInstance(cds.MedicationsAndTreatmentsDocument.class,
                cds.MedicationsAndTreatmentsDocument.type).addNewMedicationsAndTreatments();
        Cds4MedicationExportSupport.writeName(medication, name);
        Cds4MedicationExportSupport.writeArchiveRegimen(medication, prescription);
        assertThat(medication.getDrugName()).isEqualTo(CdsNativeExtensionContract.MEDICATION_LONG_NAME);
        assertThat(medication.getNotes()).isEqualTo("Drug name: " + name);
        assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(field -> {
            assertThat(field.getName()).isEqualTo(CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN);
            assertThat(field.getContent()).contains("\"nameField\":\"BN\"");
        });
    }

    @Test
    void shouldCarryTheUnprintableScheduleAndFlag_whenAnAsNeededMedicationNeedsReview() throws Exception {
        Drug drug = new Drug();
        drug.setId(93);
        drug.setBrandName("Schedule test");
        drug.setFreqCode("BID\u0007night");
        drug.setPrn(true);
        drug.setCdsProjectionIncomplete(true);
        var printed = exportMedication(drug);
        assertThat(printed.isSetFrequency()).isFalse();
        assertThat(printed.getResidualInfo().getDataElementArray()).anySatisfy(field -> {
            assertThat(field.getName()).isEqualTo("Recorded frequency");
            assertThat(new String(java.util.Base64.getDecoder().decode(field.getContent()), StandardCharsets.UTF_8))
                    .isEqualTo("BID\u0007night");
        }).anySatisfy(field -> {
            assertThat(field.getName()).isEqualTo("Recorded as-needed flag");
            assertThat(field.getContent()).isEqualTo("true");
        });
    }

    @Test
    void shouldKeepACompleteHistoricalCustomDescription_whenItExceedsTheArchiveField() {
        String name = "🧪".repeat(2000) + " old wording";
        var medication = LegacyXmlBeans.newInstance(cds.MedicationsAndTreatmentsDocument.class,
                cds.MedicationsAndTreatmentsDocument.type).addNewMedicationsAndTreatments();
        Cds4MedicationExportSupport.writeCustomDescription(medication, name);
        assertThat(medication.getDrugDescription()).isEqualTo("🧪".repeat(2000));
        assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(field -> {
            assertThat(field.getName()).isEqualTo("Drug Description");
            assertThat(field.getContent()).isEqualTo(name);
        });
    }

    private static Drug importMedication(CdsRecordDto record) throws Exception {
        var target = mock(DrugDao.class);
        org.mockito.Mockito.doAnswer(call -> { ((Drug) call.getArgument(0)).setId(107); return null; }).when(target).persist(org.mockito.ArgumentMatchers.any());
        var normalization = new CdsClinicalNormalizationService(
                new CdsFieldParser());
        var persister = new io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsMedicationPersister(target,
                mock(io.github.carlos_emr.carlos.commn.dao.PartialDateDao.class), normalization);
        boolean wasActive = org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive();
        org.springframework.transaction.support.TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThat(persister.write(101, "999998", record)).containsEntry("drugs", "107");
        } finally {
            org.springframework.transaction.support.TransactionSynchronizationManager.setActualTransactionActive(wasActive);
        }
        var saved = org.mockito.ArgumentCaptor.forClass(Drug.class);
        org.mockito.Mockito.verify(target).persist(saved.capture());
        return saved.getValue();
    }

    private MedicationsAndTreatments exportMedication(Drug drug) throws Exception {
        int patientId = 101;
        chart(patientId, "FAKE-Ann");
        DrugDao drugs = createAndRegisterMock(DrugDao.class);
        when(drugs.findByDemographicIdOrderByPositionForExport(patientId, null)).thenReturn(List.of(drug));
        registerMock(DrugReasonDao.class, mock(DrugReasonDao.class));
        when(request.getParameter("exReportsReceived")).thenReturn(null);
        when(request.getParameter("exMedicationsAndTreatments")).thenReturn("on");
        assertThat(action.execute(request, response, Forms.of(DemographicExportForm.class, form), PageRequests.messages())).isEqualTo(PageSupport.NONE);

        Map<String, byte[]> archive = streamedArchive();
        String patientFile = patientXml(patientId, "FAKE-Ann");
        assertThat(archive).containsKey(patientFile);
        OmdCdsDocument document = LegacyXmlBeans.parse(OmdCdsDocument.class, OmdCdsDocument.type,
                new String(archive.get(patientFile), StandardCharsets.UTF_8));
        var medications = document.getOmdCds().getPatientRecord().getMedicationsAndTreatmentsArray();
        assertThat(medications).hasSize(1);
        return medications[0];
    }

    @Test
    void shouldKeepInvalidXmlDoseAndUnitInTypedResidualsAndAvoidNullOrSplitCharactersInCustomNotes() {
        var rx = mock(RxPrescriptionData.Prescription.class);
        when(rx.getCdsDoseText()).thenReturn("1\u0007daily");
        when(rx.getUnit()).thenReturn("m\u001fL");
        var medication = LegacyXmlBeans.newInstance(cds.MedicationsAndTreatmentsDocument.class,
                cds.MedicationsAndTreatmentsDocument.type).addNewMedicationsAndTreatments();
        Cds4MedicationExportSupport.writeMedicationDose(medication, rx);
        assertThat(medication.isSetDosage()).isFalse();
        assertThat(medication.isSetDosageUnitOfMeasure()).isFalse();
        assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(entry -> {
            assertThat(entry.getName()).isEqualTo("Recorded administered dose");
            assertThat(entry.getDataType()).isEqualTo("base64Binary");
            assertThat(new String(java.util.Base64.getDecoder().decode(entry.getContent()), StandardCharsets.UTF_8))
                    .isEqualTo("1\u0007daily");
        });
        assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(entry -> {
            assertThat(entry.getName()).isEqualTo("Recorded dose unit");
            assertThat(entry.getDataType()).isEqualTo("base64Binary");
            assertThat(new String(java.util.Base64.getDecoder().decode(entry.getContent()), StandardCharsets.UTF_8))
                    .isEqualTo("m\u001fL");
        });
        Cds4MedicationExportSupport.writeCustomDescription(medication, "Custom note");
        assertThat(medication.getDrugDescription()).isEqualTo("Custom note");
        String note = "x".repeat(1997) + "😀" + "z\u0007";
        Cds4MedicationExportSupport.writeCustomDescription(medication, "A");
        Cds4MedicationExportSupport.writePharmacyInstruction(medication, note);
        assertThat(medication.getDrugDescription()).isEqualTo("A");
        assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(entry -> {
            assertThat(entry.getName()).isEqualTo("Pharmacy instructions");
            assertThat(new String(java.util.Base64.getDecoder().decode(entry.getContent()), StandardCharsets.UTF_8))
                    .isEqualTo(note);
        });
    }

    @Test
    void shouldKeepUnconfirmedMinimumsUnstructuredAndPreserveOutOfRangeDurationsAndControls() throws Exception {
        Drug drug = new Drug();
        drug.setId(32);
        drug.setBrandName("FAKE Example");
        drug.setUnit("tablet");
        drug.setTakeMin(2f);
        drug.setTakeMax(0f);
        drug.setDuration("0");
        drug.setDurUnit("M");
        drug.setDosage("  5  mg  ");
        drug.setSpecialInstruction("Before\u0001after");
        var med = exportMedication(drug);
        String longUnit = "recorded administration unit ".repeat(3).trim();
        var partial = new io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription(0, "999998", 101);
        partial.setDrugForm(longUnit);
        partial.setUnit(longUnit);
        partial.setTakeMin(2);
        partial.setTakeMax(0);
        var overLimit = io.github.carlos_emr.carlos.utility.LegacyXmlBeans.newInstance(
                cds.MedicationsAndTreatmentsDocument.class, cds.MedicationsAndTreatmentsDocument.type).addNewMedicationsAndTreatments();
        Cds4MedicationExportSupport.writeMedicationDose(overLimit, partial);
        assertThat(overLimit.isSetDosageUnitOfMeasure()).isFalse();
        assertThat(overLimit.getResidualInfo().getDataElementArray()).anySatisfy(element -> {
            assertThat(element.getName()).isEqualTo("Recorded minimum dose only");
            assertThat(element.getContent()).isEqualTo("2 " + longUnit);
        });
        assertThat(med.isSetDosage()).isFalse();
        assertThat(med.isSetDuration()).isFalse();
        assertThat(med.getStrength().getAmount()).isEqualTo("5");
        assertThat(med.getStrength().getUnitOfMeasure()).isEqualTo("mg");
        assertThat(med.getResidualInfo().getDataElementArray()).anySatisfy(e -> {
            assertThat(e.getName()).isEqualTo("Recorded minimum dose only");
            assertThat(e.getContent()).isEqualTo("2 tablet");
        }).anySatisfy(e -> {
            assertThat(e.getName()).isEqualTo("Pharmacy instructions");
            assertThat(e.getDataType()).isEqualTo("base64Binary");
            assertThat(new String(java.util.Base64.getDecoder().decode(e.getContent()), StandardCharsets.UTF_8)).isEqualTo("Before\u0001after");
        });
    }

    @Test
    void shouldPreserveUnrecognizedTreatmentAndOverlongStrength_whenWritingThePatientArchive() throws Exception {
        var drug = new Drug();
        drug.setId(92);
        drug.setBrandName("Synthetic archive medication");
        String strength = "x".repeat(32769);
        drug.setDosage(strength);
        drug.setETreatmentType("Local treatment");
        var medication = exportMedication(drug);
        assertThat(medication.isSetTreatmentType()).isFalse();
        assertThat(medication.isSetStrength()).isFalse();
        assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(element -> {
            assertThat(element.getName()).isEqualTo("Recorded treatment type");
            assertThat(element.getContent()).isEqualTo("Local treatment");
        }).anySatisfy(element -> {
            assertThat(element.getName()).isEqualTo("Recorded product strength");
            assertThat(element.getContent()).isEqualTo(strength);
        }).anySatisfy(element -> {
            assertThat(element.getName()).isEqualTo(CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN);
            assertThat(element.getContent()).contains("\"requiresReconciliation\":true").doesNotContain("recordedStrength");
        });
    }

    @Test
    void shouldRetainTheCompleteCustomName_whenTheStandardArchiveNameReachesItsCharacterLimit() {
        var medication = LegacyXmlBeans.newInstance(cds.MedicationsAndTreatmentsDocument.class,
                cds.MedicationsAndTreatmentsDocument.type).addNewMedicationsAndTreatments();
        String name = "x".repeat(119) + "😀" + "z";
        Cds4MedicationExportSupport.writeCustomDescription(medication, name);
        assertThat(medication.getDrugName()).isEqualTo("x".repeat(119) + "😀");
        assertThat(medication.getDrugDescription()).isEqualTo(name);
        assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(element -> {
            assertThat(element.getName()).isEqualTo("DrugName");
            assertThat(element.getContent()).isEqualTo(name);
        });
    }

    @ParameterizedTest
    @CsvSource({",,,false", ",Take nightly,,true", ",,Keep cool,true", "bottle,,,true", "tablet,,,true"})
    void shouldCarryOnlyTheAvailableRegimenFacts_whenAnArchivedDrugHasNoQuantity(
            String storedUnit, String directions, String pharmacyNote, boolean hasRegimen) {
        var prescription = mock(io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription.class);
        when(prescription.getUnit()).thenReturn("tablet");
        when(prescription.getRecordedUnitName()).thenReturn(storedUnit);
        when(prescription.getCdsCurrentness()).thenReturn("CURRENT");
        when(prescription.getSpecial()).thenReturn(directions);
        when(prescription.getSpecialInstruction()).thenReturn(pharmacyNote);
        var medication = LegacyXmlBeans.newInstance(cds.MedicationsAndTreatmentsDocument.class,
                cds.MedicationsAndTreatmentsDocument.type).addNewMedicationsAndTreatments();
        medication.setDrugName("Synthetic example");

        Cds4MedicationExportSupport.writeArchiveRegimen(medication, prescription);

        if (hasRegimen) {
            assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(element ->
                    assertThat(element.getName()).isEqualTo(CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN));
            var carrier = java.util.Arrays.stream(medication.getResidualInfo().getDataElementArray())
                    .filter(element -> CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN.equals(element.getName()))
                    .findFirst().orElseThrow();
            assertThat(carrier.getContent()).contains(storedUnit == null ? "\"dispenseUnit\":null" : "\"dispenseUnit\":\"" + storedUnit + "\"");
        } else {
            assertThat(medication.isSetResidualInfo()).isFalse();
        }
    }

    @ParameterizedTest
    @CsvSource({"2,1", "0,0", "-2,-3"})
    void shouldLeaveStructuredDosageAbsent_whenHistoricalBoundsAreReversedOrNonpositive(float minimum, float maximum) {
        var prescription = new io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription(0, "999998", 101);
        prescription.setUnit("mL");
        prescription.setTakeMin(minimum);
        prescription.setTakeMax(maximum);
        var medication = LegacyXmlBeans.newInstance(cds.MedicationsAndTreatmentsDocument.class,
                cds.MedicationsAndTreatmentsDocument.type).addNewMedicationsAndTreatments();

        Cds4MedicationExportSupport.writeMedicationDose(medication, prescription);

        assertThat(medication.isSetDosage()).isFalse();
    }

    @Test
    void shouldKeepXmlWellFormedAndPreserveOriginalText_whenDirectionsAndQuantityContainControlCharacters() throws Exception {
        var drug = new Drug();
        drug.setId(93);
        drug.setBrandName("Synthetic control character test");
        drug.setSpecial("Take\u0001daily");
        drug.setQuantity("10\u000ctablets");
        drug.setRepeat(null);

        var medication = exportMedication(drug);

        assertThat(medication.isSetPrescriptionInstructions()).isFalse();
        assertThat(medication.isSetQuantity()).isFalse();
        assertThat(medication.isSetNumberOfRefills()).isFalse();
        var expected = Map.of("Recorded prescription directions", drug.getSpecial(),
                "Recorded dispense quantity", drug.getQuantity());
        for (var entry : expected.entrySet()) {
            assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(element -> {
                assertThat(element.getName()).isEqualTo(entry.getKey());
                assertThat(element.getDataType()).isEqualTo("base64Binary");
                assertThat(new String(java.util.Base64.getDecoder().decode(element.getContent()), StandardCharsets.UTF_8))
                        .isEqualTo(entry.getValue());
            });
        }
    }

    @ParameterizedTest
    @CsvSource({"2147483647,64424509410","oversize,"})
    void shouldExportExactDaysOrPreserveTheFullCourseBeyondTheSchemaLimit(String input, String expected) throws Exception {
        Drug drug = new Drug();
        drug.setId(32);
        drug.setBrandName("FAKE Example");
        drug.setDuration(expected == null ? "9".repeat(1024) : input);
        drug.setDurUnit("M");
        var course = exportMedication(drug);
        assertThat(course.getDuration()).isEqualTo(expected);
        if (expected == null) {
            assertThat(course.getResidualInfo().getDataElementArray()).anySatisfy(e -> {
                assertThat(e.getName()).isEqualTo("Recorded duration");
                assertThat(e.getContent()).isEqualTo(drug.getDuration() + " M");
            });
        }
    }

}

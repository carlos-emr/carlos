/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.apache.struts2.ActionSupport;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import cds.MedicationsAndTreatmentsDocument.MedicationsAndTreatments;
import cds.OmdCdsDocument;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.DrugReasonDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.utility.LegacyXmlBeans;

/** Exercises the dosage written by the legacy CDS 4.2 medication export loop. */
@Tag("unit")
@Tag("demographic")
class DemographicExportAction42ActionDosageXmlUnitTest extends DemographicExportExecuteUnitTestBase {

    @ParameterizedTest
    @CsvSource({
            "1/2,bottle,,1/2 bottle", "1/2 bottle,bottle,,1/2 bottle", ",bottle,,",
            "10,tablet,,10 tablet", "10,tablet,CURRENT,10", "1/2,bottle,CURRENT,1/2 bottle"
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
        assertThat(medication.getPrescriptionInstructions()).isEqualTo(drug.getSpecial());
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
            "250 / 5 mL,,,as needed,D,,Refrigerate"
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
        assertThat(medication.getPrescriptionStatus()).isEqualTo("active");
        assertThat(medication.getDuration()).isEqualTo(expectedDays);
        assertThat(medication.isSetPrescriptionInstructions()).isFalse();
        assertThat(medication.isSetResidualInfo()).isEqualTo(pharmacyNote != null);
        if (pharmacyNote != null) {
            assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(note -> {
                assertThat(note.getName()).isEqualTo("Pharmacy instructions");
                assertThat(note.getContent()).isEqualTo(pharmacyNote);
            });
        }
    }

    private MedicationsAndTreatments exportMedication(Drug drug) throws Exception {
        int patientId = 101;
        chart(patientId, "FAKE-Ann");
        DrugDao drugs = createAndRegisterMock(DrugDao.class);
        when(drugs.findByDemographicIdOrderByPositionForExport(patientId, null)).thenReturn(List.of(drug));
        registerMock(DrugReasonDao.class, mock(DrugReasonDao.class));
        when(request.getParameter("exReportsReceived")).thenReturn(null);
        when(request.getParameter("exMedicationsAndTreatments")).thenReturn("on");
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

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

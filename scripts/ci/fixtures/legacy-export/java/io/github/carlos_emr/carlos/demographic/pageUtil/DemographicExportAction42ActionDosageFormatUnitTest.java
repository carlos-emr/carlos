/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportedDispenseUnitResolver;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The legacy CDS 4 export wrote {@code Dosage} with {@code Float.toString}, so a dose of 1 left as
 * "1.0" and 500 as "500.0". ISMP Canada's <i>Do Not Use</i> list bans trailing zeros ("1.0 mg" read
 * as 10 mg) and missing leading zeros (".5 mg" read as 5 mg) (#6185).
 */
@Tag("unit")
@DisplayName("Legacy CDS export dose text")
class DemographicExportAction42ActionDosageFormatUnitTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
        "1.0, 1",
        "2.0, 2",
        "500.0, 500",
        "0.5, 0.5",
        "0.25, 0.25",
        "1.5, 1.5",
        "0.1, 0.1",
        "10000000.0, 10000000",
        "0.0, 0"
    })
    @DisplayName("should write a dose with no trailing zero, no exponent and a leading zero")
    void shouldWritePlainDecimal_forDose(float dose, String expected) {
        assertThat(DemographicExportAction42Action.plainDosage(dose)).isEqualTo(expected);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(CdsImportedDispenseUnitResolver.State.class)
    void shouldExportOnlyConfirmedUnits_whileRetainingUnverifiedOriginalsInTheArchive(CdsImportedDispenseUnitResolver.State state) throws Exception {
        var drug=new io.github.carlos_emr.carlos.commn.model.Drug();
        drug.setId(16); drug.setDemographicId(7); drug.setCdsCurrentness("CURRENT");
        drug.setQuantity("1"); drug.setUnit("puff"); drug.setUnitName("puff"); drug.setSpecial("Take as directed");
        var resolution=org.mockito.Mockito.mock(CdsImportedDispenseUnitResolver.class);
        org.mockito.Mockito.when(resolution.state(drug)).thenReturn(state);
        var rx=new io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData().toPrescription(drug,7,resolution);
        var doc=io.github.carlos_emr.carlos.utility.LegacyXmlBeans.newInstance(cds.MedicationsAndTreatmentsDocument.class,cds.MedicationsAndTreatmentsDocument.type);
        var exported=doc.addNewMedicationsAndTreatments();
        exported.setDrugName("Test inhaler");
        Cds4MedicationExportSupport.writeQuantity(exported,rx,"");
        Cds4MedicationExportSupport.writeArchiveRegimen(exported,rx);
        assertThat(exported.getQuantity()).isEqualTo(state==CdsImportedDispenseUnitResolver.State.CONFIRMED ? "1 puff" : "1");
        var carrier=new com.fasterxml.jackson.databind.ObjectMapper().readTree(exported.getResidualInfo().getDataElementArray(0).getContent());
        var fields=carrier.path("fields");
        assertThat(fields.path("dispenseUnit").asText(null)).isEqualTo(state==CdsImportedDispenseUnitResolver.State.CONFIRMED ? "puff" : null);
        assertThat(fields.path("unconfirmedDispenseUnit").asText(null)).isEqualTo(state==CdsImportedDispenseUnitResolver.State.UNCONFIRMED ? "puff" : null);
        assertThat(carrier.path("requiresReconciliation").asBoolean()).isEqualTo(state==CdsImportedDispenseUnitResolver.State.UNCONFIRMED);
    }

    @Test
    @DisplayName("should never produce the do-not-use forms")
    void shouldAvoidDoNotUseForms_forCommonDoses() {
        for (float dose : new float[] {0.5f, 1f, 2f, 2.5f, 5f, 10f, 12.5f, 250f, 1000f}) {
            String text = DemographicExportAction42Action.plainDosage(dose);
            assertThat(text).doesNotEndWith(".0").doesNotStartWith(".").doesNotContain("E");
        }
    }

    @Test
    @DisplayName("should treat a missing dose as zero")
    void shouldReturnZero_forNullDose() {
        assertThat(DemographicExportAction42Action.plainDosage(null)).isEqualTo("0");
    }

    @Test
    void shouldWriteDoseAndUnitsToTheLegacyCdsMedicationRecord() throws Exception {
        var prescription = new io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription(0, "1", 7);
        prescription.setUnit("tablet");
        prescription.setDrugForm("Tablet");
        prescription.setDosage("250 mg");
        prescription.setTakeMin(.5f);
        prescription.setTakeMax(.5f);
        var record = io.github.carlos_emr.carlos.utility.LegacyXmlBeans.newInstance(
                cds.MedicationsAndTreatmentsDocument.class, cds.MedicationsAndTreatmentsDocument.type);
        Cds4MedicationExportSupport.writeMedicationDose(record.addNewMedicationsAndTreatments(), prescription);
        var factory = javax.xml.parsers.DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        var xml = factory.newDocumentBuilder().parse(new org.xml.sax.InputSource(new java.io.StringReader(record.xmlText())));
        assertThat(xml.getElementsByTagNameNS("*", "Dosage").item(0).getTextContent()).isEqualTo("0.5");
        assertThat(xml.getElementsByTagNameNS("*", "DosageUnitOfMeasure").item(0).getTextContent()).isEqualTo("tablet");
    }

    @ParameterizedTest
    @CsvSource({"2,0,minimum,2", "0.5,0,minimum,0.5", "0,2,maximum,2", "0,0.5,maximum,0.5",
            "2,-1,minimum,2", "-1,2,maximum,2"})
    void shouldPreserveTheRecordedBoundAsResidual_untilBothBoundsConfirmTheDose(
            float minimum, float maximum, String recorded, String expected) throws Exception {
        var prescription = new io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription(0, "1", 7);
        prescription.setUnit("tablet");
        prescription.setDosage("250 mg");
        prescription.setTakeMin(minimum);
        prescription.setTakeMax(maximum);
        var record = io.github.carlos_emr.carlos.utility.LegacyXmlBeans.newInstance(
                cds.MedicationsAndTreatmentsDocument.class, cds.MedicationsAndTreatmentsDocument.type);
        var medication = record.addNewMedicationsAndTreatments();
        String summary = Cds4MedicationExportSupport.writeMedicationDose(medication, prescription, "Existing summary");
        assertThat(medication.isSetDosage()).isFalse();
        assertThat(medication.isSetDosageUnitOfMeasure()).isFalse();
        assertThat(summary).isEqualTo("Existing summary");
        assertThat(medication.getResidualInfo().getDataElementArray()).singleElement().satisfies(element -> {
            assertThat(element.getName()).isEqualTo("Recorded " + recorded + " dose only");
            assertThat(element.getContent()).isEqualTo(expected + " tablet");
        });

        float confirmedDose = Math.max(minimum, maximum);
        prescription.setTakeMin(confirmedDose);
        prescription.setTakeMax(confirmedDose);
        var confirmed = record.addNewMedicationsAndTreatments();
        String confirmedSummary = Cds4MedicationExportSupport.writeMedicationDose(confirmed, prescription, "");
        assertThat(confirmed.getDosage()).isEqualTo(expected);
        assertThat(confirmed.getDosageUnitOfMeasure()).isEqualTo("tablet");
        assertThat(confirmed.isSetResidualInfo()).isFalse();
        assertThat(confirmedSummary).contains(expected + " tablet");
    }

    @Test
    void shouldLeaveDoseUnavailable_whenTheOnlyBoundIsFractionalOrTheUnitCouldBeProductStrength() throws Exception {
        var prescription = new io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription(0, "1", 7);
        prescription.setUnit("tablet");
        prescription.setDosage("250 mg");
        prescription.setTakeMin(.5f);
        var record = io.github.carlos_emr.carlos.utility.LegacyXmlBeans.newInstance(
                cds.MedicationsAndTreatmentsDocument.class, cds.MedicationsAndTreatmentsDocument.type);
        var medication = record.addNewMedicationsAndTreatments();
        assertThat(Cds4MedicationExportSupport.writeMedicationDose(medication, prescription, "keep")).isEqualTo("keep");
        assertThat(medication.isSetDosage()).isFalse();

        prescription.setTakeMin(0);
        prescription.setTakeMax(2);
        Cds4MedicationExportSupport.writeMedicationDose(medication, prescription);
        assertThat(medication.isSetDosage()).isFalse();

        prescription.setTakeMin(2);
        prescription.setTakeMax(1);
        Cds4MedicationExportSupport.writeMedicationDose(medication, prescription);
        assertThat(medication.isSetDosage()).isFalse();

        assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(entry -> {
            assertThat(entry.getName()).isEqualTo("Recorded dose range");
            assertThat(entry.getContent()).isEqualTo("2-1 tablet");
        });

        prescription.setUnit(null);
        prescription.setTakeMin(2);
        prescription.setTakeMax(2);
        Cds4MedicationExportSupport.writeMedicationDose(medication, prescription);
        assertThat(medication.isSetDosage()).isFalse();
        assertThat(medication.getResidualInfo().getDataElementArray()).anySatisfy(entry -> {
            assertThat(entry.getName()).isEqualTo("Recorded dose");
            assertThat(entry.getContent()).isEqualTo("2");
        });

        prescription.setTakeMin(Float.NaN);
        prescription.setTakeMax(1);
        Cds4MedicationExportSupport.writeMedicationDose(medication, prescription);
        assertThat(medication.isSetDosage()).isFalse();

        prescription.setTakeMin(1);
        prescription.setTakeMax(Float.POSITIVE_INFINITY);
        Cds4MedicationExportSupport.writeMedicationDose(medication, prescription);
        assertThat(medication.isSetDosage()).isFalse();

        prescription.setUnit("mg");
        prescription.setTakeMin(1);
        prescription.setTakeMax(1);
        Cds4MedicationExportSupport.writeMedicationDose(medication, prescription);
        assertThat(medication.isSetDosage()).isFalse();
        assertThat(medication.isSetDosageUnitOfMeasure()).isFalse();

        // Range min-max, and an explicit cdsDoseText with an over-50-char unit omits the unit from DosageUnitOfMeasure
        prescription.setUnit("tablet");
        prescription.setTakeMin(1);
        prescription.setTakeMax(2);
        Cds4MedicationExportSupport.writeMedicationDose(medication, prescription);
        assertThat(medication.getDosage()).isEqualTo("1-2");
        assertThat(medication.getDosageUnitOfMeasure()).isEqualTo("tablet");

        var explicitMed = record.addNewMedicationsAndTreatments();
        var overlongUnitRx = new io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription(0, "1", 7);
        overlongUnitRx.setCdsDoseText("1-2");
        overlongUnitRx.setUnit("u".repeat(51));
        Cds4MedicationExportSupport.writeMedicationDose(explicitMed, overlongUnitRx);
        assertThat(explicitMed.isSetDosage()).isFalse();
        assertThat(explicitMed.getResidualInfo().getDataElementArray()).anySatisfy(entry -> {
            assertThat(entry.getName()).isEqualTo("Recorded administered dose");
            assertThat(entry.getContent()).isEqualTo("1-2");
        });
        assertThat(explicitMed.isSetDosageUnitOfMeasure()).isFalse();

        assertThat(Cds4MedicationExportSupport.plainDosage(null)).isEqualTo("0");
        assertThat(Cds4MedicationExportSupport.plainDosage(Float.NaN)).isEqualTo("NaN");
    }

    @Test
    void shouldReuseExistingResidualInfoAndOmitNullQuantity_inCds4MedicationExport() throws Exception {
        var record = io.github.carlos_emr.carlos.utility.LegacyXmlBeans.newInstance(
                cds.MedicationsAndTreatmentsDocument.class, cds.MedicationsAndTreatmentsDocument.type);
        var medication = record.addNewMedicationsAndTreatments();
        // Existing ResidualInfo (e.g. from long BrandName > 120 chars) must be reused, never duplicated.
        var existing = medication.addNewResidualInfo().addNewDataElement();
        existing.setName("DrugName");
        existing.setDataType("string");
        existing.setContent("A".repeat(130));
        medication.setPrescriptionInstructions("Different pharmacy instruction");
        Cds4MedicationExportSupport.writeRecordedDirectionsFallback(medication, "Take as directed");
        assertThat(medication.getResidualInfo().getDataElementArray()).hasSize(2);
        assertThat(medication.getResidualInfo().getDataElementArray(1).getName())
                .isEqualTo("Recorded prescription directions");
        assertThat(medication.getResidualInfo().getDataElementArray(1).getContent())
                .isEqualTo("Take as directed");

        // Fresh medication without PrescriptionInstructions writes short directions into PrescriptionInstructions.
        var fresh = record.addNewMedicationsAndTreatments();
        Cds4MedicationExportSupport.writeRecordedDirectionsFallback(fresh, "Take 1 daily");
        assertThat(fresh.getPrescriptionInstructions()).isEqualTo("Take 1 daily");
        // Calling again with identical recorded text does not add redundant ResidualInfo.
        Cds4MedicationExportSupport.writeRecordedDirectionsFallback(fresh, "Take 1 daily");
        assertThat(fresh.isSetResidualInfo()).isFalse();

        // Over-32768-char directions without PrescriptionInstructions spill into a single ResidualInfo.
        var longMed = record.addNewMedicationsAndTreatments();
        String longDirections = "D".repeat(32_769);
        Cds4MedicationExportSupport.writeRecordedDirectionsFallback(longMed, longDirections);
        assertThat(longMed.isSetPrescriptionInstructions()).isFalse();
        assertThat(longMed.getResidualInfo().getDataElementArray()).hasSize(1);
        // Blank directions are ignored; recorded taper directions are still exported alongside a structured Dosage.
        Cds4MedicationExportSupport.writeRecordedDirectionsFallback(longMed, "");
        assertThat(longMed.getResidualInfo().getDataElementArray()).hasSize(1);

        var taperMed = record.addNewMedicationsAndTreatments();
        taperMed.setDosage("1");
        taperMed.setDosageUnitOfMeasure("tablet");
        String taper = "Take 1 tablet daily for 3 days, then 2 tablets daily";
        Cds4MedicationExportSupport.writeRecordedDirectionsFallback(taperMed, taper);
        assertThat(taperMed.getPrescriptionInstructions()).isEqualTo(taper);
        assertThat(taperMed.isSetResidualInfo()).isFalse();

        // SQL NULL quantity loaded through toPrescription must NOT emit <Quantity>0</Quantity>.
        var nullQtyDrug = new io.github.carlos_emr.carlos.commn.model.Drug();
        nullQtyDrug.setId(99);
        nullQtyDrug.setProviderNo("1");
        nullQtyDrug.setQuantity(null);
        var rxData = new io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData();
        var nullQtyRx = rxData.toPrescription(nullQtyDrug, 7);
        assertThat(Cds4MedicationExportSupport.writeQuantity(fresh, nullQtyRx, "sum")).isEqualTo("sum");
        assertThat(fresh.isSetQuantity()).isFalse();

        nullQtyRx.setQuantity("30");
        assertThat(Cds4MedicationExportSupport.writeQuantity(fresh, nullQtyRx, "")).contains("30");
        assertThat(fresh.getQuantity()).isEqualTo("30");
        nullQtyRx.setUnitName("mL");
        Cds4MedicationExportSupport.writeQuantity(fresh, nullQtyRx, "");
        assertThat(fresh.getQuantity()).isEqualTo("30 mL");
        nullQtyDrug.setQuantity(" NULL ");
        var missing = record.addNewMedicationsAndTreatments();
        Cds4MedicationExportSupport.writeQuantity(missing, rxData.toPrescription(nullQtyDrug, 7), "");
        assertThat(missing.isSetQuantity()).isFalse();
        var longQuantity = record.addNewMedicationsAndTreatments();
        nullQtyRx.setQuantity("1".repeat(1024));
        Cds4MedicationExportSupport.writeQuantity(longQuantity, nullQtyRx, "");
        assertThat(longQuantity.isSetQuantity()).isFalse();
        assertThat(longQuantity.getResidualInfo().getDataElementArray(0).getContent()).isEqualTo("1".repeat(1024) + " mL");
    }
}

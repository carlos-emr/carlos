/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.commn.hl7.v2;

import static org.assertj.core.api.Assertions.assertThat;
import static io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsMedicationReceiptFixture.KEYS;
import static io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsMedicationReceiptFixture.receipt;

import ca.uhn.hl7v2.model.v26.message.OMP_O09;
import ca.uhn.hl7v2.parser.PipeParser;
import io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao;
import io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao.MedicationReceipt;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportDrugReferenceDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDrugReferenceLookupService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportConfigurationService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportedDispenseUnitResolver;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mockito;

@Tag("unit")
class OmpO09MedicationUnitTest {
    private static final OmpO09Builder.Dependencies EMPTY_DEPENDENCIES = new OmpO09Builder.Dependencies(
            patient -> List.of(), () -> null, (patient, targets, rows) -> {}, () -> null);
    @ParameterizedTest
    @CsvSource({
            "CURRENT,10,,,",
            "CURRENT,10,null,,",
            "CURRENT,1/2,,,Quantity as recorded: 1/2",
            "CURRENT,1/2 tablet,,,Quantity as recorded: 1/2 tablet",
            "CURRENT,10,bottle,,Dispensing unit unconfirmed. Review original prescription.",
            ",10,tablet,tablet,",
            ",0,tablet,,",
            ",0.00,tablet,,",
            "CURRENT,10,tablet,,Dispensing unit unconfirmed. Review original prescription."
    })
    void shouldKeepTheTwoRecordedUnitRoles_whenReadingTheWireMessage(
            String currentness, String quantity, String unitName, String expectedUnit, String expectedNote) throws Exception {
        Drug drug = new Drug();
        drug.setCdsCurrentness(currentness);
        drug.setBrandName("Example tablet");
        drug.setCdsDoseText("1");
        drug.setUnit("tablet");
        drug.setQuantity(quantity);
        drug.setUnitName(unitName);
        OMP_O09 message = new OMP_O09();
        message.initQuickstart("OMP", "O09", "P");
        message.getORDER().getORC().getOrderControl().setValue("NW");
        OmpO09Builder.fillRxo(message.getORDER().getRXO(), drug, EMPTY_DEPENDENCIES);

        PipeParser parser = new PipeParser();
        var rxo = ((OMP_O09) parser.parse(parser.encode(message))).getORDER().getRXO();
        assertThat(rxo.getRequestedGiveUnits().getText().getValue()).isEqualTo("tablet");
        assertThat(rxo.getRequestedDispenseAmount().getValue()).isEqualTo("10".equals(quantity) ? "10" : null);
        assertThat(rxo.getRequestedDispenseUnits().getText().getValue()).isEqualTo(expectedUnit);
        assertThat(rxo.getProviderSPharmacyTreatmentInstructions(1).getText().getValue()).isEqualTo("Dose as recorded: 1");
        assertThat(rxo.getProviderSPharmacyTreatmentInstructions(2).getText().getValue()).isEqualTo(expectedNote);
    }

    @ParameterizedTest
    @CsvSource({"1,2,Dose bounds as recorded: 1-2", "2,2,Dose as recorded: 2"})
    void shouldReportRecordedAmountsWithoutAssigningAStructuredDose_whenTheAdministeredUnitIsUnknown(
            float minimum, float maximum, String label) throws Exception {
        Drug drug = new Drug();
        drug.setTakeMin(minimum);
        drug.setTakeMax(maximum);
        var rxo = new OMP_O09().getORDER().getRXO();
        OmpO09Builder.fillRxo(rxo, drug, EMPTY_DEPENDENCIES);
        assertThat(rxo.getRequestedGiveAmountMinimum().getValue()).isNull();
        assertThat(rxo.getRequestedGiveAmountMaximum().getValue()).isNull();
        assertThat(rxo.getProviderSPharmacyTreatmentInstructions(1).getText().getValue())
                .isEqualTo(label + ". Dose unit unconfirmed.");
    }

    @ParameterizedTest
    @CsvSource({"1,-2", "-2,1", "NaN,2", "2,Infinity"})
    void shouldPreserveWrittenDirectionsWithoutInventingADose_whenAHistoricalBoundIsInvalid(
            float minimum, float maximum) throws Exception {
        var drug = new Drug();
        drug.setUnit("tablet");
        drug.setDrugForm("tablet");
        drug.setTakeMin(minimum);
        drug.setTakeMax(maximum);
        drug.setSpecialInstruction("Follow the original instructions");
        var rxo = new OMP_O09().getORDER().getRXO();

        OmpO09Builder.fillRxo(rxo, drug, EMPTY_DEPENDENCIES);

        assertThat(rxo.getRequestedGiveAmountMinimum().getValue()).isNull();
        assertThat(rxo.getRequestedGiveAmountMaximum().getValue()).isNull();
        assertThat(rxo.getProviderSPharmacyTreatmentInstructions(0).getText().getValue())
                .isEqualTo("Follow the original instructions");
        assertThat(rxo.getProviderSPharmacyTreatmentInstructionsReps()).isOne();
    }

    @Test
    void shouldDisentangleDoseAndDispense_whenReadByHl7Receiver() throws Exception {
        Drug drug = new Drug();
        drug.setRegionalIdentifier("01234567");
        drug.setUnit("tab");
        drug.setDrugForm("Tablet");
        drug.setTakeMin(.5f);
        drug.setTakeMax(.5f);
        drug.setQuantity("7.50");
        drug.setUnitName("tablets");
        drug.setDosage("250.0 mg/5 mL + 31.25 mg/5 mL");
        OMP_O09 message = new OMP_O09();
        message.initQuickstart("OMP", "O09", "P");
        OmpO09Builder.fillRxo(message.getORDER().getRXO(), drug, EMPTY_DEPENDENCIES);
        String encoded = new PipeParser().encode(message);
        String[] fields = java.util.Arrays.stream(encoded.split("\r"))
                .filter(segment -> segment.startsWith("RXO|")).findFirst().orElseThrow().split("\\|", -1);
        assertThat(fields[1]).isEmpty();
        assertThat(fields[2]).isEqualTo("0.5");
        assertThat(fields[4]).contains("tab");
        assertThat(fields[11]).isEqualTo("7.5");
        assertThat(fields[12]).contains("tablets");
        assertThat(fields[6]).contains("250.0 mg/5 mL + 31.25 mg/5 mL");
    }

    @ParameterizedTest
    @CsvSource({",known,false", "0,known,false", "-1,known,false", "12345678901,known,false",
            "17,known,true", "17,missing,false", "17,different,false"})
    void shouldEncodeOnlyAPubliclyVerifiedCatalogueDin_whenBuildingThePrescriptionQr(
            String catalogue, String answer, boolean expectsDin) throws Exception {
        var drug = new Drug();
        drug.setCustomName("Written product name");
        drug.setRegionalIdentifier("01234567");
        drug.setGcnSeqNo(catalogue);
        var lookup = Mockito.mock(CdsExportDrugReferenceLookupService.class);
        if (!"missing".equals(answer)) {
            var reference = Mockito.mock(CdsExportDrugReferenceDto.class);
            Mockito.when(reference.din()).thenReturn("known".equals(answer) ? "01234567" : "76543210");
            Mockito.when(lookup.read("01234567")).thenReturn(reference);
        }
        var dependencies = new OmpO09Builder.Dependencies(
                patient -> List.of(), () -> lookup, (patient, targets, rows) -> {}, () -> null);
        OMP_O09 message = new OMP_O09();
        message.initQuickstart("OMP", "O09", "P");
        message.getORDER().getORC().getOrderControl().setValue("NW");
        OmpO09Builder.fillRxo(message.getORDER().getRXO(), drug, dependencies);
        var parser = new PipeParser();
        var wire = (OMP_O09) parser.parse(parser.encode(message));
        var code = wire.getORDER().getRXO().getRequestedGiveCode();
        assertThat(code.getText().getValue()).isEqualTo("Written product name");
        assertThat(code.getIdentifier().getValue()).isEqualTo(expectsDin ? "01234567" : null);
        assertThat(code.getNameOfCodingSystem().getValue()).isEqualTo(expectsDin ? "DIN" : null);
        var instructions = wire.getORDER().getRXO().getProviderSPharmacyTreatmentInstructions();
        if (expectsDin) assertThat(instructions).isEmpty();
        else assertThat(instructions).extracting(value -> value.getText().getValue())
                .containsExactly(null, "Product identifier as recorded: 01234567. Coding system unconfirmed.");
        Mockito.verify(lookup, Mockito.times("17".equals(catalogue) ? 1 : 0)).read("01234567");
    }

    @ParameterizedTest
    @CsvSource({",false", "'  ',false", "' NuLl ',false", "NULL,false", "ｎｕｌｌ,true", "NuŁl,true", "LOCAL|A^B~7,true"})
    void shouldKeepTheUnconfirmedIdentifierInItsOwnPharmacyInstruction(String identifier, boolean hasIdentifier) throws Exception {
        var drug = new Drug();
        drug.setCustomName("Written product");
        drug.setRegionalIdentifier(identifier);
        drug.setSpecialInstruction("Supply an oral syringe");
        drug.setQuantity("one bottle");
        drug.setDosage("5 mg/mL");
        drug.setUnit("mL");
        drug.setTakeMin(2);
        var parser = new PipeParser();
        var parsed = (OMP_O09) parser.parse(parser.encode(buildPrescription(List.of(drug))));
        var rxo = parsed.getORDER().getRXO();
        assertThat(rxo.getRequestedGiveCode().getIdentifier().getValue()).isNull();
        assertThat(rxo.getRequestedGiveCode().getNameOfCodingSystem().getValue()).isNull();
        var notes = java.util.Arrays.stream(rxo.getProviderSPharmacyTreatmentInstructions())
                .map(value -> value.getText().getValue()).toList();
        assertThat(notes).startsWith("Supply an oral syringe", "Quantity as recorded: one bottle",
                "Product strength as recorded: 5 mg/mL", "Recorded minimum only: 2. Upper dose unconfirmed.");
        if (hasIdentifier) assertThat(notes).hasSize(5).endsWith("Product identifier as recorded: " + identifier + ". Coding system unconfirmed.");
        else assertThat(notes).hasSize(4);
    }

    @Test
    void shouldOmitPlaceholderQuantity_whenHistoricalFieldContainsNullText() throws Exception {
        Drug drug = new Drug();
        drug.setQuantity(" NuLl ");
        drug.setUnitName("mL");
        var segment = new OMP_O09().getORDER().getRXO();
        OmpO09Builder.fillRxo(segment, drug, EMPTY_DEPENDENCIES);
        assertThat(segment.getRequestedDispenseAmount().getValue()).isNull();
        assertThat(segment.getProviderSPharmacyTreatmentInstructions(1).getText().getValue()).isNull();
    }

    @Test
    void shouldPreserveRecordedText_whenDispenseQuantityIsAmbiguous() throws Exception {
        Drug drug = new Drug();
        drug.setDosage("120 mg/5 mL");
        drug.setUnit("mg");
        drug.setDrugForm("Suspension");
        drug.setQuantity("1/2 bottle");
        var segment = new OMP_O09().getORDER().getRXO();
        OmpO09Builder.fillRxo(segment, drug, EMPTY_DEPENDENCIES);
        assertThat(segment.getRequestedGiveAmountMinimum().getValue()).isNull();
        assertThat(segment.getRequestedDispenseAmount().getValue()).isNull();
        assertThat(segment.getProviderSPharmacyTreatmentInstructions(1).getText().getValue())
                .isEqualTo("Quantity as recorded: 1/2 bottle");
    }

    @Test
    void shouldEncodeFullLengthRecordedDecimals_whenBuildingAnOrder() throws Exception {
        var drug = new Drug();
        String quantity = "9".repeat(1024);
        String duration = "0." + "0".repeat(1021) + "1";
        drug.setQuantity(quantity);
        drug.setDuration(duration);

        var order = new OMP_O09().getORDER();
        OmpO09Builder.fillRxo(order.getRXO(), drug, EMPTY_DEPENDENCIES);
        OmpO09Builder.fillTq1(order, drug);

        assertThat(order.getRXO().getRequestedDispenseAmount().getValue()).isEqualTo(quantity);
        assertThat(order.getTIMING(0).getTQ1().getServiceDuration().getQuantity().getValue()).isEqualTo(duration);
    }

    @Test
    void shouldWriteDistinctQuantityDoseAndDuration_whenTheOrderHasARange() throws Exception {
        Drug rangeDrug = new Drug();
        rangeDrug.setUnit("tab");
        rangeDrug.setDrugForm("tab");
        rangeDrug.setTakeMin(0.5f);
        rangeDrug.setTakeMax(1.5f);
        rangeDrug.setQuantity("1/2");
        rangeDrug.setUnitName("bottle");
        rangeDrug.setDuration("7.0");
        rangeDrug.setDurUnit("D");
        rangeDrug.setFreqCode("BID");

        OMP_O09 message = new OMP_O09();
        message.initQuickstart("OMP", "O09", "P");
        OmpO09Builder.fillRxo(message.getORDER().getRXO(), rangeDrug, EMPTY_DEPENDENCIES);
        OmpO09Builder.fillTq1(message.getORDER(), rangeDrug);

        var rxo = message.getORDER().getRXO();
        assertThat(rxo.getRequestedGiveAmountMinimum().getValue()).isEqualTo("0.5");
        assertThat(rxo.getRequestedGiveAmountMaximum().getValue()).isEqualTo("1.5");
        assertThat(rxo.getProviderSPharmacyTreatmentInstructions(1).getText().getValue())
                .isEqualTo("Quantity as recorded: 1/2 bottle");
        String encoded = new PipeParser().encode(message);
        String[] fields = java.util.Arrays.stream(encoded.split("\r"))
                .filter(segment -> segment.startsWith("RXO|")).findFirst().orElseThrow().split("\\|", -1);
        assertThat(fields.length > 11 ? fields[11] : "").isEmpty();
        assertThat(fields.length > 12 ? fields[12] : "").isEmpty();
        assertThat(fields[6]).contains("Quantity as recorded: 1/2 bottle");
        assertThat(message.getORDER().getTIMING(0).getTQ1().getServiceDuration().getQuantity().getValue())
                .isEqualTo("7");
        assertThat(message.getORDER().getTIMING(0).getTQ1().getServiceDuration().getUnits().getText().getValue())
                .isEqualTo("D");

        Drug cdsDoseDrug = new Drug();
        cdsDoseDrug.setUnit("tablet");
        cdsDoseDrug.setDrugForm("Tablet");
        cdsDoseDrug.setCdsDoseText(" 2.50 ");
        var cdsRxo = new OMP_O09().getORDER().getRXO();
        OmpO09Builder.fillRxo(cdsRxo, cdsDoseDrug, EMPTY_DEPENDENCIES);
        assertThat(cdsRxo.getRequestedGiveAmountMinimum().getValue()).isEqualTo("2.5");
        assertThat(cdsRxo.getProviderSPharmacyTreatmentInstructions(1).getText().getValue())
                .isEqualTo("Dose as recorded:  2.50 ");
    }

    @ParameterizedTest
    @CsvSource({"1/2, tablet, 1/2 tablet", "1-2, tablet, 1-2 tablet", "1 to 2, tablet, 1 to 2 tablet",
            "1 to 2 tablets, tablet, 1 to 2 tablets", "1 TO 2 mL, mL, 1 TO 2 mL", "1/2 to 1, mL, 1/2 to 1 mL",
            "one tablet as needed, tablet, one tablet as needed"})
    void shouldRetainDoseAndUnit_whenEncodingAnOrder(String dose, String unit, String expectedNote) throws Exception {
        Drug drug = new Drug();
        drug.setCdsDoseText(dose);
        drug.setUnit(unit);
        OMP_O09 message = new OMP_O09();
        message.initQuickstart("OMP", "O09", "P");
        message.getORDER().getORC().getOrderControl().setValue("NW");
        OmpO09Builder.fillRxo(message.getORDER().getRXO(), drug, EMPTY_DEPENDENCIES);

        PipeParser parser = new PipeParser();
        var rxo = ((OMP_O09) parser.parse(parser.encode(message))).getORDER().getRXO();
        assertThat(rxo.getRequestedGiveAmountMinimum().getValue()).isNull();
        assertThat(rxo.getRequestedGiveAmountMaximum().getValue()).isNull();
        assertThat(rxo.getRequestedGiveUnits().getText().getValue()).isEqualTo(unit);
        assertThat(rxo.getProviderSPharmacyTreatmentInstructions(1).getText().getValue())
                .isEqualTo("Dose as recorded: " + expectedNote);
    }

    @Test
    void shouldKeepAuthoredClinicalFieldsInTheirSegments_whenTheTextContainsLineBreaks() throws Exception {
        var drug = new Drug();
        drug.setBrandName("Recorded\rproduct");
        drug.setDrugForm("Extended\nrelease");
        drug.setRoute("Topical\rroute");
        drug.setMethod("Use\nmethod");
        drug.setFreqCode("Twice\ndaily");
        drug.setDuration("2");
        drug.setDurUnit("Day\runit");
        var message = new OMP_O09();
        message.initQuickstart("OMP", "O09", "P");
        message.getORDER().getORC().getOrderControl().setValue("NW");
        OmpO09Builder.fillRxo(message.getORDER().getRXO(), drug, EMPTY_DEPENDENCIES);
        OmpO09Builder.fillTq1(message.getORDER(), drug);
        var parser = new PipeParser();
        var decoded = ((OMP_O09) parser.parse(parser.encode(message))).getORDER();
        var rxo = decoded.getRXO();
        assertThat(rxo.getRequestedGiveCode().getText().getValue()).isEqualTo("(Recorded\\X0D\\product)");
        assertThat(rxo.getRequestedDosageForm().getText().getValue()).isEqualTo("Extended\\X0A\\release");
        assertThat(rxo.getProviderSAdministrationInstructions(0).getText().getValue()).isEqualTo("Topical\\X0D\\route, Use\\X0A\\method");
        var timing = decoded.getTIMING(0).getTQ1();
        assertThat(timing.getRepeatPattern(0).getGeneralTimingSpecification().getValue()).isEqualTo("Twice\\X0A\\daily");
        assertThat(timing.getServiceDuration().getUnits().getText().getValue()).isEqualTo("Day\\X0D\\unit");
    }

    @Test
    void shouldOmitLiteralNullUnitName_fromStructuredDispenseUnits() throws Exception {
        Drug drug = new Drug();
        drug.setQuantity("30");
        drug.setUnitName("null");
        var rxo = new OMP_O09().getORDER().getRXO();
        OmpO09Builder.fillRxo(rxo, drug, EMPTY_DEPENDENCIES);
        assertThat(rxo.getRequestedDispenseAmount().getValue()).isEqualTo("30");
        assertThat(rxo.getRequestedDispenseUnits().getText().getValue()).isNull();
    }

    @Test
    void shouldPreserveTheSeparateStrengthUnitAndAuthoredDuration_whenReadingTheQrMessage() throws Exception {
        var drug = new Drug();
        drug.setGenericName("Synthetic capsule");
        drug.setDrugForm("capsule");
        drug.setDosage("500");
        drug.setUnit("mg");
        drug.setDuration("1 month");
        OMP_O09 message = new OMP_O09();
        message.initQuickstart("OMP", "O09", "P");
        message.getORDER().getORC().getOrderControl().setValue("NW");
        OmpO09Builder.fillRxo(message.getORDER().getRXO(), drug, EMPTY_DEPENDENCIES);
        OmpO09Builder.fillTq1(message.getORDER(), drug);

        PipeParser parser = new PipeParser();
        var order = ((OMP_O09) parser.parse(parser.encode(message))).getORDER();
        assertThat(order.getRXO().getProviderSPharmacyTreatmentInstructions(1).getText().getValue())
                .isEqualTo("Product strength as recorded: 500 mg");
        var timing = order.getTIMING(0).getTQ1();
        assertThat(timing.getServiceDuration().getQuantity().getValue()).isNull();
        assertThat(timing.getTextInstruction().getValue()).isEqualTo("Duration as recorded: 1 month");
    }

    @Test
    void shouldHandleInvalidDinDoseBoundsUnstructuredQuantitySuffixAndNonNumericDuration_withoutInventingFields() throws Exception {
        // Non-8-digit DIN, non-numeric cdsDoseText with doseUnit, unstructured quantity already ending with unitName, non-numeric duration.
        Drug nonNumericDose = new Drug();
        nonNumericDose.setRegionalIdentifier("1234");
        nonNumericDose.setUnit("tab");
        nonNumericDose.setDrugForm("tab");
        nonNumericDose.setCdsDoseText("one tab");
        nonNumericDose.setQuantity("2 tubes");
        nonNumericDose.setUnitName("tubes");
        nonNumericDose.setDuration("1 month");
        nonNumericDose.setDurUnit("M");
        OMP_O09 msg = new OMP_O09();
        msg.initQuickstart("OMP", "O09", "P");
        OmpO09Builder.fillRxo(msg.getORDER().getRXO(), nonNumericDose, EMPTY_DEPENDENCIES);
        OmpO09Builder.fillTq1(msg.getORDER(), nonNumericDose);
        assertThat(msg.getORDER().getRXO().getRequestedGiveCode().getIdentifier().getValue()).isNull();
        assertThat(msg.getORDER().getRXO().getRequestedGiveAmountMinimum().getValue()).isNull();
        assertThat(msg.getORDER().getRXO().getProviderSPharmacyTreatmentInstructions(2).getText().getValue())
                .isEqualTo("Quantity as recorded: 2 tubes");
        assertThat(msg.getORDER().getTIMING(0).getTQ1().getServiceDuration().getQuantity().getValue()).isNull();

        // Trailing-space unstructured quantity appends unit without doubling spaces; invalid dose bounds emit no RXO-2/3.
        for (float[] bounds : new float[][]{{0f, 1f}, {2f, 1f}, {Float.NaN, 1f}, {1f, Float.POSITIVE_INFINITY}}) {
            Drug bounded = new Drug();
            bounded.setUnit("tab");
            bounded.setDrugForm("tab");
            bounded.setTakeMin(bounds[0]);
            bounded.setTakeMax(bounds[1]);
            bounded.setExactMedicationDetails("1/2 ", "bottle", null, null);
            var rxo = new OMP_O09().getORDER().getRXO();
            OmpO09Builder.fillRxo(rxo, bounded, EMPTY_DEPENDENCIES);
            assertThat(rxo.getRequestedGiveAmountMinimum().getValue()).isNull();
            assertThat(rxo.getRequestedGiveAmountMaximum().getValue()).isNull();
            assertThat(rxo.getProviderSPharmacyTreatmentInstructions(1).getText().getValue())
                    .isEqualTo("Quantity as recorded: 1/2 bottle");
            if (bounds[0] == 0) {
                assertThat(rxo.getProviderSPharmacyTreatmentInstructions(2).getText().getValue())
                        .isEqualTo("Recorded maximum only: 1 tab. Lower dose unconfirmed.");
            }

            Drug branded = new Drug();
            branded.setGenericName("ibuprofen");
            branded.setBrandName("Advil");
            branded.setQuantity("1/2");
            branded.setUnitName("bottle");
            var brandedRxo = new OMP_O09().getORDER().getRXO();
            OmpO09Builder.fillRxo(brandedRxo, branded, EMPTY_DEPENDENCIES);
            assertThat(brandedRxo.getRequestedGiveCode().getText().getValue()).isEqualTo("ibuprofen(Advil)");
            assertThat(brandedRxo.getProviderSPharmacyTreatmentInstructions(1).getText().getValue())
                    .isEqualTo("Quantity as recorded: 1/2 bottle");
        }
    }

    @Test
    void shouldUseCustomNameInRxo1AndEncodePrescriptionNte_whenGenericAndBrandAreBlank() throws Exception {
        Drug customDrug = new Drug();
        customDrug.setGenericName("   ");
        customDrug.setBrandName("");
        customDrug.setCustomName("Compounded Hydrocortisone 1%");
        customDrug.setSpecial("Apply thinly twice daily");
        customDrug.setRoute("TOP");
        customDrug.setMethod("Apply");
        var rxo = new OMP_O09().getORDER().getRXO();
        OmpO09Builder.fillRxo(rxo, customDrug, EMPTY_DEPENDENCIES);
        assertThat(rxo.getRequestedGiveCode().getText().getValue()).isEqualTo("Compounded Hydrocortisone 1%");

        OMP_O09 built = buildPrescription(List.of(customDrug));
        assertThat(built.getORDER(0).getRXO().getRequestedGiveCode().getText().getValue())
                .isEqualTo("Compounded Hydrocortisone 1%");
        assertThat(built.getORDER(0).getNTE(0).getComment(0).getValue()).isNotBlank();
    }

    @ParameterizedTest
    @CsvSource({"1-2,1-2 weeks", "1-2 weeks,1-2 weeks", "1/2,1/2 weeks", "1 / 2,1 / 2 weeks", "1/2 week,1/2 week",
            "1 1/2,1 1/2 weeks", "1 1 / 2,1 1 / 2 weeks", "1 1/2 weeks,1 1/2 weeks"})
    void shouldKeepTheRecordedDurationUnitInTheWireFallback_withoutDuplicatingIt(String duration, String expected) throws Exception {
        var drug = new Drug();
        drug.setDuration(duration);
        drug.setDurUnit("W");
        var parser = new PipeParser();

        var tq1 = ((OMP_O09) parser.parse(parser.encode(buildPrescription(List.of(drug)))))
                .getORDER().getTIMING(0).getTQ1();
        assertThat(tq1.getServiceDuration().getQuantity().getValue()).isNull();
        assertThat(tq1.getServiceDuration().getUnits().getText().getValue()).isNull();
        assertThat(tq1.getTextInstruction().getValue()).isEqualTo("Duration as recorded: " + expected);
    }

    @ParameterizedTest
    @CsvSource({"native,false", "unrelated,false", "overlapping-native,true", "unverified,true", "copied,true", "explicit,false",
            "copied-twice,true", "explicit-twice,false"})
    void shouldWithholdAnUnprovenDispensingUnit_whenReprintingAnExistingRenewal(String origin, boolean unconfirmed) throws Exception {
        var renewal = new Drug();
        renewal.setId(42);
        renewal.setDemographicId(7);
        renewal.setCustomName("Synthetic product");
        renewal.setTakeMin(5f);
        renewal.setTakeMax(5f);
        renewal.setUnit("mg");
        renewal.setQuantity("30");
        renewal.setUnitName("mg");
        renewal.setSpecial("Take as directed");
        var old = new Drug();
        old.setDemographicId(7);
        old.setCustomName(renewal.getCustomName());
        old.setUnit(renewal.getUnit());
        old.setUnitName(renewal.getUnitName());
        old.setId(40);
        old.setCdsCurrentness("CURRENT");
        var firstCopy = java.sql.Timestamp.valueOf("2026-01-02 10:00:00");
        var secondCopy = java.sql.Timestamp.valueOf("2026-01-03 10:00:00");
        if (!"unrelated".equals(origin)) old.archive(Drug.REPRESCRIBED, firstCopy);
        renewal.setCreateDate(origin.endsWith("-twice") ? secondCopy : firstCopy);
        var previousNative = new Drug();
        previousNative.setId(41);
        previousNative.setDemographicId(7);
        previousNative.setCustomName(renewal.getCustomName());
        previousNative.setUnitName(renewal.getUnitName());
        previousNative.setCreateDate(origin.endsWith("-twice") ? firstCopy : java.sql.Timestamp.valueOf("2026-01-01 10:00:00"));
        if (origin.endsWith("-twice")) previousNative.archive(Drug.REPRESCRIBED, secondCopy);
        var drugs = Mockito.mock(DrugDao.class);
        Mockito.when(drugs.findByDemographicId(7)).thenReturn(switch (origin) {
            case "native" -> List.of(renewal);
            case "overlapping-native", "copied-twice", "explicit-twice" -> List.of(old, previousNative, renewal);
            default -> List.of(old, renewal);
        });
        var receipts = Mockito.mock(CdsImportPreparationDao.class);
        var configuration = Mockito.mock(CdsImportConfigurationService.class);
        Mockito.when(configuration.nativeBaselineKeys()).thenReturn(KEYS);
        if (origin.startsWith("copied") || origin.startsWith("explicit")) {
            var row = receipt(old, "mg", origin.startsWith("explicit") ? "mg" : null, true, "mg");
            Mockito.doAnswer(call -> {
                call.<Consumer<MedicationReceipt>>getArgument(2).accept(row);
                return null;
            }).when(receipts).forEachMedicationReceipt(Mockito.eq(7), Mockito.eq(Set.of("drugs/" + old.getId())), Mockito.any());
        }

        var dependencies = OmpO09Builder.Dependencies.of(
                drugs, Mockito.mock(CdsExportDrugReferenceLookupService.class), receipts, configuration);
        var parser = new PipeParser();
        var order = ((OMP_O09) parser.parse(parser.encode(buildPrescription(List.of(renewal), dependencies)))).getORDER();
        assertThat(order.getRXO().getRequestedDispenseAmount().getValue()).isEqualTo("30");
        assertThat(order.getRXO().getRequestedDispenseUnits().getText().getValue()).isEqualTo(unconfirmed ? null : "mg");
        var instructions = java.util.Arrays.stream(order.getRXO().getProviderSPharmacyTreatmentInstructions())
                .map(field -> field.getText().getValue()).filter(java.util.Objects::nonNull).toList();
        assertThat(instructions).containsExactlyElementsOf(unconfirmed
                ? List.of("Dispensing unit unconfirmed. Review original prescription.") : List.of());
        var encodedText = order.getNTE(0).getComment(0).getValue();
        assertThat(new String(java.util.Base64.getDecoder().decode(encodedText), java.nio.charset.StandardCharsets.UTF_8))
                .isEqualTo("Take as directed");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @org.junit.jupiter.params.provider.ValueSource(strings = {"mL", "bottle"})
    void shouldKeepAnEarlierOrdersUnit_whenACompatibleLaterOrderAccountsForTheArchive(String replacementUnit) throws Exception {
        var imported = dispensingOrder(40, "2026-01-01 09:00:00");
        imported.setCdsCurrentness("CURRENT");
        var earlier = dispensingOrder(41, "2026-01-02 09:00:00");
        var replacement = dispensingOrder(42, "2026-01-03 09:00:00");
        replacement.setUnitName(replacementUnit);
        var chart = new java.util.ArrayList<>(List.of(imported, earlier));
        var dependencies = dispensingHistory(chart);
        assertReprintedQuantity(earlier, "mL", false, dependencies);
        imported.archive(Drug.REPRESCRIBED, replacement.getCreateDate());
        chart.add(replacement);
        boolean inherited = "mL".equals(replacementUnit);
        // Without a same-unit replacement at the archive, the earlier row could have copied the import.
        assertReprintedQuantity(earlier, inherited ? "mL" : null, !inherited, dependencies);
        assertReprintedQuantity(replacement, inherited ? null : replacementUnit, inherited, dependencies);
    }

    @Test
    void shouldWithholdAnInheritedDoseUnit_whenAnUnrelatedOrderWasCreatedInTheArchiveSecond() throws Exception {
        var imported = dispensingOrder(40, "2026-01-01 09:00:00");
        imported.setCdsCurrentness("CURRENT");
        imported.setUnit("mg");
        imported.setUnitName("mg");
        var renewal = dispensingOrder(41, "2026-01-03 08:59:59");
        renewal.setUnit("mg");
        renewal.setUnitName("mg");
        renewal.setQuantity("30");
        var independent = dispensingOrder(42, "2026-01-03 09:00:00");
        imported.archive(Drug.REPRESCRIBED, independent.getCreateDate());

        var dependencies = dispensingHistory(List.of(imported, renewal, independent));
        assertReprintedQuantity(renewal, null, true, dependencies);
        assertReprintedQuantity(independent, "mL", false, dependencies);
    }

    @ParameterizedTest
    @CsvSource({"2026-01-03 08:59:59,false", "2026-01-03 09:00:00,true"})
    void shouldKeepTheUnitUnconfirmed_whenTheArchiveCannotIdentifyItsReplacement(String created, boolean simultaneous) throws Exception {
        var imported = dispensingOrder(40, "2026-01-01 09:00:00");
        imported.setCdsCurrentness("CURRENT");
        imported.archive(Drug.REPRESCRIBED, java.sql.Timestamp.valueOf("2026-01-03 09:00:00"));
        var selected = dispensingOrder(41, created);
        var chart = simultaneous ? List.of(imported, selected, dispensingOrder(42, created)) : List.of(imported, selected);
        var dependencies = dispensingHistory(chart);
        var result = CdsImportedDispenseUnitResolver.resolveWithHistory(
                List.of(selected), patient -> chart, dependencies.receipts(), dependencies.baselineKeys());
        assertThat(result.state(selected)).isEqualTo(CdsImportedDispenseUnitResolver.State.UNCONFIRMED);
    }

    @ParameterizedTest
    @CsvSource({"2026-01-03 09:00:01,", "2026-01-01 09:00:00,2026-01-03 08:59:59"})
    void shouldKeepAnOrdersUnit_whenItsLifetimeExcludesAnUnmatchedArchive(String created, String archived)
            throws Exception {
        var imported = dispensingOrder(40, "2026-01-01 08:00:00");
        imported.setCdsCurrentness("CURRENT");
        imported.archive(Drug.REPRESCRIBED, java.sql.Timestamp.valueOf("2026-01-03 09:00:00"));
        var selected = dispensingOrder(41, created);
        if (archived != null) selected.archive(Drug.REPRESCRIBED, java.sql.Timestamp.valueOf(archived));
        var dependencies = dispensingHistory(List.of(imported, selected));
        assertReprintedQuantity(selected, "mL", false, dependencies);
    }

    private static OmpO09Builder.Dependencies dispensingHistory(List<Drug> chart) throws Exception {
        var drugs = Mockito.mock(DrugDao.class);
        Mockito.when(drugs.findByDemographicId(7)).thenReturn(chart);
        var receipts = Mockito.mock(CdsImportPreparationDao.class);
        var configuration = Mockito.mock(CdsImportConfigurationService.class);
        Mockito.when(configuration.nativeBaselineKeys()).thenReturn(KEYS);
        var imported = chart.getFirst();
        var oldReceipt = receipt(imported, imported.getUnit(), null, true, imported.getUnitName());
        Mockito.doAnswer(call -> {
            call.<Consumer<MedicationReceipt>>getArgument(2).accept(oldReceipt);
            return null;
        }).when(receipts).forEachMedicationReceipt(Mockito.eq(7), Mockito.eq(Set.of("drugs/40")), Mockito.any());
        return OmpO09Builder.Dependencies.of(
                drugs, Mockito.mock(CdsExportDrugReferenceLookupService.class), receipts, configuration);
    }

    private static Drug dispensingOrder(int id, String created) {
        var drug = new Drug();
        drug.setId(id);
        drug.setDemographicId(7);
        drug.setCustomName("Synthetic liquid");
        drug.setUnit("mL");
        drug.setUnitName("mL");
        drug.setQuantity("100");
        drug.setCreateDate(java.sql.Timestamp.valueOf(created));
        return drug;
    }

    private static void assertReprintedQuantity(Drug drug, String expectedUnit, boolean unconfirmed,
            OmpO09Builder.Dependencies dependencies) throws Exception {
        var parser = new ca.uhn.hl7v2.parser.PipeParser();
        var order = ((OMP_O09) parser.parse(parser.encode(buildPrescription(List.of(drug), dependencies)))).getORDER();
        var rxo = order.getRXO();
        assertThat(rxo.getRequestedDispenseAmount().getValue()).isEqualTo(drug.getQuantity());
        assertThat(rxo.getRequestedDispenseUnits().getText().getValue()).isEqualTo(expectedUnit);
        assertThat(java.util.Arrays.stream(rxo.getProviderSPharmacyTreatmentInstructions())
                .anyMatch(note -> "Dispensing unit unconfirmed. Review original prescription.".equals(note.getText().getValue())))
                .isEqualTo(unconfirmed);
    }

    private static OMP_O09 buildPrescription(List<Drug> drugs) throws Exception {
        return buildPrescription(drugs, EMPTY_DEPENDENCIES);
    }

    private static OMP_O09 buildPrescription(List<Drug> drugs, OmpO09Builder.Dependencies dependencies) throws Exception {
        var prescription = new io.github.carlos_emr.carlos.commn.model.Prescription() {
            @Override
            public Integer getId() {
                return 42;
            }
        };
        prescription.setDatePrescribed(new java.util.Date());
        prescription.setComments("Dispense as compounded");
        var clinic = new io.github.carlos_emr.carlos.commn.model.Clinic();
        clinic.setClinicName("Test Clinic");
        var provider = new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setProviderNo("999998");
        provider.setLastName("Doctor");
        provider.setFirstName("Test");
        var patient = new io.github.carlos_emr.carlos.commn.model.Demographic();
        patient.setDemographicNo(7);
        patient.setLastName("Patient");
        patient.setFirstName("Test");
        patient.setSex("F");
        return OmpO09Builder.makeOmpO09(clinic, provider, patient, prescription, drugs, dependencies);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldVerifyEachCatalogueDinOncePerPrescription_withoutQualifyingACustomOrder(boolean known) throws Exception {
        var selected = new Drug();
        selected.setGcnSeqNo("17");
        selected.setRegionalIdentifier("01234567");
        selected.setBrandName("Selected product");
        var custom = new Drug();
        custom.setGcnSeqNo("0");
        custom.setRegionalIdentifier("01234567");
        custom.setCustomName("Local product");
        var lookup = Mockito.mock(CdsExportDrugReferenceLookupService.class);
        if (known) {
            var reference = Mockito.mock(CdsExportDrugReferenceDto.class);
            Mockito.when(reference.din()).thenReturn("01234567");
            Mockito.when(lookup.read("01234567")).thenReturn(reference);
        }
        var dependencies = new OmpO09Builder.Dependencies(
                patient -> List.of(), () -> lookup, (patient, targets, rows) -> {}, () -> null);
        var parser = new PipeParser();
        var order = (OMP_O09) parser.parse(parser.encode(buildPrescription(List.of(selected, custom, selected), dependencies)));
        for (int index : List.of(0, 2)) {
            var code = order.getORDER(index).getRXO().getRequestedGiveCode();
            assertThat(code.getIdentifier().getValue()).isEqualTo(known ? "01234567" : null);
        }
        var local = order.getORDER(1).getRXO().getRequestedGiveCode();
        assertThat(local.getIdentifier().getValue()).isNull();
        assertThat(local.getText().getValue()).isEqualTo("Local product");
        Mockito.verify(lookup).read("01234567");
    }

    @Test
    void shouldKeepEveryNamedMedicationInTheQr_whenOneCatalogueLookupIsUnavailable() throws Exception {
        var selected = new Drug();
        selected.setGcnSeqNo("17");
        selected.setRegionalIdentifier("01234567");
        selected.setBrandName("Written product");
        var other = new Drug();
        other.setGcnSeqNo("18");
        other.setRegionalIdentifier("07654321");
        other.setBrandName("Verified product");
        var lookup = Mockito.mock(CdsExportDrugReferenceLookupService.class);
        Mockito.when(lookup.read("01234567")).thenThrow(new IOException("private transport details",
                new java.net.SocketTimeoutException("private upstream endpoint")));
        var reference = Mockito.mock(CdsExportDrugReferenceDto.class);
        Mockito.when(reference.din()).thenReturn("07654321");
        Mockito.when(lookup.read("07654321")).thenReturn(reference);
        var dependencies = new OmpO09Builder.Dependencies(
                patient -> List.of(), () -> lookup, (patient, targets, rows) -> {}, () -> null);
        try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(OmpO09Builder.class)) {
            var parser = new PipeParser();
            var message = (OMP_O09) parser.parse(parser.encode(buildPrescription(List.of(selected, other, selected), dependencies)));
            assertThat(message.getORDERReps()).isEqualTo(3);
            for (int index : List.of(0, 2)) {
                var rxo = message.getORDER(index).getRXO();
                assertThat(rxo.getRequestedGiveCode().getText().getValue()).contains("Written product");
                assertThat(rxo.getRequestedGiveCode().getIdentifier().getValue()).isNull();
                assertThat(rxo.getRequestedGiveCode().getNameOfCodingSystem().getValue()).isNull();
                assertThat(rxo.getProviderSPharmacyTreatmentInstructions(1).getText().getValue())
                        .isEqualTo("Product identifier as recorded: 01234567. Coding system unconfirmed.");
            }
            var verified = message.getORDER(1).getRXO().getRequestedGiveCode();
            assertThat(verified.getText().getValue()).contains("Verified product");
            assertThat(verified.getIdentifier().getValue()).isEqualTo("07654321");
            assertThat(verified.getNameOfCodingSystem().getValue()).isEqualTo("DIN");
            Mockito.verify(lookup).read("01234567");
            Mockito.verify(lookup).read("07654321");
            assertThat(String.join("\n", logs.messages())).contains("IOException", "SocketTimeoutException")
                    .doesNotContain("private transport details", "private upstream endpoint", "01234567");
            assertThat(logs.events()).allSatisfy(event -> assertThat(event.getThrown()).isNull());
        }
    }

    @ParameterizedTest
    @CsvSource({"2,0,minimum,Upper", "0,2,maximum,Lower", "2,-1,minimum,Upper", "-1,2,maximum,Lower"})
    void shouldTransmitRecordedTextSafely_whenDoseHasOneBound(
            float minimum, float maximum, String recorded, String missing) throws Exception {
        Drug drug = new Drug();
        drug.setUnit("tablet");
        drug.setTakeMin(minimum);
        drug.setTakeMax(maximum);
        drug.setDuration("0");
        drug.setDurUnit("D");
        drug.setSpecialInstruction("First line\r\nSecond line\nThird line");
        var message = new OMP_O09();
        message.initQuickstart("OMP", "O09", "P");
        message.getORDER().getORC().getOrderControl().setValue("NW");
        OmpO09Builder.fillRxo(message.getORDER().getRXO(), drug, EMPTY_DEPENDENCIES);
        OmpO09Builder.fillTq1(message.getORDER(), drug);
        var parser = new PipeParser();
        String wire = parser.encode(message);
        assertThat(wire).contains("First line\\X0D\\\\X0A\\Second line\\X0A\\Third line").doesNotContain("\n");
        var order = ((OMP_O09) parser.parse(wire)).getORDER();
        assertThat(order.getRXO().getRequestedGiveAmountMinimum().getValue()).isNull();
        assertThat(order.getRXO().getRequestedGiveAmountMaximum().getValue()).isNull();
        assertThat(order.getRXO().getRequestedGiveUnits().getText().getValue()).isNull();
        assertThat(order.getRXO().getProviderSPharmacyTreatmentInstructions(1).getText().getValue())
                .contains("Recorded " + recorded + " only", "2 tablet", missing + " dose unconfirmed");
        assertThat(order.getTIMING(0).getTQ1().getServiceDuration().getQuantity().getValue()).isNull();
    }

}

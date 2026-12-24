/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhDrug;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhForm2Bean;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfWriter;

@Tag("unit")
class BpmhMedicationPaginationUnitTest {
    @ParameterizedTest
    @CsvSource({"17,false", "17,true", "18,false", "18,true", "25,false", "25,true"})
    void printsEveryMedicineAndItsCompleteDirections(int count, boolean longText, @TempDir Path output)
            throws Exception {
        var bean = new BpmhForm2Bean();
        var patient = new Demographic();
        patient.setFirstName("Synthetic");
        patient.setLastName("BPMH-Patient");
        bean.setDemographic(patient);
        var drugs = new ArrayList<BpmhDrug>();
        for (int i = 1; i <= count; i++) {
            var drug = new BpmhDrug();
            drug.setId(Integer.toString(i));
            drug.setWhat("Fixture-Med-%02d".formatted(i));
            drug.setHow("DIR-%02d".formatted(i));
            drug.setWhy("WHY-%02d".formatted(i));
            if (longText && i == count) {
                drug.setHow("DIR-%02d ".formatted(i) + "Répéter selon les directives. ".repeat(160) + "LAST-DIRECTION");
                drug.setWhy("WHY-%02d\nSECOND-INDICATION".formatted(i));
                drug.setPatientReportedUse("REPORTED-USE");
                drug.setInstruction("FINAL-NOTE");
            }
            drugs.add(drug);
        }
        bean.setDrugs(drugs);
        var template = getClass().getResource("/oscar/form/prop/bpmh_template_marked.pdf");
        var pdf = new PDFController(Path.of(template.toURI()).toString());
        pdf.setOutputPath(output.toString());
        pdf.setContinueInstructions(true);
        pdf.writeDataToPDF(bean, new String[]{"1"}, "synthetic");
        try (var rendered = Loader.loadPDF(Path.of(pdf.getOutputPath()).toFile())) {
            PDFTextStripper stripper = new PDFTextStripper();
            String text = stripper.getText(rendered);
            for (int i = 1; i <= count; i++) {
                assertThat(text).contains("Fixture-Med-%02d".formatted(i), "DIR-%02d".formatted(i), "WHY-%02d".formatted(i));
            }
            if (longText) {
                String continuousText = text.replace("BPMH medication instruction notes (continued)", "")
                        .replace("Patient: BPMH-Patient, Synthetic", "")
                        .replaceAll("\\s+", " ")
                        .replace("LAST- DIRECTION", "LAST-DIRECTION");
                assertThat(continuousText).contains(drugs.getLast().getHow(),
                        "WHY-%02d SECOND-INDICATION".formatted(count), "REPORTED-USE", "FINAL-NOTE");
                assertThat(rendered.getNumberOfPages()).isGreaterThan(2);
            }
            for (int page = 2; page <= rendered.getNumberOfPages(); page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                assertThat(stripper.getText(rendered)).contains("BPMH-Patient", "Synthetic");
            }
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldRenderTheSavedOtcReviewDeclaration(boolean reviewed, @TempDir Path output) throws Exception {
        var form = new BpmhForm2Bean();
        form.setConfirm(reviewed);
        form.setDrugs(java.util.List.of());
        var template = getClass().getResource("/oscar/form/prop/bpmh_template_marked.pdf");
        var pdf = new PDFController(Path.of(template.toURI()).toString());
        pdf.setOutputPath(output.toString());
        pdf.setContinueInstructions(true);
        pdf.writeDataToPDF(form, new String[]{"1"}, "synthetic");
        try (var printed = Loader.loadPDF(Path.of(pdf.getOutputPath()).toFile())) {
            var page = new org.apache.pdfbox.rendering.PDFRenderer(printed).renderImageWithDPI(0, 216);
            // Measure the interior of the printed box, excluding its border and including any permanent mark.
            int darkPixels = 0;
            for (int y = 1759; y < 1776; y++) {
                for (int x = 143; x < 160; x++) {
                    if ((page.getRGB(x, y) & 0xff) < 128) darkPixels++;
                }
            }
            if (reviewed) assertThat(darkPixels).isPositive();
            else assertThat(darkPixels).isZero();
        }
    }

    @Test
    void shouldPrintDispensingDirections_whenQuantityTrailerContainsClinicalText(@TempDir Path output) throws Exception {
        var bean = new BpmhForm2Bean();
        var patient = new Demographic();
        patient.setFirstName("Synthetic");
        patient.setLastName("BPMH-Patient");
        bean.setDemographic(patient);
        var drug = new BpmhDrug();
        drug.setWhat("Synthetic medication");
        drug.setSpecial("Take one tablet daily\nQty:7 dispense weekly Repeats:0");
        drug.setQuantity("7");
        drug.usePrescriptionDirections(null, null, null, false, "dispense weekly");
        bean.setDrugs(java.util.List.of(drug));
        var template = getClass().getResource("/oscar/form/prop/bpmh_template_marked.pdf");
        var pdf = new PDFController(Path.of(template.toURI()).toString());
        pdf.setOutputPath(output.toString());
        pdf.setContinueInstructions(true);
        pdf.writeDataToPDF(bean, new String[]{"1"}, "synthetic");
        try (var rendered = Loader.loadPDF(Path.of(pdf.getOutputPath()).toFile())) {
            assertThat(new PDFTextStripper().getText(rendered))
                    .contains("Take one tablet daily", "Qty:7 dispense weekly Repeats:0");
        }
    }

    @Test
    void shouldPrintDirectionsAndFollowingNoteWithoutTheSeparatePharmacyInstruction(@TempDir Path output) throws Exception {
        var drug = new BpmhDrug();
        drug.setWhat("Synthetic liquid");
        drug.setSpecial("Synthetic liquid\nTake as directed\nSupply blister pack\nQty:1/2 bottle Repeats:0\nCall before refill");
        drug.usePrescriptionDirections("Synthetic liquid", "Supply blister pack", null, "1/2", "bottle");
        var bean = new BpmhForm2Bean();
        bean.setDrugs(java.util.List.of(drug));
        var template = getClass().getResource("/oscar/form/prop/bpmh_template_marked.pdf");
        var pdf = new PDFController(Path.of(template.toURI()).toString());
        pdf.setOutputPath(output.toString());
        pdf.setContinueInstructions(true);
        pdf.writeDataToPDF(bean, new String[]{"1"}, "synthetic");
        try (var rendered = Loader.loadPDF(Path.of(pdf.getOutputPath()).toFile())) {
            assertThat(new PDFTextStripper().getText(rendered))
                    .contains("Take as directed", "Call before refill").doesNotContain("Supply blister pack", "Qty:", "Repeats:");
        }
    }

    @ParameterizedTest
    @CsvSource({"1 to 2, 1 to 2 mL", "1 to 2 mL, 1 to 2 mL", "1/2 TO 1, 1/2 TO 1 mL",
            "up to two, up to two mL", "1.0E-4, 1.0E-4 mL", "1 à 2, 1 à 2 mL", "1 à 2 mL, 1 à 2 mL"})
    void shouldPrintTheUnitOnceForWrittenDoseRanges(String dose, String expected, @TempDir Path output) throws Exception {
        var drug = new BpmhDrug();
        drug.setWhat("Synthetic suspension");
        drug.setMethod("Take");
        drug.setFreqCode("BID");
        drug.useRecordedDoseText(dose, "mL", false);
        String directions = "Take " + expected + " BID";
        assertThat(drug.getHow()).isEqualTo(directions);
        var bean = new BpmhForm2Bean();
        bean.setDrugs(java.util.List.of(drug));
        var template = getClass().getResource("/oscar/form/prop/bpmh_template_marked.pdf");
        var pdf = new PDFController(Path.of(template.toURI()).toString());
        pdf.setOutputPath(output.toString());
        pdf.setContinueInstructions(true);
        pdf.writeDataToPDF(bean, new String[]{"1"}, "synthetic");
        try (var rendered = Loader.loadPDF(Path.of(pdf.getOutputPath()).toFile())) {
            assertThat(new PDFTextStripper().getText(rendered)).contains(directions);
        }
    }

    @Test
    void shouldPrintAReportedProductAndMultilineNote_whenUseWasNotSupplied(@TempDir Path output) throws Exception {
        var bean = new BpmhForm2Bean();
        var drug = new BpmhDrug();
        drug.setReportedMedication("Synthetic reported product");
        bean.setDrugs(java.util.List.of(drug));
        bean.setNote("First note line\rSecond note line with\ttwo words");
        var template = getClass().getResource("/oscar/form/prop/bpmh_template_marked.pdf");
        var pdf = new PDFController(Path.of(template.toURI()).toString());
        pdf.setOutputPath(output.toString());
        pdf.setContinueInstructions(true);
        pdf.writeDataToPDF(bean, new String[]{"1"}, "synthetic");
        try (var rendered = Loader.loadPDF(Path.of(pdf.getOutputPath()).toFile())) {
            String printed = new PDFTextStripper().getText(rendered).replaceAll("\\s+", " ");
            assertThat(printed).contains("Synthetic reported product", "First note line", "Second note line");
        }
    }

    @Test
    void refusesAMissingMedicationField(@TempDir Path output) throws Exception {
        Path wrongTemplate = output.resolve("missing.pdf");
        try (var stream = Files.newOutputStream(wrongTemplate); var document = new Document()) {
            PdfWriter.getInstance(document, stream);
            document.open();
            document.add(new Paragraph("Template without medication fields"));
        }
        var bean = new BpmhForm2Bean();
        bean.setDrugs(java.util.List.of(new BpmhDrug()));
        var pdf = new PDFController(wrongTemplate.toString());
        pdf.setOutputPath(output.toString());
        pdf.setContinueInstructions(true);
        assertThatThrownBy(() -> pdf.writeDataToPDF(bean, new String[]{"1"}, "synthetic"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("missing a medication field");
    }

    @Test
    void shouldKeepNineMedicationsOnSinglePage_whenRowNineReasonIsBlank(@TempDir Path output) throws Exception {
        var bean = new BpmhForm2Bean();
        var patient = new Demographic();
        patient.setFirstName("Synthetic");
        patient.setLastName("RowNine-BlankWhy");
        bean.setDemographic(patient);
        var drugs = new ArrayList<BpmhDrug>();
        for (int i = 1; i <= 9; i++) {
            var drug = new BpmhDrug();
            drug.setId(Integer.toString(i));
            drug.setWhat("Fixture-Med-%02d".formatted(i));
            drug.setHow("DIR-%02d".formatted(i));
            drug.setWhy(i == 9 ? "" : "WHY-%02d".formatted(i));
            drug.setInstruction("NOTE-%02d".formatted(i));
            drugs.add(drug);
        }
        bean.setDrugs(drugs);
        var template = getClass().getResource("/oscar/form/prop/bpmh_template_marked.pdf");
        var pdf = new PDFController(Path.of(template.toURI()).toString());
        pdf.setOutputPath(output.toString());
        pdf.setContinueInstructions(true);
        pdf.writeDataToPDF(bean, new String[]{"1"}, "synthetic");
        try (var rendered = Loader.loadPDF(Path.of(pdf.getOutputPath()).toFile())) {
            assertThat(rendered.getNumberOfPages()).isEqualTo(1);
            String text = new PDFTextStripper().getText(rendered);
            assertThat(text).contains("Fixture-Med-09", "DIR-09", "NOTE-09")
                    .doesNotContain("See instructions #9");
        }
    }

    @Test
    void shouldWrapLongPatientNameAndDobInsideContinuationHeader_withoutClipping(@TempDir Path output) throws Exception {
        var bean = new BpmhForm2Bean();
        var patient = new Demographic();
        patient.setLastName("VeryLongHyphenatedPatientSurname-ExampleFamilyName-Continued");
        patient.setFirstName("Alexander-Christopher-Benjamin-Jonathan");
        patient.setYearOfBirth("1985");
        patient.setMonthOfBirth("04");
        patient.setDateOfBirth("12");
        bean.setDemographic(patient);

        var drug = new BpmhDrug();
        drug.setId("1");
        drug.setWhat("Fixture-Med-LongHeader");
        drug.setHow("Take one tablet daily");
        drug.setInstruction("Continuation note body ".repeat(25));
        bean.setDrugs(java.util.List.of(drug));

        var template = getClass().getResource("/oscar/form/prop/bpmh_template_marked.pdf");
        var pdf = new PDFController(Path.of(template.toURI()).toString());
        pdf.setOutputPath(output.toString());
        pdf.setContinueInstructions(true);
        pdf.writeDataToPDF(bean, new String[]{"1"}, "synthetic");

        try (var rendered = Loader.loadPDF(Path.of(pdf.getOutputPath()).toFile())) {
            assertThat(rendered.getNumberOfPages()).isGreaterThan(1);
            var minX = new float[]{Float.MAX_VALUE};
            var maxX = new float[]{Float.MIN_VALUE};
            var inHeader = new boolean[]{false};
            var inBody = new boolean[]{false};
            var headerLines = new java.util.TreeSet<Integer>();
            var headerMaxY = new float[]{Float.MIN_VALUE};
            var bodyMinY = new float[]{Float.MAX_VALUE};
            var stripper = new PDFTextStripper() {
                @Override
                protected void writeString(String text, java.util.List<org.apache.pdfbox.text.TextPosition> positions)
                        throws java.io.IOException {
                    if (text.contains("Patient name:") || text.contains("Instruction #1:")
                            || text.contains("Fixture-Med-LongHeader")) {
                        inHeader[0] = false;
                        inBody[0] = true;
                    } else if (!inBody[0] && text.contains("Patient:")) {
                        inHeader[0] = true;
                    }
                    for (var pos : positions) {
                        if (pos.getUnicode().isBlank()) continue;
                        float left = pos.getXDirAdj();
                        float right = left + pos.getWidthDirAdj();
                        float y = pos.getYDirAdj();
                        minX[0] = Math.min(minX[0], left);
                        maxX[0] = Math.max(maxX[0], right);
                        if (inBody[0]) {
                            bodyMinY[0] = Math.min(bodyMinY[0], y);
                        } else if (inHeader[0]) {
                            headerLines.add(Math.round(y));
                            headerMaxY[0] = Math.max(headerMaxY[0], y);
                        }
                    }
                    super.writeString(text, positions);
                }
            };
            stripper.setSortByPosition(true);
            stripper.setStartPage(2);
            stripper.setEndPage(2);
            String pageTwo = stripper.getText(rendered);
            String normalizedPageTwo = pageTwo.replaceAll("-\\r?\\n\\s*", "-").replaceAll("\\s+", " ");
            assertThat(normalizedPageTwo)
                    .contains("Patient: VeryLongHyphenatedPatientSurname-ExampleFamilyName-Continued, Alexander-Christopher-Benjamin-Jonathan | DOB 1985-04-12")
                    .contains("Fixture-Med-LongHeader");
            // Continuation column margins are [36, 576] on US Letter (width 612pt).
            assertThat(minX[0]).isGreaterThanOrEqualTo(35.5f);
            assertThat(maxX[0]).isLessThanOrEqualTo(576.5f);
            assertThat(headerLines.size()).isGreaterThanOrEqualTo(2);
            assertThat(bodyMinY[0]).isGreaterThan(headerMaxY[0]);
        }
    }
}

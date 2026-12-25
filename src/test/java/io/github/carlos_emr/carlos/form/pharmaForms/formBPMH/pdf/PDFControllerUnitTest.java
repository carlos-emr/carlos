/**
 * Copyright (c) 2015-2019. The Pharmacists Clinic, Faculty of Pharmaceutical Sciences,
 * University of British Columbia. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * The Pharmacists Clinic
 * Faculty of Pharmaceutical Sciences
 * University of British Columbia
 * Vancouver, British Columbia, Canada
 *
 * <p>
 * Migrated from legacy JUnit 4 PDFControllerTest to JUnit 5 for the CARLOS EMR project (2026).
 */
package io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockStatic;

import java.lang.reflect.Method;
import java.net.URL;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget;
import org.apache.pdfbox.pdmodel.interactive.form.PDCheckBox;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.extension.ExtendWith;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfStamper;
import org.openpdf.text.pdf.BaseFont;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhDrug;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhForm2Bean;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;

/**
 * Unit tests for {@link PDFController}.
 *
 * <p>Tests PDF template loading, output path management, and getter method
 * invocation for BPMH (Best Possible Medication History) form PDF generation.
 * Migrated from legacy JUnit 4 PDFControllerTest.
 *
 * @since 2026-03-07
 */
@Tag("unit")
@Tag("form")
@DisplayName("PDFController unit tests")
@ExtendWith(MockInvocationReleaseExtension.class)
class PDFControllerUnitTest {

    private PDFController pdfController;
    private BpmhForm2Bean data;
    private Demographic demographic;

    @BeforeEach
    void setUp() {
        ClassLoader loader = PDFController.class.getClassLoader();
        URL url = loader.getResource("oscar/form/prop/bpmh_template_marked.pdf");

        pdfController = new PDFController(url.getPath());
        pdfController.setOutputPath("/var/lib/CarlosDocument");

        demographic = new Demographic();
        demographic.setDemographicNo(12345);
        demographic.setFirstName("Dennis");
        demographic.setLastName("Warren");
        demographic.setHin("9374636728674");
        demographic.setEffDate(new Date());

        BpmhDrug bpmhDrug1 = new BpmhDrug();
        bpmhDrug1.setGenericName("GENERIC DRUG");
        bpmhDrug1.setWhy("This is a description.");
        bpmhDrug1.setWhat("chicken butt");

        BpmhDrug bpmhDrug2 = new BpmhDrug();
        bpmhDrug2.setGenericName("DRUG NAME");
        bpmhDrug2.setWhy("take this drug daily");

        List<BpmhDrug> bpmhDrugList = new ArrayList<>();
        bpmhDrugList.add(bpmhDrug1);
        bpmhDrugList.add(bpmhDrug2);

        data = new BpmhForm2Bean();
        data.setDemographicNo("2345");
        data.setFamilyDrName("Dr. Who");
        data.setDemographic(demographic);
        data.setDrugs(bpmhDrugList);
    }

    @Test
    @DisplayName("should return configured output path")
    void shouldReturnOutputPath_whenSet() {
        assertThat(pdfController.getOutputPath()).isEqualTo("/var/lib/CarlosDocument");
    }

    @Test
    void shouldRemoveIncompleteMedicationHistoryPdf_whenTheFormFontCannotBeLoaded(@TempDir Path output) {
        pdfController.setContinueInstructions(true);
        pdfController.setOutputPath(output.toString());
        try (var fonts = mockStatic(PdfFonts.class)) {
            fonts.when(() -> PdfFonts.formFieldFont(BaseFont.HELVETICA))
                    .thenThrow(new IOException("Font unavailable"));

            assertThatThrownBy(() -> pdfController.writeDataToPDF(data, new String[]{"1"}, "SYNTHETIC"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("BPMH form field font could not be loaded");
        }
        assertThat(output).isEmptyDirectory();
    }

    @Test
    void shouldRefuseAnIncompleteHistoryTemplate_whenItCannotPrintTheOtcReview(@TempDir Path directory)
            throws Exception {
        Path incomplete = directory.resolve("without-otc-review.pdf");
        try (var reader = new PdfReader(Files.readAllBytes(pdfController.getFilePath().toPath()));
             var stream = Files.newOutputStream(incomplete);
             var stamper = new PdfStamper(reader, stream)) {
            assertThat(stamper.getAcroFields().removeField("otcReviewed")).isTrue();
        }
        var controller = new PDFController(incomplete.toString());
        Path output = Files.createDirectory(directory.resolve("generated"));
        controller.setOutputPath(output.toString());
        controller.setContinueInstructions(true);
        data.setConfirm(true);

        assertThatThrownBy(() -> controller.writeDataToPDF(data, new String[]{"1"}, "SYNTHETIC"))
                .isInstanceOf(IllegalStateException.class).hasMessage("BPMH template is missing the OTC review checkbox");
        assertThat(output).isEmptyDirectory();
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing normal appearance", "no checked state", "ambiguous checked state",
            "checked state without artwork"})
    void shouldPrintOnlyAnUncheckedReview_whenTheTemplateHasNoUniqueVisibleMark(
            String fault, @TempDir Path directory) throws Exception {
        Path incomplete = directory.resolve("without-checkbox-appearance.pdf");
        Path original = pdfController.getFilePath().toPath();
        PDRectangle box;
        try (var template = Loader.loadPDF(Files.readAllBytes(original))) {
            var checkbox = template.getDocumentCatalog().getAcroForm().getField("otcReviewed");
            box = checkbox.getWidgets().getFirst().getRectangle();
            for (var widget : checkbox.getWidgets()) {
                var normal = widget.getCOSObject().getCOSDictionary(COSName.AP).getCOSDictionary(COSName.N);
                switch (fault) {
                    case "missing normal appearance" -> widget.getCOSObject().removeItem(COSName.AP);
                    case "no checked state" -> normal.removeItem(COSName.getPDFName("Yes"));
                    case "ambiguous checked state" -> normal.setItem(COSName.getPDFName("Another"),
                            normal.getItem(COSName.getPDFName("Yes")));
                    case "checked state without artwork" -> normal.setItem(COSName.getPDFName("Yes"), COSName.getPDFName("Missing"));
                    default -> throw new AssertionError(fault);
                }
            }
            template.save(incomplete.toFile());
        }
        var controller = new PDFController(incomplete.toString());
        Path output = Files.createDirectory(directory.resolve("generated"));
        controller.setOutputPath(output.toString());
        controller.setContinueInstructions(true);
        data.setConfirm(true);

        assertThatThrownBy(() -> controller.writeDataToPDF(data, new String[]{"1"}, "SYNTHETIC"))
                .isInstanceOf(IllegalStateException.class).hasMessage("BPMH OTC review checkbox could not be filled");
        assertThat(output).isEmptyDirectory();

        int[] unchecked = printedOtcBox(incomplete, output, box, false);
        assertThat(unchecked).isNotEqualTo(printedOtcBox(original, directory, box, true));
        if (!"missing normal appearance".equals(fault)) {
            assertThat(unchecked).containsExactly(printedOtcBox(original, directory, box, false));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPrintTheSameOtcCheckmark_whenTheTemplateUsesADifferentOnState(
            boolean implicitOff, @TempDir Path directory) throws Exception {
        Path original = pdfController.getFilePath().toPath();
        Path alternate = directory.resolve("alternate-checkbox.pdf");
        PDRectangle box;
        try (var template = Loader.loadPDF(Files.readAllBytes(original))) {
            var widget = template.getDocumentCatalog().getAcroForm().getField("otcReviewed").getWidgets().getFirst();
            box = widget.getRectangle();
            var drawings = widget.getCOSObject().getCOSDictionary(COSName.AP).getCOSDictionary(COSName.N);
            if (implicitOff) drawings.removeItem(COSName.getPDFName("Off"));
            var yes = COSName.getPDFName("Yes");
            drawings.setItem(COSName.getPDFName("Checked"), drawings.getItem(yes));
            drawings.removeItem(yes);
            template.save(alternate.toFile());
        }
        int[] originalOff = printedOtcBox(original, directory, box, false);
        int[] originalOn = printedOtcBox(original, directory, box, true);
        assertThat(originalOn).isNotEqualTo(originalOff);
        int[] alternateOff = printedOtcBox(alternate, directory, box, false);
        assertThat(alternateOff).isNotEqualTo(originalOn);
        if (!implicitOff) assertThat(alternateOff).containsExactly(originalOff);
        assertThat(printedOtcBox(alternate, directory, box, true)).containsExactly(originalOn);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPrintEveryCopyOfTheOtcReviewOnlyWhenTheirMarksAgree(boolean sameMark, @TempDir Path directory)
            throws Exception {
        Path templatePath = directory.resolve("repeated-checkbox.pdf");
        PDRectangle firstBox;
        PDRectangle secondBox;
        try (var template = Loader.loadPDF(pdfController.getFilePath())) {
            var form = template.getDocumentCatalog().getAcroForm();
            var original = form.getField("otcReviewed");
            var oldWidget = original.getWidgets().getFirst();
            var states = oldWidget.getCOSObject().getCOSDictionary(COSName.AP).getCOSDictionary(COSName.N);
            firstBox = oldWidget.getRectangle();
            secondBox = new PDRectangle(firstBox.getUpperRightX() + 5, firstBox.getLowerLeftY(),
                    firstBox.getWidth(), firstBox.getHeight());
            var secondStates = new COSDictionary(states);
            if (!sameMark) {
                var yes = COSName.getPDFName("Yes");
                secondStates.setItem(COSName.getPDFName("Checked"), secondStates.getItem(yes));
                secondStates.removeItem(yes);
            }
            var page = template.getPage(0);
            var checkbox = new PDCheckBox(form);
            checkbox.setPartialName("otcReviewed");
            checkbox.getCOSObject().setItem(COSName.V, COSName.Off);
            var first = reviewWidget(page, firstBox, states);
            var second = reviewWidget(page, secondBox, secondStates);
            checkbox.setWidgets(List.of(first, second));
            var fields = form.getFields();
            fields.removeIf(field -> "otcReviewed".equals(field.getFullyQualifiedName()));
            fields.add(checkbox);
            form.setFields(fields);
            var annotations = page.getAnnotations();
            annotations.removeIf(annotation -> annotation.getCOSObject() == oldWidget.getCOSObject());
            annotations.add(first);
            annotations.add(second);
            page.setAnnotations(annotations);
            template.save(templatePath.toFile());
        }

        Path output = Files.createDirectory(directory.resolve("generated"));
        if (sameMark) {
            for (var box : List.of(firstBox, secondBox)) {
                int[] unchecked = printedOtcBox(templatePath, output, box, false);
                assertThat(printedOtcBox(templatePath, output, box, true)).isNotEqualTo(unchecked);
            }
        } else {
            assertThatThrownBy(() -> printedOtcBox(templatePath, output, firstBox, true))
                    .isInstanceOf(IllegalStateException.class).hasMessage("BPMH OTC review checkbox could not be filled");
            assertThat(output).isEmptyDirectory();
        }
    }

    private static PDAnnotationWidget reviewWidget(PDPage page, PDRectangle box, COSDictionary states) {
        var widget = new PDAnnotationWidget();
        widget.setPage(page);
        widget.setRectangle(box);
        widget.setPrinted(true);
        var appearance = new COSDictionary();
        appearance.setItem(COSName.N, states);
        widget.getCOSObject().setItem(COSName.AP, appearance);
        widget.getCOSObject().setItem(COSName.AS, COSName.Off);
        return widget;
    }

    private int[] printedOtcBox(Path template, Path directory, PDRectangle box,
                                boolean reviewed) throws Exception {
        var controller = new PDFController(template.toString());
        controller.setOutputPath(directory.toString());
        controller.setContinueInstructions(true);
        data.setConfirm(reviewed);
        controller.writeDataToPDF(data, new String[]{"1"}, "SYNTHETIC");
        try (var pdf = Loader.loadPDF(Files.readAllBytes(Path.of(controller.getOutputPath())))) {
            var rendered = new PDFRenderer(pdf).renderImageWithDPI(0, 144);
            float top = pdf.getPage(0).getCropBox().getUpperRightY();
            int x = (int) Math.floor(box.getLowerLeftX() * 2);
            int y = (int) Math.floor((top - box.getUpperRightY()) * 2);
            int width = (int) Math.ceil(box.getUpperRightX() * 2) - x;
            int height = (int) Math.ceil((top - box.getLowerLeftY()) * 2) - y;
            return rendered.getRGB(x, y, width, height, null, 0, width);
        }
    }

    @Test
    @DisplayName("should return PDF template filename from input path")
    void shouldReturnTemplateFilename_fromInputPath() {
        assertThat(pdfController.getFilePath().getName()).isEqualTo("bpmh_template_marked.pdf");
    }

    @Test
    @DisplayName("should invoke getter methods on demographic object via reflection")
    void shouldInvokeGetterMethods_onDemographicObject() {
        pdfController.setDataObject(demographic);
        assertThat(pdfController.invokeValue("firstName")).isEqualTo("Dennis");
        assertThat(pdfController.invokeValue("hin")).isEqualTo("9374636728674");
    }

    @Test
    @DisplayName("should return null for missing getter methods")
    void shouldReturnNull_forMissingGetterMethods() {
        Map<String, Method> getterMethods = PDFController.getGetterMethods(data);
        assertThat(PDFController.invokeValue("democratic.fakemethod", getterMethods, data)).isNull();
        assertThat(PDFController.invokeValue("fakemethod", getterMethods, data)).isNull();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldRenderUnicodeInAnOrdinaryTemplateFieldWithEitherContinuationSetting(boolean continued, @TempDir Path output)
            throws Exception {
        data.setFamilyDrPhone("Тест 123");
        byte[] bytes = renderInstructions(output, List.of("Take daily"), continued);
        try (var pdf = Loader.loadPDF(bytes)) {
            assertThat(new PDFTextStripper().getText(pdf)).contains("Тест 123");
        }
    }

    @Test
    void shouldContinueTheActualClippedInstructionWithItsMedicationAndDirections(@TempDir Path output) throws Exception {
        String instruction = "FAKE-PW1234567890abcdef continue at discharge";
        byte[] bytes = renderInstructions(output, List.of(instruction), true);
        try (var pdf = Loader.loadPDF(bytes)) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(2);
            PDFTextStripper first = new PDFTextStripper(); first.setEndPage(1);
            assertThat(first.getText(pdf)).contains("See instructions #1");
            String continuation = continuationTextAndCheckGeometry(bytes);
            assertThat(compact(continuation)).contains(compact(instruction));
            assertThat(continuation).contains("FAKE medication 1 20 mg", "Take 1 tablet by mouth daily", "Instruction #1:");
        }
    }

    @Test
    void shouldPaginateLongClinicalTextAndUnbrokenUnicodeWithoutShrinking(@TempDir Path output) throws Exception {
        String clinical = "Take 1 tablet by mouth with breakfast; hold if dizzy and contact the pharmacist. ".repeat(180) + " END-CLINICAL";
        String unicode = "Nguyễn Łukasz ≥ 5 中文 用藥指示 " + "LONGIDENTIFIER1234567890".repeat(30) + " 結束 END-UNICODE";
        byte[] bytes = renderInstructions(output, List.of(clinical, unicode), true);
        try (var pdf = Loader.loadPDF(bytes)) { assertThat(pdf.getNumberOfPages()).isGreaterThan(3); }
        String text = compact(continuationTextAndCheckGeometry(bytes));
        assertThat(text).contains(compact(clinical), compact(unicode));
    }

    @Test
    void shouldKeepShortInstructionsInTheExistingRowsAtReadableSize(@TempDir Path output) throws Exception {
        byte[] bytes = renderInstructions(output, List.of("With food", ""), true);
        try (var pdf = Loader.loadPDF(bytes)) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(1);
            assertThat(new PDFTextStripper().getText(pdf)).contains("With food").doesNotContain("See instructions");
            Positions positions = new Positions(); positions.getText(pdf);
            assertThat(positions.glyphs.stream().filter(g -> g.getXDirAdj() > 490 && g.getUnicode().contains("W")))
                    .isNotEmpty().allSatisfy(g -> assertThat(g.getFontSizeInPt()).isGreaterThanOrEqualTo(7));
        }
    }

    @Test
    void shouldLeaveTheSharedClinicalFontSubset_afterFillingInstructionFields(@TempDir Path output) throws Exception {
        // The instruction fields' appearance turns subsetting off on its font. Before the field font
        // was a private copy, one BPMH print made every later PDF in the JVM embed whole DejaVu Sans.
        renderInstructions(output, List.of("With food", ""), true);
        assertThat(io.github.carlos_emr.carlos.commn.printing.PdfFonts
                        .getFont(org.openpdf.text.pdf.BaseFont.HELVETICA, 10).getBaseFont().isSubset())
                .isTrue();
    }

    @Test
    void shouldNamePatientWithoutRecordNumber_onEveryContinuationPage(@TempDir Path output) throws Exception {
        String clinical = "Take 1 tablet by mouth with breakfast; hold if dizzy and contact the pharmacist. ".repeat(120);
        byte[] bytes = renderInstructions(output, List.of(clinical), true);
        try (var pdf = Loader.loadPDF(bytes)) {
            assertThat(pdf.getNumberOfPages()).isGreaterThan(2);
            for (int page = 2; page <= pdf.getNumberOfPages(); page++) {
                PDFTextStripper stripper = new PDFTextStripper(); stripper.setStartPage(page); stripper.setEndPage(page);
                String text = stripper.getText(pdf);
                assertThat(text).contains("BPMH medication instruction notes (continued)", "Patient: Warren, Dennis");
                assertThat(text).doesNotContain("2345").doesNotContain("12345");
            }
        }
    }

    @Test
    void shouldLeaveContinuationDisabledForCallersThatDoNotOptIn(@TempDir Path output) throws Exception {
        byte[] bytes = renderInstructions(output, List.of("FAKE-PW1234567890abcdef continue at discharge"), false);
        try (var pdf = Loader.loadPDF(bytes)) { assertThat(pdf.getNumberOfPages()).isEqualTo(1); }
    }

    @ParameterizedTest
    @CsvSource({"recordedMinimumOnly,Recorded minimum,Maximum unconfirmed.", "recordedMaximumOnly,Recorded maximum,Minimum unconfirmed."})
    void shouldPrintUnconfirmedDirectionsOnPageOneAndContinuation_whenOnlyOneDoseBoundWasRecorded(
            String savedField, String recordedLabel, String missingBoundLabel, @TempDir Path output) throws Exception {
        String snapshot = "[{\"what\":\"FAKE reviewed medicine\",\"how\":\"\",\"" + savedField + "\":\"2 TAB\","
                + "\"patientReportedUse\":\"One tablet with supper\"}]";
        var row = (BpmhDrug) io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.util.JsonUtil
                .jsonToPojoList(snapshot, BpmhDrug.class).getFirst();
        BpmhDrug missing = new BpmhDrug();
        missing.setId("14");
        missing.setWhat("FAKE chart medicine");
        missing.setHow("");
        BpmhDrug reported = new BpmhDrug();
        reported.setReportedMedication("FAKE reported medicine");
        reported.setHow("");
        data.setDrugs(List.of(row, missing, reported));
        assertThat(reported.getHowForPrint()).isEmpty();
        pdfController.setContinueInstructions(true);
        pdfController.setOutputPath(output.toString());
        pdfController.writeDataToPDF(data, new String[]{"1"}, "FAKE-UNCONFIRMED");
        byte[] bytes = Files.readAllBytes(Path.of(pdfController.getOutputPath()));
        try (var pdf = Loader.loadPDF(bytes)) {
            PDFTextStripper first = new PDFTextStripper();
            first.setEndPage(1);
            assertThat(first.getText(pdf)).contains("Directions unconfirmed", "Unavailable").doesNotContain("Take 2");
            // Extract the actual flattened text at the chart, patient-reported and unused cell positions.
            try (var template = Loader.loadPDF(pdfController.getFilePath())) {
                var regions = new org.apache.pdfbox.text.PDFTextStripperByArea();
                var formFields = template.getDocumentCatalog().getAcroForm();
                float height = pdf.getPage(0).getMediaBox().getHeight();
                for (int index = 1; index <= 3; index++) {
                    var field = formFields.getField("drugs#" + index + ".how");
                    if (field == null) field = formFields.getField("drug#" + index + ".how");
                    var bounds = field.getWidgets().getFirst().getRectangle();
                    regions.addRegion("row" + index, new java.awt.geom.Rectangle2D.Float(bounds.getLowerLeftX(),
                            height - bounds.getUpperRightY(), bounds.getWidth(), bounds.getHeight()));
                }
                regions.extractRegions(pdf.getPage(0));
                assertThat(regions.getTextForRegion("row1")).contains("Unavailable");
                assertThat(regions.getTextForRegion("row2").replace('\u00A0', ' ')).isBlank();
                assertThat(regions.getTextForRegion("row3").replace('\u00A0', ' ')).isBlank();
            }
        }
        assertThat(continuationTextAndCheckGeometry(bytes))
                .contains(recordedLabel + ": 2 TAB", missingBoundLabel, "Patient-reported use: One tablet with supper")
                .doesNotContain("Take 2");
    }

    @Test
    void shouldPrintBothClinicianNamesUnderTheirOwnHeadings_whenTheyOverflowTheFirstPage(@TempDir Path output) throws Exception {
        String familyName = "Synthetic Family Physician\rSecond Family Line";
        data.setFamilyDrName(familyName);
        var provider = new Provider();
        provider.setFirstName("Synthetic Prescriber");
        provider.setLastName("Distinct " + "Long Provider Name ".repeat(6) + "End");
        data.setProvider(provider);
        byte[] bytes = renderInstructions(output, List.of("Take daily"), true);

        try (var pdf = Loader.loadPDF(bytes)) {
            var first = new PDFTextStripper();
            first.setEndPage(1);
            assertThat(first.getText(pdf)).contains("See provider notes");
        }
        String continued = compact(continuationTextAndCheckGeometry(bytes));
        assertThat(continued).contains(compact("Family physician:" + familyName),
                compact("Provider:" + provider.getFormattedName()));
    }

    @Test
    void shouldPrintBothHistoricalDispensingQuantitiesForReconciliation(@TempDir Path output) throws Exception {
        BpmhDrug row = new BpmhDrug();
        row.setWhat("Review medicine");
        row.setRepeat("2");
        row.setSpecial("Take as directed\nQty:2 bottles Repeats:0");
        row.usePrescriptionDirections(null, null, null, "3", "bottles");
        data.setDrugs(List.of(row));
        pdfController.setContinueInstructions(true);
        pdfController.setOutputPath(output.toString());
        pdfController.writeDataToPDF(data, new String[]{"1"}, "FAKE-DISPENSING");
        try (var pdf = Loader.loadPDF(Files.readAllBytes(Path.of(pdfController.getOutputPath())))) {
            String printed = new PDFTextStripper().getText(pdf).replaceAll("\\s+", " ");
            assertThat(printed).contains("Verify dispensing quantity.", "Written: 2 bottles", "Chart: 3 bottles", "Verify repeats.", "Written: 0.", "Chart: 2.");
        }
    }

    @Test
    void shouldPrintEveryMedicationAndReason_whenRowsOverflowWithoutNotes(@TempDir Path output) throws Exception {
        byte[] bytes = renderInstructions(output, java.util.Collections.nCopies(25, null), true);
        try (var pdf = Loader.loadPDF(bytes)) {
            PDFTextStripper first = new PDFTextStripper();
            first.setEndPage(1);
            assertThat(first.getText(pdf)).contains("Page 1 of " + pdf.getNumberOfPages(), "Medication notes continue on page");
        }
        String continued = continuationTextAndCheckGeometry(bytes);
        for (int i = 18; i <= 25; i++) {
            assertThat(continued).contains("FAKE medication " + i + " 20 mg", "Reason: reason " + i);
        }
        assertThat(continued).doesNotContain("null");
    }

    @Test
    void shouldContinueOverflowingAllergiesNotesUnicodePatientAndReportedMedicine_withoutClipping(@TempDir Path output) throws Exception {
        demographic.setFirstName("Nguyễn");
        demographic.setLastName("中文名");
        demographic.setYearOfBirth("1985");
        demographic.setMonthOfBirth("04");
        demographic.setDateOfBirth("12");
        data.setAllergiesString("Penicillin — anaphylaxis\nSulfa — rash\n中文過敏反應");
        data.setNote("Line 1 summary\nLine 2 summary\nLine 3 summary\nLine 4 summary\nLine 5 summary\nLine 6 overflow note 中文");

        BpmhDrug reported = new BpmhDrug();
        reported.setReportedMedication("OTC Ibuprofen 200 mg");
        reported.setPatientReportedUse("Takes 1 tablet with dinner");
        reported.setWhy("Knee pain");
        reported.setInstruction("Review with physician");
        data.setDrugs(List.of(reported));

        pdfController.setContinueInstructions(true);
        pdfController.setOutputPath(output.toString());
        pdfController.writeDataToPDF(data, new String[]{"1"}, "FAKE-SECTION");
        byte[] bytes = Files.readAllBytes(Path.of(pdfController.getOutputPath()));
        try (var pdf = Loader.loadPDF(bytes)) {
            assertThat(pdf.getNumberOfPages()).isGreaterThan(1);
            PDFTextStripper first = new PDFTextStripper();
            first.setEndPage(1);
            String page1 = first.getText(pdf);
            assertThat(page1).contains("See instructions #1", "Page 1 of " + pdf.getNumberOfPages(), "See allergies (continued)", "See notes (continued)", "See patient details (continued)");
            PDFTextStripper rest = new PDFTextStripper();
            rest.setStartPage(2);
            String continuation = rest.getText(pdf);
            assertThat(continuation).contains(
                    "DOB 1985-04-12",
                    "Allergies:", "Penicillin", "中文過敏反應",
                    "Notes:", "Line 6 overflow note 中文",
                    "Patient name:", "Nguyễn",
                    "Patient-reported medicine", "Patient-reported use: Takes 1 tablet with dinner");
        }
    }

    @Test
    void shouldPrintTheRecordedDirectionsAndPharmacyNote_whenTheyShareTheLastLine(@TempDir Path output) throws Exception {
        var drug = new BpmhDrug();
        drug.setGenericName("Test medication");
        drug.setQuantity("7");
        drug.setRepeat("0");
        drug.setSpecial("Test medication\nTake one daily\nDo not crush\nDo not crush\nQty:7 tablets Repeats:0");
        drug.usePrescriptionDirections("Test medication", "Do not crush", null, false, "tablets");
        drug.setInstruction("Do not crush");
        drug.setPatientReportedUse("Takes it at breakfast");
        data.setDrugs(List.of(drug));
        pdfController.setContinueInstructions(true);
        pdfController.setOutputPath(output.toString());
        pdfController.writeDataToPDF(data, new String[]{"1"}, "FAKE-INSTRUCTIONS");
        byte[] bytes = Files.readAllBytes(Path.of(pdfController.getOutputPath()));
        assertThat(compact(continuationTextAndCheckGeometry(bytes)))
                .contains(compact("Recorded directions: Take one daily Do not crush "
                        + "Patient-reported use: Takes it at breakfast Do not crush"));
    }

    @Test
    void shouldKeepEmptyAndShortInstructionCellsOnPageOne_whenOnlyOtherRowFieldsOverflow(@TempDir Path output) throws Exception {
        BpmhDrug multiReason = new BpmhDrug();
        multiReason.setWhat("atorvastatin 20 mg tablet");
        multiReason.setHow("Take 1 tablet daily");
        multiReason.setWhy("Hyperlipidemia\nCoronary artery disease");
        multiReason.setInstruction("");

        BpmhDrug taperWithShortNote = new BpmhDrug();
        taperWithShortNote.setWhat("prednisone 5 mg tablet");
        taperWithShortNote.setHow("Take 4 tablets daily for 3 days\nThen take 2 tablets daily for 3 days");
        taperWithShortNote.setWhy("Asthma flare");
        taperWithShortNote.setInstruction("With food");

        data.setDrugs(new ArrayList<>(List.of(multiReason, taperWithShortNote)));
        data.setNote("FAKE preserved note");
        pdfController.setContinueInstructions(true);
        pdfController.setOutputPath(output.toString());
        pdfController.writeDataToPDF(data, new String[]{"1"}, "FAKE-UNIT");
        byte[] bytes = Files.readAllBytes(Path.of(pdfController.getOutputPath()));

        try (var pdf = Loader.loadPDF(bytes)) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(2);
            PDFTextStripper first = new PDFTextStripper();
            first.setEndPage(1);
            String pageOne = first.getText(pdf);
            assertThat(pageOne).contains("See #1", "See #2", "With food")
                    .doesNotContain("See instructions #1")
                    .doesNotContain("See instructions #2");
        }
        String continued = continuationTextAndCheckGeometry(bytes);
        assertThat(continued).contains("Hyperlipidemia", "Coronary artery disease",
                "Take 4 tablets daily for 3 days", "Then take 2 tablets daily for 3 days", "With food");
    }

    @Test
    void shouldFillRowNineWhyFieldOnPageOne_withoutSpuriousContinuationPage(@TempDir Path output) throws Exception {
        List<BpmhDrug> drugs = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            BpmhDrug drug = new BpmhDrug();
            drug.setWhat("Drug " + (i + 1));
            drug.setHow("Take 1 tab daily\r\n");
            drug.setWhy("Reason " + (i + 1));
            drug.setInstruction(i == 0 ? "With food\n" : "");
            drugs.add(drug);
        }
        data.setDrugs(drugs);
        pdfController.setContinueInstructions(true);
        pdfController.setOutputPath(output.toString());
        pdfController.writeDataToPDF(data, new String[]{"1"}, "FAKE-NINE");
        byte[] bytes = Files.readAllBytes(Path.of(pdfController.getOutputPath()));

        try (var pdf = Loader.loadPDF(bytes)) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(1);
            String pageOne = new PDFTextStripper().getText(pdf);
            assertThat(pageOne).contains("Reason 8", "Reason 9", "With food")
                    .doesNotContain("See #9");
        }
    }

    @Test
    void shouldRejectNullMedicationRowCleanupTempFileAndGuardContinuationProgress(@TempDir Path output) throws Exception {
        data.setDrugs(java.util.Collections.singletonList(null));
        pdfController.setContinueInstructions(true);
        pdfController.setOutputPath(output.toString());
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> pdfController.writeDataToPDF(data, new String[]{"1"}, "FAKE-NULL-ROW"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("empty row");
        assertThat(output.toFile().listFiles()).isEmpty();

        PDFController.ensureContinuationMadeProgress(org.openpdf.text.pdf.ColumnText.NO_MORE_TEXT, 0);
        PDFController.ensureContinuationMadeProgress(org.openpdf.text.pdf.ColumnText.NO_MORE_COLUMN, 1);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> PDFController.ensureContinuationMadeProgress(org.openpdf.text.pdf.ColumnText.NO_MORE_COLUMN, 0))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("could not fit");

        String templatePath = PDFController.class.getClassLoader()
                .getResource("oscar/form/prop/bpmh_template_marked.pdf").getPath();

        // Null drugs list returns cleanly with page 1 rendered.
        PDFController nullDrugsController = new PDFController(templatePath);
        nullDrugsController.setContinueInstructions(true);
        nullDrugsController.setOutputPath(output.toString());
        BpmhForm2Bean nullDrugsBean = new BpmhForm2Bean();
        nullDrugsBean.setDemographic(demographic);
        nullDrugsBean.setDrugs(null);
        nullDrugsController.writeDataToPDF(nullDrugsBean, new String[]{"1"}, "FAKE-NULL-DRUGS");
        assertThat(Path.of(nullDrugsController.getOutputPath())).exists();

        // Overflowing reason ("why") triggers "See #1" continuation marker on page 1.
        PDFController whyOverflowController = new PDFController(templatePath);
        whyOverflowController.setContinueInstructions(true);
        whyOverflowController.setOutputPath(output.toString());
        BpmhDrug longWhyDrug = new BpmhDrug();
        longWhyDrug.setWhat("Metformin 500 mg");
        longWhyDrug.setHow("Take 1 tablet daily");
        longWhyDrug.setWhy("Type 2 diabetes mellitus with prolonged multi-word clinical indication exceeding box width");
        BpmhForm2Bean longWhyBean = new BpmhForm2Bean();
        longWhyBean.setDemographic(demographic);
        longWhyBean.setDrugs(List.of(longWhyDrug));
        whyOverflowController.writeDataToPDF(longWhyBean, new String[]{"1"}, "FAKE-WHY-OVERFLOW");
        try (var pdf = Loader.loadPDF(Files.readAllBytes(Path.of(whyOverflowController.getOutputPath())))) {
            assertThat(pdf.getNumberOfPages()).isGreaterThan(1);
            PDFTextStripper p1 = new PDFTextStripper();
            p1.setEndPage(1);
            assertThat(p1.getText(pdf)).contains("See #1");
        }

        // Missing template throws when continueInstructions=true and warns silently when false.
        PDFController missingTemplateStrict = new PDFController();
        missingTemplateStrict.setContinueInstructions(true);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> missingTemplateStrict.writeDataToPDF(null, output.toString(), nullDrugsBean, new String[]{"1"}, "FAKE-MISSING"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("template");

        PDFController missingTemplateLenient = new PDFController();
        missingTemplateLenient.setContinueInstructions(false);
        missingTemplateLenient.writeDataToPDF(null, output.toString(), nullDrugsBean, new String[]{"1"}, "FAKE-MISSING-LENIENT");
    }

    @Test
    void shouldMarkRowNineWhyOverflowWithSeeNine_whenRowNineReasonWraps(@TempDir Path output) throws Exception {
        List<BpmhDrug> drugs = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            BpmhDrug drug = new BpmhDrug();
            drug.setWhat("Drug " + (i + 1));
            drug.setHow(i == 0 ? "Take 1 tab\rwith food" : "Take 1 tab daily");
            drug.setWhy(i == 0 ? "" : (i == 8 ? "Hyperlipidemia\nCoronary artery disease" : "Reason " + (i + 1)));
            drug.setInstruction("");
            drugs.add(drug);
        }
        data.setDrugs(drugs);
        pdfController.setContinueInstructions(true);
        pdfController.setOutputPath(output.toString());
        pdfController.writeDataToPDF(data, new String[]{"1"}, "FAKE-NINE-OVERFLOW");
        byte[] bytes = Files.readAllBytes(Path.of(pdfController.getOutputPath()));

        try (var pdf = Loader.loadPDF(bytes)) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(2);
            PDFTextStripper first = new PDFTextStripper();
            first.setEndPage(1);
            assertThat(first.getText(pdf)).contains("Reason 8", "See #9")
                    .doesNotContain("See instructions #9");
        }
        String continued = continuationTextAndCheckGeometry(bytes);
        assertThat(continued).contains("Instruction #9: Drug 9", "Hyperlipidemia", "Coronary artery disease");
    }

    @Test
    void shouldKeepParentheticalDosingAndClinicalWordsInPdf_whenRenderedFromBpmhForm2Handler(@TempDir Path output) throws Exception {
        io.github.carlos_emr.carlos.commn.model.Drug withParenthetical = new io.github.carlos_emr.carlos.commn.model.Drug();
        withParenthetical.setId(71);
        withParenthetical.setCustomName("FAKE warfarin");
        withParenthetical.setQuantity("7");
        withParenthetical.setUnitName("tablets");
        withParenthetical.setSpecial("Take 1 tablet daily\nQty: 7 tablets (1 daily) Repeats: 0");

        io.github.carlos_emr.carlos.commn.model.Drug withHold = new io.github.carlos_emr.carlos.commn.model.Drug();
        withHold.setId(72);
        withHold.setCustomName("FAKE metformin");
        withHold.setQuantity("7");
        withHold.setUnitName("tablets");
        withHold.setSpecial("Take 1 tablet daily\nQty: 7 hold Repeats: 0");

        io.github.carlos_emr.carlos.commn.model.Drug validControl = new io.github.carlos_emr.carlos.commn.model.Drug();
        validControl.setId(73);
        validControl.setCustomName("FAKE amoxicillin");
        validControl.setQuantity("1");
        validControl.setUnitName("bottle");
        validControl.setSpecial("Take 5 mL three times daily\nQty: 1 bottle (120 mL) Repeats: 0");

        io.github.carlos_emr.carlos.commn.model.Drug french = new io.github.carlos_emr.carlos.commn.model.Drug();
        french.setId(74);
        french.setQuantity("1/2");
        french.setUnitName("flacon");
        french.setSpecialInstruction("Préparer une plaquette");
        french.setBrandName("Example 5 mIU");
        french.setDosage("5");
        french.setUnit("MIU");
        french.setDrugForm("TAB");
        var withFraction = new io.github.carlos_emr.carlos.commn.model.Drug();
        withFraction.setId(75);
        withFraction.setCustomName("Example 1/2mg");
        withFraction.setDosage("2.0");
        withFraction.setUnit("mg");
        withFraction.setDrugForm("TAB");
        french.setSpecial("Prendre 5 mL une fois par jour\r\nPréparer une plaquette\r\nQté/Mitte:1/2 flacon\r\nRépétitions:0 No Subs\r\nLU Code: 123\r\n");

        io.github.carlos_emr.carlos.commn.dao.DrugDao drugDao = org.mockito.Mockito.mock(
                io.github.carlos_emr.carlos.commn.dao.DrugDao.class);
        org.mockito.Mockito.when(drugDao.findByDemographicId(12345, false))
                .thenReturn(List.of(withParenthetical, withHold, validControl, french, withFraction));
        io.github.carlos_emr.carlos.commn.dao.DrugReasonDao drugReasonDao = org.mockito.Mockito.mock(
                io.github.carlos_emr.carlos.commn.dao.DrugReasonDao.class);
        org.mockito.Mockito.when(drugReasonDao.getReasonsForDrugID(
                        org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.eq(true)))
                .thenReturn(List.of());

        io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.business.BpmhForm2Handler handler =
                new io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.business.BpmhForm2Handler();
        handler.setBpmhFormBean(data);
        handler.setDrugDao(drugDao);
        handler.setDrugReasonDao(drugReasonDao);
        handler.setDemographicNo(12345);
        handler.setFormBeanDrugList(null);
        assertThat(handler.getBpmhFormBean().getDrugs()).extracting(BpmhDrug::getWhat)
                .contains("FAKE warfarin", "Example 5 mIU 5 MIU TAB", "Example 1/2mg 2.0 mg TAB");
        assertThat(handler.getBpmhFormBean().getDrugs()).extracting(BpmhDrug::getHow)
                .contains("Prendre 5 mL une fois par jour");

        pdfController.setContinueInstructions(true);
        pdfController.setOutputPath(output.toString());
        pdfController.writeDataToPDF(handler.getBpmhFormBean(), new String[]{"1"}, "FAKE-CLINICAL-FOOTER");
        byte[] bytes = Files.readAllBytes(Path.of(pdfController.getOutputPath()));

        try (var pdf = Loader.loadPDF(bytes)) {
            String fullText = new PDFTextStripper().getText(pdf);
            assertThat(fullText)
                    .contains("FAKE warfarin", "Example 5 mIU 5 MIU TAB", "Example 1/2mg 2.0 mg TAB")
                    .contains("Qty: 7 tablets (1 daily) Repeats: 0")
                    .contains("Qty: 7 hold Repeats: 0")
                    .contains("Take 5 mL three times daily")
                    .contains("Prendre 5 mL une fois par jour")
                    .doesNotContain("1 bottle (120 mL)", "Préparer une plaquette", "Qté/Mitte:", "Répétitions:", "LU Code: 123");
        }
    }

    private byte[] renderInstructions(Path output, List<String> instructions, boolean continueInstructions) throws IOException {
        List<BpmhDrug> drugs = new ArrayList<>();
        for (int i = 0; i < instructions.size(); i++) {
            BpmhDrug drug = new BpmhDrug();
            drug.setWhat("FAKE medication " + (i + 1) + " 20 mg");
            drug.setHow("Take 1 tablet by mouth daily");
            drug.setWhy("reason " + (i + 1));
            drug.setInstruction(instructions.get(i));
            drugs.add(drug);
        }
        data.setDrugs(drugs);
        data.setNote("FAKE preserved note");
        pdfController.setContinueInstructions(continueInstructions);
        pdfController.setOutputPath(output.toString());
        pdfController.writeDataToPDF(data, new String[]{"1"}, "FAKE-UNIT");
        return Files.readAllBytes(Path.of(pdfController.getOutputPath()));
    }

    private String continuationTextAndCheckGeometry(byte[] bytes) throws Exception {
        StringBuilder text = new StringBuilder();
        try (var pdf = Loader.loadPDF(bytes); PdfReader reader = new PdfReader(bytes)) {
            assertThat(pdf.getNumberOfPages()).isGreaterThan(1);
            for (int page = 2; page <= pdf.getNumberOfPages(); page++) {
                Positions positions = new Positions(); positions.setStartPage(page); positions.setEndPage(page);
                String pageText = positions.getText(pdf);
                assertThat(pageText).contains("BPMH medication instruction notes");
                text.append(pageText.replaceAll("BPMH medication instruction notes[^\\n]*\\n", "")
                        .replaceAll("Patient: [^\\n]*\\n", ""));
                assertThat(positions.glyphs).isNotEmpty().allSatisfy(glyph -> {
                    assertThat(glyph.getFontSizeInPt()).isGreaterThanOrEqualTo(10);
                    assertThat(glyph.getXDirAdj()).isGreaterThanOrEqualTo(35.9f);
                    assertThat(glyph.getXDirAdj() + glyph.getWidthDirAdj()).isLessThanOrEqualTo(576.1f);
                    assertThat(glyph.getYDirAdj()).isBetween(25.9f, 756.1f);
                });
                // Text extraction can include invisible clipped text. Continuations must have no clip operators.
                assertThat(new String(reader.getPageContent(page), StandardCharsets.ISO_8859_1))
                        .doesNotMatch("(?s).*\\sW\\*?\\s.*");
            }
        }
        return text.toString();
    }

    private static String compact(String value) { return value.replaceAll("\\s+", ""); }

    private static final class Positions extends PDFTextStripper {
        final List<TextPosition> glyphs = new ArrayList<>();
        Positions() throws IOException { super(); }
        @Override protected void processTextPosition(TextPosition position) {
            glyphs.add(position); super.processTextPosition(position);
        }
    }
}

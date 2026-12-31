/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.lab.ca.all.LabReportPages;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.io.ByteArrayOutputStream;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Prints results that the laboratory sent without a test name, which HL7 allows: none may be left out.
 *
 * @since 2026-12-25
 */
@Tag("unit")
@Tag("lab")
@Tag("pdf")
class LabPDFCreatorUnnamedResultUnitTest extends CarlosUnitTestBase {
    private List<String> print(String type, String hl7) throws Exception {
        createAndRegisterMock(Hl7TextInfoDao.class);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        LabPDFCreator creator = new LabPDFCreator();
        creator.setOs(out);
        creator.setHandler(Factory.getHandler(type, hl7));
        creator.printPdf();
        try (var pdf = Loader.loadPDF(out.toByteArray())) {
            return new PDFTextStripper().getText(pdf).lines().map(String::strip).toList();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"ALPHA", "CDL", "GDML", "CML", "HL7", "PATHL7", "CLS", "Spire", "BIOTEST", "TRUENORTH",
            "HHSEMR", "MDS", "ExcellerisON", "CARLOS-CDS", "EPSILON", "MEDITECH", "IHAPOI"})
    void shouldPrintTheResult_whenTheLaboratorySentNoTestName(String type) throws Exception {
        List<String> lines = print(type, LabReportPages.unnamedResults(type));

        for (String result : List.of("Potassium 4.1 N ", "ZQ7 88.8 H ", "Unnamed test 77.7 ")) {
            assertThat(lines).as("each result once").filteredOn(line -> line.startsWith(result)).hasSize(1);
        }
        assertThat(lines).as("a row that says nothing").noneMatch(line -> line.startsWith("ZQ8 "));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ALPHA", "CDL", "GDML", "CML", "HL7", "PATHL7", "CLS", "Spire", "BIOTEST", "TRUENORTH",
            "HHSEMR", "MDS", "ExcellerisON", "CARLOS-CDS", "EPSILON", "MEDITECH", "IHAPOI"})
    void shouldPrintTheOnlyResultOfAnOrder_whenItHasNoCode(String type) throws Exception {
        List<String> lines = print(type, LabReportPages.singleResultWithoutCode(type));

        for (String result : List.of("Potassium 4.1 N ", "FAKE Troponin 99.9 HH ")) {
            assertThat(lines).as("each result once").filteredOn(line -> line.startsWith(result)).hasSize(1);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GDML", "ALPHA", "MEDITECH"})
    void shouldNotAddRows_whenTheParserHidesAnUnnamedRowOnPurpose(String type) throws Exception {
        assertThat(print(type, LabReportPages.hiddenRows(type)))
                .anyMatch(line -> line.startsWith("Potassium 4.1"))
                .noneMatch(line -> line.startsWith("ZQ") || line.startsWith("Unnamed"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CDL", "CML"})
    void shouldPrintTheCommentWithTheCode_whenAnUnnamedResultHasNoValue(String type) throws Exception {
        assertThat(print(type, LabReportPages.unnamedResults(type) + "NTE|1|L|FAKE not enough sample\r"))
                .anyMatch(line -> line.startsWith("ZQ8 ")).contains("FAKE not enough sample");
    }

    /** The print names a text result once for all its rows; two tests without a LOINC code are not the same test. */
    @Test
    void shouldPrintEachTest_whenInteriorHealthSendsNoLoincCode() throws Exception {
        String hl7 = LabReportPages.unnamedResults("IHAPOI")
                .replace("NM||CHEM^Chemistry|77.7|U/L|0-99|", "TX|ZQ3|CHEM^Chemistry|FAKE3|||")
                .replace("NM|ZQ8|CHEM^Chemistry|", "TX|ZQ4^Culture|CHEM^Chemistry|FAKE4")
                + "OBX|5|TX|ZQ4^Culture|CHEM^Chemistry|FAKE5||||||F\r";

        assertThat(print("IHAPOI", hl7).stream().filter(line -> line.contains("FAKE") && line.contains(" N "))
                .map(line -> line.substring(0, line.indexOf(" N "))))
                .containsExactly("ZQ3 FAKE3", "Culture FAKE4", "FAKE5");
    }

    /** An order without a name of its own is listed under a heading that stands in for it, with all its results. */
    @ParameterizedTest
    @CsvSource({"MEDITECH, LAB, false", "MEDITECH, ITS, false", "MEDITECH, LAB, true", "IHAPOI, LAB, false", "IHAPOI, LAB, true"})
    void shouldPrintTheResult_whenItsOrderHasNoNameOfItsOwn(String type, String application, boolean afterAnotherOrder)
            throws Exception {
        String hl7 = LabReportPages.unnamedResults(type).replace("|" + type + "|FAKELAB|", "|" + application + "|FAKELAB|");
        int order = hl7.indexOf("OBR|");
        String named = "OBR|1|PL|FAKE-ACC-4|HEM^Haematology|R|20261001100000|20261001100000|||||||20261001100000"
                + "||99999^FAKE-ORDERING^DOC||||||20261001110000||LAB|F\r"
                + "OBX|1|NM|HGB^Haemoglobin||140|g/L|120-160|N|||F|||20261001110000\r";
        String unnamed = hl7.substring(order).replace("|CHEM^Chemistry^L^CHEM|", "||")
                .replace("\rOBX|1|", "\rNTE|1|L|FAKE order comment\rOBX|1|") + "OBX|5|TX|||FAKE narrative line||||||F\r";
        List<String> lines = print(type, hl7.substring(0, order) + (afterAnotherOrder ? named : "") + unnamed);

        for (String result : List.of("ZQ7 88.8 H ", "Unnamed test 77.7 ", "Potassium 4.1 N ", "FAKE narrative line",
                "FAKE order comment")) {
            assertThat(lines).as("once: " + result).filteredOn(line -> line.startsWith(result)).hasSize(1);
        }
    }

    /** The laboratory can comment on a line of text as well as on a measured result. */
    @ParameterizedTest
    @ValueSource(strings = {"MEDITECH", "IHAPOI"})
    void shouldPrintTheComment_belowALineOfText(String type) throws Exception {
        String hl7 = LabReportPages.unnamedResults(type);

        assertThat(print(type, hl7.substring(0, hl7.indexOf("OBX|")) + "OBX|1|TX|||FAKE first line.||||||F\r"
                + "NTE|1|L|FAKE comment on it\rNTE|2|L|FAKE second comment\rOBX|2|TX|||FAKE last line.||||||F\r"))
                .containsSubsequence("FAKE first line.", "FAKE comment on it", "FAKE second comment", "FAKE last line.")
                .containsOnlyOnce("FAKE comment on it", "FAKE second comment");
    }

    /** The column of a result is too narrow for the aligned lines of a microbiology report. */
    @ParameterizedTest
    @ValueSource(strings = {"MEDITECH", "IHAPOI"})
    void shouldPrintTheLinesAcrossThePage_forTextOfOneNamedTest(String type) throws Exception {
        String hl7 = LabReportPages.unnamedResults(type);
        String line = "FAKE SOURCE: urine, midstream, collected by the patient at home on the same day";

        assertThat(print(type, hl7.substring(0, hl7.indexOf("OBX|")) + "OBX|1|TX|UC^FAKE culture||FAKE opening line.||||||F\r"
                + "OBX|2|TX|UC^FAKE culture||" + line + "||||||F\r")).containsOnlyOnce("FAKE culture", line)
                .containsSubsequence("FAKE culture", line);
    }

    /** A report that begins with a line of text is printed as text only when it holds nothing else. */
    @ParameterizedTest
    @ValueSource(strings = {"MEDITECH", "IHAPOI"})
    void shouldPrintNameFlagRangeAndUnit_whenTheReportBeginsWithALineOfText(String type) throws Exception {
        String hl7 = LabReportPages.unnamedResults(type);
        int results = hl7.indexOf("OBX|");
        List<String> lines = print(type, hl7.substring(0, results) + "OBX|1|TX|||FAKE opening line.||||||F\r"
                + "OBX|2|NM|K^Potassium||6.9|mmol/L|3.5-5.0|HH|||F\rOBX|3|TX|||FAKE closing line.||||||F\r");

        assertThat(lines).anyMatch(line -> line.startsWith("Potassium 6.9 HH 3.5-5.0 mmol/L"))
                .containsOnlyOnce("FAKE opening line.", "FAKE closing line.");
    }

    /** Text rows that belong to one test show its name once; without a code only the name tells two tests apart. */
    @ParameterizedTest
    @ValueSource(strings = {"HL7", "CLS"})
    void shouldPrintTheNameOfEachTextResult_whenNoneHasACode(String type) throws Exception {
        String hl7 = LabReportPages.unnamedResults(type);
        // A CLS report of text rows only has a layout of its own.
        hl7 = ("CLS".equals(type) ? hl7.substring(0, hl7.indexOf("OBX|")) : hl7)
                + "OBX|5|TX|^Colour||FAKE1||||||F\rOBX|6|TX|^Clarity||FAKE2||||||F\r"
                + "OBX|7|TX|^Clarity||FAKE3||||||F\rOBX|8|TX|||FAKE4||||||F\r";

        assertThat(print(type, hl7).stream().filter(line -> line.matches(".*FAKE[1-4]\\b.*"))
                .map(line -> line.replaceFirst("(FAKE[1-4]).*", "$1")))
                .containsExactly("Colour FAKE1", "Clarity FAKE2", "FAKE3", "Unnamed test FAKE4");
    }

    @Test
    void shouldPrintEachEpsilonFlapAndItsStatus_whenTheSectionCodeIsShared() throws Exception {
        var lines = print("EPSILON", LabReportPages.epsilonFlaps());
        assertThat(lines).anyMatch(line -> line.startsWith("FOB3 Negative") && line.contains("Final"))
                .anyMatch(line -> line.startsWith("FOB2 Positive A Negative units") && line.contains("Final"))
                .anyMatch(line -> line.startsWith("FOB1 Negative") && line.contains("Final"))
                .containsOnlyOnce("FAKE follow up");
    }
}

/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;

import java.awt.Rectangle;
import java.io.ByteArrayOutputStream;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripperByArea;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.lab.ca.all.parsers.CMLHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.ExcellerisOntarioHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;

@Tag("unit")
@Tag("lab")
@Tag("pdf")
class LabPDFCreatorPageIdentifierUnitTest {
    @ParameterizedTest
    @ValueSource(strings = {"1234567890", "******1234"})
    void shouldFitLongNameAndPreferSuppliedHin_whenPrintingCml(String hin) throws Exception {
        String name = "Alexandra " + "Montgomery-Williams ".repeat(6) + "Test";
        assertHeaders(new CMLHandler(), name, hin, "1980-01-02", name + " " + hin);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", "\u00a0", " UNKNOWN ", "n/a", "\"\""})
    void shouldUseDob_whenExcellerisHinIsUnavailable(String hin) throws Exception {
        assertHeaders(new ExcellerisOntarioHandler(), "Alex Test", hin, "1980-01-02", "Alex Test 1980-01-02");
    }

    @ParameterizedTest
    @CsvSource({
            "UNKNOWN, 1980-01-02",
            "n/a, 1980-01-02",
            "NULL, 1980-01-02",
            "NA, 1980-01-02",
            "\"\", 1980-01-02",
            "1234567890, 1234567890AB",
            "******1234, ******1234AB"
    })
    void shouldCheckHinBeforeVersionCode_whenPrintingExcelleris(String hin, String expected) throws Exception {
        var handler = new ExcellerisOntarioHandler();
        handler.init(labMessage("2.3.1", hin + "^^^^JHN^^^^ON&Ontario&HL70347^^AB"));
        assertThat(handler.getHealthNum()).isEqualTo(hin + "AB");
        assertHeaders(handler, "Alex Test " + expected);
    }

    @Test
    void shouldPrintOnlyName_whenNeitherIdentifierIsAvailable() throws Exception {
        assertHeaders(new CMLHandler(), "Alex Test", null, null, "Alex Test");
        assertHeaders(new ExcellerisOntarioHandler(), "Alex Test", "N/A", "unknown", "Alex Test");
    }

    private static void assertHeaders(MessageHandler source, String name, String hin, String dob,
                                      String expected) throws Exception {
        String version = source instanceof CMLHandler ? "2.3" : "2.3.1";
        source.init(labMessage(version, ""));
        MessageHandler handler = spy(source);
        doReturn(name).when(handler).getPatientName();
        doReturn(hin).when(handler).getHealthNum();
        doReturn(dob).when(handler).getDOB();
        doReturn("").when(handler).getAge();
        assertHeaders(handler, expected);
    }

    private static String labMessage(String version, String patientIdentifier) {
        StringBuilder message = new StringBuilder(String.join("\r",
                "MSH|^~\\&|LAB|TEST|CARLOS|TEST|20261005120000||ORU^R01|TEST7380|P|" + version,
                "PID|1||" + patientIdentifier + "||Test^Alex||19800102|F",
                "ORC|RE||ACC7380|||||||||99999^FAKE^DOC",
                "OBR|1||ACC7380|CHEM^Chemistry||20261005100000|20261005100000|||||||20261005100000"
                        + "||99999^FAKE^DOC||||||20261005115500||CHEM4|F"));
        for (int row = 1; row <= 100; row++) {
            message.append("\rOBX|").append(row).append("|NM|TEST-").append(row)
                    .append("^Test result ").append(row).append("|^^Chemistry|4.1|mmol/L|3-5|N|||F|||20261005115500");
        }
        return message.toString();
    }

    private static void assertHeaders(MessageHandler handler, String expected) throws Exception {
        var output = new ByteArrayOutputStream();
        var creator = new LabPDFCreator();
        creator.setOs(output);
        creator.setHandler(handler);
        creator.printPdf();
        try (var pdf = Loader.loadPDF(output.toByteArray())) {
            assertThat(pdf.getNumberOfPages()).isGreaterThanOrEqualTo(3);
            var stripper = new PDFTextStripperByArea();
            // Only count text inside the top margin and between the Letter page's side margins.
            stripper.addRegion("header", new Rectangle(35, 0, 542, 36));
            for (int page : new int[]{2, 3}) {
                stripper.extractRegions(pdf.getPage(page - 1));
                assertThat(stripper.getTextForRegion("header").strip()).as("page %d", page).isEqualTo(expected);
            }
        }
    }
}

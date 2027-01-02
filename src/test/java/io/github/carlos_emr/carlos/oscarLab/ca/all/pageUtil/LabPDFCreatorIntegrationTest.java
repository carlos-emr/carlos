/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.oscarLab.ca.all.pageUtil;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.openpdf.text.DocumentException;

import ca.uhn.hl7v2.HL7Exception;
import io.github.carlos_emr.carlos.lab.LabArchive;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.LabPDFCreator;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.IHAPOIHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MEDITECHHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.PATHL7Handler;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests for {@link LabPDFCreator}, verifying PDF generation from
 * HL7 lab messages produced by various Canadian laboratory information systems.
 *
 * <p>Each test method loads sample HL7 messages from a ZIP archive on the classpath,
 * parses them with the appropriate {@link MessageHandler} implementation, and renders
 * the results to PDF via {@link LabPDFCreator#printPdf()}.</p>
 *
 * <h3>Supported Lab Systems</h3>
 * <ul>
 *   <li><strong>MEDITECH</strong> -- HL7 format used by most rural Ontario health authorities</li>
 *   <li><strong>IHAPOI</strong> -- HL7 format used by rural BC health authorities</li>
 *   <li><strong>Excelleris (PATHL7)</strong> -- HL7 format used by Excelleris in BC and Ontario</li>
 * </ul>
 *
 * <p>Migrated from legacy JUnit 4 {@code LabPDFCreatorTest}.</p>
 *
 * @see LabPDFCreator
 * @see MEDITECHHandler
 * @see IHAPOIHandler
 * @see PATHL7Handler
 * @since 2012-01-01
 */
@Tag("integration")
@Tag("lab")
@Tag("pdf")
@DisplayName("LabPDFCreator Integration Tests")
class LabPDFCreatorIntegrationTest {

    static Stream<Arguments> reports() {
        return Stream.of(LabArchive.values())
                .flatMap(archive -> archive.arguments().map(message -> Arguments.of(archive, message)));
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("reports")
    void shouldRenderEachLabReport_asReadablePdf(LabArchive archive, String body) throws Exception {
        MessageHandler handler = switch (archive) {
            case MEDITECH -> new MEDITECHHandler();
            case IHAPOI -> new IHAPOIHandler();
            case PATHL7 -> new PATHL7Handler();
        };
        // PDFBox introduces line breaks inside long fields. Keep report contents out of assertion output.
        String text = StringUtils.deleteWhitespace(renderReport(handler, body));
        String accession = StringUtils.deleteWhitespace(handler.getAccessionNum());
        assertThat(StringUtils.isNotBlank(accession)).as("report has an accession").isTrue();
        assertThat(text.contains("Accession#:" + accession)).as("PDF includes this report's accession").isTrue();
        int next = 0;
        int observations = 0;
        for (int i = 0; i < handler.getOBRCount(); i++) {
            for (int j = 0; j < handler.getOBXCount(i); j++) {
                observations++;
                String value = StringUtils.deleteWhitespace(handler.getOBXResult(i, j).replaceAll("(?i)<br\\s*/?>", ""));
                if (!value.isEmpty()) {
                    // A number by itself can also occur in a timestamp or another test's reference range.
                    if ("NM".equals(handler.getOBXValueType(i, j))) {
                        String name = MessageHandler.displayName(handler, i, j, "Unnamed test");
                        value = StringUtils.deleteWhitespace(name) + value;
                    }
                    int match = text.indexOf(value, next);
                    assertThat(match).as("PDF result %d/%d", i + 1, j + 1).isNotNegative();
                    next = match + value.length();
                }
            }
        }
        assertThat((long) observations).isEqualTo(body.lines().filter(line -> line.startsWith("OBX|")).count());
        assertThat(next).as("at least one nonblank result").isPositive();
        assertThat(text.indexOf("ENDOFREPORT", next)).as("report footer after results").isNotNegative();
    }

    private static String renderReport(MessageHandler handler, String body)
            throws IOException, HL7Exception, DocumentException {
        handler.init(body);
        LabPDFCreator creator = new LabPDFCreator();
        creator.setHandler(handler);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        creator.setOs(output);
        try {
            creator.printPdf();
        } finally {
            creator.closeOs();
        }

        // Read this invocation's bytes. An existing file or directory cannot stand in for a report.
        try (PDDocument document = Loader.loadPDF(output.toByteArray())) {
            assertThat(document.getNumberOfPages()).isPositive();
            return new PDFTextStripper().getText(document);
        }
    }

    @Test
    @DisplayName("an order comment prints once without creating an observation")
    void shouldKeepCommentOnlyOrderEmpty_whenPrintingReport() throws Exception {
        String report = String.join("\r",
                "MSH|^~\\&|ITS|FAKELAB|CARLOS|TEST|20261001100000||ORU^R01|FAKE-EMPTY|P|2.3",
                "PID|1||9999999999||FAKE^TEST||19800101|F",
                "OBR|1||FAKE1|AA^First exam|||20261001101000",
                "NTE|1|L|FAKE exam comment",
                "OBR|2||FAKE2|BB^Second exam|||20261001102000",
                "OBX|1|TX|||FAKE finding||||||F", "");
        MEDITECHHandler handler = new MEDITECHHandler();
        String text = renderReport(handler, report);

        assertThat(text).containsSubsequence("First exam", "FAKE exam comment", "Second exam", "FAKE finding");
        assertThat(StringUtils.countMatches(text, "FAKE exam comment")).isOne();
        assertThat(handler.getOBXCount(0)).isZero();
        assertThat(handler.getOBXCount(1)).isOne();
    }

    @Test
    @DisplayName("should print a two-exam radiology report's text once, under its own exam's heading")
    void shouldPrintReportTextOnce_forTwoExamMeditechReport() throws Exception {
        // Two OBRs, the first (ABDOMEN) with no result lines, the second (CHEST) with the report text. Each
        // OBR prints its own heading, and the report text prints once, after the CHEST heading.
        String report = LabArchive.MEDITECH.messages().get("MEDITECH_test_data/POI_RESULTS_TO_0029_TEST-334838.txt");
        assertThat(report).as("two-exam MEDITECH report").isNotNull();
        String text = renderReport(new MEDITECHHandler(), report);

        String marker = "Testing POI for Sunset Family Health Team";
        assertThat(StringUtils.countMatches(text, marker)).isEqualTo(1);

        // Headings are lines of their own; the report's "PROCEDURE:" line names both exams and is not one.
        List<String> lines = text.lines().map(String::strip).toList();
        int abdomenHeading = lines.indexOf("ABDOMEN 2-3 VIEWS");
        int chestHeading = indexOfLineStartingWith(lines, "CHEST 2 VIEWS");
        int reportText = indexOfLineStartingWith(lines, marker);
        assertThat(abdomenHeading).as("ABDOMEN heading line").isNotNegative();
        assertThat(chestHeading).as("CHEST heading after the ABDOMEN heading").isGreaterThan(abdomenHeading);
        assertThat(reportText).as("report text after the CHEST heading").isGreaterThan(chestHeading);
        assertThat(lines.subList(chestHeading, reportText))
                .as("no ABDOMEN heading between the CHEST heading and the report text")
                .doesNotContain("ABDOMEN 2-3 VIEWS");
    }

    private static int indexOfLineStartingWith(List<String> lines, String prefix) {
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).startsWith(prefix)) {
                return i;
            }
        }
        return -1;
    }
}

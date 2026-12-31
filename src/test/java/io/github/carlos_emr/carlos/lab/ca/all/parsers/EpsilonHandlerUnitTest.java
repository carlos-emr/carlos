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
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.EmbeddedLabDocumentLoader;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;

/**
 * Regression tests for {@link EpsilonHandler} (#4124).
 *
 * <p>The handler parses Epsilon labs as a structured ORU^R01 but extends
 * {@link DefaultGenericHandler}, whose count, value-type, identifier, embedded-document and
 * patient accessors read the superclass's message, terser and OBR/OBX groups. Before the fix
 * those were never built, so {@code getOBRCount()} was 0 (both lab views and the CDS export
 * rendered no rows), the OBX accessors threw {@code NullPointerException}, and so did the patient
 * name the uploader reads first.</p>
 *
 * <p>The fixtures are the repository's fictitious Epsilon samples. The uploader stores one
 * message per PID, so the samples are split with the production {@code Utilities.separateMessages}.</p>
 *
 * @since 2026-10-01
 */
@Tag("unit")
@Tag("fast")
@Tag("lab")
@DisplayName("EpsilonHandler")
class EpsilonHandlerUnitTest {

    private static final Path FIXTURES = Path.of("src", "test", "resources", "labs", "HL7-Epsilon");

    private static String fixture(String name) throws IOException {
        return Files.readString(FIXTURES.resolve(name), StandardCharsets.UTF_8);
    }

    /**
     * The messages the uploader stores for a feed: the production {@link Utilities#separateMessages}
     * (one message per PID, repeating the MSH), reading the feed from a document directory as the
     * upload path does.
     */
    private static List<String> separateMessages(String fixtureName, Path documentDir) throws Exception {
        Path feed = documentDir.resolve(fixtureName);
        Files.copy(FIXTURES.resolve(fixtureName), feed);
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documentDir.toString());
        try (MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class)) {
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            return Utilities.separateMessages(feed.toString());
        }
    }

    private static MessageHandler handler(String message) {
        MessageHandler handler = Factory.getHandler("EPSILON", message);
        assertThat(handler).isInstanceOf(EpsilonHandler.class);
        return handler;
    }

    @Nested
    @DisplayName("OBR and OBX structure")
    class Structure {

        @Test
        @DisplayName("should expose the OBR group and OBX rows of the first patient in the general sample")
        void shouldExposeObrAndObxRows_forGeneralSample() throws Exception {
            MessageHandler handler = handler(fixture("medhealth-general.hl7"));

            assertThat(handler.getOBRCount()).isEqualTo(1);
            assertThat(handler.getOBXCount(0)).isEqualTo(3);
            assertThat(handler.getHeaders()).containsExactly("FOBT (ColonCancerCheck)");
            assertThat(handler.getOBXValueType(0, 0)).isEqualTo("FT");
            assertThat(handler.getOBXIdentifier(0, 0)).isEqualTo("FOBT (ColonCancerCheck)");
            assertThat(handler.getOBXName(0, 0)).isEqualTo("FOB3");
            assertThat(handler.getOBXResult(0, 0)).isEqualTo("Negative");
            assertThat(handler.getOBXResultStatus(0, 0)).isEqualTo("Final");
            assertThat(handler.getOBXAbnormalFlag(0, 0)).isEmpty();
            assertThat(handler.isOBXEmbeddedDocument(0, 0)).isFalse();
            assertThat(handler.getOBXFinalResultCount()).isEqualTo(3);
        }

        @Test
        @DisplayName("should expose every OBX of every stored message of the general sample")
        void shouldExposeAllObxRows_forEachStoredMessage(@TempDir Path documentDir) throws Exception {
            List<String> messages = separateMessages("medhealth-general.hl7", documentDir);
            assertThat(messages).hasSize(5);

            int obxTotal = 0;
            for (String message : messages) {
                MessageHandler handler = handler(message);
                assertThat(handler.getOBRCount()).isPositive();
                for (int i = 0; i < handler.getOBRCount(); i++) {
                    for (int j = 0; j < handler.getOBXCount(i); j++) {
                        // Every row the lab views render must resolve without throwing.
                        assertThat(handler.getOBXIdentifier(i, j)).isNotEmpty();
                        assertThat(handler.getOBXValueType(i, j)).isNotEmpty();
                        assertThat(handler.getOBXResult(i, j)).isNotNull();
                        assertThat(handler.isOBXEmbeddedDocument(i, j)).isFalse();
                        obxTotal++;
                    }
                }
                // Each row's identifier is one of the headers the views group rows under.
                assertThat(handler.getHeaders()).contains(handler.getOBXIdentifier(0, 0));
            }
            assertThat(obxTotal).isEqualTo(32);
        }

        @Test
        @DisplayName("should name the OBR group and its text rows in the pap sample")
        void shouldNameObrGroup_forPapSample(@TempDir Path documentDir) throws Exception {
            MessageHandler handler = handler(separateMessages("medhealth-pap.hl7", documentDir).get(0));

            assertThat(handler.getOBRCount()).isEqualTo(1);
            assertThat(handler.getOBXCount(0)).isEqualTo(11);
            assertThat(handler.getOBRName(0)).isEqualTo("CYTOLOGY");
            assertThat(handler.getOBRIdentifier(0)).isEqualTo("CYT");
            assertThat(handler.getOBXName(0, 0)).isEqualTo("CYTOLOGY");
            assertThat(handler.getOBXValueType(0, 0)).isEqualTo("TX");
            assertThat(handler.getOBXResult(0, 0))
                    .isEqualTo("Type of Specimen: Cervicovaginal brush for liquid based cytology");
        }

        @Test
        @DisplayName("should keep each OBR group's own OBX rows when a message has several orders")
        void shouldGroupObxRowsByOrder_whenMessageHasSeveralOrders() {
            MessageHandler handler = handler(String.join("\r\n",
                    "MSH|^~\\&|Epsilon-System||||201204041604||ORU^R01|PW4124-MULTI|P|2.3|||||||",
                    "PID|1||9999999999|9999999999^AA|FAKE-EPSILON^PATIENT||19800102|F",
                    "OBR|1||||R|201204030004||||||||201204030004||99999^FAKE^DR. ORDERING||||||||F",
                    "OBX|1|NM|GENERAL CHEMISTRY^GLU^Glucose|1|5.2|mmol/L|3.3-7.7|N|||F",
                    "OBR|2||||R|201204030004||||||||201204030004||99999^FAKE^DR. ORDERING||||||||F",
                    "OBX|1|NM|HEMATOLOGY^HGB^Hemoglobin|1|140|g/L|120-160|N|||F",
                    "OBX|2|NM|HEMATOLOGY^WBC^White Cells|2|12.5|10*9/L|4.0-11.0|H|||F") + "\r\n");

            assertThat(handler.getOBRCount()).isEqualTo(2);
            assertThat(handler.getOBXCount(0)).isEqualTo(1);
            assertThat(handler.getOBXCount(1)).isEqualTo(2);
            assertThat(handler.getOBXIdentifier(1, 1)).isEqualTo("HEMATOLOGY");
            assertThat(handler.getOBXName(1, 1)).isEqualTo("WBC");
            assertThat(handler.getOBXResult(1, 1)).isEqualTo("12.5");
            assertThat(handler.getOBXUnits(1, 1)).isEqualTo("10*9/L");
            assertThat(handler.getOBXReferenceRange(1, 1)).isEqualTo("4.0-11.0");
            assertThat(handler.isOBXAbnormal(1, 1)).isTrue();
            // N is the HL7 "normal" flag: it must not make the row, or the uploaded report, abnormal.
            assertThat(handler.isOBXAbnormal(0, 0)).isFalse();
            assertThat(handler.isOBXAbnormal(1, 0)).isFalse();
            assertThat(handler.getHeaders()).containsExactly("GENERAL CHEMISTRY", "HEMATOLOGY");
        }
    }

    @Nested
    @DisplayName("Patient and message fields")
    class PatientFields {

        @Test
        @DisplayName("should read the patient fields the uploader matches on")
        void shouldReadPatientFields_forUploaderMatching() throws Exception {
            MessageHandler handler = handler(fixture("medhealth-general.hl7"));

            // getFirstName() used to throw NullPointerException, failing every Epsilon upload.
            assertThat(handler.getFirstName()).isEqualTo("JANE");
            assertThat(handler.getLastName()).isEqualTo("SMITH");
            assertThat(handler.getPatientName()).isEqualTo("JANE SMITH");
            assertThat(handler.getDOB()).isEqualTo("1954-03-23");
            assertThat(handler.getSex()).isEqualTo("F");
            assertThat(handler.getHealthNum()).isEqualTo("2222222222");
            assertThat(handler.getDocNums()).containsExactly("011111");
        }

        @Test
        @DisplayName("should format message and service dates like the other generic handlers")
        void shouldFormatDates_likeOtherGenericHandlers() throws Exception {
            EpsilonHandler handler = (EpsilonHandler) handler(fixture("medhealth-general.hl7"));

            assertThat(handler.getMsgDate()).isEqualTo("2012-04-04 16:04");
            assertThat(handler.getServiceDate()).isEqualTo("2012-04-03 00:04");
            assertThat(handler.getMsgDateAsDate()).isNotNull();
        }

        @Test
        @DisplayName("should drop fractional seconds and a timezone offset before formatting")
        void shouldFormatDate_whenTimestampHasFractionAndOffset() {
            EpsilonHandler handler = new EpsilonHandler();

            assertThat(handler.formatDateTime("20120404160400-0500")).isEqualTo("2012-04-04 16:04:00");
            assertThat(handler.formatDateTime("20120404160400.1234+0100")).isEqualTo("2012-04-04 16:04:00");
            assertThat(handler.formatDateTime("201204041604-0500")).isEqualTo("2012-04-04 16:04");
            assertThat(EpsilonHandler.timestampDigits("20120404160400.1234-0500")).isEqualTo("20120404160400");
            assertThat(EpsilonHandler.timestampDigits("12")).isEmpty();
        }

        @Test
        @DisplayName("should keep a malformed timestamp as sent instead of reading a valid prefix")
        void shouldKeepRawValue_whenTimestampHasInvalidSuffix() {
            EpsilonHandler handler = new EpsilonHandler();

            assertThat(handler.formatDateTime("20120404160400invalid")).isEqualTo("20120404160400invalid");
            assertThat(handler.formatDateTime("201204garbage")).isEqualTo("201204garbage");
            assertThat(handler.formatDateTime("2012040")).isEqualTo("2012040"); // odd precision
            assertThat(EpsilonHandler.timestampDigits("20120404160400.12345")).isEmpty();
            assertThat(EpsilonHandler.timestampDigits("20120404160400-05")).isEmpty();
            // Out-of-range fields would otherwise be rolled over into a different valid date.
            assertThat(handler.formatDateTime("202613011200")).isEqualTo("202613011200");
            assertThat(EpsilonHandler.timestampDigits("20230229")).isEmpty();
            assertThat(EpsilonHandler.timestampDigits("20240229")).isEqualTo("20240229");
            assertThat(EpsilonHandler.timestampDigits("20120404246000")).isEmpty();
            assertThat(EpsilonHandler.timestampDigits("20120404235960")).isEmpty();
            assertThat(EpsilonHandler.timestampDigits("20120400")).isEmpty();
        }

        @Test
        @DisplayName("should parse the message date when MSH-7 carries a timezone offset")
        void shouldParseMessageDate_whenMsh7HasOffset() {
            EpsilonHandler handler = (EpsilonHandler) handler(String.join("\r\n",
                    "MSH|^~\\&|Epsilon-System||||20120404160400-0500||ORU^R01|PW4124-TZ|P|2.3|||||||",
                    "PID|1||||FAKE-EPSILON^PATIENT||19800102|F",
                    "OBR|1||||R|20120403000400-0500||||||||||||||||||||F",
                    "OBX|1|NM|GENERAL CHEMISTRY^GLU^Glucose|1|5.2|mmol/L|3.3-7.7||||F") + "\r\n");

            assertThat(handler.getMsgDate()).isEqualTo("2012-04-04 16:04:00");
            assertThat(handler.getServiceDate()).isEqualTo("2012-04-03 00:04:00");
            assertThat(handler.getMsgDateAsDate()).isNotNull();
        }

        @Test
        @DisplayName("should keep an unreadable date as sent instead of dropping it")
        void shouldKeepRawValue_whenDateIsUnreadable() {
            EpsilonHandler handler = new EpsilonHandler();

            assertThat(handler.formatDateTime("not-a-date")).isEqualTo("not-a-date");
            assertThat(handler.formatDateTime(" ")).isEmpty();
            assertThat(handler.formatDateTime(null)).isEmpty();
        }
    }

    @Nested
    @DisplayName("Embedded ED documents")
    class EmbeddedDocuments {

        private static final String PDF_BASE64 = Base64.getEncoder()
                .encodeToString(PathL7EmbeddedDocumentMessage.PDF);

        private MessageHandler withObx(String obx) {
            return handler(String.join("\r\n",
                    "MSH|^~\\&|Epsilon-System||||201204041604||ORU^R01|PW4124-ED|P|2.3|||||||",
                    "PID|1||9999999999|9999999999^AA|FAKE-EPSILON^PATIENT||19800102|F",
                    "OBR|1||||R|201204030004||||||||201204030004||99999^FAKE^DR. ORDERING||||||||F",
                    "OBX|1|NM|GENERAL CHEMISTRY^GLU^Glucose|1|5.2|mmol/L|3.3-7.7||||F",
                    obx) + "\r\n");
        }

        @Test
        @DisplayName("should classify and load a standards-compliant ED PDF")
        void shouldClassifyPdf_forStandardEdValue() {
            MessageHandler handler = withObx(
                    "OBX|2|ED|GENERAL CHEMISTRY^RPT^Report|2|^TEXT^PDF^Base64^" + PDF_BASE64 + "||||||F");

            assertThat(handler.getOBXCount(0)).isEqualTo(2);
            assertThat(handler.isOBXEmbeddedDocument(0, 1)).isTrue();
            assertThat(handler.getOBXEmbeddedDocumentData(0, 1)).isEqualTo(PDF_BASE64);
            assertThat(handler.getOBXDocumentEncoding(0, 1)).isEqualTo("Base64");
            assertThat(EmbeddedLabDocumentLoader.inspect(handler, 0, 1, 0).status())
                    .isEqualTo(EmbeddedLabDocumentLoader.Status.PDF);
            assertThat(EmbeddedLabDocumentLoader.load(handler, 0, 1, 0).bytes())
                    .isEqualTo(PathL7EmbeddedDocumentMessage.PDF);
        }

        @Test
        @DisplayName("should report a non-PDF binary ED payload as undisplayable")
        void shouldReportUndisplayable_forNonPdfBinary() {
            String png = Base64.getEncoder().encodeToString(new byte[]{(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10});
            MessageHandler handler = withObx(
                    "OBX|2|ED|GENERAL CHEMISTRY^IMG^Image|2|^IMAGE^PNG^Base64^" + png + "||||||F");

            assertThat(handler.isOBXEmbeddedDocument(0, 1)).isTrue();
            assertThat(EmbeddedLabDocumentLoader.inspect(handler, 0, 1, 0).isUndisplayable()).isTrue();
        }

        @Test
        @DisplayName("should leave an ordinary result untouched")
        void shouldReturnResult_forNonEdObservation() {
            MessageHandler handler = withObx(
                    "OBX|2|ED|GENERAL CHEMISTRY^RPT^Report|2|^TEXT^PDF^Base64^" + PDF_BASE64 + "||||||F");

            assertThat(handler.isOBXEmbeddedDocument(0, 0)).isFalse();
            assertThat(handler.getOBXEmbeddedDocumentData(0, 0)).isEqualTo("5.2");
            assertThat(handler.getOBXDocumentEncoding(0, 0)).isNull();
        }
    }

    @Test
    void shouldExposeClinicalFields_whenEpsilonSendsFormattedTextResults() throws IOException {
        var report = handler(fixture("medhealth-general.hl7")
                .replace("Negative||||||F", "Positive|units|Negative|A|||F"));
        assertThat(report.getOBXName(0, 0)).isEqualTo("FOB3");
        assertThat(report.getOBXName(0, 1)).isEqualTo("FOB2");
        assertThat(report.getOBXAbnormalFlag(0, 0)).isEqualTo("A");
        assertThat(report.isOBXAbnormal(0, 0)).isTrue();
        assertThat(report.getOBXUnits(0, 0)).isEqualTo("units");
        assertThat(report.getOBXReferenceRange(0, 0)).isEqualTo("Negative");
        assertThat(report.getOBXResultStatus(0, 0)).isEqualTo("Final");
        assertThat(report.getOBRCommentCount(0)).isZero();
    }

    @Test
    void shouldReturnOnlyNarrativeRowsInOrder_whenCommentsFollowAResult(@TempDir Path directory) throws Exception {
        var report = handler(separateMessages("medhealth-general.hl7", directory).get(1));
        assertThat(report.getOBRCommentCount(0)).isGreaterThanOrEqualTo(2);
        assertThat(report.isOBXNameWithheld(0, 1)).isTrue();
        assertThat(report.getOBRComment(0, 0)).startsWith("10 Year Risk Category");
        assertThat(report.getOBRComment(0, 1)).startsWith("LDL-C mmol/L");
        assertThat(report.getOBRComment(0, report.getOBRCommentCount(0))).isEmpty();
    }

    @Test
    void shouldKeepSentencePunctuationAndLineBreaks_whenAnEpsilonCommentHasRepeatedText() throws Exception {
        var report = handler(io.github.carlos_emr.carlos.lab.ca.all.LabReportPages.epsilonFlaps()
                .replace("FAKE follow up", "First line.~Last line."));
        assertThat(report.getOBRCommentCount(0)).isOne();
        assertThat(report.getOBRComment(0, 0)).isEqualTo("First line.<br />Last line.");
    }
}

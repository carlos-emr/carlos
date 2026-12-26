/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.integration.olis.nomenclature.OlisNomenclatureLoaderService;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.LabPDFCreator;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.tld.CarlosEncodeTag;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockPageContext;

/**
 * Unit tests for {@link OlisHl7DisplayHandler}, {@code message_config.xml} registration,
 * {@link Factory} stale-override protection, historical OSCAR 19 {@code OLIS_HL7} compatibility,
 * and blocked-result confidentiality masking.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("lab")
@Tag("olis")
@DisplayName("Track 2 Batch 10b — OlisHl7DisplayHandler & Factory Protection")
class OlisHl7DisplayHandlerUnitTest {

    private static final String FAKE_OLIS_HL7_REPORT = String.join("\r",
            "MSH|^~\\&|OLIS|FAKE-OLIS-LAB^4040|CARLOS|CARLOS|20261219120000||ORU^R01^ORU_R01|FAKE-CTRL-1|P|2.5.1",
            "PID|1||9999999991^^^ON^JHN^AB||FAKE-LAST^FAKE-FIRST^M||19820515|F|||123 FAKE ST^^TORONTO^ON^M5V1A1||416-555-0100|416-555-0101|||||9999999991AB",
            "NTE|1|L|Patient fasting confirmed\\.br\\Second line",
            "ORC|RE|FAKE-PLAC-1|FAKE-FILL-1|FAKE-PGN-1||||||||55555^FAKE-DOC^JANE^^^Dr.",
            "OBR|1|FAKE-PLAC-1|FAKE-FILL-1|TR10101-1^CBC^LN|C|202612190800|202612190900|||||||202612191000|Blood|55555^FAKE-DOC^JANE^^^Dr.||||||||HEMATOLOGY|F|||66666^FAKE-CC^ALEX^^^Dr.",
            "ZBR|1|FAKE-COLL-LAB|FAKE-PERF-LAB|FAKE-OLIS-LAB|FAKE-DEST-LAB",
            "NTE|1|L|Order note",
            "OBX|1|NM|718-7^Hemoglobin^LN|1|62|g/L|120-160|CR|||F|||202612191100|FAKE-PERF-LAB",
            "NTE|1|L|Critical anemia alert",
            "OBX|2|NM|6690-2^WBC^LN|2|14.5|10*9/L|4.0-11.0|H|||F|||202612191100|FAKE-PERF-LAB",
            "OBX|3|ST|777-3^Platelets^LN|3|250|10*9/L|150-400|N|||F|||202612191100|FAKE-PERF-LAB",
            "OBX|4|ST|99999-9^Confidential Test^LN|4|FAKE-SECRET-RESULT|||AB|||F|||202612191100|FAKE-PERF-LAB",
            "ZBX|4|4|Y|N");

    @Test
    void shouldResolveOlisHl7DisplayHandler_throughBundledFactoryConfiguration() {
        MessageHandler handler = Factory.getHandler("OLIS_HL7", FAKE_OLIS_HL7_REPORT);

        assertThat(handler).isInstanceOf(OlisHl7DisplayHandler.class);
        assertThat(handler.getMsgType()).isEqualTo("OLIS_HL7");
        assertThat(handler.getPatientName()).isEqualTo("FAKE-FIRST FAKE-LAST");
        assertThat(handler.getHealthNum()).isEqualTo("9999999991");
        assertThat(handler.getHealthNumVersion()).isEqualTo("AB");
        assertThat(handler.getAccessionNum()).isEqualTo("FAKE-PGN-1");
        assertThat(handler.getFillerOrderNumber()).isEqualTo("FAKE-FILL-1");
        assertThat(handler.getOrderStatus()).isEqualTo("F");
        assertThat(handler.getOBXFinalResultCount()).isEqualTo(4);
        assertThat(handler.getHeaders()).containsExactly("CBC");
        assertThat(handler.getNteForPID())
                .contains("Patient fasting confirmed<br />Second line")
                .contains("[OLIS 320]");
        assertThat(handler.getNteForOBX(0, 0)).isEqualTo("Critical anemia alert");
        assertThat(handler.getPatientAddress()).isEqualTo("123 FAKE ST");
        assertThat(handler.getPatientCity()).isEqualTo("TORONTO");
        assertThat(handler.getPatientProvince()).isEqualTo("ON");
        assertThat(handler.getPatientPostal()).isEqualTo("M5V1A1");
        assertThat(handler.getDocName()).isEqualTo("Dr. JANE FAKE-DOC");
        assertThat(handler.getCCDocs()).isEqualTo("Dr. ALEX FAKE-CC");
        assertThat(handler.getDocNums()).containsExactly("55555", "66666");

        OlisHl7DisplayHandler olis = (OlisHl7DisplayHandler) handler;
        assertThat(olis.isOBXAbnormal(0, 0)).isTrue();
        assertThat(olis.isOBXCritical(0, 0)).isTrue();
        assertThat(olis.isOBXAbnormal(0, 1)).isTrue();
        assertThat(olis.isOBXCritical(0, 1)).isFalse();
        assertThat(olis.isOBXAbnormal(0, 2)).isFalse();
        assertThat(olis.isTestResultBlocked(0, 3)).isTrue();
        assertThat(olis.getOBXResult(0, 3)).isEqualTo(OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER);
        assertThat(olis.getOBXResult(0, 3)).doesNotContain("FAKE-SECRET-RESULT");
    }

    @Test
    void shouldPrintWhatTheRequisitionSaidApart_onTheLegacyLabPdf() throws Exception {
        MessageHandler handler = Factory.getHandler("OLIS_HL7", String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|20261219120000||ORU^R01^ORU_R01|FAKE-CTRL-1|P|2.5.1",
                "PID|1||9999999991^^^ON^JHN^AB||FAKE-LAST^FAKE-FIRST||19820515|F",
                "ORC|RE|FAKE-PLAC-1|FAKE-FILL-1|FAKE-PGN-1",
                "OBR|1|FAKE-PLAC-1|FAKE-FILL-1|TR10101-1^FAKE Chemistry^LN|||202612190900||||||||||||||||||F",
                "NTE|1|L|FAKE note of the laboratory",
                "OBX|1|NM|3142-7^FAKE Weight stated^LN|1|70|kg||N|||Z",
                "OBX|2|NM|14682-9^FAKE Creatinine^LN|1|88|umol/L|50-100|N|||F"));
        assertThat(handler.getHeaders()).containsExactly(
                "FAKE Chemistry", "FAKE Chemistry" + OlisHl7DisplayHandler.ORDER_INFORMATION);
        // Stored links to a result count the rows, so their order stays.
        assertThat(handler.getOBXName(0, 0)).isEqualTo("FAKE Weight stated");

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        LabPDFCreator creator = new LabPDFCreator();
        creator.setOs(output);
        creator.setHandler(handler);
        creator.printPdf();

        try (var pdf = Loader.loadPDF(output.toByteArray())) {
            assertThat(new PDFTextStripper().getText(pdf).replaceAll("\\s+", " ")).containsSubsequence(
                    "FAKE Creatinine", "FAKE note of the laboratory",
                    OlisHl7DisplayHandler.ORDER_INFORMATION.strip(), "FAKE Weight stated");
        }
    }

    /** Prints the notes with the encoder that the page names for its "Remarks" field. */
    @Test
    void shouldStartANewLineForEachReportNote_onTheLabPage() throws Exception {
        Matcher remarks = Pattern.compile(
                        "comment = handler\\.getNteForPID\\(\\);.*?<carlos:encode value='<%= comment %>' context=\"(\\w+)\"/>",
                        Pattern.DOTALL)
                .matcher(Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp")));
        assertThat(remarks.find()).isTrue();
        MessageHandler handler = Factory.getHandler("OLIS_HL7", FAKE_OLIS_HL7_REPORT.replace(
                "Second line", "Second line\rNTE|2|L|Repeat if < 5 & fasting"));
        MockHttpServletResponse page = new MockHttpServletResponse();
        CarlosEncodeTag encode = new CarlosEncodeTag();
        encode.setPageContext(new MockPageContext(null, null, page));
        encode.setContext(remarks.group(1));
        encode.setValue(handler.getNteForPID());

        encode.doStartTag();

        assertThat(page.getContentAsString()).startsWith(
                "Patient fasting confirmed<br/>Second line<br/>Repeat if &lt; 5 &amp; fasting<br/>[OLIS 320]");
    }

    @Test
    void shouldProtectOlisHl7FromStaleLabTypesOverride_andNeverDegradeToDefaultGenericHandler(@TempDir Path tempDir)
            throws Exception {
        Path staleOverride = tempDir.resolve("stale-lab-types.xml");
        Files.writeString(staleOverride, "<handlers><handler name='PATHL7' className='PATHL7Handler'/></handlers>");

        Path wrongOverride = tempDir.resolve("wrong-olis-types.xml");
        Files.writeString(wrongOverride, "<handlers><handler name='OLIS_HL7' className='PATHL7Handler'/></handlers>");

        CarlosProperties props = mock(CarlosProperties.class);
        try (var settings = mockStatic(CarlosProperties.class, CALLS_REAL_METHODS);
             LogCapture log = LogCapture.forLogger(Factory.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(props);

            // Stale override omitting OLIS_HL7 still resolves OlisHl7DisplayHandler
            when(props.getProperty("LAB_TYPES")).thenReturn(staleOverride.toString());
            assertThat(Factory.getHandler("OLIS_HL7", FAKE_OLIS_HL7_REPORT))
                    .isInstanceOf(OlisHl7DisplayHandler.class);

            // Override mapping OLIS_HL7 to another parser returns null with explicit error log
            when(props.getProperty("LAB_TYPES")).thenReturn(wrongOverride.toString());
            assertThat(Factory.getHandler("OLIS_HL7", PathL7EmbeddedDocumentMessage.message())).isNull();
            assertThat(log.messages()).anyMatch(m -> m.contains("maps OLIS_HL7 to")
                    && m.contains("OlisHl7DisplayHandler"));

            // Unparseable OLIS_HL7 payload returns null rather than silently degrading to DefaultGenericHandler
            when(props.getProperty("LAB_TYPES")).thenReturn(null);
            assertThat(Factory.getHandler("OLIS_HL7", "NOT-AN-HL7-MESSAGE")).isNull();
        }
    }

    @Test
    void shouldParseHistoricalOscar19OlisMessageWithOptionalNomenclatureEnrichment_withoutNullValues()
            throws Exception {
        String historicalOscar19 = String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-HISTORICAL-LAB|OSCAR|CLINIC|20190315101500||ORU^R01|HIST-1|P|2.3.1",
                "PID|1||9999999992||FAKE-HIST-LAST^FAKE-HIST-FIRST||196508||M||||||||||9999999992XY",
                "OBR|1||HIST-FILL-1|TR20001-1||201903150900|||||||||||||||||||F",
                "OBX|1|NM|2345-7||5.4|mmol/L|3.6-6.0|N|||F");

        OlisNomenclatureLoaderService nomenclature = mock(OlisNomenclatureLoaderService.class);
        when(nomenclature.findRequestNameByCode("TR20001-1")).thenReturn(Optional.of("Glucose Fasting"));
        when(nomenclature.findResultNameByCode("2345-7")).thenReturn(Optional.of("Glucose Serum"));

        OlisHl7DisplayHandler handler = new OlisHl7DisplayHandler(nomenclature);
        handler.init(historicalOscar19);

        assertThat(handler.getMsgType()).isEqualTo("OLIS_HL7");
        assertThat(handler.getOBRName(0)).isEqualTo("Glucose Fasting");
        assertThat(handler.getOBXName(0, 0)).isEqualTo("Glucose Serum");
        assertThat(handler.getHealthNum()).isEqualTo("9999999992");
        assertThat(handler.getHealthNumVersion()).isEqualTo("XY");
        assertThat(handler.getDOB()).isEqualTo("1965-08");
        assertThat(handler.getAge()).isEqualTo("N/A");
        assertThat(handler.getNteForPID()).isNotNull();
        assertThat(handler.getNteForOBX(0, 0)).isNotNull();
        assertThat(handler.getHeaders()).isNotEmpty();
    }

    @Test
    void shouldSuppressAbnormalCriticalFlagAndRawSegment_whenObservationIsBlockedWithoutOverride()
            throws Exception {
        String blockedCriticalHl7 = String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|20261220120000||ORU^R01|FAKE-BLK-1|P|2.5.1",
                "PID|1||9999999995^^^ON^JHN^AB||FAKE-BLK^FAKE-PT||19850101|F",
                "ORC|RE|FAKE-P1|FAKE-F1|FAKE-PGN-BLK",
                "OBR|1|FAKE-P1|FAKE-F1|TR10101-1^CBC^LN|||202612200900||||||||||||||||||F",
                "OBX|1|NM|2823-3^Potassium^LN|1|7.1|mmol/L|3.5-5.1|HH|||F",
                "ZBX|1|1|Y|N");

        OlisHl7DisplayHandler handler = new OlisHl7DisplayHandler();
        handler.init(blockedCriticalHl7);

        assertThat(handler.isTestResultBlocked(0, 0)).isTrue();
        assertThat(handler.getOBXResult(0, 0)).isEqualTo(OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER);
        assertThat(handler.getOBXResult(0, 0)).doesNotContain("7.1");
        assertThat(handler.isOBXAbnormal(0, 0)).isFalse();
        assertThat(handler.isOBXCritical(0, 0)).isFalse();
        assertThat(handler.getOBXAbnormalFlag(0, 0)).isEmpty();
        assertThat(handler.getOBXUnits(0, 0)).isEmpty();
        assertThat(handler.getOBXReferenceRange(0, 0)).isEmpty();
        assertThat(handler.getOBXSegment(0, 0)).isNull();
    }

    @Test
    @ResourceLock("java.util.TimeZone")
    void shouldNotTurnTimezoneOffsetIntoSeconds_whenFormattingObrRequestDate() throws Exception {
        TimeZone before = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("America/Toronto"));
        try {
            String hl7 = String.join("\r",
                    "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|20260714130000-0400||ORU^R01|FAKE-REQ-1|P|2.5.1",
                    "PID|1||9999999995^^^ON^JHN^AB||FAKE-TIME^FAKE-PT||19850101|F",
                    "ORC|RE|FAKE-P1|FAKE-F1|FAKE-PGN-TIME",
                    "OBR|1|FAKE-P1|FAKE-F1|TR10101-1^CBC^LN||202607141230-0400|20260714124500-0400||||||||||||||||||F",
                    "OBX|1|NM|2823-3^Potassium^LN|1|4.2|mmol/L|3.5-5.1|N|||F");

            OlisHl7DisplayHandler handler = new OlisHl7DisplayHandler();
            handler.init(hl7);

            assertThat(handler.getRequestDate(0))
                    .isEqualTo("2026-07-14 12:30")
                    .doesNotEndWith(":04");
        } finally {
            TimeZone.setDefault(before);
        }
    }
}

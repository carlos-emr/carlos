/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * <p>
 * Migrated from legacy JUnit 4 IHAPOIHandlerTest to JUnit 5 for the CARLOS EMR project (2026).
 */
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringWriter;
import java.net.URL;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import ca.uhn.hl7v2.HL7Exception;

/**
 * Unit tests for {@link IHAPOIHandler} (Interior Health Authority BC HL7 parser).
 *
 * <p>Parameterized tests that validate HL7 message parsing across all test data
 * from the IHAPOI test archive. Each HL7 message from the ZIP is parsed and
 * validated for correct extraction of demographics, results, and metadata.
 * Migrated from legacy JUnit 4 parameterized IHAPOIHandlerTest.
 *
 * @since 2026-03-07
 */
@Tag("unit")
@Tag("lab")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@DisplayName("IHAPOIHandler parameterized unit tests")
class IHAPOIHandlerUnitTest {

    static Stream<String> hl7MessageProvider() {
        URL url = Thread.currentThread().getContextClassLoader().getResource("IHAPOI_test_data.zip");
        if (url == null) {
            return Stream.empty();
        }

        List<String> messages = new ArrayList<>();
        try (ZipFile zipFile = new ZipFile(url.getPath())) {
            Enumeration<? extends ZipEntry> entries = zipFile.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.getName().endsWith(".txt")) {
                    try (InputStream is = zipFile.getInputStream(entry)) {
                        StringWriter writer = new StringWriter();
                        IOUtils.copy(is, writer, "UTF-8");
                        messages.add(writer.toString());
                    }
                }
            }
        } catch (IOException e) {
            throw new RuntimeException("Failed to load IHAPOI test data", e);
        }
        return messages.stream();
    }

    /**
     * An Interior Health report names its department in OBR-24. A code the handler's list does not
     * name (HL7 table 0074 has many, such as CH for chemistry or HM for haematology) used to throw
     * from {@code SENDING_APPLICATION.valueOf}, and the upload, which stores the discipline, discarded
     * the whole file. It files as LAB, the lookup's own fallback; a listed code keeps its key.
     */
    @ParameterizedTest
    @CsvSource({"CH, LAB", "HM, LAB", "MIC, LAB", "BBK, BBK", "MB, MB", "OE, HR", "IHARAD, RAD", "PTH, PTH"})
    @DisplayName("should file an unlisted department code as LAB and keep a listed code's key")
    void shouldMapDepartmentCodeToDiscipline_forListedAndUnlistedCodes(String code, String discipline)
            throws Exception {
        IHAPOIHandler handler = createHandler(withDepartmentCode(sample("chemistry_lab.txt"), code));

        assertThat(handler.getDiscipline()).isEqualTo(discipline + ":" + handler.getObservationHeader(0, 0));
    }

    private static String sample(String name) throws IOException {
        URL url = Thread.currentThread().getContextClassLoader().getResource("IHAPOI_test_data.zip");
        assertThat(url).as("IHAPOI test archive").isNotNull();
        try (ZipFile zipFile = new ZipFile(url.getPath())) {
            ZipEntry entry = zipFile.getEntry("IHAPOI_test_data/" + name);
            assertThat(entry).as(name).isNotNull();
            try (InputStream is = zipFile.getInputStream(entry)) {
                return IOUtils.toString(is, "UTF-8");
            }
        }
    }

    /** Puts {@code code} in OBR-24 of every OBR segment, leaving the rest of the message as it was. */
    private static String withDepartmentCode(String hl7Body, String code) {
        Matcher obr = Pattern.compile("(?m)^OBR\\|.*$").matcher(hl7Body);
        StringBuilder out = new StringBuilder();
        int rewritten = 0;
        while (obr.find()) {
            List<String> fields = new ArrayList<>(List.of(obr.group().split("\\|", -1)));
            while (fields.size() <= 24) {
                fields.add("");
            }
            fields.set(24, code);
            obr.appendReplacement(out, Matcher.quoteReplacement(String.join("|", fields)));
            rewritten++;
        }
        obr.appendTail(out);
        assertThat(rewritten).as("OBR segments rewritten").isPositive();
        return out.toString();
    }

    private IHAPOIHandler createHandler(String hl7Body) throws HL7Exception {
        IHAPOIHandler handler = new IHAPOIHandler();
        handler.init(hl7Body);
        return handler;
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should return MEDITECH as message type")
    void shouldReturnMsgType_asMEDITECH(String hl7Body) throws HL7Exception {
        IHAPOIHandler handler = createHandler(hl7Body);
        assertThat(handler.getMsgType()).isEqualTo("MEDITECH");
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should parse sending application from MSH segment")
    void shouldParseSendingApplication_fromMshSegment(String hl7Body) throws HL7Exception {
        IHAPOIHandler handler = createHandler(hl7Body);
        assertThat(handler.getSendingApplication()).isNotNull();
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should parse message date from MSH segment")
    void shouldParseMsgDate_fromMshSegment(String hl7Body) throws HL7Exception {
        IHAPOIHandler handler = createHandler(hl7Body);
        assertThat(handler.getMsgDate()).isNotNull();
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should return empty message priority")
    void shouldReturnEmptyMsgPriority(String hl7Body) throws HL7Exception {
        IHAPOIHandler handler = createHandler(hl7Body);
        assertThat(handler.getMsgPriority()).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should parse OBR count matching message structure")
    void shouldParseOBRCount_matchingMessageStructure(String hl7Body) throws HL7Exception {
        IHAPOIHandler handler = createHandler(hl7Body);
        assertThat(handler.getOBRCount()).isPositive();
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should parse OBX counts for all OBR segments")
    void shouldParseOBXCounts_forAllOBRSegments(String hl7Body) throws HL7Exception {
        IHAPOIHandler handler = createHandler(hl7Body);
        int totalObx = 0;
        for (int i = 0; i < handler.getOBRCount(); i++) {
            totalObx += handler.getOBXCount(i);
        }
        assertThat(totalObx).isPositive();
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should parse patient demographics from PID segment")
    void shouldParsePatientDemographics_fromPidSegment(String hl7Body) throws HL7Exception {
        IHAPOIHandler handler = createHandler(hl7Body);
        assertThat(handler.getLastName()).isNotNull();
        assertThat(handler.getFirstName()).isNotNull();
        assertThat(handler.getSex()).isNotNull();
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should parse OBX result values for all segments")
    void shouldParseOBXResultValues_forAllSegments(String hl7Body) throws HL7Exception {
        IHAPOIHandler handler = createHandler(hl7Body);
        for (int i = 0; i < handler.getOBRCount(); i++) {
            for (int j = 0; j < handler.getOBXCount(i); j++) {
                assertThat(handler.getOBXName(i, j)).isNotNull();
                assertThat(handler.getOBXResult(i, j)).isNotNull();
                assertThat(handler.getOBXResultStatus(i, j)).isNotNull();
            }
        }
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should parse OBX value types for all segments")
    void shouldParseOBXValueTypes_forAllSegments(String hl7Body) throws HL7Exception {
        IHAPOIHandler handler = createHandler(hl7Body);
        for (int i = 0; i < handler.getOBRCount(); i++) {
            for (int j = 0; j < handler.getOBXCount(i); j++) {
                assertThat(handler.getOBXValueType(i, j)).isNotNull();
            }
        }
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should parse timestamp for first OBX segment")
    void shouldParseTimestamp_forFirstOBXSegment(String hl7Body) throws HL7Exception {
        IHAPOIHandler handler = createHandler(hl7Body);
        assertThat(handler.getTimeStamp(0, 0)).isNotNull();
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should parse ordering provider information")
    void shouldParseOrderingProvider_information(String hl7Body) throws HL7Exception {
        IHAPOIHandler handler = createHandler(hl7Body);
        assertThat(handler.getDocName()).isNotNull();
        assertThat(handler.getDocNums()).isNotNull();
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should parse service date from OBR segment")
    void shouldParseServiceDate_fromObrSegment(String hl7Body) throws HL7Exception {
        IHAPOIHandler handler = createHandler(hl7Body);
        assertThat(handler.getServiceDate()).isNotNull();
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should parse order status")
    void shouldParseOrderStatus(String hl7Body) throws HL7Exception {
        IHAPOIHandler handler = createHandler(hl7Body);
        assertThat(handler.getOrderStatus()).isNotNull();
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should pass audit check")
    void shouldPassAuditCheck(String hl7Body) throws HL7Exception {
        IHAPOIHandler handler = createHandler(hl7Body);
        assertThat(handler.audit()).isEqualTo("success");
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should parse filler order number")
    void shouldParseFillerOrderNumber(String hl7Body) throws HL7Exception {
        IHAPOIHandler handler = createHandler(hl7Body);
        assertThat(handler.getFillerOrderNumber()).isNotNull();
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should determine structured vs unstructured status")
    void shouldDetermineStructuredStatus(String hl7Body) throws HL7Exception {
        IHAPOIHandler handler = createHandler(hl7Body);
        boolean isUnstructured = handler.isUnstructured();
        assertThat(isUnstructured).isEqualTo(
                !IHAPOIHandler.STRUCTURED.LAB.name().equalsIgnoreCase(handler.getDiagnosticServiceId()));
    }

    /** Interior Health sends its own code first and the LOINC code fourth; either can stand for a missing name. */
    @ParameterizedTest
    @CsvSource({"L1.1^FAKE test^1^1742-6, FAKE test", "L1.1^^1^1742-6, 1742-6", "L1.1, L1.1", "'', unnamed"})
    @DisplayName("should show the code of a result that came without a name")
    void shouldShowTheCode_whenTheNameIsMissing(String identifier, String shown) throws HL7Exception {
        IHAPOIHandler handler = createHandler("MSH|^~\\&|LAB|FAKELAB|CARLOS|CLINIC|20261001101500||ORU^R01|FAKE7|P|2.3\r"
                + "PID|1||9999999999|FAKE-ACC-7|FAKE^PATIENT^||19800102|F\r"
                + "OBR|1|PL|FAKE-ACC-7|CHEM^Chemistry|R|20261001100000|20261001100000|||||||||||||||||LAB|F\r"
                + "OBX|1|NM|" + identifier + "||88.8|U/L|0-20|H|||F\r");

        assertThat(MessageHandler.displayName(handler, 0, 0, "unnamed")).isEqualTo(shown);
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should leave the narrative lines of the sample reports without a name")
    void shouldLeaveNarrativeLinesUnnamed_inEverySampleReport(String hl7Body) throws HL7Exception {
        IHAPOIHandler handler = createHandler(hl7Body);
        for (int i = 0; i < handler.getOBRCount(); i++) {
            for (int j = 0; j < handler.getOBXCount(i); j++) {
                assertThat(MessageHandler.displayName(handler, i, j, "unnamed")).isEqualTo(handler.getOBXName(i, j));
            }
        }
    }
}

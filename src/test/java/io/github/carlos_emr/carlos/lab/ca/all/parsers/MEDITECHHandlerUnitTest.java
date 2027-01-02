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
 * Migrated from legacy JUnit 4 MEDITECHHandlerTest to JUnit 5 for the CARLOS EMR project (2026).
 */
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import ca.uhn.hl7v2.HL7Exception;
import io.github.carlos_emr.carlos.lab.LabArchive;

/**
 * Unit tests for {@link MEDITECHHandler} (rural Ontario HL7 lab parser).
 *
 * <p>Parameterized tests that validate HL7 message parsing across all test data
 * from the MEDITECH test archive. Each HL7 message from the ZIP is parsed and
 * validated for correct extraction of demographics, results, and metadata.
 * Migrated from legacy JUnit 4 parameterized MEDITECHHandlerTest.
 *
 * @since 2026-03-07
 */
@Tag("unit")
@Tag("lab")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@DisplayName("MEDITECHHandler parameterized unit tests")
class MEDITECHHandlerUnitTest {

    static Stream<Named<String>> hl7MessageProvider() {
        return LabArchive.MEDITECH.arguments();
    }

    private MEDITECHHandler createHandler(String hl7Body) throws HL7Exception {
        MEDITECHHandler handler = new MEDITECHHandler();
        handler.init(hl7Body);
        return handler;
    }

    @ParameterizedTest
    @CsvSource({"LAB, ZPD|||Y, true", "PTH, ZPD|||Y, true", "LAB, ZPD|||y, true",
            "PTH, ZPD|||N, false", "LAB, ZPD|||, false", "PTH, ZPD||Y||Y, false", "LAB, '', false"})
    @DisplayName("should apply ZPD-3 to every result without changing measured values or narrative text")
    void shouldMarkEveryResult_whenTheReportRequiresConsent(String application, String zpd, boolean blocked)
            throws HL7Exception {
        MEDITECHHandler handler = createHandler(consentReport(application, zpd));

        assertThat(handler.isTestResultBlocked(0, 0)).isEqualTo(blocked);
        assertThat(handler.isTestResultBlocked(0, 1)).isEqualTo(blocked);
        assertThat(handler.isTestResultBlocked(1, 0)).isEqualTo(blocked);
        assertThat(handler.getOBXResult(0, 0)).isEqualTo("4.1");
        assertThat(handler.getOBXResult(0, 1)).isEqualTo("FAKE comment");
        assertThat(handler.getOBXResult(1, 0)).isEqualTo("FAKE findings");
    }

    @Test
    @DisplayName("should read the consent indicator anew for each MEDITECH report")
    void shouldClearTheMark_whenTheNextReportHasNoBlock() throws HL7Exception {
        MEDITECHHandler handler = createHandler(consentReport("LAB", "ZPD|||Y"));
        assertThat(handler.isTestResultBlocked(0, 0)).isTrue();
        handler.init(consentReport("PTH", ""));
        assertThat(handler.isTestResultBlocked(0, 0)).isFalse();
        handler.init(consentReport("PTH", "ZPD|||Y"));
        assertThat(handler.isTestResultBlocked(0, 0)).isTrue();
        handler.init(consentReport("LAB", "ZPD|||N"));
        assertThat(handler.isTestResultBlocked(0, 0)).isFalse();
    }

    @Test
    @DisplayName("should leave Interior Health's interpretation of ZPD unchanged")
    void shouldIgnoreTheMeditechMark_forIhaPoi() throws HL7Exception {
        IHAPOIHandler handler = new IHAPOIHandler();
        handler.init(consentReport("LAB", "ZPD|||Y"));
        assertThat(handler.isTestResultBlocked(0, 0)).isFalse();
    }

    private static String consentReport(String application, String zpd) {
        return "MSH|^~\\&|" + application + "|FAKELAB|CARLOS|CLINIC|20261001101500||ORU^R01|FAKE8|P|2.3\r"
                + "PID|1||9999999999|FAKE-ACC-8|FAKE^PATIENT^||19800102|F\r"
                + (zpd.isEmpty() ? "" : zpd + "\r")
                + "OBR|1|PL|FAKE-ACC-8|CHEM^Chemistry\r"
                + "OBX|1|NM|K^Potassium||4.1|mmol/L|||||F\r"
                + "OBX|2|TX|||FAKE comment||||||F\r"
                + "OBR|2|PL|FAKE-ACC-8|XR^FAKE report\r"
                + "OBX|1|TX|||FAKE findings||||||F\r";
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should return MEDITECH as message type")
    void shouldReturnMsgType_asMEDITECH(String hl7Body) throws HL7Exception {
        MEDITECHHandler handler = createHandler(hl7Body);
        assertThat(handler.getMsgType()).isEqualTo("MEDITECH");
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should parse sending application from MSH segment")
    void shouldParseSendingApplication_fromMshSegment(String hl7Body) throws HL7Exception {
        MEDITECHHandler handler = createHandler(hl7Body);
        assertThat(handler.getSendingApplication()).isNotNull();
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should parse message date from MSH segment")
    void shouldParseMsgDate_fromMshSegment(String hl7Body) throws HL7Exception {
        MEDITECHHandler handler = createHandler(hl7Body);
        assertThat(handler.getMsgDate()).isNotNull();
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should parse OBR count matching message structure")
    void shouldParseOBRCount_matchingMessageStructure(String hl7Body) throws HL7Exception {
        MEDITECHHandler handler = createHandler(hl7Body);
        assertThat(handler.getOBRCount()).isPositive();
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should parse OBX counts for all OBR segments")
    void shouldParseOBXCounts_forAllOBRSegments(String hl7Body) throws HL7Exception {
        MEDITECHHandler handler = createHandler(hl7Body);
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
        MEDITECHHandler handler = createHandler(hl7Body);
        assertThat(handler.getLastName()).isNotNull();
        assertThat(handler.getFirstName()).isNotNull();
        assertThat(handler.getSex()).isNotNull();
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should parse OBX result values for all segments")
    void shouldParseOBXResultValues_forAllSegments(String hl7Body) throws HL7Exception {
        MEDITECHHandler handler = createHandler(hl7Body);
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
    @DisplayName("should parse timestamp for first OBX segment")
    void shouldParseTimestamp_forFirstOBXSegment(String hl7Body) throws HL7Exception {
        MEDITECHHandler handler = createHandler(hl7Body);
        assertThat(handler.getTimeStamp(0, 0)).isNotNull();
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should parse ordering provider information")
    void shouldParseOrderingProvider_information(String hl7Body) throws HL7Exception {
        MEDITECHHandler handler = createHandler(hl7Body);
        assertThat(handler.getDocName()).isNotNull();
        assertThat(handler.getDocNums()).isNotNull();
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should parse service date from OBR segment")
    void shouldParseServiceDate_fromObrSegment(String hl7Body) throws HL7Exception {
        MEDITECHHandler handler = createHandler(hl7Body);
        assertThat(handler.getServiceDate()).isNotNull();
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should parse order status")
    void shouldParseOrderStatus(String hl7Body) throws HL7Exception {
        MEDITECHHandler handler = createHandler(hl7Body);
        assertThat(handler.getOrderStatus()).isNotNull();
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should pass audit check")
    void shouldPassAuditCheck(String hl7Body) throws HL7Exception {
        MEDITECHHandler handler = createHandler(hl7Body);
        assertThat(handler.audit()).isEqualTo("success");
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should parse filler order number")
    void shouldParseFillerOrderNumber(String hl7Body) throws HL7Exception {
        MEDITECHHandler handler = createHandler(hl7Body);
        assertThat(handler.getFillerOrderNumber()).isNotNull();
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should list each OBR's own heading once, in message order")
    void shouldListOwnHeadingPerObr_inMessageOrder(String hl7Body) throws HL7Exception {
        MEDITECHHandler handler = createHandler(hl7Body);

        Set<String> expected = new LinkedHashSet<>();
        for (int i = 0; i < handler.getOBRCount(); i++) {
            String header = handler.getObservationHeader(i, 0);
            expected.add(header.isEmpty() ? handler.getOBRName(i) : header);
        }

        assertThat(handler.getHeaders()).containsExactlyElementsOf(expected);
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should give every result line a heading the viewer can match")
    void shouldListHeadingOfEveryResultLine_forViewerMatching(String hl7Body) throws HL7Exception {
        MEDITECHHandler handler = createHandler(hl7Body);

        for (int i = 0; i < handler.getOBRCount(); i++) {
            for (int j = 0; j < handler.getOBXCount(i); j++) {
                assertThat(handler.getHeaders()).contains(MessageHandler.headingOf(handler, i, j));
            }
        }
    }

    /** The order without a name is listed as "FAKE-RAD"; only its own rows decide on its layout. */
    @ParameterizedTest
    @CsvSource({"ITS, TX|||FAKE line, true", "ITS, NM|K^Potassium||6.9|mmol/L, false", "LAB, TX|||FAKE line, true",
            "LAB, NM|K^Potassium||6.9|mmol/L, false", "PTH, ED|||^application^pdf^Base64^JVBERi0=, true"})
    @DisplayName("should call a heading narrative only when nothing under it was measured")
    void shouldTellNarrativeHeadings_byTheirOwnRows(String application, String row, boolean narrative) throws HL7Exception {
        String order = "|R|20261001100000|20261001100000||||||||||||FAKE-RAD||20261001110000|||F\r";
        MEDITECHHandler handler = createHandler("MSH|^~\\&|" + application + "|FAKELAB|CARLOS|CLINIC|20261001101500||ORU^R01|FAKE6|P|2.3\r"
                + "PID|1||9999999999|FAKE-ACC-6|FAKE^PATIENT^||19800102|F\r"
                + "OBR|1|PL|FAKE-ACC-6|XR^FAKE report" + order + "OBX|1|TX|||FAKE line||||||F\r"
                + "OBR|2|PL|FAKE-ACC-6|" + ("LAB".equals(application) ? "HEM^FAKE panel" : "") + order
                + "OBX|1|TX|||FAKE line||||||F\rOBX|2|" + row + "\r");

        assertThat(handler.isNarrative("FAKE report")).isTrue();
        assertThat(handler.getHeaders()).hasSize(2);
        assertThat(handler.isNarrative(handler.getHeaders().get(1))).isEqualTo(narrative);
    }

    /** Microbiology and pathology of Interior Health repeat the test on every line of its text. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "OBX|1|TX|UC^FAKE culture||FAKE line one|OBX|2|TX|UC^FAKE culture||FAKE line two; true",
            "OBX|1|FT|RPT^FAKE report||FAKE text that needs more room than the narrow column for a single result has, so it runs across the page.; true",
            "OBX|1|TX|HIV^FAKE screen||Negative; false",
            "OBX|1|TX|HIV^FAKE screen||Negative|OBX|2|TX|HBS^FAKE antigen||Negative; false",
            "OBX|1|TX|UC^FAKE first||FAKE one|OBX|2|TX|UC^FAKE second||FAKE two; false",
            "OBX|1|TX|UC^FAKE culture||FAKE line one|OBX|2|TX|UC^FAKE culture||FAKE line two|||A; false",
            "OBX|1|TX|UC^FAKE culture||FAKE line one|OBX|2|TX|||FAKE line two; false"})
    @DisplayName("should call the lines of one named test narrative, but not a short result")
    void shouldTellNarrativeHeadings_forTextOfOneNamedTest(String rows, boolean narrative) throws HL7Exception {
        MEDITECHHandler handler = createHandler("MSH|^~\\&|LAB^2.0|FAKELAB|CARLOS|CLINIC|20261001101500||ORU^R01|FAKE7|P|2.3\r"
                + "PID|1||9999999999|FAKE-ACC-7|FAKE^PATIENT^||19800102|F\r"
                + "OBR|1|PL|FAKE-ACC-7|UC^FAKE order|R|20261001100000|20261001100000||||||||||||||||MIC|F\r"
                + rows.replace("|OBX", "\rOBX") + "\r");

        assertThat(handler.isNarrative(handler.getHeaders().get(0))).isEqualTo(narrative);
    }

    @Test
    @DisplayName("classifying an empty first exam leaves orders and observations unchanged")
    void shouldPreserveEmptyExams_whenReadingResultTypes() throws HL7Exception {
        String report = String.join("\r",
                "MSH|^~\\&|LAB^2.0|FAKELAB|CARLOS|TEST|20261001100000||ORU^R01|FAKE-EMPTY|P|2.3",
                "PID|1||9999999999||FAKE^TEST",
                "OBR|1||FAKE1|AA^First exam",
                "OBR|2||FAKE2|BB^Second exam",
                "OBX|1|TX|T^Note||FAKE finding||||||F", "");

        for (MEDITECHHandler handler : List.of(new MEDITECHHandler(), new IHAPOIHandler())) {
            handler.init(report);
            assertThat(handler.getOBXCount(0)).isZero();
            assertThat(handler.getOBXCount(1)).isOne();
            assertThat(handler.isReportData()).isFalse();
            assertThat(handler.getOBXCount(0)).as(handler.getClass().getSimpleName()).isZero();

            assertThat(handler.getOBXValueType(1, 0)).isEqualTo("TX");
            assertThat(handler.getOBXValueType(0, 0)).isEmpty();
            assertThat(handler.getOBXValueType(1, 1)).isEmpty();
            assertThat(handler.getOBXValueType(2, 0)).isEmpty();
            assertThat(handler.getOBXValueType(-1, 0)).isEmpty();
            assertThat(handler.getOBXValueType(0, -1)).isEmpty();
            assertThat(handler.msg.getRESPONSE().getORDER_OBSERVATIONReps()).isEqualTo(2);
            assertThat(handler.getOBXCount(0)).isZero();
            assertThat(handler.getOBXCount(1)).isOne();
        }
    }

    @Test
    @DisplayName("should keep both exams' headings in a two-exam radiology report")
    void shouldKeepSeparateHeadings_forReportWhoseFirstExamHasNoResultLines() throws HL7Exception {
        String hl7Body = LabArchive.MEDITECH.messages().get("MEDITECH_test_data/POI_RESULTS_TO_0029_TEST-334838.txt");
        assertThat(hl7Body).as("two-exam radiology report").isNotNull();
        MEDITECHHandler handler = createHandler(hl7Body);

        assertThat(handler.getOBRCount()).isEqualTo(2);
        assertThat(handler.getOBXCount(0)).isZero();
        assertThat(handler.getOBXCount(1)).isEqualTo(35);
        assertThat(handler.getHeaders()).containsExactly("ABDOMEN 2-3 VIEWS", "CHEST 2 VIEWS *");
        assertThat(handler.getHeaders()).contains(handler.getObservationHeader(1, 0));
    }

    /**
     * Text alone is a line of the report, printed below its heading. A code, flag, range or unit makes it a
     * result, and a document is one.
     */
    @ParameterizedTest
    @CsvSource({
            "ITS, TX|||FAKE line, ''",
            "ITS, TX|ZQ7||FAKE line, ZQ7",
            "ITS, TX|||FAKE line|||A, unnamed",
            "ITS, ST|||FAKE line, ''",
            "ITS, NM|ZQ7||88.8|U/L|0-20|H, ZQ7",
            "ITS, NM|||5||0-9, unnamed",
            "ITS, ED|||^application^pdf^Base64^JVBERi0=, unnamed",
            "LAB, FT|||FAKE line||||||F, ''",
            "LAB, ST|||FAKE negative, unnamed",
            "LAB, NM|||5|mmol/L, unnamed"})
    @DisplayName("should name a result that came without a name, and not a line of narrative text")
    void shouldTellResultsFromNarrativeLines_whenTheNameIsMissing(String application, String row, String shown)
            throws HL7Exception {
        MEDITECHHandler handler = createHandler("MSH|^~\\&|" + application + "|FAKELAB|CARLOS|CLINIC|20261001101500||ORU^R01|FAKE6|P|2.3\r"
                + "PID|1||9999999999|FAKE-ACC-6|FAKE^PATIENT^||19800102|F\r"
                + "OBR|1|PL|FAKE-ACC-6|XR^FAKE report|R|20261001100000|20261001100000\r"
                + "OBX|1|ST|K^Potassium||4.1||||||F\r"
                + "OBX|2|" + row + "\r");

        assertThat(MessageHandler.displayName(handler, 0, 1, "unnamed")).isEqualTo(shown);
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should leave the narrative lines of the sample reports without a name")
    void shouldLeaveNarrativeLinesUnnamed_inEverySampleReport(String hl7Body) throws HL7Exception {
        MEDITECHHandler handler = createHandler(hl7Body);
        for (int i = 0; i < handler.getOBRCount(); i++) {
            for (int j = 0; j < handler.getOBXCount(i); j++) {
                assertThat(MessageHandler.displayName(handler, i, j, "unnamed")).isEqualTo(handler.getOBXName(i, j));
            }
        }
    }
}

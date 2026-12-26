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
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import static org.assertj.core.api.Assertions.*;
import static io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportNativeHistoryMapperUnitTest.render;
import io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.Plan;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.*;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirBundleParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirToHl7Converter;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.*;
import org.junit.jupiter.api.*;

@Tag("unit")
@Tag("cds-export")
class CdsExportNativeLaboratoryMapperUnitTest {
    static String segment(String name, int fields, Map<Integer, String> values) {
        var parts = new String[fields + 1];
        Arrays.fill(parts, "");
        parts[0] = name;
        values.forEach((i, value) -> parts[i] = value);
        return String.join("|", parts) + "\r";
    }

    static String message() {
        String header =
                "MSH|^~\\&|LABAPP|Native"
                        + " Lab|CARLOS|Clinic|20260710123000-0400||ORU^R01|native-1|P|2.5\r"
                        + "PID|1||EXTERNAL-27^^^LAB^MR||Synthetic^Native||20000102|F\r";
        String order =
                segment(
                        "OBR",
                        7,
                        Map.of(
                                1,
                                "1",
                                3,
                                "ACC-1",
                                4,
                                "PANEL^Metabolic panel^L",
                                6,
                                "20260708100000-0400",
                                7,
                                "20260709143500-0400"));
        String one =
                segment(
                        "OBX",
                        14,
                        Map.of(
                                1,
                                "1",
                                2,
                                "NM",
                                3,
                                "2345-7^Glucose^LN",
                                5,
                                "5.4",
                                6,
                                "mmol/L",
                                7,
                                "3.5-7.8",
                                8,
                                "N",
                                11,
                                "F",
                                14,
                                "20260709143500-0400"));
        String note = segment("NTE", 3, Map.of(1, "1", 3, "Exact café \\F\\ details 😀"));
        String two =
                segment(
                        "OBX",
                        14,
                        Map.of(
                                1,
                                "2",
                                2,
                                "ST",
                                3,
                                "COMMENT^Narrative^L",
                                5,
                                "A\\T\\B",
                                8,
                                "A",
                                11,
                                "F",
                                14,
                                "20260709143500-0400"));
        String secondOrder =
                segment(
                        "OBR",
                        7,
                        Map.of(1, "2", 3, "ACC-2", 4, "OTHER^Other panel^L", 7, "20260709"));
        String repeated =
                segment(
                        "OBX",
                        11,
                        Map.of(
                                1,
                                "1",
                                2,
                                "NM",
                                3,
                                "NATIVE^Repeated native result^L",
                                5,
                                "10~11",
                                6,
                                "mg/L",
                                11,
                                "P"));
        return header + order + one + note + two + secondOrder + repeated;
    }

    static CdsExportLaboratoryOccurrenceService.NativeSource source(String text) throws Exception {
        return source(text, null);
    }

    /**
     * @param obrDate the report date the upload stored ({@code hl7TextInfo.obr_date}, as
     *     MessageUploader writes it), or null
     */
    static CdsExportLaboratoryOccurrenceService.NativeSource source(String text, String obrDate)
            throws Exception {
        return source(text, obrDate, null);
    }

    /**
     * @param created the time CARLOS stored the report ({@code hl7TextMessage.created}, as the
     *     capture renders a DATETIME), or null
     */
    static CdsExportLaboratoryOccurrenceService.NativeSource source(
            String text, String obrDate, String created) throws Exception {
        var stored =
                new HashMap<>(
                        Map.of(
                                "lab_id",
                                "91",
                                "message",
                                Base64.getEncoder()
                                        .encodeToString(text.getBytes(StandardCharsets.UTF_8)),
                                "type",
                                "HL7"));
        if (created != null) stored.put("created", created);
        var message = row(Plan.LABORATORY_MESSAGES, "91", stored);
        var information =
                row(
                        Plan.LABORATORY_INFORMATION,
                        "92",
                        Map.of(
                                "id",
                                "92",
                                "lab_no",
                                "91",
                                "sending_facility",
                                "Native Lab",
                                "accessionNum",
                                "ACC-1"));
        if (obrDate != null) {
            var values = new LinkedHashMap<>(information.fields());
            values.put("obr_date", obrDate);
            information = new CdsExportCapturedTextRowDto(information.table(), information.recordKey(), values);
        }
        var routing =
                row(
                        Plan.LABORATORY_ROUTING,
                        "93",
                        Map.of(
                                "id",
                                "93",
                                "lab_no",
                                "91",
                                "demographic_no",
                                "27",
                                "lab_type",
                                "HL7"));
        return new CdsExportLaboratoryOccurrenceService.NativeSource(
                "91",
                message,
                information,
                routing,
                new CdsExportNativeLaboratoryParser()
                        .parse(message.fields().get("message"), () -> {}));
    }

    private static CdsExportCapturedTextRowDto row(
            Plan plan, String id, Map<String, String> values) {
        var fields = new LinkedHashMap<String, String>();
        plan.columns().forEach(c -> fields.put(c, null));
        fields.putAll(values);
        return new CdsExportCapturedTextRowDto(plan.table(), id, fields);
    }

    @Test
    void shouldAccountForEveryOrderObservationAndValueRepetition_beforeAnyClinicalMapping()
            throws Exception {
        assertThat(source(message()).parsed().observations())
                .extracting(CdsExportNativeLaboratoryParser.Observation::ordinal)
                .containsExactly("1:1:0", "1:2:0", "2:1:0", "2:1:1");
    }

    @Test
    void
            shouldExportEachNativeObservationThroughThePinnedSchema_withItsActualCodesValuesUnitsFlagsAndComments()
                    throws Exception {
        var source = source(message());
        var mapper = new CdsExportNativeLaboratoryMapper();
        var values = mapper.map(source, ZoneId.of("America/Toronto"));
        assertThat(values).hasSize(4);
        assertThat(values.getFirst().text())
                .containsEntry("ResultValue", "5.4")
                .containsEntry("ResultUnit", "mmol/L")
                .containsEntry("LabTestCode", "2345-7")
                .containsEntry("NotesFromLab", "Exact café | details 😀");
        assertThat(values.get(1).text()).containsEntry("ResultValue", "A&B");
        assertThat(values.get(2).text()).containsEntry("ResultValue", "10");
        assertThat(values.get(3).text()).containsEntry("ResultValue", "11");
        // No flag is the data dictionary's Unknown (review LAB-05).
        assertThat(values.get(2).flag()).isEqualTo("U");
        assertThat(values.get(2).enumFlag()).isTrue();
        assertThat(values.getFirst().dates().get("CollectionDateTime").lexical())
                .isEqualTo("2026-07-09T14:35:00-04:00");
        for (var value : values)
            assertThat(render(CdsCategory.LABORATORY_RESULTS, xml -> mapper.write(value, xml)))
                    .isNotEmpty();
        assertThat(render(CdsCategory.NEW_CATEGORY, xml -> mapper.writeSupporting(source, xml)))
                .isNotEmpty();
        var assessments = CdsExportNativeLaboratoryMapper.assessments(source);
        new CdsExportNativeFieldAssessmentValidator()
                .requireRepresentable(source.rows(), assessments, () -> {});
        assertThat(assessments)
                .hasSize(source.rows().stream().mapToInt(r -> r.fields().size()).sum());
    }

    @Test
    void shouldMarkTheLaboratorysDoNotDiscloseResults_asBlockedTestResults() throws Exception {
        String text = message();
        assertThat(text).contains("|F|||20260709143500-0400\rNTE");
        var mapper = new CdsExportNativeLaboratoryMapper();
        // CML/GDML: OBX-13 "BLOCKED" blocks that one result.
        var oneBlocked =
                mapper.map(
                        source(text.replace("|F|||20260709143500-0400\rNTE", "|F||BLOCKED|20260709143500-0400\rNTE")),
                        ZoneId.of("America/Toronto"));
        assertThat(oneBlocked).extracting(CdsExportNativeLaboratoryMapper.Value::blocked)
                .containsExactly(true, false, false, false);
        String xml =
                new String(
                        render(
                                CdsCategory.LABORATORY_RESULTS,
                                body -> mapper.write(oneBlocked.getFirst(), body)),
                        StandardCharsets.UTF_8);
        assertThat(xml).containsPattern("TestResultStatus>F</[^>]*TestResultStatus><[^>]*BlockedTestResult>Y</");
        assertThat(
                        new String(
                                render(
                                        CdsCategory.LABORATORY_RESULTS,
                                        body -> mapper.write(oneBlocked.get(1), body)),
                                StandardCharsets.UTF_8))
                .doesNotContain("BlockedTestResult");
        // MDS: a ZPD segment with ZPD-3 "Y" blocks every result of the message.
        var allBlocked =
                mapper.map(source(text + "ZPD|1||Y\r"), ZoneId.of("America/Toronto"));
        assertThat(allBlocked).extracting(CdsExportNativeLaboratoryMapper.Value::blocked)
                .containsOnly(true);
        assertThat(mapper.map(source(text + "ZPD|1||N\r"), ZoneId.of("America/Toronto")))
                .extracting(CdsExportNativeLaboratoryMapper.Value::blocked)
                .containsOnly(false);
    }

    @Test
    void shouldMarkTheResultsThePatientBlocked_inAReportAsOlisSentIt() throws Exception {
        // ZBR-1 "Y" blocks one test request; ZPD-3 "Y" blocks every result of the patient.
        assertThat(blockedByValue(olis("hl7-published-request-mark.hl7"))).containsExactly(false, true);
        String twoPatients = olis("hl7-published-patient-mark.hl7");
        String first = twoPatients.substring(0, twoPatients.indexOf("PID|2|"));
        assertThat(first).contains("ZPD|||Y|");
        assertThat(blockedByValue(first)).containsExactly(true);
        assertThat(blockedByValue(first.replace("ZPD|||Y|", "ZPD|||N|"))).containsExactly(false);
    }

    @Test
    void shouldMarkOnlyBlockedResults_inTheCopyOfAFhirOlisReport() throws Exception {
        for (boolean override : new boolean[] {false, true}) {
            var report = new OlisFhirBundleParser()
                    .parseJson(olis("fhir-request-block-two-requests.json"), override).reports().getFirst();
            String copy = new OlisFhirToHl7Converter().toHl7v251OruR01(report);
            assertThat(blockedByValue(copy)).as("override " + override).containsExactly(false, true);
            // The patient's block of everything, and an override used on a report without a block.
            assertThat(blockedByValue(withoutBlocks(copy).replace("PV1|", "ZPD|||Y|\rPV1|").replace("\rORC|", "\rZCO|1|Y|N\rORC|")))
                    .containsExactly(true, true);
            assertThat(blockedByValue(withoutBlocks(copy).replace("\rORC|", "\rZCO|1|N|Y\rORC|")))
                    .containsExactly(false, false);
        }
    }

    @Test
    void shouldMarkOnlyBlockedResults_inACopyStoredByAnEarlierBuild() throws Exception {
        // There ZPD-2 is the patient's block and ZPD-3 the override, and ZBX-3 the block of a result.
        String overridden = olis("hl7-stored-copy-override.hl7");
        assertThat(blockedByValue(olis("hl7-stored-copy-blocked.hl7"))).containsExactly(false, true);
        assertThat(blockedByValue(overridden)).containsExactly(false, true);
        String unblocked = overridden.replace("|Y|Y", "|N|Y");
        assertThat(blockedByValue(unblocked)).containsExactly(false, false);
        assertThat(blockedByValue(unblocked.replace("ZPD|1|N|Y", "ZPD|1|Y|N"))).containsExactly(true, true);
        // Another laboratory's message of the same HL7 version keeps the published position.
        assertThat(blockedByValue(unblocked.replace("|OLIS|", "|LABAPP|"))).containsExactly(true, true);
    }

    @Test
    void shouldSayInTheNotesThatADocumentIsBlocked_becauseReportsHaveNoBlockedElement() throws Exception {
        // OLIS can send a result as a document (OBX-2 ED); it leaves as a report, not as a result.
        String pdf = java.util.Base64.getEncoder()
                .encodeToString("%PDF-1.4\n% FAKE\n".getBytes(StandardCharsets.US_ASCII));
        String report = olis("hl7-published-request-mark.hl7")
                .replaceAll("OBX\\|1\\|NM\\|([^|]*)\\|\\|[^|]*\\|", "OBX|1|ED|$1||^TEXT^PDF^Base64^" + pdf + "|");
        String unblocked = report.replace("ZBR|Y|", "ZBR||");
        List<String> ordinary = documentNotes(unblocked);
        assertThat(ordinary).hasSize(2)
                .allSatisfy(notes -> assertThat(notes).doesNotContainIgnoringCase("blocked"));
        List<String> marked = documentNotes(report);
        assertThat(marked.getFirst()).isEqualTo(ordinary.getFirst());
        assertBlocked(marked.getLast());
        assertThat(documentNotes(unblocked.replace("PV1|", "ZPD|||Y|\rPV1|")))
                .hasSize(2).allSatisfy(CdsExportNativeLaboratoryMapperUnitTest::assertBlocked);
        // The mark some laboratories put on one result (OBX-13).
        assertThat(documentNotes(unblocked.replace("|N|||F", "|N|||F||BLOCKED")))
                .hasSize(2).allSatisfy(CdsExportNativeLaboratoryMapperUnitTest::assertBlocked);
    }

    private static void assertBlocked(String notes) {
        assertThat(notes)
                .startsWith("[CARLOS embedded laboratory document]\n"
                        + "Blocked: the patient or the laboratory restricted access to this result.\n")
                .contains("\"blocked\":true");
    }

    private static List<String> documentNotes(String message) throws Exception {
        var source = source(message);
        var notes = new ArrayList<String>();
        for (int i = 0; i < source.parsed().documents().size(); i++)
            notes.add(new CdsExportLaboratoryDocumentMapper()
                    .notes(source, i, CdsExportLaboratoryDocumentMapper.described(source, i),
                            CdsExportInboxReviewMapper.Reviews.NONE)
                    .notes());
        return notes;
    }

    private static String withoutBlocks(String copy) {
        return java.util.Arrays.stream(copy.split("\r")).filter(line -> !line.startsWith("ZCO|"))
                .map(line -> line.startsWith("ZBR|Y|") ? "ZBR||" + line.substring(6) : line)
                .collect(java.util.stream.Collectors.joining("\r", "", "\r"));
    }

    private static List<Boolean> blockedByValue(String message) throws Exception {
        return new CdsExportNativeLaboratoryMapper().map(source(message), ZoneId.of("America/Toronto")).stream()
                .map(CdsExportNativeLaboratoryMapper.Value::blocked).toList();
    }

    private static String olis(String fixture) throws Exception {
        try (var in = CdsExportNativeLaboratoryMapperUnitTest.class
                .getResourceAsStream("/olis/conformance/" + fixture)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void shouldKeepTextALaboratoryLeftUnescaped_insteadOfCuttingItAtTheFirstSeparator()
            throws Exception {
        // Review LAB-02: real feeds send unescaped & and ^ inside text.
        var source =
                source(
                        message()
                                .replace(
                                        "|ST|COMMENT^Narrative^L||A\\T\\B|",
                                        "|ST|COMMENT^Narrative^L||Hemolyzed & lipemic ^ repeat|")
                                .replace("Exact café \\F\\ details 😀", "Specimen A & B ^ C")
                                .replace("|mmol/L|3.5-7.8|", "|^mmol/L|3.5^5.0|"));
        var values = new CdsExportNativeLaboratoryMapper().map(source, ZoneId.of("America/Toronto"));
        assertThat(values.get(1).text()).containsEntry("ResultValue", "Hemolyzed & lipemic ^ repeat");
        assertThat(values.getFirst().text())
                .containsEntry("NotesFromLab", "Specimen A & B ^ C")
                .containsEntry("ReferenceRangeText", "3.5^5.0")
                .containsEntry("ResultUnit", "mmol/L");
        // A numeric value with an unexpected component is written whole, never cut; it held the
        // patient (CDS_EXPORT_NATIVE_LAB_VALUE_COMPONENTS_REQUIRES_REVIEW).
        assertThat(
                        new CdsExportNativeLaboratoryMapper()
                                .map(
                                        source(message().replace("||5.4|", "||5.4^9|")),
                                        ZoneId.of("America/Toronto"))
                                .getFirst()
                                .text())
                .containsEntry("ResultValue", "5.4^9");
    }

    @Test
    void shouldDecodeHl7FormattingEscapes_asCarlosDisplaysThem() throws Exception {
        // Review LAB-03.
        var source =
                source(
                        message()
                                .replace(
                                        "Exact café \\F\\ details 😀",
                                        "line1\\.br\\line2 \\H\\bold\\N\\ \\X4869\\ \\.sp2\\end"));
        var value =
                new CdsExportNativeLaboratoryMapper()
                        .map(source, ZoneId.of("America/Toronto"))
                        .getFirst();
        assertThat(value.text()).containsEntry("NotesFromLab", "line1\nline2 bold Hi \n\nend");
        // An escaped escape is literal text, never a line break.
        var literal =
                new CdsExportNativeLaboratoryMapper()
                        .map(
                                source(message().replace("Exact café \\F\\ details 😀", "a\\E\\.br\\E\\b")),
                                ZoneId.of("America/Toronto"))
                        .getFirst();
        assertThat(literal.text()).containsEntry("NotesFromLab", "a\\.br\\b");
    }

    @Test
    void shouldJoinTheContinuationLinesOfANarrative_intoOneResult() throws Exception {
        // Review LAB-08: TX/FT repetitions are lines of one narrative, not separate results.
        var source =
                source(
                        message()
                                .replace(
                                        "|ST|COMMENT^Narrative^L||A\\T\\B|",
                                        "|TX|COMMENT^Narrative^L||First line~Second line|"));
        assertThat(source.parsed().observations())
                .extracting(CdsExportNativeLaboratoryParser.Observation::ordinal)
                .containsExactly("1:1:0", "1:2:0", "2:1:0", "2:1:1");
        var values = new CdsExportNativeLaboratoryMapper().map(source, ZoneId.of("America/Toronto"));
        assertThat(values.get(1).text()).containsEntry("ResultValue", "First line\nSecond line");
    }

    @Test
    void shouldNameTheTestAndUseTheStoredAccession_withoutCarlosProvenanceInLabText()
            throws Exception {
        // Reviews LAB-04 (#3959), LAB-06 and LAB-07.
        var source = source(message().replace("OBR|1||ACC-1|", "OBR|1||ORDER-77|"));
        var values = new CdsExportNativeLaboratoryMapper().map(source, ZoneId.of("America/Toronto"));
        assertThat(values.getFirst().text())
                .containsEntry("TestName", "Glucose")
                .containsEntry("AccessionNumber", "ACC-1");
        assertThat(values.getFirst().text().get("TestResultsInformationReportedByTheLab"))
                .contains("Ordered test: Metabolic panel", "Order number: ORDER-77")
                .doesNotContain("CARLOS", "Native HL7");
        var unnamed =
                new CdsExportNativeLaboratoryMapper()
                        .map(
                                source(message().replace("|2345-7^Glucose^LN|", "|2345-7^^LN|")),
                                ZoneId.of("America/Toronto"));
        assertThat(unnamed.getFirst().text())
                .containsEntry("TestName", "Metabolic panel")
                .doesNotContainKey("TestNameReportedByLab");
    }

    @Test
    void shouldKeepTheStoredAccessionOnASecondOrdersResults_andNoteThatOrdersOwnNumber()
            throws Exception {
        // The installed-export oracle expects exactly this for its fixture's second OBR.
        var mapper = new CdsExportNativeLaboratoryMapper();
        var values = mapper.map(source(message()), ZoneId.of("America/Toronto"));
        assertThat(values.getFirst().text())
                .containsEntry("AccessionNumber", "ACC-1")
                .containsEntry(
                        "TestResultsInformationReportedByTheLab", "Ordered test: Metabolic panel");
        for (var value : values.subList(2, 4)) {
            assertThat(value.text())
                    .containsEntry("AccessionNumber", "ACC-1")
                    .containsEntry(
                            "TestResultsInformationReportedByTheLab",
                            "Ordered test: Other panel\nOrder number: ACC-2");
            assertThat(
                            new String(
                                    render(
                                            CdsCategory.LABORATORY_RESULTS,
                                            xml -> mapper.write(value, xml)),
                                    StandardCharsets.UTF_8))
                    .contains("resultNormalAbnormalFlagAsEnum>U<")
                    .doesNotContain("resultNormalAbnormalFlagAsPlainText");
        }
    }

    @Test
    void shouldWriteTheSupportingRecordInOneFixedKeyOrder_soAnUnchangedReportRepeatsItsBytes()
            throws Exception {
        var source = source(message());
        var mapper = new CdsExportNativeLaboratoryMapper();
        String first =
                new String(
                        render(CdsCategory.NEW_CATEGORY, xml -> mapper.writeSupporting(source, xml)),
                        StandardCharsets.UTF_8);
        assertThat(
                        new String(
                                render(
                                        CdsCategory.NEW_CATEGORY,
                                        xml -> mapper.writeSupporting(source, xml)),
                                StandardCharsets.UTF_8))
                .isEqualTo(first);
        String content =
                first.substring(
                        first.indexOf("Content>") + "Content>".length(),
                        first.indexOf("</", first.indexOf("Content>")));
        // Map.of iterates in a per-JVM salted order; this order must not depend on the JVM.
        assertThat(content)
                .startsWith("{\"version\":1,\"rows\":[{\"table\":\"hl7TextMessage\",\"fields\":{");
        var rows =
                com.fasterxml.jackson.databind.json.JsonMapper.builder()
                        .build()
                        .readTree(content)
                        .get("rows");
        assertThat(rows).hasSize(3);
        for (var row : rows) {
            assertThat(row.fieldNames()).toIterable().containsExactly("table", "fields");
            var fields = new ArrayList<String>();
            row.get("fields").fieldNames().forEachRemaining(fields::add);
            assertThat(fields).isNotEmpty().isSorted();
        }
    }

    @Test
    void shouldLeaveOutAnElementItsValueOverflows_insteadOfHoldingTheReport() throws Exception {
        // A coded (CE) result longer than ResultValue, a reference range longer than its
        // element and repeated flags longer than theirs: none is clipped and none holds the
        // chart. The laboratory's own text is written whole with its facts, and the complete
        // message travels in CARLOS.Laboratory.v1.
        var mapper = new CdsExportNativeLaboratoryMapper();
        String full = "Coded organism description ".repeat(6).strip();
        var coded =
                mapper.map(
                                source(
                                        message()
                                                .replace(
                                                        "|ST|COMMENT^Narrative^L||A\\T\\B|",
                                                        "|CE|COMMENT^Narrative^L||" + full + "|")),
                                ZoneId.of("America/Toronto"))
                        .get(1);
        assertThat(coded.text()).doesNotContainKey("ResultValue");
        assertThat(coded.text().get("TestResultsInformationReportedByTheLab"))
                .contains("Result text (complete):\n" + full);
        String range = "r".repeat(1025);
        var ranged =
                mapper.map(
                                source(message().replace("|3.5-7.8|N|", "|" + range + "|N|")),
                                ZoneId.of("America/Toronto"))
                        .getFirst();
        assertThat(ranged.text()).doesNotContainKey("ReferenceRangeText");
        String flags = "FLAG-" + "x".repeat(50);
        var flagged =
                mapper.map(
                                source(message().replace("|3.5-7.8|N|", "|3.5-7.8|" + flags + "|")),
                                ZoneId.of("America/Toronto"))
                        .getFirst();
        assertThat(flagged.enumFlag()).isTrue();
        assertThat(flagged.text().get("TestResultsInformationReportedByTheLab"))
                .contains("Abnormal flags (complete): " + flags);
    }

    @Test
    void shouldWriteAnHl7ChangeUpFlag_asPlainTextRatherThanTheCdsUnknown() throws Exception {
        // Review LAB-05: HL7 U is "significant change up"; the CDS enumeration's U is Unknown.
        var mapper = new CdsExportNativeLaboratoryMapper();
        var value =
                mapper.map(source(message().replace("|3.5-7.8|N|", "|3.5-7.8|U|")), ZoneId.of("America/Toronto"))
                        .getFirst();
        assertThat(value.enumFlag()).isFalse();
        assertThat(new String(render(CdsCategory.LABORATORY_RESULTS, xml -> mapper.write(value, xml)), StandardCharsets.UTF_8))
                .contains("resultNormalAbnormalFlagAsPlainText>U<");
    }

    @Test
    void shouldPreserveExplicitHl7NullResults_asAbsentValuesWithTheirActualStatus()
            throws Exception {
        var source = source(message().replace("||5.4|mmol/L", "||\"\"|mmol/L"));
        var value =
                new CdsExportNativeLaboratoryMapper()
                        .map(source, ZoneId.of("America/Toronto"))
                        .getFirst();
        assertThat(value.text())
                .doesNotContainKey("ResultValue")
                .containsEntry("TestResultStatus", "F");
        assertThat(
                        render(
                                CdsCategory.LABORATORY_RESULTS,
                                xml -> new CdsExportNativeLaboratoryMapper().write(value, xml)))
                .isNotEmpty();
    }

    @Test
    void shouldDecodeAnHl7EscapeExactlyOnce_andKeepAuthoredWhitespace() throws Exception {
        String literal = "  Literal \\E\\F\\E\\ text  ";
        var source =
                source(
                        message()
                                .replace(
                                        "|ST|COMMENT^Narrative^L||A\\T\\B|",
                                        "|ST|COMMENT^Narrative^L||" + literal + "|"));
        var value =
                new CdsExportNativeLaboratoryMapper()
                        .map(source, ZoneId.of("America/Toronto"))
                        .get(1);
        assertThat(value.text().get("ResultValue")).isEqualTo("  Literal \\F\\ text  ");
    }

    @Test
    void shouldPreserveLongTextResultsWithoutClipping_andKeepThemDistinctFromRawSourceMessages()
            throws Exception {
        String full = "Authored result text café 😀 ".repeat(30);
        var source =
                source(
                        message()
                                .replace(
                                        "|ST|COMMENT^Narrative^L||A\\T\\B|",
                                        "|TX|COMMENT^Narrative^L||" + full + "|"));
        var result =
                new CdsExportNativeLaboratoryMapper()
                        .map(source, ZoneId.of("America/Toronto"))
                        .get(1);
        assertThat(result.text()).doesNotContainKey("ResultValue");
        assertThat(result.text().get("TestResultsInformationReportedByTheLab"))
                .contains(full)
                .doesNotContain("MSH|");
    }

    @Test
    void shouldExportAnyValueTypeAndAResultSentBeforeItsOrder_butNoOtherPatientsPart()
            throws Exception {
        var toronto = ZoneId.of("America/Toronto");
        var mapper = new CdsExportNativeLaboratoryMapper();
        // A value type this mapping does not read structurally is the laboratory's text of it
        // (CDS_EXPORT_NATIVE_LAB_VALUE_TYPE_REQUIRES_REVIEW held the patient).
        assertThat(mapper.map(source(message().replace("|NM|", "|CP|")), toronto).getFirst().text())
                .containsEntry("ResultValue", "5.4");
        // A result after an ORC but before its OBR is a result of no order: its order fields are
        // empty and it carries the chart's report date (CDS_EXPORT_NATIVE_LAB_RESULT_WITHOUT_ORDER
        // held the patient). The upload stored no report date here, so that date is MSH-7's.
        var orphan = source(message().replace("OBR|2", "ORC|2"));
        assertThat(orphan.parsed().observations().getLast().order()).isNull();
        var values = mapper.map(orphan, toronto);
        assertThat(values).hasSize(4);
        assertThat(values.getLast().text())
                .containsEntry("TestName", "Repeated native result")
                .doesNotContainKey("TestResultsInformationReportedByTheLab");
        assertThat(values.getLast().dates().get("CollectionDateTime").lexical())
                .isEqualTo("2026-07-10T12:30:00-04:00");
        for (var value : values)
            CdsExportNativeHistoryMapperUnitTest.render(
                    CdsCategory.LABORATORY_RESULTS, xml -> mapper.write(value, xml));
        // A message naming two patients exports only this chart's part of it, never another
        // patient's (CDS_EXPORT_NATIVE_LAB_MULTIPLE_PATIENTS held the patient). Read for a chart
        // neither PID names, nothing of it is exported
        // (CdsExportNativeLaboratoryMultiPatientUnitTest has the other cases).
        var batch = source(message() + "PID|2||ANOTHER\r");
        assertThat(batch.foreign()).isTrue();
        assertThat(batch.parsed().observations()).isEmpty();
        assertThatThrownBy(
                        () ->
                                new CdsExportNativeLaboratoryParser()
                                        .parse("not valid base64!", () -> {}))
                .hasMessage("CDS_EXPORT_NATIVE_LAB_MESSAGE_REQUIRES_REVIEW");
    }

    @Test
    void shouldWriteEveryTimeItCan_andStateEachSentTimeNotWrittenAsSentWithTheLabFacts()
            throws Exception {
        // These held the patient (CDS_EXPORT_NATIVE_LAB_OFFSET_REQUIRES_REVIEW,
        // ..._DATE_REQUIRES_REVIEW, ..._CLOCK_PRECISION_REQUIRES_REVIEW).
        var toronto = ZoneId.of("America/Toronto");
        var mapper = new CdsExportNativeLaboratoryMapper();
        String text =
                message()
                        // OBR-6: a thirteenth month is no calendar time.
                        .replace("|20260708100000-0400|", "|20261308100000|")
                        // OBX-14 of the first result: an offset no xs:dateTime holds.
                        .replace(
                                "|3.5-7.8|N|||F|||20260709143500-0400",
                                "|3.5-7.8|N|||F|||20260709143500+2500")
                        // OBX-14 of the second: thirteen digits, no HL7 time; OBR-7 is used.
                        .replace("|A|||F|||20260709143500-0400", "|A|||F|||2026070914350");
        var values = mapper.map(source(text), toronto);
        var first = values.getFirst();
        assertThat(first.dates())
                .doesNotContainKey("LabRequisitionDateTime")
                .containsEntry(
                        "CollectionDateTime",
                        new CdsExportDateDto(CdsExportDateDto.Precision.DATE_TIME, "2026-07-09T14:35:00"));
        assertThat(first.text().get("TestResultsInformationReportedByTheLab"))
                .isEqualTo(
                        "Ordered test: Metabolic panel\n"
                                + "Requisition time sent by the laboratory: 20261308100000\n"
                                + "Collection time sent by the laboratory: 20260709143500+2500");
        var second = values.get(1);
        assertThat(second.dates().get("CollectionDateTime").lexical())
                .isEqualTo("2026-07-09T14:35:00-04:00");
        assertThat(second.text().get("TestResultsInformationReportedByTheLab"))
                .endsWith("Collection time sent by the laboratory: 2026070914350");
        // Neither OBX-14 nor OBR-7 a calendar time: both are stated, and the chart's date is
        // used (the upload stored 2026-07-10 12:30:00, which MSH-7 sent).
        var undated =
                source(
                        text.replace("|20260709143500-0400\r", "|2026-07-09\r"),
                        "2026-07-10 12:30:00");
        var chart = mapper.map(undated, toronto).get(1);
        assertThat(chart.dates().get("CollectionDateTime").lexical())
                .isEqualTo("2026-07-10T12:30:00-04:00");
        assertThat(chart.text().get("TestResultsInformationReportedByTheLab"))
                .endsWith(
                        "Collection time sent by the laboratory: 2026070914350\n"
                                + "Collection time sent by the laboratory: 2026-07-09");
        assertThat(CdsExportNativeLaboratoryMapper.undated(undated)).containsExactly("1:2:0");
        for (var value : values)
            CdsExportNativeHistoryMapperUnitTest.render(
                    CdsCategory.LABORATORY_RESULTS, xml -> mapper.write(value, xml));
    }

    @Test
    void shouldWriteAnEmptyLaboratoryName_whenTheReportNamesNoLaboratory() throws Exception {
        // It held the patient (CDS_EXPORT_NATIVE_LAB_NAME_REQUIRED). LaboratoryName is mandatory
        // and its type allows empty text, which is what CARLOS holds.
        var mapper = new CdsExportNativeLaboratoryMapper();
        var toronto = ZoneId.of("America/Toronto");
        var values = mapper.map(unstored(message().replace("|LABAPP|Native Lab|", "|LABAPP||")), toronto);
        assertThat(values.getFirst().text()).containsEntry("LaboratoryName", "");
        String xml =
                new String(
                        CdsExportNativeHistoryMapperUnitTest.render(
                                CdsCategory.LABORATORY_RESULTS,
                                body -> mapper.write(values.getFirst(), body)),
                        StandardCharsets.UTF_8);
        // Valid against the schema: render() validates the file.
        assertThat(xml).contains("<LaboratoryResults><LaboratoryName></LaboratoryName>");
        // A name longer than the element's 120 characters is written whole with the facts.
        String longName = "Regional laboratory ".repeat(7).strip();
        var named =
                mapper.map(
                        unstored(message().replace("|LABAPP|Native Lab|", "|LABAPP|" + longName + "|")),
                        toronto);
        assertThat(named.getFirst().text())
                .containsEntry("LaboratoryName", "")
                .containsEntry(
                        "TestResultsInformationReportedByTheLab",
                        "Laboratory name (complete): " + longName + "\nOrdered test: Metabolic panel");
    }

    /** {@link #source}, with no sending facility stored: the name is MSH-4's. */
    private static CdsExportLaboratoryOccurrenceService.NativeSource unstored(String text)
            throws Exception {
        var source = source(text);
        var fields = new LinkedHashMap<>(source.information().fields());
        fields.put("sending_facility", null);
        return new CdsExportLaboratoryOccurrenceService.NativeSource(
                source.id(),
                source.message(),
                new CdsExportCapturedTextRowDto(
                        source.information().table(), source.information().recordKey(), fields),
                source.routing(),
                source.parsed());
    }

    @Test
    void shouldExportAReportHoldingACharacterXmlCannotCarry_insteadOfHoldingTheChart()
            throws Exception {
        // A control character a sending system left in a result, or hexadecimal escape data
        // that is not UTF-8 text, held the chart (CDS_EXPORT_NATIVE_LAB_MESSAGE_ENCODING,
        // ..._WIRE_TEXT_REQUIRES_REVIEW, ..._ESCAPE_REQUIRES_REVIEW). The value now shows U+FFFD
        // for the character and the escape as it was sent; the stored message travels exactly
        // in the report's CARLOS.NativeLaboratory.v1 record.
        var mapper = new CdsExportNativeLaboratoryMapper();
        var values =
                mapper.map(
                        source(
                                message()
                                        .replace(
                                                "|ST|COMMENT^Narrative^L||A\\T\\B|",
                                                "|ST|COMMENT^Narrative^L||bell\u0007 caf\\XE9\\ end|")),
                        ZoneId.of("America/Toronto"));
        assertThat(values.get(1).text().get("ResultValue")).isEqualTo("bell\uFFFD caf\\XE9\\ end");
        for (var value : values)
            CdsExportNativeHistoryMapperUnitTest.render(
                    CdsCategory.LABORATORY_RESULTS, xml -> mapper.write(value, xml));
    }

    @Test
    void shouldParseTheWholeMessage_whenItIsLongerOrHasMoreResultsThanTheFormerLimits()
            throws Exception {
        // Before: a message past about 2.1 MB (CDS_EXPORT_NATIVE_LAB_MESSAGE_CAPACITY), 8,192
        // results (..._RESULT_CAPACITY) or 32,768 segments (..._SEGMENT_CAPACITY) held the patient.
        var text = new StringBuilder(message());
        for (int i = 0; i < 8200; i++)
            text.append("OBX|")
                    .append(100 + i)
                    .append("|NM|2345-7^Glucose^LN||5.4|mmol/L|||||F\r");
        text.append("NTE|1||").append("n".repeat(2_200_000)).append('\r');
        var parsed =
                new CdsExportNativeLaboratoryParser()
                        .parse(
                                Base64.getEncoder()
                                        .encodeToString(
                                                text.toString().getBytes(StandardCharsets.UTF_8)),
                                () -> {});
        assertThat(parsed.observations()).hasSizeGreaterThan(8200);
        assertThat(parsed.observations().getLast().comments()).hasSize(1);
    }

    @Test
    void
            shouldPreservePartialDateAndExplicitOffsetPrecision_andNeverInventMinuteSecondsOrDstOffsets()
                    throws Exception {
        assertThat(CdsExportNativeLaboratoryMapper.temporal("2020", null).lexical())
                .isEqualTo("2020");
        assertThat(CdsExportNativeLaboratoryMapper.temporal("202002", null).lexical())
                .isEqualTo("2020-02");
        assertThat(CdsExportNativeLaboratoryMapper.temporal("20200229", null).lexical())
                .isEqualTo("2020-02-29");
        assertThat(
                        CdsExportNativeLaboratoryMapper.temporal("20260709143500.123400-0400", null)
                                .lexical())
                .isEqualTo("2026-07-09T14:35:00.1234-04:00");
        // A minute-precision time is exported as its date; the seconds are never invented.
        assertThat(
                        CdsExportNativeLaboratoryMapper.temporal(
                                        "202607091435", ZoneId.of("America/Toronto"))
                                .lexical())
                .isEqualTo("2026-07-09");
        // Text that is no HL7 time is no date; it held the patient.
        assertThat(
                        CdsExportNativeLaboratoryMapper.temporal(
                                "2026070914351", ZoneId.of("America/Toronto")))
                .isNull();
        // A time with no offset inside the autumn overlap is its wall-clock time with no offset
        // (CdsExportNativeHistoryMapper.clock); it held the patient.
        assertThat(
                        CdsExportNativeLaboratoryMapper.temporal(
                                        "20261101013000", ZoneId.of("America/Toronto"))
                                .lexical())
                .isEqualTo("2026-11-01T01:30:00");
    }
}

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

import static io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportNativeHistoryMapperUnitTest.render;
import static io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportNativeLaboratoryMapperUnitTest.message;
import static io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportNativeLaboratoryMapperUnitTest.source;
import static org.assertj.core.api.Assertions.*;

import io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTextRowDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportDateDto;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Ordinary inbound HL7 lab feeds (Excelleris, Epsilon, CML) that used to hold the patient:
 * structured numeric (SN) results, embedded documents (ED), hour or minute timestamps and orders
 * without results. An ORU message without its trigger is refused as CARLOS's own handlers refuse
 * it. The repository's own sample messages drive each case.
 */
@Tag("unit")
@Tag("cds-export")
class CdsExportNativeLaboratoryFeedUnitTest {
    private static final ZoneId TORONTO = ZoneId.of("America/Toronto");

    /** The messages of a repository sample file, each as CARLOS stores it (CR separators). */
    static List<String> fixture(String resource) throws IOException {
        String text;
        try (InputStream input =
                CdsExportNativeLaboratoryFeedUnitTest.class.getResourceAsStream(
                        "/labs/" + resource)) {
            assertThat(input).as(resource).isNotNull();
            text = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        var messages = new ArrayList<String>();
        var matcher = Pattern.compile("MSH\\|.*?(?=\\]\\]>|\\z)", Pattern.DOTALL).matcher(text);
        while (matcher.find())
            messages.add(
                    String.join("\r", matcher.group().strip().split("\r\n|\r|\n")) + "\r");
        return messages;
    }

    /**
     * The messages of a repository sample file exactly as the lab upload screen stores them. An
     * Excelleris ON file is XML: {@code ExcellerisOntarioHandler.parse} stores each message's
     * CDATA text as the XML parser returns it, so its segments end with LF (XML line-end
     * normalization turns CR LF and CR into LF), never with the CR {@link #fixture} rebuilds.
     */
    static List<String> stored(String resource) throws IOException {
        var messages = new ArrayList<String>();
        for (String message : fixture(resource))
            messages.add(message.replace('\r', '\n'));
        return messages;
    }

    /** The MSH segment and one patient's PID, OBR, OBX and NTE segments of a batch file. */
    static String patient(String batch, int patient) {
        var segments = batch.split("\r");
        var result = new StringBuilder(segments[0]).append('\r');
        int seen = 0;
        for (int i = 1; i < segments.length; i++) {
            if (segments[i].startsWith("PID")) seen++;
            if (seen == patient) result.append(segments[i]).append('\r');
        }
        return result.toString();
    }

    @Test
    void shouldExportAStructuredNumeric_asItsComparatorNumberSeparatorAndUnit() throws Exception {
        var mapper = new CdsExportNativeLaboratoryMapper();
        for (var entry :
                List.of(
                        List.of(">^60", ">60"),
                        List.of("^1^:^20", "1:20"),
                        List.of("^10^-^20", "10-20"),
                        List.of("^2^+", "2+"),
                        List.of("<=^0.5", "<=0.5"),
                        List.of("^4.2", "4.2"))) {
            var values =
                    mapper.map(
                            source(
                                    message()
                                            .replace("|NM|2345-7^Glucose^LN||5.4|", "|SN|33914-3^eGFR^LN||" + entry.getFirst() + "|")
                                            .replace("|mmol/L|3.5-7.8|", "|mL/min/1.73m2|>59|")),
                            TORONTO);
            assertThat(values.getFirst().text())
                    .as(entry.getFirst())
                    .containsEntry("ResultValue", entry.get(1))
                    .containsEntry("ResultUnit", "mL/min/1.73m2")
                    .containsEntry("ReferenceRangeText", ">59");
            assertThat(
                            new String(
                                    render(
                                            CdsCategory.LABORATORY_RESULTS,
                                            xml -> mapper.write(values.getFirst(), xml)),
                                    StandardCharsets.UTF_8))
                    .contains(entry.get(1).replace("<", "&lt;").replace(">", "&gt;"));
        }
    }

    @Test
    void shouldRenderTheExcellerisEscapedTitre_asOneToTwentyWithoutHoldingThePatient()
            throws Exception {
        String text = fixture("Excelleris-ON/excellerisON-Micro.xml").get(2);
        assertThat(text).contains("|SN|29953-7^Nuclear Antibody Titre||\\S\\1\\S\\:\\S\\20|");
        var source = source(text);
        var values = new CdsExportNativeLaboratoryMapper().map(source, TORONTO);
        assertThat(values)
                .filteredOn(value -> "29953-7".equals(value.text().get("LabTestCode")))
                .singleElement()
                .satisfies(
                        value ->
                                assertThat(value.text())
                                        .containsEntry("ResultValue", "1:20")
                                        .containsEntry("ReferenceRangeText", "< 1:40"));
        assertThat(values).hasSize(source.parsed().observations().size());
    }

    @Test
    void shouldExportAnUploadedExcellerisTitre_fromItsLfSeparatedStoredText() throws Exception {
        // Census chart FAKE-C2N-A27SN: this message uploaded through the lab upload screen was
        // held as CDS_EXPORT_NATIVE_LAB_INCOMPLETE_MESSAGE. Read as stored, HAPI saw one MSH
        // segment (it ends a segment only at CR), so no PID and no OBR.
        String text = stored("Excelleris-ON/excellerisON-Micro.xml").get(2);
        assertThat(text).doesNotContain("\r").contains("\nPID|").contains("\nOBR|");
        var handler = new io.github.carlos_emr.carlos.lab.ca.all.parsers.ExcellerisOntarioHandler();
        handler.init(text);
        assertThat(handler.getOBRCount()).isEqualTo(1);
        var source = source(text);
        var values = new CdsExportNativeLaboratoryMapper().map(source, TORONTO);
        assertThat(values).hasSize(handler.getOBXCount(0)).hasSize(4);
        assertThat(values)
                .filteredOn(value -> "29953-7".equals(value.text().get("LabTestCode")))
                .singleElement()
                .satisfies(
                        value ->
                                assertThat(value.text())
                                        .containsEntry("ResultValue", "1:20")
                                        .containsEntry("ReferenceRangeText", "< 1:40"));
        // The same report stored with CR or CR LF separators reads identically.
        var cr = new CdsExportNativeLaboratoryMapper().map(source(text.replace('\n', '\r')), TORONTO);
        var crlf =
                new CdsExportNativeLaboratoryMapper()
                        .map(source(text.replace("\n", "\r\n")), TORONTO);
        assertThat(cr.stream().map(value -> value.text()).toList())
                .isEqualTo(values.stream().map(value -> value.text()).toList())
                .isEqualTo(crlf.stream().map(value -> value.text()).toList());
    }

    @Test
    void shouldExportAnUploadedExcellerisPdf_fromItsLfSeparatedStoredText() throws Exception {
        // Census chart FAKE-C2N-A27ED: an Excelleris ON report whose only result is an embedded
        // PDF, stored by the lab upload screen with LF between segments.
        String text = stored("Excelleris-ON/Accession Format Update_ Clinical Phase 1 QA.xml").get(4);
        assertThat(text).doesNotContain("\r").contains("\nOBX|1|ED|PDF^PDF||JVBERi0");
        var handler = new io.github.carlos_emr.carlos.lab.ca.all.parsers.ExcellerisOntarioHandler();
        handler.init(text);
        assertThat(handler.getOBRCount()).isEqualTo(1);
        var source = source(text);
        assertThat(source.parsed().documents())
                .extracting(CdsExportNativeLaboratoryParser.Observation::ordinal)
                .containsExactly("1:1:0");
        assertThat(source.parsed().observations()).isEmpty();
        assertThat(new CdsExportNativeLaboratoryMapper().map(source, TORONTO)).isEmpty();
        var payload = CdsExportLaboratoryDocumentMapper.payload(source, 0);
        assertThat(new String(payload.bytes(), 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        var mapper = new CdsExportLaboratoryDocumentMapper();
        String path = "Reports/" + "c".repeat(64) + ".pdf";
        var report =
                mapper.map(
                        source,
                        0,
                        payload,
                        path,
                        "pdf",
                        TORONTO,
                        CdsExportInboxReviewMapper.Reviews.NONE);
        assertThat(report.text())
                .containsEntry("Format", "Binary")
                .containsEntry("Class", "Lab Report")
                .containsEntry("FilePath", path);
        assertThat(render(CdsCategory.REPORTS, body -> mapper.write(report, body))).isNotEmpty();
    }

    @Test
    void shouldExportTheEpsilonSpecificGravity_andItsMinutePrecisionRequisitionAsADate()
            throws Exception {
        String batch = fixture("HL7-Epsilon/medhealth-general.hl7").getFirst();
        // The sample leaves OBR-7 and OBX-14 empty, so it states no collection time at all; a
        // minute-precision OBX-14 like its OBR-6 exercises the collection path.
        String text =
                patient(batch, 3)
                        .replace("|F||||||\r", "|F|||201204030004|||\r");
        assertThat(text).contains("|SN|URINALYSIS^S.G^Specific Gravity||>=1.030|");
        var values = new CdsExportNativeLaboratoryMapper().map(source(text), TORONTO);
        assertThat(values).hasSize(8);
        assertThat(values.getLast().text())
                .containsEntry("ResultValue", ">=1.030")
                .containsEntry("ReferenceRangeText", "1.010-1.030");
        for (var value : values) {
            assertThat(value.dates().get("LabRequisitionDateTime"))
                    .isEqualTo(new CdsExportDateDto(CdsExportDateDto.Precision.DATE, "2012-04-03"));
            assertThat(value.dates().get("CollectionDateTime"))
                    .isEqualTo(new CdsExportDateDto(CdsExportDateDto.Precision.DATE, "2012-04-03"));
        }
    }

    @Test
    void shouldExportTheChartsReportDate_whenTheEpsilonSampleSendsNoCollectionTime()
            throws Exception {
        // OBR-7 and OBX-14 are empty. MessageUploader stored EpsilonHandler.getServiceDate()
        // (OBR-6, "2012-04-03 00:04") as hl7TextInfo.obr_date, the date the chart lists.
        String text = patient(fixture("HL7-Epsilon/medhealth-general.hl7").getFirst(), 3);
        var source = CdsExportNativeLaboratoryMapperUnitTest.source(text, "2012-04-03 00:04:00");
        var mapper = new CdsExportNativeLaboratoryMapper();
        var values = mapper.map(source, TORONTO);
        assertThat(values).hasSize(8);
        for (var value : values)
            // OBR-6 has minute precision: its date, with no invented seconds.
            assertThat(value.dates().get("CollectionDateTime"))
                    .isEqualTo(new CdsExportDateDto(CdsExportDateDto.Precision.DATE, "2012-04-03"));
        assertThat(CdsExportNativeLaboratoryMapper.chartDateSource(source))
                .isEqualTo("OBR[1]-6");
        String supporting =
                new String(
                        render(
                                CdsCategory.NEW_CATEGORY,
                                xml -> mapper.writeSupporting(source, xml)),
                        StandardCharsets.UTF_8);
        assertThat(supporting)
                .contains(
                        "CHART_REPORT_DATE_WITHOUT_SENT_COLLECTION_TIME",
                        "\"source\":\"OBR[1]-6\"",
                        "\"observations\":[\"1:1:0\"");
        var assessments = CdsExportNativeLaboratoryMapper.assessments(source);
        new CdsExportNativeFieldAssessmentValidator()
                .requireRepresentable(source.rows(), assessments, () -> {});
        assertThat(
                        assessments.get(
                                new io.github.carlos_emr.carlos.demographic.cdsexport.dto
                                        .CdsExportNativeFieldKeyDto(
                                        "hl7TextInfo", source.information().recordKey(), "obr_date")))
                .satisfies(
                        decision -> {
                            assertThat(decision.rule())
                                    .isEqualTo("CHART_REPORT_DATE_WITHOUT_SENT_COLLECTION_TIME");
                            assertThat(decision.destination())
                                    .isEqualTo("LaboratoryResults/CollectionDateTime");
                        });
    }

    @Test
    void shouldUseTheStoredReportDate_whenNoHl7FieldGivesTheChartsDate() throws Exception {
        // A handler that formatted its service date from a field this exporter does not name:
        // the date the chart lists, whose time the upload may have padded, is exported as a date.
        String text = patient(fixture("HL7-Epsilon/medhealth-general.hl7").getFirst(), 3);
        var source = CdsExportNativeLaboratoryMapperUnitTest.source(text, "2012-04-05 09:30:00");
        var values = new CdsExportNativeLaboratoryMapper().map(source, TORONTO);
        assertThat(values.getFirst().dates().get("CollectionDateTime"))
                .isEqualTo(new CdsExportDateDto(CdsExportDateDto.Precision.DATE, "2012-04-05"));
        assertThat(CdsExportNativeLaboratoryMapper.chartDateSource(source))
                .isEqualTo("hl7TextInfo.obr_date");
        // The upload stores an empty report date when it cannot read the handler's
        // (UtilDateUtilities.StringToDate answers null): the message time (MSH-7, minute
        // precision here, so its date) is the chart's date. It held the patient
        // (CDS_EXPORT_NATIVE_LAB_COLLECTION_REQUIRED).
        var undated = CdsExportNativeLaboratoryMapperUnitTest.source(text, "");
        assertThat(new CdsExportNativeLaboratoryMapper().map(undated, TORONTO).getFirst().dates())
                .containsEntry(
                        "CollectionDateTime",
                        new CdsExportDateDto(CdsExportDateDto.Precision.DATE, "2012-04-04"));
        assertThat(CdsExportNativeLaboratoryMapper.chartDateSource(undated)).isEqualTo("MSH-7");
        // No date stored and an MSH-7 that is no calendar time: the day CARLOS stored the report
        // (hl7TextMessage.created, NOT NULL), mapped from that column.
        var received =
                CdsExportNativeLaboratoryMapperUnitTest.source(
                        text.replace("|201204041604||ORU^R01|", "|2012-04-04||ORU^R01|"),
                        "",
                        "2012-04-06 08:15:00");
        assertThat(new CdsExportNativeLaboratoryMapper().map(received, TORONTO).getFirst().dates())
                .containsEntry(
                        "CollectionDateTime",
                        new CdsExportDateDto(CdsExportDateDto.Precision.DATE, "2012-04-06"));
        assertThat(CdsExportNativeLaboratoryMapper.chartDateSource(received))
                .isEqualTo("hl7TextMessage.created");
        assertThat(
                        CdsExportNativeLaboratoryMapper.assessments(received)
                                .get(
                                        new io.github.carlos_emr.carlos.demographic.cdsexport.dto
                                                .CdsExportNativeFieldKeyDto(
                                                "hl7TextMessage",
                                                received.message().recordKey(),
                                                "created"))
                                .destination())
                .isEqualTo("LaboratoryResults/CollectionDateTime");
        new CdsExportNativeFieldAssessmentValidator()
                .requireRepresentable(
                        received.rows(),
                        CdsExportNativeLaboratoryMapper.assessments(received),
                        () -> {});
    }

    @Test
    void shouldKeepTheSentCollectionTime_andAnUnchangedSupportingRecord() throws Exception {
        // OBX-14 and OBR-7 present: the report date is never consulted and nothing is marked.
        var source = CdsExportNativeLaboratoryMapperUnitTest.source(message(), "2026-07-10 12:30:00");
        var mapper = new CdsExportNativeLaboratoryMapper();
        assertThat(mapper.map(source, TORONTO).getFirst().dates().get("CollectionDateTime").lexical())
                .isEqualTo("2026-07-09T14:35:00-04:00");
        String supporting =
                new String(
                        render(CdsCategory.NEW_CATEGORY, xml -> mapper.writeSupporting(source, xml)),
                        StandardCharsets.UTF_8);
        assertThat(supporting).doesNotContain("CHART_REPORT_DATE_WITHOUT_SENT_COLLECTION_TIME");
        assertThat(
                        CdsExportNativeLaboratoryMapper.assessments(source).values().stream()
                                .map(decision -> decision.rule()))
                .doesNotContain("CHART_REPORT_DATE_WITHOUT_SENT_COLLECTION_TIME");
    }

    @Test
    void shouldWriteAMalformedStructuredNumeric_asTheLaboratorysWholeText() throws Exception {
        // These held the patient (CDS_EXPORT_NATIVE_LAB_VALUE_COMPONENTS_REQUIRES_REVIEW).
        for (String malformed : List.of("^abc", "^1^:^2^3^4", "approximately 5", "<&5"))
            assertThat(
                            new CdsExportNativeLaboratoryMapper()
                                    .map(
                                            source(
                                                    message()
                                                            .replace(
                                                                    "|NM|2345-7^Glucose^LN||5.4|",
                                                                    "|SN|2345-7^Glucose^LN||" + malformed + "|")),
                                            TORONTO)
                                    .getFirst()
                                    .text())
                    .as(malformed)
                    .containsEntry("ResultValue", malformed);
    }

    @Test
    void shouldExportHourAndMinutePrecisionTimestamps_asTheDateWithoutInventingSeconds()
            throws Exception {
        assertThat(CdsExportNativeLaboratoryMapper.temporal("202607091435", TORONTO))
                .isEqualTo(new CdsExportDateDto(CdsExportDateDto.Precision.DATE, "2026-07-09"));
        assertThat(CdsExportNativeLaboratoryMapper.temporal("2026070914", TORONTO))
                .isEqualTo(new CdsExportDateDto(CdsExportDateDto.Precision.DATE, "2026-07-09"));
        assertThat(CdsExportNativeLaboratoryMapper.temporal("202607092355-0500", TORONTO))
                .isEqualTo(new CdsExportDateDto(CdsExportDateDto.Precision.DATE, "2026-07-09"));
        // A minute inside the autumn DST overlap has a date, so it is no longer ambiguous.
        assertThat(CdsExportNativeLaboratoryMapper.temporal("202611010130", TORONTO).lexical())
                .isEqualTo("2026-11-01");
        // A thirteenth month or a 75th minute is no calendar time: no date (it held the patient).
        assertThat(CdsExportNativeLaboratoryMapper.temporal("202613091435", TORONTO)).isNull();
        assertThat(CdsExportNativeLaboratoryMapper.temporal("202607091475", TORONTO)).isNull();
        // The offset of a minute-precision time says nothing its date keeps, so +1500 (beyond
        // xs:dateTime's +14:00) no longer holds it; a date sent with an offset is that date.
        assertThat(CdsExportNativeLaboratoryMapper.read("202607091435+1500", TORONTO))
                .isEqualTo(
                        new CdsExportNativeLaboratoryMapper.Reading(
                                new CdsExportDateDto(CdsExportDateDto.Precision.DATE, "2026-07-09"),
                                true));
        assertThat(CdsExportNativeLaboratoryMapper.temporal("20260709-0500", TORONTO))
                .isEqualTo(new CdsExportDateDto(CdsExportDateDto.Precision.DATE, "2026-07-09"));
    }

    @Test
    void shouldCarryAnOrderWithoutResults_onlyInTheCompleteSourceMessage() throws Exception {
        String text = fixture("HL7-CML/HT05038.hl7").getFirst();
        assertThat(text).contains("OBR|3|HT05038||700^DOCUMENTATION FEE");
        var source = source(text);
        // Three results under the first two orders; the fee order adds none.
        assertThat(source.parsed().observations())
                .extracting(CdsExportNativeLaboratoryParser.Observation::ordinal)
                .containsExactly("1:1:0", "1:2:0", "2:1:0");
        assertThat(source.parsed().documents()).isEmpty();
        var values = new CdsExportNativeLaboratoryMapper().map(source, TORONTO);
        assertThat(values).hasSize(3);
        String supporting =
                new String(
                        render(
                                CdsCategory.NEW_CATEGORY,
                                xml -> new CdsExportNativeLaboratoryMapper().writeSupporting(source, xml)),
                        StandardCharsets.UTF_8);
        assertThat(supporting).contains("CARLOS.NativeLaboratory.v1");
        // A message whose orders all wait for results exports no result and is not held.
        String pending =
                "MSH|^~\\&|Reports|CML||28662|200507141114-0500||ORU^R01||1|2.3\r"
                        + "PID|1|||1849782642^LG^ON|SYNTHETIC^PATIENT||19410619|F\r"
                        + "ORC|NW|HT05038|||F\r"
                        + "OBR|1|HT05038||3670^MICROALB:CREAT-RU||20040713|20040713\r"
                        + "NTE|1|L|TEST PENDING\r";
        var waiting = source(pending);
        assertThat(waiting.parsed().observations()).isEmpty();
        assertThat(new CdsExportNativeLaboratoryMapper().map(waiting, TORONTO)).isEmpty();
        // A message without any order, or without a PID, exports no result or the results the
        // chart routed to this patient; neither is held (CDS_EXPORT_NATIVE_LAB_INCOMPLETE_MESSAGE).
        var orderless =
                source(
                        "MSH|^~\\&|Reports|CML||28662|200507141114-0500||ORU^R01||1|2.3\r"
                                + "PID|1|||1849782642^LG^ON|SYNTHETIC^PATIENT||19410619|F\r"
                                + "NTE|1|L|REPORT TO FOLLOW\r");
        assertThat(orderless.parsed().observations()).isEmpty();
        assertThat(new CdsExportNativeLaboratoryMapper().map(orderless, TORONTO)).isEmpty();
        var unnamed = source(text.replaceFirst("PID\\|[^\r]*\r", ""));
        assertThat(new CdsExportNativeLaboratoryMapper().map(unnamed, TORONTO)).hasSize(3);
    }

    @Test
    void shouldRefuseAnOruWithoutItsTrigger_asCarlosOwnLabHandlersDo() throws Exception {
        // Isolate the missing trigger with all four MSH-2 encoding characters intact.
        String text =
                fixture("HL7-CML/HT05038.hl7").getFirst().replace("||ORU^R01||", "||ORU||");
        assertThatThrownBy(
                        () -> new io.github.carlos_emr.carlos.lab.ca.all.parsers.CMLHandler().init(text))
                .isInstanceOf(ca.uhn.hl7v2.HL7Exception.class);
        assertThatThrownBy(() -> source(text))
                .hasMessage("CDS_EXPORT_NATIVE_LAB_MESSAGE_REQUIRES_REVIEW");
    }

    @Test
    void shouldRejectIncompleteEncodingCharacters_whenTheOruTriggerIsAlsoMissing() throws Exception {
        String dummy = fixture("HL7-CML/dummy.hl7").getFirst();
        assertThat(dummy).startsWith("MSH|^~|").contains("||ORU|");
        assertThatThrownBy(
                        () -> new io.github.carlos_emr.carlos.lab.ca.all.parsers.CMLHandler().init(dummy))
                .isInstanceOf(ca.uhn.hl7v2.HL7Exception.class);
        assertThatThrownBy(() -> source(dummy))
                .hasMessage("CDS_EXPORT_NATIVE_LAB_MESSAGE_REQUIRES_REVIEW");
    }

    @Test
    void shouldExportAStoredReport_whateverTypeItsMessageHeaderNames() throws Exception {
        // SpireHandler stores MDM^R01 as received (it rewrites the type only to parse), and HAPI
        // reads a structure it has no class for as a generic message. Such reports held the
        // patient (CDS_EXPORT_NATIVE_LAB_MESSAGE_TYPE_REQUIRES_REVIEW).
        var expected = new CdsExportNativeLaboratoryMapper().map(source(message()), TORONTO);
        for (String type : List.of("MDM^R01", "ORU^O01", "ORU^R30"))
            assertThat(
                            new CdsExportNativeLaboratoryMapper()
                                    .map(source(message().replace("|ORU^R01|", "|" + type + "|")), TORONTO))
                    .as(type)
                    .usingRecursiveComparison()
                    .isEqualTo(expected);
    }

    @Test
    void shouldReadAReportTheGenericHandlerStored_withIndentedSegmentsAndABrokenComment()
            throws Exception {
        // Factory.getHandler retries a message its typed handler refuses with
        // DefaultGenericHandler, which drops the whitespace that starts a line and joins a line
        // that is no segment ("Labs often insert breaks into comments") to the segment before
        // it. MessageUploader stores the message as received. Such reports held the patient
        // (CDS_EXPORT_NATIVE_LAB_SEGMENT_ALIGNMENT, ..._MESSAGE_REQUIRES_REVIEW).
        // As a file upload stores it (Utilities.separateMessages ends every line with CR LF).
        String stored =
                message()
                        .replace("\r", "\r\n")
                        .replace("\r\nOBR|1|", "\r\n  OBR|1|")
                        .replace(
                                "Exact café \\F\\ details 😀",
                                "First line of a comment\r\nsecond line of it");
        assertThatCode(
                        () ->
                                new io.github.carlos_emr.carlos.lab.ca.all.parsers
                                                .DefaultGenericHandler()
                                        .init(stored))
                .doesNotThrowAnyException();
        var values = new CdsExportNativeLaboratoryMapper().map(source(stored), TORONTO);
        assertThat(values).hasSize(4);
        assertThat(values.getFirst().text())
                .containsEntry("NotesFromLab", "First line of a comment\nsecond line of it")
                .containsEntry("ResultValue", "5.4");
    }

    @Test
    void shouldExportAnExcellerisPdf_asALabReportLinkedByItsAccession() throws Exception {
        String text = fixture("Excelleris-ON/excellerisON-Path-PDF.xml").getFirst();
        var source = source(text);
        assertThat(source.parsed().documents()).hasSize(1);
        // Every other result of the report is still a laboratory result.
        assertThat(new CdsExportNativeLaboratoryMapper().map(source, TORONTO))
                .hasSize(source.parsed().observations().size())
                .isNotEmpty();
        var payload = CdsExportLaboratoryDocumentMapper.payload(source, 0);
        assertThat(payload.text()).isNull();
        assertThat(new String(payload.bytes(), 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        assertThat(
                        CdsExportReportFileFormats.extension(
                                null, null, CdsExportLaboratoryDocumentMapper.prefix(payload.bytes())))
                .isEqualTo("pdf");
        var mapper = new CdsExportLaboratoryDocumentMapper();
        String path = "Reports/" + "a".repeat(64) + ".pdf";
        var result =
                mapper.map(
                        source,
                        0,
                        payload,
                        path,
                        "pdf",
                        TORONTO,
                        CdsExportInboxReviewMapper.Reviews.NONE);
        assertThat(result.text())
                .containsEntry("Format", "Binary")
                .containsEntry("FileExtensionAndVersion", "pdf")
                .containsEntry("FilePath", path)
                .containsEntry("Class", "Lab Report")
                .containsEntry("SourceFacility", "Native Lab")
                .doesNotContainKey("TextContent");
        assertThat(result.text().get("Notes"))
                .startsWith("[CARLOS embedded laboratory document]\nAccession number: ACC-1\n")
                .contains("\"accessionNumber\":\"ACC-1\"")
                .doesNotContain("JVBERi0");
        String xml =
                new String(
                        render(CdsCategory.REPORTS, body -> mapper.write(result, body)),
                        StandardCharsets.UTF_8);
        assertThat(xml).contains("Lab Report").contains(path);
    }

    @Test
    void shouldExportReportsWithoutHoldingThePatient_withStandardEdAndTextPayloads()
            throws Exception {
        byte[] pdf = "%PDF-1.4\n% synthetic\n".getBytes(StandardCharsets.US_ASCII);
        String encoded = java.util.Base64.getEncoder().encodeToString(pdf);
        String standard =
                message()
                        .replace(
                                "|NM|2345-7^Glucose^LN||5.4|",
                                "|ED|PDF^Pathology report^L||^TEXT^PDF^Base64^" + encoded + "|");
        var source = source(standard);
        assertThat(source.parsed().documents())
                .extracting(CdsExportNativeLaboratoryParser.Observation::ordinal)
                .containsExactly("1:1:0");
        assertThat(source.parsed().observations())
                .extracting(CdsExportNativeLaboratoryParser.Observation::ordinal)
                .containsExactly("1:2:0", "2:1:0", "2:1:1");
        // The result mapper never sees the document, so it no longer holds the patient.
        assertThat(new CdsExportNativeLaboratoryMapper().map(source, TORONTO)).hasSize(3);
        var payload = CdsExportLaboratoryDocumentMapper.payload(source, 0);
        assertThat(payload.bytes()).isEqualTo(pdf);
        assertThat(payload.encoding()).isEqualTo("Base64");
        var mapper = new CdsExportLaboratoryDocumentMapper();
        var binary =
                mapper.map(
                        source,
                        0,
                        payload,
                        "Reports/" + "b".repeat(64) + ".pdf",
                        "pdf",
                        TORONTO,
                        CdsExportInboxReviewMapper.Reviews.NONE);
        assertThat(binary.text()).containsEntry("SubClass", "Pathology report");
        assertThat(binary.dates().get("EventDateTime").lexical())
                .isEqualTo("2026-07-09T14:35:00-04:00");
        assertThat(binary.text().get("Notes")).contains("Exact café | details 😀");
        // ED.4 "A" is text, and a declared encoding the payload does not satisfy stays text.
        for (String value : List.of("^TEXT^^A^Line one\\.br\\Line two", "^TEXT^PDF^Base64^not base64!")) {
            var text =
                    source(
                            message()
                                    .replace(
                                            "|NM|2345-7^Glucose^LN||5.4|",
                                            "|ED|NOTE^Report text^L||" + value + "|"));
            var decoded = CdsExportLaboratoryDocumentMapper.payload(text, 0);
            assertThat(decoded.bytes()).as(value).isNull();
            var written =
                    mapper.map(
                            text, 0, decoded, null, null, TORONTO, CdsExportInboxReviewMapper.Reviews.NONE);
            assertThat(written.text())
                    .containsEntry("Format", "Text")
                    .containsEntry("FileExtensionAndVersion", "txt")
                    .containsKey("TextContent");
            assertThat(render(CdsCategory.REPORTS, body -> mapper.write(written, body))).isNotEmpty();
        }
        assertThat(
                        CdsExportLaboratoryDocumentMapper.payload(
                                        source(
                                                message()
                                                        .replace(
                                                                "|NM|2345-7^Glucose^LN||5.4|",
                                                                "|ED|NOTE^Report text^L||^TEXT^^A^Line one\\.br\\Line two|")),
                                        0)
                                .text())
                .isEqualTo("Line one\nLine two");
    }

    @Test
    void shouldCarryTheWholeContextOfAnEmbeddedDocument_whenReviewsPassNotes() throws Exception {
        // Before: CDS_EXPORT_NATIVE_LAB_DOCUMENT_NOTES_CAPACITY held the chart past 32,000
        // characters of Notes, and CDS_EXPORT_NATIVE_LAB_DOCUMENT_TEXT_REQUIRES_REVIEW for a
        // form feed the laboratory sent as an HL7 hex escape in a text report.
        var source =
                source(
                        message()
                                .replace(
                                        "|NM|2345-7^Glucose^LN||5.4|",
                                        "|ED|NOTE^Report text^L||^TEXT^^A^Page one\\X0C\\Page two|"));
        var routes = new ArrayList<CdsExportCapturedTextRowDto>();
        for (int i = 1; i <= 200; i++)
            routes.add(
                    CdsExportLaboratoryReviewerMappingUnitTest.route(
                            i,
                            "101",
                            "A",
                            "2026-07-10 09:00:00",
                            "Inbox comment " + i + " " + "x".repeat(200) + "\u0007"));
        var reviews =
                CdsExportInboxReviewMapper.report()
                        .map(
                                routes,
                                List.of(),
                                Map.of(
                                        "101",
                                        CdsExportLaboratoryReviewerMappingUnitTest.provider(
                                                "101", "Ada", "Reviewer", "123456")),
                                TORONTO);
        var payload = CdsExportLaboratoryDocumentMapper.payload(source, 0);
        // The element shows where the character stood; the exact payload is in the message the
        // report's NewCategory record carries.
        assertThat(payload.text()).isEqualTo("Page one\ufffdPage two");
        var mapper = new CdsExportLaboratoryDocumentMapper();
        var result = mapper.map(source, 0, payload, null, null, TORONTO, reviews);
        String notes = result.text().get("Notes");
        String reference =
                CdsExportReportContext.id(
                        "hl7TextMessage",
                        source.id() + ":" + source.parsed().documents().getFirst().ordinal());
        assertThat(notes.codePointCount(0, notes.length()))
                .isLessThanOrEqualTo(CdsExportReportContext.NOTES_LENGTH);
        assertThat(notes)
                .startsWith("[CARLOS embedded laboratory document]\nAccession number: ")
                .contains(reference);
        assertThat(result.companion()).contains(reference).doesNotContain("\u0007");
        var decoded =
                new com.fasterxml.jackson.databind.ObjectMapper()
                        .readTree(result.companion().substring(result.companion().indexOf('{')));
        assertThat(decoded.get("reviews")).hasSize(200);
        assertThat(decoded.get("reviews").get(0).get("fields").get("comment").asText())
                .isEqualTo("Inbox comment 1 " + "x".repeat(200) + "\u0007");
        assertThat(render(CdsCategory.REPORTS, body -> mapper.write(result, body))).isNotEmpty();
        assertThat(
                        render(
                                CdsCategory.REPORTS,
                                body -> CdsExportReportContext.write(result.companion(), body)))
                .isNotEmpty();
        // The patient inventory decides the same Notes without decoding the payload.
        var planned =
                mapper.notes(
                        source, 0, CdsExportLaboratoryDocumentMapper.described(source, 0), reviews);
        assertThat(planned.notes()).isEqualTo(notes);
        assertThat(planned.companion()).isEqualTo(result.companion());
    }
}

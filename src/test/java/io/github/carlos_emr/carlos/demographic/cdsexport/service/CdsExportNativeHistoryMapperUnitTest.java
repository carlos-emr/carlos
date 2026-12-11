/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import static org.assertj.core.api.Assertions.*;
import io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.Plan;
import io.github.carlos_emr.carlos.commn.dto.CdsExportProviderRowDto;
import io.github.carlos_emr.carlos.demographic.cds.contract.*;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.*;
import io.github.carlos_emr.carlos.demographic.cdsexport.validator.CdsExportXmlValidator;
import io.github.carlos_emr.carlos.utility.CdsImportKeys;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.*;

@Tag("unit")
@Tag("cds-export")
class CdsExportNativeHistoryMapperUnitTest {
    private static final String HASH = "a".repeat(64),
            UUID_A = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa";
    private static final ZoneId ZONE = ZoneId.of("America/Toronto");
    private final CdsExportNativeHistoryMapper mapper = new CdsExportNativeHistoryMapper();

    static CdsExportHistoryFieldReconciler.Row row(
            Plan plan, long id, Map<String, String> supplied) {
        var fields = new LinkedHashMap<String, String>();
        plan.columns().forEach(c -> fields.put(c, null));
        fields.put(
                plan == Plan.CASE_NOTES
                        ? "note_id"
                        : plan == Plan.ISSUE_CATALOGUE ? "issue_id" : "id",
                Long.toString(id));
        fields.putAll(supplied);
        var columns = new ArrayList<CdsNativeRowDigest.Column>();
        var cells = new ArrayList<CdsNativeRowState.Cell>();
        for (var f : fields.entrySet()) {
            columns.add(new CdsNativeRowDigest.Column(f.getKey(), "VARCHAR", 255, 0));
            byte[] bytes =
                    f.getValue() == null ? null : f.getValue().getBytes(StandardCharsets.UTF_8);
            cells.add(
                    new CdsNativeRowState.Cell(
                            bytes == null,
                            bytes == null ? 0 : bytes.length,
                            bytes == null
                                    ? null
                                    : HexFormat.of()
                                            .formatHex(CdsImportKeys.digest().digest(bytes))));
        }
        var state = new CdsNativeRowState(plan.table(), Long.toString(id), columns, cells);
        String key = CdsExportPatientTableSourceReader.key(id);
        return new CdsExportHistoryFieldReconciler.Row(
                new CdsExportCapturedTextRowDto(plan.table(), key, fields),
                new CdsExportNativeRowReceiptDto(
                        plan.table(), Long.toString(id), key, state.digest(), state));
    }

    static CdsExportHistoryFieldReconciler.Current note(
            long id, String body, String tag, List<CdsExportHistoryFieldReconciler.Row> ext) {
        var fields =
                new LinkedHashMap<>(
                        Map.of(
                                "demographic_no",
                                "27",
                                "uuid",
                                UUID_A,
                                "note",
                                body,
                                "provider_no",
                                "17",
                                "signed",
                                "1",
                                "archived",
                                "0",
                                "signing_provider_no",
                                "17",
                                "update_date",
                                "2026-07-10 12:30:00",
                                "observation_date",
                                "2026-07-09 00:00:00"));
        fields.put("password", "NEVER EXPORTED CREDENTIAL");
        var current = row(Plan.CASE_NOTES, id, fields);
        if (tag == null)
            return new CdsExportHistoryFieldReconciler.Current(
                    current, ext, List.of(), Map.of(), Map.of());
        var issue =
                row(
                        Plan.CASE_ISSUES,
                        41,
                        Map.of("demographic_no", "27", "issue_id", "51", "resolved", "0"));
        var definition =
                row(Plan.ISSUE_CATALOGUE, 51, Map.of("code", tag, "description", "Chart category"));
        var link =
                new CdsExportCapturedTextRowDto(
                        "casemgmt_issue_notes",
                        CdsExportPatientTableSourceReader.key(id)
                                + CdsExportPatientTableSourceReader.key(41),
                        Map.of("id", "41", "note_id", Long.toString(id)));
        return new CdsExportHistoryFieldReconciler.Current(
                current, ext, List.of(link), Map.of("41", issue), Map.of("51", definition));
    }

    static Map<String, CdsExportCapturedTextRowDto> providers() {
        var fields = new LinkedHashMap<String, String>();
        CdsExportProviderRowDto.COLUMNS.forEach(c -> fields.put(c, null));
        fields.putAll(
                Map.of(
                        "provider_no",
                        "17",
                        "first_name",
                        "Zoë😀",
                        "last_name",
                        "Fixture",
                        "ohip_no",
                        "001234"));
        return Map.of(
                "17",
                new CdsExportCapturedTextRowDto(
                        "provider", CdsExportPublicProviderSourceReader.key("17"), fields));
    }

    private CdsExportNativeHistoryMapper.Result map(
            CdsCategory category, List<CdsExportHistoryFieldReconciler.Current> notes)
            throws Exception {
        var result = mapper.map(27, category, notes, providers(), ZONE);
        new CdsExportNativeFieldAssessmentValidator()
                .requireRepresentable(result.rows(), result.fields(), () -> {});
        return result;
    }

    static byte[] render(CdsExportNativeHistoryDto result) throws Exception {
        return render(
                result.category(), xml -> new CdsExportNativeHistoryXmlWriter().write(result, xml));
    }

    static byte[] render(CdsCategory category, CdsExportXmlComposer.Content content)
            throws Exception {
        var output = new ByteArrayOutputStream();
        var categories = Set.of(CdsCategory.DEMOGRAPHICS, category);
        var demo =
                new CdsExportXmlComposer.Section(
                        new CdsExportIdentityDto(HASH, CdsCategory.DEMOGRAPHICS, HASH),
                        xml -> {
                            xml.start("cds", "Names");
                            xml.start("cds_dt", "LegalName");
                            xml.attribute("", "namePurpose", "L");
                            for (var part :
                                    List.of(
                                            Map.entry("FirstName", "GIV"),
                                            Map.entry("LastName", "FAMC"))) {
                                xml.start("cds_dt", part.getKey());
                                xml.element("cds_dt", "Part", "Fixture");
                                xml.element("cds_dt", "PartType", part.getValue());
                                xml.end();
                            }
                            xml.end();
                            xml.end();
                            xml.element("cds", "DateOfBirth", "1980-01-02");
                            xml.element("cds", "Gender", "U");
                            xml.element("cds", "UniqueVendorIdSequence", "27");
                            xml.start("cds", "PersonStatusCode");
                            xml.element("cds", "PersonStatusAsEnum", "A");
                            xml.end();
                        });
        var section =
                new CdsExportXmlComposer.Section(
                        new CdsExportIdentityDto(HASH, category, HASH), content);
        new CdsExportXmlComposer()
                .compose(
                        output,
                        HASH,
                        HASH,
                        "2026.08.0-test",
                        CdsLogicalProfile.ONTARIO_MD_5_2,
                        categories,
                        List.of(demo, section).iterator(),
                        ignored -> {},
                        8L << 20,
                        () -> {});
        new CdsExportXmlValidator()
                .validate(
                        new ByteArrayInputStream(output.toByteArray()),
                        "27",
                        categories,
                        "2026.08.0-test",
                        CdsLogicalProfile.ONTARIO_MD_5_2,
                        ignored -> {},
                        () -> {});
        return output.toByteArray();
    }

    @Test
    void shouldExportNativeOriginalAndAllEditsAsOneClinicalNote_withPublicAuthorsAndExactText()
            throws Exception {
        var result =
                map(
                        CdsCategory.CLINICAL_NOTES,
                        List.of(
                                note(91, "Original <text> & É😀", null, List.of()),
                                note(92, "Revised\r\nclinical text", null, List.of())));
        var bytes = render(result.value());
        var xml = new String(bytes, StandardCharsets.UTF_8);
        assertThat(xml)
                .contains(
                        "Original &lt;text&gt; &amp; É😀",
                        "Revised&#13;\nclinical text",
                        "001234",
                        "2026-07-10T12:30:00-04:00");
        assertThat(xml).doesNotContain("NEVER EXPORTED CREDENTIAL");
        // Each revision's body appears once, in its own text section, not again in the details.
        assertThat(xml.split("Original &lt;text&gt; &amp; É😀", -1)).hasSize(2);
        assertThat(result.value().metadata()).doesNotContain("\"narrative\"");
        var factory = DocumentBuilderFactory.newDefaultInstance();
        factory.setNamespaceAware(true);
        var document = factory.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
        assertThat(document.getElementsByTagNameNS("cds", "ClinicalNotes").getLength())
                .isEqualTo(1);
        // Both revisions are by provider 17: one participant (this used to repeat it per
        // revision); each revision's author and time remain in the note details.
        assertThat(document.getElementsByTagNameNS("cds", "ParticipatingProviders").getLength())
                .isEqualTo(1);
        assertThat(result.value().metadata()).contains("2026-07-10 12:30:00");
        assertThat(result.rows().stream().filter(r -> r.table().equals("casemgmt_note")))
                .hasSize(2);
    }

    @Test
    void shouldExportAllSixNativeCppCategories_throughTheReceivingSchema() throws Exception {
        var tags =
                Map.of(
                        CdsCategory.PERSONAL_HISTORY,
                        "SocHistory",
                        CdsCategory.FAMILY_HISTORY,
                        "FamHistory",
                        CdsCategory.PAST_HEALTH,
                        "MedHistory",
                        CdsCategory.PROBLEM_LIST,
                        "Concerns",
                        CdsCategory.RISK_FACTORS,
                        "RiskFactors",
                        CdsCategory.ALERTS_AND_SPECIAL_NEEDS,
                        "Reminders");
        for (var entry : tags.entrySet()) {
            var result =
                    map(
                            entry.getKey(),
                            List.of(
                                    note(
                                            91,
                                            "Exact native narrative",
                                            entry.getValue(),
                                            List.of())));
            // The narrative is in an element or, escaped, in the token-typed residual details.
            assertThat(new String(render(result.value()), StandardCharsets.UTF_8))
                    .contains("CARLOS.NativeHistory.v1")
                    .containsAnyOf(
                            "Exact native narrative", "Exact\\u0020native\\u0020narrative");
        }
    }

    @Test
    void shouldKeepLongNarrativesInNotes_andAccountForTheActualDestination() throws Exception {
        var result =
                map(
                        CdsCategory.FAMILY_HISTORY,
                        List.of(note(91, "N".repeat(251), "FamHistory", List.of())));
        assertThat(result.value().text()).containsEntry("Notes", "N".repeat(251));
        assertThat(
                        result.fields()
                                .get(
                                        new CdsExportNativeFieldKeyDto(
                                                "casemgmt_note",
                                                CdsExportPatientTableSourceReader.key(91),
                                                "note"))
                                .destination())
                .isEqualTo("Notes");
        // A CARLOS importer reads the item's text from the versioned carrier, not from Notes.
        assertThat(result.value().text()).containsEntry("NativeNarrative", "N".repeat(251));
        assertThat(new String(render(result.value()), StandardCharsets.UTF_8))
                .contains(CdsNativeExtensionContract.HISTORY_NARRATIVE)
                .doesNotContain("ProblemDiagnosisProcedureDescription");
    }

    @Test
    void shouldPreserveNativePartialDatePrecision_asTheChartShowsIt() throws Exception {
        for (var precision : List.of("YYYY", "YYYY-MM", "")) {
            var ext =
                    row(
                            Plan.CASE_NOTE_EXT,
                            101,
                            Map.of(
                                    "note_id",
                                    "91",
                                    "key_val",
                                    "Start Date",
                                    "value",
                                    precision,
                                    "date_value",
                                    "2020-01-01 00:00:00"));
            var result =
                    map(
                            CdsCategory.FAMILY_HISTORY,
                            List.of(note(91, "Narrative", "FamHistory", List.of(ext))));
            assertThat(result.value().dates().get("StartDate").lexical())
                    .isEqualTo(
                            precision.equals("YYYY")
                                    ? "2020"
                                    : precision.equals("YYYY-MM") ? "2020-01" : "2020-01-01");
            render(result.value());
        }
        // A marker with a date that is not its first day, or a marker the editor does not write,
        // held the patient (CDS_EXPORT_NATIVE_HISTORY_DATE_PRECISION_CONFLICT). Each is what the
        // chart's CPP view shows (viewNotes.jsp readPartialDate): the year or year-month of the
        // stored date, else the full date.
        assertThat(CdsExportNativeHistoryMapper.partialDate("2020-02-01", "YYYY"))
                .isEqualTo(new CdsExportDateDto(CdsExportDateDto.Precision.YEAR, "2020"));
        assertThat(CdsExportNativeHistoryMapper.partialDate("2020-02-07", "YYYY-MM"))
                .isEqualTo(new CdsExportDateDto(CdsExportDateDto.Precision.YEAR_MONTH, "2020-02"));
        assertThat(CdsExportNativeHistoryMapper.partialDate("0999-02-07", "YYYY").lexical())
                .isEqualTo("0999");
        assertThat(CdsExportNativeHistoryMapper.partialDate("2020-02-07", "DD"))
                .isEqualTo(new CdsExportDateDto(CdsExportDateDto.Precision.DATE, "2020-02-07"));
        // MariaDB's zero date (stored by the packaged non-strict sql_mode for a date the column
        // cannot hold) is no calendar day: no element, the row exact in the details. It held
        // the patient (CDS_EXPORT_NATIVE_HISTORY_DATE_REQUIRES_REVIEW).
        for (String stored : List.of("0000-00-00", "0000-01-01", "2020-00-10"))
            assertThat(CdsExportNativeHistoryMapper.partialDate(stored, "")).as(stored).isNull();
        var zero = dated(101, "Start Date", "", "0000-00-00");
        var result =
                map(
                        CdsCategory.FAMILY_HISTORY,
                        List.of(note(91, "Narrative", "FamHistory", List.of(zero))));
        assertThat(result.value().dates()).isEmpty();
        assertThat(result.value().text()).doesNotContainKey("Notes");
        assertThat(result.value().metadata()).contains("0000-00-00");
        render(result.value());
    }

    @Test
    void shouldWriteALifeStageOutsideTheList_labelledInNotesInsteadOfHoldingThePatient()
            throws Exception {
        // The REST notes service stores the life stage it is sent; one outside N, I, C, T and A
        // held the chart (CDS_EXPORT_NATIVE_HISTORY_LIFE_STAGE_REQUIRES_REVIEW).
        for (var stage : List.of(Map.entry("C", true), Map.entry("Adolescent", false))) {
            var ext =
                    row(
                            Plan.CASE_NOTE_EXT,
                            101,
                            Map.of("note_id", "91", "key_val", "Life Stage", "value", stage.getKey()));
            var result =
                    map(
                            CdsCategory.FAMILY_HISTORY,
                            List.of(note(91, "Narrative", "FamHistory", List.of(ext))));
            if (stage.getValue())
                assertThat(result.value().text()).containsEntry("LifeStage", stage.getKey());
            else
                assertThat(result.value().text())
                        .doesNotContainKey("LifeStage")
                        .hasEntrySatisfying(
                                "Notes", notes -> assertThat(notes).contains("Life Stage:\nAdolescent"));
            String xml = new String(render(result.value()), StandardCharsets.UTF_8);
            assertThat(xml).contains("Adolescent".equals(stage.getKey()) ? "Life Stage:" : "<LifeStage>C</LifeStage>");
        }
    }

    @Test
    void shouldWriteEveryValueOfDuplicateExtensionRows_inNotesInsteadOfSelectingOne()
            throws Exception {
        // A note kept from older OSCAR data can carry two rows of one key with different values
        // (copyRevisionMetadata copies duplicate legacy keys). It held the patient
        // (CDS_EXPORT_NATIVE_HISTORY_EXTENSION_CONFLICT). Neither is chosen for the element: each
        // is written, labelled, in Notes, and both rows travel exactly in the details.
        var one =
                row(
                        Plan.CASE_NOTE_EXT,
                        101,
                        Map.of("note_id", "91", "key_val", "Relationship", "value", "Mother"));
        var two =
                row(
                        Plan.CASE_NOTE_EXT,
                        102,
                        Map.of("note_id", "91", "key_val", "Relationship", "value", "Father"));
        var start = dated(103, "Start Date", "YYYY", "2019-01-01");
        var later = dated(104, "Start Date", "", "2020-05-06");
        var same = dated(105, "Resolution Date", "YYYY-MM", "2021-03-01");
        var repeated = dated(106, "Resolution Date", "YYYY-MM", "2021-03-01");
        var result =
                map(
                        CdsCategory.FAMILY_HISTORY,
                        List.of(
                                note(
                                        91,
                                        "History",
                                        "FamHistory",
                                        List.of(one, two, start, later, same, repeated))));
        assertThat(result.value().text())
                .doesNotContainKey("Relationship")
                .containsEntry(
                        "Notes",
                        "Relationship:\nMother\n\nRelationship:\nFather\n\nStart Date:\n2019"
                                + "\n\nStart Date:\n2020-05-06\n\nResolution Date:\n2021-03");
        assertThat(result.value().dates()).doesNotContainKey("StartDate");
        String xml = new String(render(result.value()), StandardCharsets.UTF_8);
        assertThat(xml).doesNotContain("<Relationship>");
        // Equal rows of one key are one value: a ProblemList item writes its element.
        var problem =
                map(
                        CdsCategory.PROBLEM_LIST,
                        List.of(
                                note(
                                        91,
                                        "Back pain",
                                        "Concerns",
                                        List.of(same, repeated))));
        assertThat(problem.value().dates().get("ResolutionDate"))
                .isEqualTo(new CdsExportDateDto(CdsExportDateDto.Precision.YEAR_MONTH, "2021-03"));
        assertThat(problem.value().text()).doesNotContainKey("Notes");
    }

    @Test
    void shouldCarryAProviderNumberWithNoRecord_andWriteAnAmbiguousClockAsItsWallClockTime()
            throws Exception {
        // A note whose author and signer numbers have no provider record (migrated data whose
        // provider was deleted there) held the patient (CDS_EXPORT_NATIVE_NOTE_PROVIDER_REQUIRED).
        // It has no participant now, as an appointment without a provider record has no
        // Provider, and both stored numbers travel exactly in the note details.
        var orphan =
                mapper.map(
                        27,
                        CdsCategory.CLINICAL_NOTES,
                        List.of(note(91, "Native", null, List.of())),
                        Map.of(),
                        ZONE);
        new CdsExportNativeFieldAssessmentValidator()
                .requireRepresentable(orphan.rows(), orphan.fields(), () -> {});
        assertThat(orphan.value().participants()).isEmpty();
        String content = orphan.value().text().get("MyClinicalNotesContent");
        var details =
                new com.fasterxml.jackson.databind.ObjectMapper()
                        .readTree(content.substring(content.indexOf("\n{") + 1))
                        .get("revisions")
                        .get(0);
        assertThat(details.get("providerNo").asText()).isEqualTo("17");
        assertThat(details.get("signingProviderNo").asText()).isEqualTo("17");
        assertThat(details.has("author")).isFalse();
        render(orphan.value());
        // A revision time that is not a calendar time (MariaDB's zero date) gives no
        // participant and an observation time likewise no EventDateTime; both stored values
        // stay in the details. They held the patient (CDS_EXPORT_NATIVE_HISTORY_DATE_REQUIRES_REVIEW).
        var written = note(91, "Native", null, List.of());
        var zero = new LinkedHashMap<>(written.note().value().fields());
        zero.put("update_date", "0000-00-00 00:00:00");
        zero.put("observation_date", "0000-00-00 00:00:00");
        var undated =
                map(
                        CdsCategory.CLINICAL_NOTES,
                        List.of(
                                new CdsExportHistoryFieldReconciler.Current(
                                        row(Plan.CASE_NOTES, 91, zero),
                                        List.of(),
                                        List.of(),
                                        Map.of(),
                                        Map.of())));
        assertThat(undated.value().participants()).isEmpty();
        assertThat(undated.value().dates()).doesNotContainKey("EventDateTime");
        assertThat(undated.value().text().get("MyClinicalNotesContent"))
                .contains("\"updated\":\"0000-00-00 00:00:00\"", "\"observed\":\"0000-00-00 00:00:00\"");
        render(undated.value());
        // A note written in the hour the autumn change repeats, one timed in the spring gap, and
        // one before standard time held the patient (CDS_EXPORT_NATIVE_HISTORY_CLOCK_AMBIGUOUS,
        // ..._OFFSET_NOT_REPRESENTABLE). Each is its wall-clock time with no offset now, as an
        // appointment's is; no offset is invented.
        assertThat(CdsExportNativeHistoryMapper.clock("2026-11-01 01:30:00", ZONE))
                .isEqualTo(
                        new CdsExportDateDto(
                                CdsExportDateDto.Precision.DATE_TIME, "2026-11-01T01:30:00"));
        assertThat(CdsExportNativeHistoryMapper.clock("2026-03-08 02:30:00", ZONE).lexical())
                .isEqualTo("2026-03-08T02:30:00");
        assertThat(CdsExportNativeHistoryMapper.clock("1880-06-01 09:15:00", ZONE).lexical())
                .isEqualTo("1880-06-01T09:15:00");
        assertThat(CdsExportNativeHistoryMapper.clock("2026-11-01 03:30:00", ZONE).lexical())
                .isEqualTo("2026-11-01T03:30:00-05:00");
    }

    @Test
    void shouldLeaveOutANoteTypeNoTokenHolds_andKeepTheExactTypeInTheNoteDetails() throws Exception {
        // The encounter screen and the REST API store the encounter type as sent. One longer than
        // NoteType's 50 characters, or with a doubled space, held the chart
        // (CDS_EXPORT_NATIVE_NOTE_TYPE_REQUIRES_REVIEW).
        for (String typed :
                List.of("Telephone follow-up with the patient's substitute decision maker", "Phone  call")) {
            var written = note(91, "Seen today.", null, List.of());
            var fields = new LinkedHashMap<>(written.note().value().fields());
            fields.put("encounter_type", typed);
            var current =
                    new CdsExportHistoryFieldReconciler.Current(
                            row(Plan.CASE_NOTES, 91, fields),
                            written.extensions(),
                            written.links(),
                            written.patientIssues(),
                            written.definitions());
            var note = map(CdsCategory.CLINICAL_NOTES, List.of(current));
            assertThat(note.value().text()).as(typed).doesNotContainKey("NoteType");
            String content = note.value().text().get("MyClinicalNotesContent");
            var details =
                    new com.fasterxml.jackson.databind.ObjectMapper()
                            .readTree(content.substring(content.indexOf("\n{") + 1));
            assertThat(details.get("revisions").get(0).get("encounterType").asText()).isEqualTo(typed);
            render(note.value());
        }
    }

    @Test
    void shouldExportANoteHoldingACharacterXmlCannotCarry_andKeepItsExactText() throws Exception {
        // Before: one pasted control character in an encounter note or a CPP item held the chart
        // (CDS_EXPORT_NATIVE_HISTORY_UNMAPPED_FIELD).
        String typed = "Seen today.\u000bPlan: recheck \ufffe in 2 weeks";
        var note = map(CdsCategory.CLINICAL_NOTES, List.of(note(91, typed, null, List.of())));
        String content = note.value().text().get("MyClinicalNotesContent");
        assertThat(content)
                .startsWith("Seen today.\ufffdPlan: recheck \ufffd in 2 weeks")
                .doesNotContain("\u000b", "\ufffe");
        var details =
                new com.fasterxml.jackson.databind.ObjectMapper()
                        .readTree(content.substring(content.indexOf("\n{") + 1));
        assertThat(details.get("revisions").get(0).get("exactNarrative").asText()).isEqualTo(typed);
        render(note.value());
        var item = map(CdsCategory.PAST_HEALTH, List.of(note(91, typed, "MedHistory", List.of())));
        assertThat(item.value().text().get("PastHealthProblemDescriptionOrProcedures"))
                .isEqualTo("Seen today.\ufffdPlan: recheck \ufffd in 2 weeks");
        var residual =
                new com.fasterxml.jackson.databind.ObjectMapper()
                        .readTree(residual(render(item.value()), "CARLOS.NativeHistory.v1"));
        assertThat(residual.get("revisions").get(0).get("exactNarrative").asText())
                .isEqualTo(typed);
    }

    @Test
    void shouldExportALegacyNoteUnchanged_whenItHasNoMarks() throws Exception {
        // #4349: numbered plans, separator lines, backslashes and typed entities are the note's own
        // text, never formatting; a note without marks leaves exactly as stored.
        String typed = "Plan:\n1. bloodwork\n2. follow up in 2/52\n----------\nC:\\x &lt;5mg";
        var note = map(CdsCategory.CLINICAL_NOTES, List.of(note(92, typed, null, List.of())));
        String content = note.value().text().get("MyClinicalNotesContent");
        assertThat(content).startsWith(typed).doesNotContain("exactNarrative");
    }

    @Test
    void shouldExportAFormattedNoteWithoutItsMarks_andKeepItsExactText() throws Exception {
        // #4349: other EMRs read the text as it reads; the stored body travels in the details.
        String typed = "FAKE called re **pain**\n## Plan\n- rest\n- fluids";
        var note = map(CdsCategory.CLINICAL_NOTES, List.of(note(91, typed, null, List.of())));
        String content = note.value().text().get("MyClinicalNotesContent");
        assertThat(content).startsWith("FAKE called re pain\nPlan\n- rest\n- fluids");
        assertThat(content.substring(0, content.indexOf("[CARLOS source note details]")))
                .as("the text other EMRs show").doesNotContain("**", "## ");
        var details =
                new com.fasterxml.jackson.databind.ObjectMapper()
                        .readTree(content.substring(content.indexOf("\n{") + 1));
        assertThat(details.get("revisions").get(0).get("exactNarrative").asText()).isEqualTo(typed);
        assertThat(details.get("revisions").get(0).get("bodyLength").asInt())
                .isEqualTo("FAKE called re pain\nPlan\n- rest\n- fluids".length());
        assertThat(note.fields().values())
                .extracting(CdsExportFieldAssessmentDto::rule)
                .contains("NOTE_TEXT_WITHOUT_FORMATTING_EXACT_IN_REVISION_CONTEXT");
        render(note.value());
        // A note without formatting is written exactly, as before, with nothing carried.
        String plainContent = map(CdsCategory.CLINICAL_NOTES, List.of(note(92, "Plan unchanged.", null, List.of())))
                .value().text().get("MyClinicalNotesContent");
        assertThat(plainContent).startsWith("Plan unchanged.").doesNotContain("exactNarrative");
        // A CPP item keeps its text as typed: only encounter notes are formatted.
        var item = map(CdsCategory.PAST_HEALTH, List.of(note(93, "FAKE **x**", "MedHistory", List.of())));
        assertThat(item.value().text().get("PastHealthProblemDescriptionOrProcedures")).isEqualTo("FAKE **x**");
    }

    @Test
    void shouldLeaveAStatementOutOfNotesWhole_whenItsFieldsPassTheElement() throws Exception {
        // Before: Treatment typed past Notes' 32,000 characters held the chart
        // (CDS_EXPORT_NATIVE_HISTORY_NARRATIVE_CAPACITY); the CPP editor sets no length.
        String treatment = "t".repeat(32_001), relationship = "R".repeat(51);
        var mapped =
                map(
                        CdsCategory.FAMILY_HISTORY,
                        List.of(
                                note(
                                        91,
                                        "Diabetes",
                                        "FamHistory",
                                        List.of(
                                                extension(101, "Relationship", relationship),
                                                extension(102, "Treatment", treatment)))));
        // The statement that fits stays; the one that does not is left out whole, never cut.
        assertThat(mapped.value().text())
                .containsEntry("ProblemDiagnosisProcedureDescription", "Diabetes")
                .containsEntry("Notes", "Relationship:\n" + relationship)
                .doesNotContainKey("Treatment");
        var residual =
                new com.fasterxml.jackson.databind.ObjectMapper()
                        .readTree(residual(render(mapped.value()), "CARLOS.NativeHistory.v1"));
        var carried = new java.util.HashMap<String, String>();
        residual.get("revisions")
                .get(0)
                .get("extensions")
                .forEach(e -> carried.put(e.get("key").asText(), e.get("value").asText()));
        assertThat(carried).containsEntry("Treatment", treatment).containsEntry("Relationship", relationship);
    }

    @Test
    void shouldCarryTheWholeNarrative_whenItIsLongerThanNotesOrAnAlertDescription()
            throws Exception {
        // Before: family history text past 32,000 characters, and an alert past 1,000, held the
        // patient (CDS_EXPORT_NATIVE_HISTORY_NARRATIVE_CAPACITY).
        String family = "f".repeat(32001);
        var mapped =
                map(CdsCategory.FAMILY_HISTORY, List.of(note(91, family, "FamHistory", List.of())));
        assertThat(mapped.value().text())
                .containsEntry("NativeNarrative", family)
                .doesNotContainKeys("Notes", "ProblemDiagnosisProcedureDescription");
        String xml = new String(render(mapped.value()), StandardCharsets.UTF_8);
        assertThat(xml)
                .contains("CARLOS.History.Narrative.v1", "\"" + family + "\"")
                .doesNotContain("<Notes>");
        // A narrative that fits Notes is still written there for every other receiver.
        String readable = "r".repeat(32000);
        assertThat(
                        map(
                                        CdsCategory.FAMILY_HISTORY,
                                        List.of(note(91, readable, "FamHistory", List.of())))
                                .value()
                                .text())
                .containsEntry("NativeNarrative", readable)
                .containsEntry("Notes", readable);
        String alert = "a".repeat(1001);
        var reminder =
                map(
                        CdsCategory.ALERTS_AND_SPECIAL_NEEDS,
                        List.of(note(91, alert, "Reminders", List.of())));
        assertThat(reminder.value().text())
                .containsEntry("NativeNarrative", alert)
                .doesNotContainKeys("Notes", "AlertDescription");
        assertThat(new String(render(reminder.value()), StandardCharsets.UTF_8))
                .contains("CARLOS.History.Narrative.v1", "\"" + alert + "\"");
    }

    @Test
    void shouldExportAnUnlinkedNativeDiagnosis_withItsCodeDescriptionAndResolvedStatus()
            throws Exception {
        var issue =
                row(
                        Plan.CASE_ISSUES,
                        41,
                        Map.of(
                                "demographic_no",
                                "27",
                                "issue_id",
                                "51",
                                "resolved",
                                "1",
                                "acute",
                                "0",
                                "certain",
                                "1",
                                "major",
                                "0"));
        var definition =
                row(
                        Plan.ISSUE_CATALOGUE,
                        51,
                        Map.of(
                                "code",
                                "250.00",
                                "type",
                                "ICD-9",
                                "description",
                                "Diabetes mellitus"));
        var result = mapper.mapIssue(27, issue, definition);
        new CdsExportNativeFieldAssessmentValidator()
                .requireRepresentable(result.rows(), result.fields(), () -> {});
        String xml = new String(render(result.value()), StandardCharsets.UTF_8);
        assertThat(xml).contains("Diabetes mellitus", "250.00", "ICD-9", "Resolved");
    }

    @Test
    void shouldEmitExplicitArchivedState_withoutRemovingTheNativeNarrative() throws Exception {
        var mapped =
                map(
                        CdsCategory.FAMILY_HISTORY,
                        List.of(note(91, "Archived family history", "FamHistory", List.of())));
        var value = mapped.value();
        var archived =
                new CdsExportNativeHistoryDto(
                        value.category(),
                        value.text(),
                        value.dates(),
                        value.code(),
                        value.participants(),
                        value.metadata(),
                        true);
        String xml = new String(render(archived), StandardCharsets.UTF_8);
        assertThat(xml)
                .contains(
                        "CARLOS.History.Archived.v1",
                        "<cdsd:Content>true</cdsd:Content>",
                        "Archived family history");
        // Any receiver, not only CARLOS, is told the item is not current.
        assertThat(xml).contains("<Notes>" + CdsExportNativeHistoryMapper.ARCHIVED_ITEM_STATEMENT + "</Notes>");
        assertThat(new String(render(value), StandardCharsets.UTF_8))
                .doesNotContain("this item was archived");
    }

    @Test
    void shouldKeepAnActualMidnightClock_andRejectDifferentRevisionUuids() throws Exception {
        assertThat(CdsExportNativeHistoryMapper.clock("2026-07-09 00:00:00", ZONE).lexical())
                .isEqualTo("2026-07-09T00:00:00-04:00");
        var second = note(92, "Other", null, List.of());
        var fields = new LinkedHashMap<>(second.note().value().fields());
        fields.put("uuid", UUID.randomUUID().toString());
        var other =
                new CdsExportHistoryFieldReconciler.Current(
                        row(Plan.CASE_NOTES, 92, fields), List.of(), List.of(), Map.of(), Map.of());
        assertThatThrownBy(
                        () ->
                                map(
                                        CdsCategory.CLINICAL_NOTES,
                                        List.of(note(91, "First", null, List.of()), other)))
                .hasMessage("CDS_EXPORT_NATIVE_HISTORY_SCOPE_INVALID");
    }

    @Test
    void shouldExportANoteWithoutAUsableUuid_asTheChainCarlosKeepsItIn() throws Exception {
        // A legacy note saved before notes had a uuid, and notes whose uuid is text a REST client
        // sent, held the whole patient. The first is a chain of its own; the others are joined by
        // that exact text (CdsExportNoteRevisionPlanner.lineage).
        var legacyFields =
                new LinkedHashMap<>(
                        note(91, "Seen in 2004.", null, List.of()).note().value().fields());
        legacyFields.put("uuid", null);
        var legacy =
                new CdsExportHistoryFieldReconciler.Current(
                        row(Plan.CASE_NOTES, 91, legacyFields),
                        List.of(),
                        List.of(),
                        Map.of(),
                        Map.of());
        var alone = map(CdsCategory.CLINICAL_NOTES, List.of(legacy));
        assertThat(alone.value().text().get("MyClinicalNotesContent")).startsWith("Seen in 2004.");
        render(alone.value());
        var blankFields =
                new LinkedHashMap<>(
                        note(92, "Seen in 2005.", null, List.of()).note().value().fields());
        blankFields.put("uuid", "");
        var blank =
                new CdsExportHistoryFieldReconciler.Current(
                        row(Plan.CASE_NOTES, 92, blankFields),
                        List.of(),
                        List.of(),
                        Map.of(),
                        Map.of());
        // Two notes without one are never one chain.
        assertThatThrownBy(() -> map(CdsCategory.CLINICAL_NOTES, List.of(legacy, blank)))
                .hasMessage("CDS_EXPORT_NATIVE_HISTORY_SCOPE_INVALID");
        var revisions = new ArrayList<CdsExportHistoryFieldReconciler.Current>();
        for (long id : List.of(93L, 94L)) {
            var fields =
                    new LinkedHashMap<>(
                            note(id, "Revision " + id, null, List.of()).note().value().fields());
            fields.put("uuid", "client-note-7");
            revisions.add(
                    new CdsExportHistoryFieldReconciler.Current(
                            row(Plan.CASE_NOTES, id, fields),
                            List.of(),
                            List.of(),
                            Map.of(),
                            Map.of()));
        }
        var joined = map(CdsCategory.CLINICAL_NOTES, revisions);
        assertThat(joined.value().text().get("MyClinicalNotesContent"))
                .contains("Revision 93", "Revision 94");
        render(joined.value());
    }

    /** A patient issue as the encounter editor writes it (prepareCaseIssue): the chart's program. */
    static CdsExportHistoryFieldReconciler.Row uiIssue(long id, long issueId, String program) {
        return row(
                Plan.CASE_ISSUES,
                id,
                Map.of(
                        "demographic_no", "27",
                        "issue_id", Long.toString(issueId),
                        "acute", "0",
                        "certain", "0",
                        "major", "0",
                        "resolved", "0",
                        "program_id", program,
                        "type", "doctor",
                        "update_date", "2026-07-10 12:30:00"));
    }

    static CdsExportHistoryFieldReconciler.Row catalogue(long id, String code, String type) {
        return row(
                Plan.ISSUE_CATALOGUE,
                id,
                Map.of(
                        "code", code,
                        "description", code.equals("250") ? "DIABETES MELLITUS" : code + " entry",
                        "role", "doctor",
                        "type", type,
                        "sortOrderId", "0",
                        "update_date", "2026-01-01 00:00:00"));
    }

    /** A saved, signed note stamped with the provider's program and role, linked to issues. */
    static CdsExportHistoryFieldReconciler.Current uiNote(
            long id,
            String body,
            String program,
            List<CdsExportHistoryFieldReconciler.Row> issues,
            List<CdsExportHistoryFieldReconciler.Row> definitions) {
        var fields = new LinkedHashMap<>(note(id, body, null, List.of()).note().value().fields());
        fields.put("program_no", program);
        fields.put("reporter_caisi_role", "2");
        fields.put("reporter_program_team", "0");
        fields.put("position", "0");
        fields.put("locked", "0");
        fields.put("include_issue_innote", "0");
        var links = new ArrayList<CdsExportCapturedTextRowDto>();
        var patientIssues = new LinkedHashMap<String, CdsExportHistoryFieldReconciler.Row>();
        for (var issue : issues) {
            String issueId = issue.value().fields().get("id");
            patientIssues.put(issueId, issue);
            links.add(
                    new CdsExportCapturedTextRowDto(
                            "casemgmt_issue_notes",
                            CdsExportPatientTableSourceReader.key(id)
                                    + CdsExportPatientTableSourceReader.key(
                                            Long.parseLong(issueId)),
                            Map.of("id", issueId, "note_id", Long.toString(id))));
        }
        var catalogue = new LinkedHashMap<String, CdsExportHistoryFieldReconciler.Row>();
        for (var definition : definitions)
            catalogue.put(definition.value().fields().get("issue_id"), definition);
        return new CdsExportHistoryFieldReconciler.Current(
                row(Plan.CASE_NOTES, id, fields), List.of(), links, patientIssues, catalogue);
    }

    @Test
    void shouldExportAProgramStampedDiagnosis_whenItIsTheProgramOfEveryLinkedNote()
            throws Exception {
        var issue = uiIssue(41, 51, "10034");
        var definition = catalogue(51, "250", "icd9");
        var encounter =
                uiNote(91, "Follow-up for diabetes", "10034", List.of(issue), List.of(definition));
        var result =
                mapper.mapIssue(
                        27,
                        issue,
                        definition,
                        List.of(encounter),
                        program -> {
                            throw new AssertionError("linked note program already qualifies");
                        });
        new CdsExportNativeFieldAssessmentValidator()
                .requireRepresentable(result.rows(), result.fields(), () -> {});
        assertThat(new String(render(result.value()), StandardCharsets.UTF_8))
                .contains("DIABETES MELLITUS", "250", "Active");
        // The same issue, linked to a note of another program: a program the exporter works in
        // is accepted as before; otherwise the issue follows the exported note's access and its
        // program is carried exactly instead of holding the patient.
        var foreign =
                uiNote(91, "Follow-up for diabetes", "10035", List.of(issue), List.of(definition));
        assertThat(mapper.mapIssue(27, issue, definition, List.of(foreign), p -> true).value())
                .isNotNull();
        var followed = mapper.mapIssue(27, issue, definition, List.of(foreign), p -> false);
        new CdsExportNativeFieldAssessmentValidator()
                .requireRepresentable(followed.rows(), followed.fields(), () -> {});
        assertThat(followed.value().code().value()).isEqualTo("250");
        assertThat(programDecision(followed, issue))
                .isEqualTo(
                        new CdsExportFieldAssessmentDto(
                                CdsExportFieldAssessmentDto.Presence.VALUE,
                                CdsExportFieldAssessmentDto.Outcome.MAPPED,
                                "ResidualInfo",
                                CdsExportNativeHistoryMapper.FOREIGN_PROGRAM_ISSUE_RULE));
        assertThat(followed.value().metadata()).contains("\"program_id\":\"10034\"");
    }

    private static CdsExportFieldAssessmentDto programDecision(
            CdsExportNativeHistoryMapper.Result result, CdsExportHistoryFieldReconciler.Row issue) {
        return result.fields()
                .get(
                        new CdsExportNativeFieldKeyDto(
                                issue.value().table(), issue.value().recordKey(), "program_id"));
    }

    @Test
    void shouldAcceptAnIssueOfAProgramTheExporterWorksIn_andHoldOnlyAForeignProgram()
            throws Exception {
        // An issue picked in the encounter editor and never saved with a note keeps the program.
        var unlinked = uiIssue(41, 51, "10034");
        var definition = catalogue(51, "250", "icd9");
        var asked = new ArrayList<String>();
        var result =
                mapper.mapIssue(
                        27,
                        unlinked,
                        definition,
                        List.of(),
                        program -> asked.add(program) && program.equals("10034"));
        assertThat(asked).containsExactly("10034");
        assertThat(result.value().code().value()).isEqualTo("250");
        assertThatThrownBy(
                        () ->
                                mapper.mapIssue(
                                        27,
                                        uiIssue(42, 51, "10016"),
                                        definition,
                                        List.of(),
                                        program -> program.equals("10034")))
                .hasMessage("CDS_EXPORT_NATIVE_ISSUE_PROGRAM_REQUIRES_REVIEW");
        // A CPP issue created in one program and written to by a provider of another program:
        // inside the note mapper it follows the note's access when the exporter does not work in
        // the issue's program, with the program carried in the item's native context.
        var concerns = uiIssue(43, 68, "10034");
        var concernsDefinition = catalogue(68, "Concerns", "system");
        var item =
                uiNote(
                        92,
                        "Hypertension",
                        "10035",
                        List.of(concerns),
                        List.of(concernsDefinition));
        var followed =
                mapper.map(
                        27,
                        CdsCategory.PROBLEM_LIST,
                        List.of(item),
                        providers(),
                        ZONE,
                        program -> false);
        new CdsExportNativeFieldAssessmentValidator()
                .requireRepresentable(followed.rows(), followed.fields(), () -> {});
        assertThat(programDecision(followed, concerns).outcome())
                .isEqualTo(CdsExportFieldAssessmentDto.Outcome.MAPPED);
        assertThat(programDecision(followed, concerns).rule())
                .isEqualTo(CdsExportNativeHistoryMapper.FOREIGN_PROGRAM_ISSUE_RULE);
        assertThat(followed.value().metadata()).contains("\"program_id\":\"10034\"");
        var mapped =
                mapper.map(
                        27,
                        CdsCategory.PROBLEM_LIST,
                        List.of(item),
                        providers(),
                        ZONE,
                        program -> program.equals("10034"));
        new CdsExportNativeFieldAssessmentValidator()
                .requireRepresentable(mapped.rows(), mapped.fields(), () -> {});
        assertThat(new String(render(mapped.value()), StandardCharsets.UTF_8))
                .contains("Hypertension");
    }

    @Test
    void shouldCodeACppItemOnlyWithItsDiagnosis_neverWithASystemMarker() throws Exception {
        var concerns = uiIssue(41, 68, "10034");
        var otherMeds = uiIssue(42, 65, "10034");
        var diabetes = uiIssue(43, 51, "10034");
        var item =
                uiNote(
                        91,
                        "Type 2 diabetes, diet controlled",
                        "10034",
                        List.of(concerns, otherMeds, diabetes),
                        List.of(
                                catalogue(68, "Concerns", "system"),
                                catalogue(65, "OMeds", "system"),
                                catalogue(51, "250", "icd9")));
        var result = map(CdsCategory.PROBLEM_LIST, List.of(item));
        assertThat(result.value().code().system()).isEqualTo("icd9");
        assertThat(result.value().code().value()).isEqualTo("250");
        String xml = new String(render(result.value()), StandardCharsets.UTF_8);
        assertThat(xml).doesNotContain("<cdsd:StandardCodingSystem>system<");
        // The marker is not lost: its patient issue and catalogue facts stay in the context.
        assertThat(result.value().metadata()).contains("OMeds");
        var marker = catalogue(65, "OMeds", "system");
        assertThatThrownBy(() -> mapper.mapIssue(27, otherMeds, marker))
                .hasMessage("CDS_EXPORT_NATIVE_HISTORY_SCOPE_INVALID");
    }

    @Test
    void shouldListEveryAssignedDiagnosis_inNotesInsteadOfHoldingTheItem() throws Exception {
        // A24: "Assign issues" on a CPP item can link two diagnoses; the single DiagnosisCode
        // element holds neither rather than one chosen arbitrarily, and no patient is held.
        var item =
                uiNote(
                        91,
                        "Diabetes and hypertension",
                        "10034",
                        List.of(
                                uiIssue(41, 68, "10034"),
                                uiIssue(43, 51, "10034"),
                                uiIssue(44, 52, "10034")),
                        List.of(
                                catalogue(68, "Concerns", "system"),
                                catalogue(51, "250", "icd9"),
                                catalogue(52, "401", "icd9")));
        var result = map(CdsCategory.PROBLEM_LIST, List.of(item));
        assertThat(result.value().code()).isNull();
        assertThat(result.value().text())
                .containsEntry(
                        "Notes",
                        "Coded diagnoses:\nicd9 250 DIABETES MELLITUS\nicd9 401 401 entry");
        assertThat(result.value().metadata()).contains("\"definition.code\":\"401\"");
        String xml = new String(render(result.value()), StandardCharsets.UTF_8);
        assertThat(xml).doesNotContain("DiagnosisCode").contains("Coded diagnoses:");
    }

    @Test
    void shouldWriteFreeTextAndOverlongCppExtensions_inNotesInsteadOfHoldingTheItem()
            throws Exception {
        // A25: the CPP editor's boxes are free text without a maximum length.
        var family =
                List.of(
                        extension(101, "Age at Onset", "childhood"),
                        extension(102, "Treatment", "T".repeat(251)),
                        extension(103, "Relationship", "R".repeat(51)));
        var result =
                map(
                        CdsCategory.FAMILY_HISTORY,
                        List.of(note(91, "Asthma", "FamHistory", family)));
        assertThat(result.value().text())
                .doesNotContainKeys("AgeAtOnset", "Treatment", "Relationship")
                .containsEntry(
                        "Notes",
                        "Age at Onset:\nchildhood\n\nTreatment:\n"
                                + "T".repeat(251)
                                + "\n\nRelationship:\n"
                                + "R".repeat(51));
        // The exact extension rows still travel in the revision context.
        assertThat(result.value().metadata()).contains("childhood");
        render(result.value());
        var risk =
                List.of(
                        extension(101, "Age at Onset", "0"),
                        extension(102, "Exposure Details", "E".repeat(121)));
        var riskResult =
                map(
                        CdsCategory.RISK_FACTORS,
                        List.of(note(91, "Smoking", "RiskFactors", risk)));
        assertThat(riskResult.value().text())
                .doesNotContainKeys("AgeOfOnset", "ExposureDetails")
                .containsEntry(
                        "Notes",
                        "Age at Onset:\n0\n\nExposure Details:\n" + "E".repeat(121));
        render(riskResult.value());
        var problem =
                List.of(
                        extension(101, "Problem Status", "S".repeat(51)),
                        extension(102, "Problem Description", "D".repeat(251)));
        var problemResult =
                map(
                        CdsCategory.PROBLEM_LIST,
                        List.of(note(91, "Back pain", "Concerns", problem)));
        assertThat(problemResult.value().text())
                .doesNotContainKeys("ProblemStatus", "ProblemDescription")
                .containsKey("Notes");
        render(problemResult.value());
        // A numeric age that fits is still the standard element.
        var fitting =
                map(
                        CdsCategory.FAMILY_HISTORY,
                        List.of(
                                note(
                                        91,
                                        "Asthma",
                                        "FamHistory",
                                        List.of(extension(101, "Age at Onset", "40")))));
        assertThat(fitting.value().text()).containsEntry("AgeAtOnset", "40").doesNotContainKey("Notes");
    }

    @Test
    void shouldWriteATokenNormalizedCodeDescription_andKeepTheExactOneInTheContext()
            throws Exception {
        // A26: the seeded ICSW420 description ends with a space; StandardCodeDescription is a token.
        var definition =
                row(
                        Plan.ISSUE_CATALOGUE,
                        51,
                        Map.of(
                                "code",
                                "ICSW420",
                                "type",
                                "icd9",
                                "description",
                                "Social  worker\tissue "));
        var issue =
                row(
                        Plan.CASE_ISSUES,
                        41,
                        Map.of("demographic_no", "27", "issue_id", "51", "resolved", "0"));
        var standalone = mapper.mapIssue(27, issue, definition);
        assertThat(standalone.value().code().description()).isEqualTo("Social worker issue");
        assertThat(standalone.value().metadata()).contains("Social  worker\\tissue ");
        render(standalone.value());
        var item =
                uiNote(
                        91,
                        "Worker follow-up",
                        "10034",
                        List.of(uiIssue(41, 68, "10034"), uiIssue(43, 51, "10034")),
                        List.of(catalogue(68, "MedHistory", "system"), definition));
        var linked = map(CdsCategory.PAST_HEALTH, List.of(item));
        assertThat(linked.value().code().description()).isEqualTo("Social worker issue");
        render(linked.value());
    }

    @Test
    void shouldWriteADiagnosisDescriptionWithUFffd_andCarryTheExactDescriptionInItsDetails()
            throws Exception {
        // The Issue admin screen stores a description as pasted. One holding a character XML
        // cannot carry held the patient (CDS_EXPORT_NATIVE_ISSUE_DESCRIPTION_CAPACITY, and
        // CDS_EXPORT_NATIVE_HISTORY_CODE_DESCRIPTION_REQUIRES_REVIEW for its code description).
        String pasted = "Asthma\u0007 with  \u000bwheeze ￿";
        var issue =
                row(
                        Plan.CASE_ISSUES,
                        41,
                        Map.of("demographic_no", "27", "issue_id", "51", "resolved", "0"));
        for (String description : List.of(pasted, pasted + "x".repeat(230))) {
            var definition =
                    row(
                            Plan.ISSUE_CATALOGUE,
                            51,
                            Map.of("code", "493", "type", "icd9", "description", description));
            var result = mapper.mapIssue(27, issue, definition);
            new CdsExportNativeFieldAssessmentValidator()
                    .requireRepresentable(result.rows(), result.fields(), () -> {});
            String shown = CdsNativeExtensionContract.xmlElementText(description);
            assertThat(shown).startsWith("Asthma� with  �wheeze �");
            if (description.equals(pasted)) {
                assertThat(result.value().text())
                        .containsEntry("ProblemDiagnosisDescription", shown)
                        .doesNotContainKeys("Notes", "NativeNarrative");
                // StandardCodeDescription is an xs:token: the same text, spaces collapsed.
                assertThat(result.value().code().description())
                        .isEqualTo("Asthma� with �wheeze �");
            } else {
                // Longer than ProblemDiagnosisDescription (the column holds 255): Notes for every
                // receiver and the narrative carrier a receiving CARLOS files the item from.
                // StandardCodeDescription is required and is written empty.
                assertThat(result.value().text())
                        .containsEntry("Notes", shown)
                        .containsEntry("NativeNarrative", shown)
                        .doesNotContainKey("ProblemDiagnosisDescription");
                assertThat(result.value().code().description()).isEmpty();
            }
            assertThat(
                            result.fields()
                                    .get(
                                            new CdsExportNativeFieldKeyDto(
                                                    "issue",
                                                    definition.value().recordKey(),
                                                    "description"))
                                    .rule())
                    .isEqualTo(CdsExportNativeHistoryMapper.DESCRIPTION_REPLACED_RULE);
            byte[] xml = render(result.value());
            var details =
                    new com.fasterxml.jackson.databind.ObjectMapper()
                            .readTree(residual(xml, CdsNativeExtensionContract.NATIVE_HISTORY));
            assertThat(details.get("patientIssue").get("issue").get("description").asText())
                    .isEqualTo(description);
            if (!description.equals(pasted))
                assertThat(
                                CdsNativeExtensionContract.decodeNarrative(
                                        residual(xml, CdsNativeExtensionContract.HISTORY_NARRATIVE)))
                        .isEqualTo(shown);
        }
    }

    @Test
    void shouldNameACodeNoDiagnosisCodeCarries_inNotesOrItsDetailsInsteadOfHoldingThePatient()
            throws Exception {
        // An issue the Issue admin screen created has no coding system (the screen has no box
        // for one). Assigned to a CPP item, or listed on its own, it held the patient
        // (CDS_EXPORT_NATIVE_HISTORY_CODE_REQUIRES_REVIEW).
        var adminFields = new LinkedHashMap<String, String>();
        adminFields.put("code", "HOUSE1");
        adminFields.put("description", "Housing support");
        adminFields.put("role", "doctor");
        adminFields.put("sortOrderId", "0");
        adminFields.put("update_date", "2026-01-01 00:00:00");
        var admin = row(Plan.ISSUE_CATALOGUE, 52, adminFields);
        var item =
                uiNote(
                        91,
                        "Needs housing",
                        "10034",
                        List.of(uiIssue(41, 68, "10034"), uiIssue(43, 52, "10034")),
                        List.of(catalogue(68, "Concerns", "system"), admin));
        var result = map(CdsCategory.PROBLEM_LIST, List.of(item));
        assertThat(result.value().code()).isNull();
        assertThat(result.value().text())
                .containsEntry("ProblemDiagnosisDescription", "Needs housing")
                .containsEntry("Notes", "Coded diagnoses:\nHOUSE1 Housing support");
        assertThat(result.value().metadata()).contains("\"definition.code\":\"HOUSE1\"");
        assertThat(new String(render(result.value()), StandardCharsets.UTF_8))
                .doesNotContain("DiagnosisCode")
                .contains("Coded diagnoses:");
        // Listed on its own it keeps its description; its code and the coding system it lacks
        // travel in its details only, as a Disease Registry code no element carries.
        var standalone =
                mapper.mapIssue(
                        27,
                        row(
                                Plan.CASE_ISSUES,
                                44,
                                Map.of("demographic_no", "27", "issue_id", "52", "resolved", "0")),
                        admin);
        new CdsExportNativeFieldAssessmentValidator()
                .requireRepresentable(standalone.rows(), standalone.fields(), () -> {});
        assertThat(standalone.value().code()).isNull();
        assertThat(standalone.value().text())
                .containsEntry("ProblemDiagnosisDescription", "Housing support");
        var details =
                new com.fasterxml.jackson.databind.ObjectMapper()
                        .readTree(
                                residual(
                                        render(standalone.value()),
                                        CdsNativeExtensionContract.NATIVE_HISTORY));
        assertThat(details.get("patientIssue").get("issue").get("code").asText())
                .isEqualTo("HOUSE1");
        assertThat(details.get("patientIssue").get("issue").has("type")).isFalse();
        // A code with irregular spacing, or a blank system, is no DiagnosisCode either: a
        // schema-aware reader would change the code, and a blank system names none.
        assertThat(CdsExportNativeHistoryMapper.standardCode("icd9", "250  .00")).isFalse();
        assertThat(CdsExportNativeHistoryMapper.standardCode(" ", "250")).isFalse();
        assertThat(CdsExportNativeHistoryMapper.standardCode("icd9", "250.00")).isTrue();
    }

    private static CdsExportHistoryFieldReconciler.Row extension(long id, String key, String value) {
        return row(
                Plan.CASE_NOTE_EXT, id, Map.of("note_id", "91", "key_val", key, "value", value));
    }

    /** A CPP date as the editor saves it: its precision marker in value ("" for a full date). */
    static CdsExportHistoryFieldReconciler.Row dated(
            long id, String key, String precision, String date) {
        return row(
                Plan.CASE_NOTE_EXT,
                id,
                Map.of(
                        "note_id", "91",
                        "key_val", key,
                        "value", precision,
                        "date_value", date));
    }

    /** The Content of the one residual DataElement named {@code name}, or null when none is. */
    static String residual(byte[] xml, String name) throws Exception {
        var factory = DocumentBuilderFactory.newDefaultInstance();
        factory.setNamespaceAware(true);
        var document = factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
        var elements = document.getElementsByTagNameNS("cds_dt", "DataElement");
        String found = null;
        for (int i = 0; i < elements.getLength(); i++) {
            var element = (org.w3c.dom.Element) elements.item(i);
            var names = element.getElementsByTagNameNS("cds_dt", "Name");
            if (names.getLength() != 1 || !name.equals(names.item(0).getTextContent())) continue;
            assertThat(found).as(name + " is written once").isNull();
            found = element.getElementsByTagNameNS("cds_dt", "Content").item(0).getTextContent();
        }
        return found;
    }

    @Test
    void shouldWriteMedicalHistoryTreatmentAndProcedure_inNotesBesideItsStandardElements()
            throws Exception {
        // The Medical History editor (newCaseManagementView.js.jsp prepareExtraFields) shows
        // Procedure Date, Treatment, Problem Status, Life Stage, Hide Cpp and Procedure beside
        // the two dates every section shows. PastHealth has no Treatment or procedure element,
        // nor an Age at Onset, which an item re-filed from Family History keeps.
        var rows =
                List.of(
                        dated(101, "Start Date", "YYYY", "2019-01-01 00:00:00"),
                        dated(102, "Resolution Date", "", "2020-06-15 00:00:00"),
                        dated(103, "Procedure Date", "YYYY-MM", "2019-03-01 00:00:00"),
                        extension(104, "Treatment", "FAKE physiotherapy"),
                        extension(105, "Problem Status", "Resolved"),
                        extension(106, "Life Stage", "A"),
                        extension(107, "Hide Cpp", "0"),
                        extension(108, "Procedure", "FAKE arthroscopy"),
                        extension(109, "Age at Onset", "45"),
                        extension(110, "cdsDatePrecision", "FULL_DATE"));
        var result =
                map(
                        CdsCategory.PAST_HEALTH,
                        List.of(note(91, "FAKE knee injury", "MedHistory", rows)));
        // Hide Cpp (a display option) and the importer's date metadata are not clinical values.
        assertThat(result.value().text())
                .containsEntry("ProblemStatus", "Resolved")
                .containsEntry("LifeStage", "A")
                .containsEntry(
                        "Notes",
                        "Treatment:\nFAKE physiotherapy\n\nProcedure:\nFAKE arthroscopy"
                                + "\n\nAge at Onset:\n45");
        assertThat(result.value().dates().get("OnsetOrEventDate").lexical()).isEqualTo("2019");
        assertThat(result.value().dates().get("ResolvedDate").lexical()).isEqualTo("2020-06-15");
        assertThat(result.value().dates().get("ProcedureDate").lexical()).isEqualTo("2019-03");
        assertThat(new String(render(result.value()), StandardCharsets.UTF_8))
                .contains("Treatment:\nFAKE physiotherapy", "Procedure:\nFAKE arthroscopy");
    }

    @Test
    void shouldWriteAFamilyHistoryResolutionDate_inNotesInItsPrecision() throws Exception {
        // The Family History editor shows Age at Onset, Treatment, Relationship, Life Stage and
        // Hide Cpp beside the two dates; FamilyHistory has a StartDate but no resolution element.
        var rows =
                List.of(
                        dated(101, "Start Date", "", "2001-05-14 00:00:00"),
                        dated(102, "Resolution Date", "YYYY-MM", "2021-03-01 00:00:00"),
                        extension(103, "Age at Onset", "40"),
                        extension(104, "Treatment", "FAKE inhaler"),
                        extension(105, "Relationship", "Mother"),
                        extension(106, "Life Stage", "A"),
                        extension(107, "Hide Cpp", "1"));
        var result =
                map(
                        CdsCategory.FAMILY_HISTORY,
                        List.of(note(91, "FAKE asthma", "FamHistory", rows)));
        assertThat(result.value().text())
                .containsEntry("AgeAtOnset", "40")
                .containsEntry("Treatment", "FAKE inhaler")
                .containsEntry("Relationship", "Mother")
                .containsEntry("LifeStage", "A")
                .containsEntry("Notes", "Resolution Date:\n2021-03");
        assertThat(result.value().dates().get("StartDate").lexical()).isEqualTo("2001-05-14");
        assertThat(new String(render(result.value()), StandardCharsets.UTF_8))
                .contains("Resolution Date:\n2021-03");
    }

    @Test
    void shouldMapEveryOngoingConcernsEditorField_toAProblemListElement() throws Exception {
        var rows =
                List.of(
                        dated(101, "Start Date", "YYYY-MM", "2018-02-01 00:00:00"),
                        dated(102, "Resolution Date", "", "2019-01-10 00:00:00"),
                        extension(103, "Problem Status", "Active"),
                        extension(104, "Life Stage", "A"),
                        extension(105, "Problem Description", "FAKE recurring episodes"),
                        extension(106, "Hide Cpp", "0"));
        var result =
                map(
                        CdsCategory.PROBLEM_LIST,
                        List.of(note(91, "FAKE back pain", "Concerns", rows)));
        assertThat(result.value().text())
                .containsEntry("ProblemStatus", "Active")
                .containsEntry("LifeStage", "A")
                .containsEntry("ProblemDescription", "FAKE recurring episodes")
                .doesNotContainKey("Notes");
        assertThat(result.value().dates().get("OnsetDate").lexical()).isEqualTo("2018-02");
        assertThat(result.value().dates().get("ResolutionDate").lexical()).isEqualTo("2019-01-10");
        render(result.value());
    }

    @Test
    void shouldMapEveryRiskFactorsEditorField_toARiskFactorsElement() throws Exception {
        var rows =
                List.of(
                        dated(101, "Start Date", "YYYY", "2005-01-01 00:00:00"),
                        dated(102, "Resolution Date", "", "2015-08-20 00:00:00"),
                        extension(103, "Age at Onset", "16"),
                        extension(104, "Exposure Details", "FAKE ten a day"),
                        extension(105, "Life Stage", "T"),
                        extension(106, "Hide Cpp", "0"));
        var result =
                map(
                        CdsCategory.RISK_FACTORS,
                        List.of(note(91, "FAKE smoking", "RiskFactors", rows)));
        assertThat(result.value().text())
                .containsEntry("AgeOfOnset", "16")
                .containsEntry("ExposureDetails", "FAKE ten a day")
                .containsEntry("LifeStage", "T")
                .doesNotContainKey("Notes");
        assertThat(result.value().dates().get("StartDate").lexical()).isEqualTo("2005");
        assertThat(result.value().dates().get("EndDate").lexical()).isEqualTo("2015-08-20");
        render(result.value());
    }

    @Test
    void shouldMapBothReminderDates_toTheAlertElements() throws Exception {
        // The Reminders editor shows only the two dates every section shows.
        var rows =
                List.of(
                        dated(101, "Start Date", "", "2026-01-05 00:00:00"),
                        dated(102, "Resolution Date", "", "2026-12-31 00:00:00"),
                        extension(103, "Hide Cpp", "0"));
        var result =
                map(
                        CdsCategory.ALERTS_AND_SPECIAL_NEEDS,
                        List.of(note(91, "FAKE needs an interpreter", "Reminders", rows)));
        assertThat(result.value().text()).doesNotContainKey("Notes");
        assertThat(result.value().dates().get("DateActive").lexical()).isEqualTo("2026-01-05");
        assertThat(result.value().dates().get("EndDate").lexical()).isEqualTo("2026-12-31");
        render(result.value());
    }

    @Test
    void shouldWriteSocialHistoryDates_inThePlainTextCopyBesideTheExactCarrier() throws Exception {
        // The Social History editor shows only the two dates, and PersonalHistory has no
        // element for either (nor Notes): they follow the narrative in its plain-text copy.
        String narrative = "FAKE smoker.\n  Lives   alone.";
        var rows =
                List.of(
                        dated(101, "Start Date", "YYYY", "2010-01-01 00:00:00"),
                        dated(102, "Resolution Date", "", "2020-06-15 00:00:00"),
                        extension(103, "Hide Cpp", "0"));
        var result =
                map(
                        CdsCategory.PERSONAL_HISTORY,
                        List.of(note(91, narrative, "SocHistory", rows)));
        byte[] xml = render(result.value());
        assertThat(residual(xml, CdsNativeExtensionContract.HISTORY_NARRATIVE))
                .isEqualTo(CdsNativeExtensionContract.encodeNarrative(narrative));
        assertThat(residual(xml, CdsNativeExtensionContract.HISTORY_NARRATIVE_TEXT))
                .isEqualTo("FAKE smoker. Lives alone. Start Date: 2010 Resolution Date: 2020-06-15");
    }

    @Test
    void shouldWriteThePersonalHistoryNarrativeInPlainWords_besideItsExactCarrier()
            throws Exception {
        // Another EMR shows CARLOS.History.Narrative.v1 literally: a quoted JSON string with an
        // escape for every space and line break. Residual Content is an xs:token, so the plain
        // copy is written whitespace collapsed, as every schema-aware reader keeps it.
        String narrative = "FAKE \"quoted\" history & <notes>\n\tsecond   line café 😀";
        var result =
                map(
                        CdsCategory.PERSONAL_HISTORY,
                        List.of(note(91, narrative, "SocHistory", List.of())));
        byte[] xml = render(result.value());
        assertThat(residual(xml, CdsNativeExtensionContract.HISTORY_NARRATIVE))
                .isEqualTo(CdsNativeExtensionContract.encodeNarrative(narrative));
        assertThat(residual(xml, CdsNativeExtensionContract.HISTORY_NARRATIVE_TEXT))
                .isEqualTo("FAKE \"quoted\" history & <notes> second line café 😀");
        // Every other CPP category keeps its text in its own elements and writes no copy.
        var family =
                map(
                        CdsCategory.FAMILY_HISTORY,
                        List.of(note(91, "FAKE asthma", "FamHistory", List.of())));
        assertThat(residual(render(family.value()), CdsNativeExtensionContract.HISTORY_NARRATIVE_TEXT))
                .isNull();
    }

    @Test
    void shouldRefuseUnqualifiedIssueProgramOwnership_andSqlNullNoteBodies() throws Exception {
        var issue =
                row(
                        Plan.CASE_ISSUES,
                        41,
                        Map.of("demographic_no", "27", "issue_id", "51", "program_id", "13"));
        var definition =
                row(
                        Plan.ISSUE_CATALOGUE,
                        51,
                        Map.of(
                                "code",
                                "250.00",
                                "type",
                                "ICD-9",
                                "description",
                                "Diabetes mellitus"));
        assertThatThrownBy(() -> mapper.mapIssue(27, issue, definition))
                .hasMessage("CDS_EXPORT_NATIVE_ISSUE_PROGRAM_REQUIRES_REVIEW");
        var original = note(91, "Original", null, List.of());
        var values = new LinkedHashMap<>(original.note().value().fields());
        values.put("note", null);
        var current =
                new CdsExportHistoryFieldReconciler.Current(
                        row(Plan.CASE_NOTES, 91, values), List.of(), List.of(), Map.of(), Map.of());
        assertThatThrownBy(() -> map(CdsCategory.CLINICAL_NOTES, List.of(current)))
                .hasMessage("CDS_EXPORT_NATIVE_NOTE_BODY_REQUIRED");
    }

    @org.junit.jupiter.api.Test
    void shouldPlaceAStoredInstant_inTheClinicZoneWithoutDaylightSavingAmbiguity() throws Exception {
        var zone = java.time.ZoneId.of("America/Toronto");
        // 2025-11-02 01:30 happens twice in Toronto; each instant has one answer.
        assertThat(CdsExportNativeHistoryMapper.instant("1762061400", zone).lexical())
                .isEqualTo("2025-11-02T01:30:00-04:00");
        assertThat(CdsExportNativeHistoryMapper.instant("1762065000", zone).lexical())
                .isEqualTo("2025-11-02T01:30:00-05:00");
        assertThat(CdsExportNativeHistoryMapper.instant("1783701900.5", zone).lexical())
                .isEqualTo("2026-07-10T12:45:00.5-04:00");
        for (String invalid : new String[] {"0", "", "-1", "2026-07-10 16:45:00", "1e9"})
            org.assertj.core.api.Assertions.assertThatThrownBy(
                            () -> CdsExportNativeHistoryMapper.instant(invalid, zone))
                    .hasMessage("CDS_EXPORT_NATIVE_HISTORY_DATE_REQUIRES_REVIEW");
    }

    /** A casemgmt_note_link row of note {@code note}, as CARLOS writes it. */
    private static CdsExportHistoryFieldReconciler.Row noteLink(
            long id, long note, String type, String record, String part) {
        var fields = new LinkedHashMap<String, String>();
        fields.put("note_id", Long.toString(note));
        fields.put("table_name", type);
        fields.put("table_id", record);
        fields.put("other_id", part);
        return row(Plan.CASE_NOTE_LINK, id, fields);
    }

    private static CdsExportHistoryFieldReconciler.Current linked(
            CdsExportHistoryFieldReconciler.Current note,
            CdsExportHistoryFieldReconciler.Row... links) {
        return new CdsExportHistoryFieldReconciler.Current(
                note.note(),
                note.extensions(),
                note.links(),
                note.patientIssues(),
                note.definitions(),
                List.of(links));
    }

    @Test
    void shouldNameTheAttachedDocumentAndCarryTheExactLink_atTheHeadOfTheClinicalNote()
            throws Exception {
        // ManageDocument2Action.saveDocNote: the note recording a filed document and its link.
        var result =
                map(
                        CdsCategory.CLINICAL_NOTES,
                        List.of(
                                linked(
                                        note(91, "Document Lab letter created.", null, List.of()),
                                        noteLink(301, 91, "5", "12", null))));
        String text = result.value().text().get("MyClinicalNotesContent");
        assertThat(text)
                .startsWith(
                        "[CARLOS: this note is attached to another record in the sending system:"
                                + " document 12.]\n\nDocument Lab letter created.");
        assertThat(result.value().metadata())
                .contains(
                        "\"attachedTo\":[{\"record\":\"document\",\"table_name\":\"5\","
                                + "\"table_id\":\"12\",\"other_id\":null}]");
        assertThat(text).endsWith(result.value().metadata());
        // One fixed key order, so an unchanged note writes the same bytes on every run.
        assertThat(result.value().metadata()).startsWith("{\"version\":1,\"revisions\":[");
        String key = CdsExportPatientTableSourceReader.key(301);
        assertThat(result.rows())
                .filteredOn(r -> r.table().equals("casemgmt_note_link"))
                .singleElement()
                .satisfies(r -> assertThat(r.recordKey()).isEqualTo(key));
        for (String column : List.of("table_name", "table_id", "other_id"))
            assertThat(
                            result.fields()
                                    .get(
                                            new CdsExportNativeFieldKeyDto(
                                                    "casemgmt_note_link", key, column)))
                    .satisfies(
                            decision -> {
                                assertThat(decision.outcome())
                                        .isEqualTo(CdsExportFieldAssessmentDto.Outcome.MAPPED);
                                assertThat(decision.destination())
                                        .isEqualTo("MyClinicalNotesContent");
                                assertThat(decision.rule()).isEqualTo("EXACT_NATIVE_NOTE_LINK");
                            });
        for (String column : List.of("id", "note_id"))
            assertThat(
                            result.fields()
                                    .get(
                                            new CdsExportNativeFieldKeyDto(
                                                    "casemgmt_note_link", key, column))
                                    .outcome())
                    .isEqualTo(CdsExportFieldAssessmentDto.Outcome.OPERATIONAL);
        assertThat(new String(render(result.value()), StandardCharsets.UTF_8))
                .contains("this note is attached to another record in the sending system");
    }

    @Test
    void shouldCarryTheCopiedLinkOfEveryRevision_andNameTheRecordOnce() throws Exception {
        // copyRevisionMetadata copies a discontinuation note's drug link to each revision.
        var result =
                map(
                        CdsCategory.CLINICAL_NOTES,
                        List.of(
                                linked(
                                        note(91, "Stopped: rash", null, List.of()),
                                        noteLink(301, 91, "2", "46", null)),
                                linked(
                                        note(92, "Stopped: rash and hives", null, List.of()),
                                        noteLink(302, 92, "2", "46", null))));
        String text = result.value().text().get("MyClinicalNotesContent");
        assertThat(text.split("attached to another record", -1)).hasSize(2);
        assertThat(text)
                .startsWith(
                        "[CARLOS: this note is attached to another record in the sending system:"
                                + " prescription 46.]\n\n[Original note]\nStopped: rash");
        assertThat(result.value().metadata().split("\"attachedTo\"", -1)).hasSize(3);
        assertThat(result.rows().stream().filter(r -> r.table().equals("casemgmt_note_link")))
                .hasSize(2);
    }

    @Test
    void shouldCarryTheLinkOfACppItem_inItsResidualContextOnly() throws Exception {
        // EFormUtil.saveCMNote: an eForm that writes to a CPP section links its note to the form.
        var result =
                map(
                        CdsCategory.FAMILY_HISTORY,
                        List.of(
                                linked(
                                        note(91, "Mother: breast cancer", "FamHistory", List.of()),
                                        noteLink(301, 91, "6", "77", null))));
        assertThat(result.value().text())
                .containsEntry("ProblemDiagnosisProcedureDescription", "Mother: breast cancer")
                .doesNotContainKey("Notes");
        assertThat(result.value().metadata()).contains("\"record\":\"eForm\"");
        assertThat(
                        result.fields()
                                .get(
                                        new CdsExportNativeFieldKeyDto(
                                                "casemgmt_note_link",
                                                CdsExportPatientTableSourceReader.key(301),
                                                "table_id"))
                                .destination())
                .isEqualTo("ResidualInfo");
        assertThat(new String(render(result.value()), StandardCharsets.UTF_8))
                .contains("CARLOS.NativeHistory.v1", "eForm")
                .doesNotContain("[CARLOS: this note is attached");
    }

    @Test
    void shouldNameSeveralRecordsAndAnUnknownType_keepingTheSecondaryIdExact() throws Exception {
        var result =
                map(
                        CdsCategory.CLINICAL_NOTES,
                        List.of(
                                linked(
                                        note(91, "Reviewed", null, List.of()),
                                        noteLink(301, 91, "4", "7001", "0-1"),
                                        noteLink(302, 91, "99", "5", ""))));
        assertThat(result.value().text().get("MyClinicalNotesContent"))
                .startsWith(
                        "[CARLOS: this note is attached to other records in the sending system:"
                                + " lab result 7001 (part 0-1); record type 99 5.]");
        assertThat(result.value().metadata())
                .contains("\"other_id\":\"0-1\"", "\"other_id\":\"\"");
    }

    @Test
    void shouldRefuseALinkOfAnotherNote_andCarryASecondaryIdXmlCannotCarry() throws Exception {
        assertThatThrownBy(
                        () ->
                                map(
                                        CdsCategory.CLINICAL_NOTES,
                                        List.of(
                                                linked(
                                                        note(91, "Body", null, List.of()),
                                                        noteLink(301, 92, "5", "12", null)))))
                .hasMessage("CDS_EXPORT_NATIVE_HISTORY_SCOPE_INVALID");
        // A secondary id holding a character XML cannot carry held the patient
        // (CDS_EXPORT_NATIVE_NOTE_LINK_TEXT_INVALID). The statement shows U+FFFD and the details
        // carry the stored id exactly.
        var note =
                map(
                        CdsCategory.CLINICAL_NOTES,
                        List.of(
                                linked(
                                        note(91, "Body", null, List.of()),
                                        noteLink(301, 91, "5", "12", "a\u0001"))));
        String content = note.value().text().get("MyClinicalNotesContent");
        assertThat(content)
                .startsWith(
                        "[CARLOS: this note is attached to another record in the sending system:"
                                + " document 12 (part a\ufffd).]");
        var details =
                new com.fasterxml.jackson.databind.ObjectMapper()
                        .readTree(content.substring(content.indexOf("\n{") + 1));
        assertThat(details.get("revisions").get(0).get("attachedTo").get(0).get("other_id").asText())
                .isEqualTo("a\u0001");
        render(note.value());
    }

    /** A CPP item whose current revision links the given section tags, in link order. */
    static CdsExportHistoryFieldReconciler.Current filedUnder(
            long id, String body, String... tags) {
        var issues = new ArrayList<CdsExportHistoryFieldReconciler.Row>();
        var definitions = new ArrayList<CdsExportHistoryFieldReconciler.Row>();
        for (int i = 0; i < tags.length; i++) {
            issues.add(uiIssue(41 + i, 51 + i, "10034"));
            definitions.add(catalogue(51 + i, tags[i], "system"));
        }
        return uiNote(id, body, "10034", issues, definitions);
    }

    @Test
    void shouldExportAnItemFiledUnderTwoSectionsOnce_underTheFirstNamingTheOther()
            throws Exception {
        // The clinician filed a family history item under Past Health too; the link order does
        // not decide. It held the patient (CDS_EXPORT_NATIVE_HISTORY_CATEGORY_AMBIGUOUS).
        var item = filedUnder(91, "Mother: type 2 diabetes", "MedHistory", "FamHistory");
        assertThat(CdsExportNativeHistoryMapper.category(item))
                .isEqualTo(CdsCategory.FAMILY_HISTORY);
        var result = map(CdsCategory.FAMILY_HISTORY, List.of(item));
        assertThat(result.value().text())
                .containsEntry("ProblemDiagnosisProcedureDescription", "Mother: type 2 diabetes")
                .containsEntry("Notes", "Also filed under:\nPast Health");
        var details = new com.fasterxml.jackson.databind.ObjectMapper().readTree(
                result.value().metadata());
        assertThat(details.get("sections").toString()).isEqualTo("[\"FamHistory\",\"MedHistory\"]");
        // Both tag rows stay exact in the revision's issue facts.
        assertThat(details.get("revisions").get(0).get("issues").findValuesAsText("definition.code"))
                .containsExactlyInAnyOrder("FamHistory", "MedHistory");
        String xml = new String(render(result.value()), StandardCharsets.UTF_8);
        assertThat(xml).contains("<Notes>Also filed under:\nPast Health</Notes>");
        // The category is the rule's: the other section is an integrity fault of the caller.
        assertThatThrownBy(() -> map(CdsCategory.PAST_HEALTH, List.of(item)))
                .hasMessage("CDS_EXPORT_NATIVE_HISTORY_SCOPE_INVALID");
        // An item of one section has neither.
        var single = map(CdsCategory.FAMILY_HISTORY, List.of(filedUnder(92, "Father", "FamHistory")));
        assertThat(single.value().text()).doesNotContainKey("Notes");
        assertThat(single.value().metadata()).doesNotContain("\"sections\"");
    }

    @Test
    void shouldNameEveryOtherSection_inTheReadableCopyOfAPersonalHistoryItem() throws Exception {
        var item = filedUnder(91, "Lives alone; uses a walker", "Reminders", "Concerns", "SocHistory");
        assertThat(CdsExportNativeHistoryMapper.category(item))
                .isEqualTo(CdsCategory.PERSONAL_HISTORY);
        var result = map(CdsCategory.PERSONAL_HISTORY, List.of(item));
        assertThat(result.value().text())
                .containsEntry(
                        CdsExportNativeHistoryMapper.STATEMENTS,
                        "Also filed under:\nProblem List\nAlerts and Special Needs");
        assertThat(result.value().metadata())
                .contains("\"sections\":[\"SocHistory\",\"Concerns\",\"Reminders\"]");
        assertThat(new String(render(result.value()), StandardCharsets.UTF_8))
                .contains("Also filed under:");
    }

    @Test
    void shouldLeadTheNotesStatements_withTheOtherSections() throws Exception {
        // A problem also kept as a risk factor, with a value its element cannot hold: the other
        // section is named first, so it is the last statement Notes would leave out.
        var item = filedUnder(91, "Smoker", "RiskFactors", "Concerns");
        var withExtension =
                new CdsExportHistoryFieldReconciler.Current(
                        item.note(),
                        List.of(extension(301, "Problem Status", "s".repeat(51))),
                        item.links(),
                        item.patientIssues(),
                        item.definitions());
        var result = map(CdsCategory.PROBLEM_LIST, List.of(withExtension));
        assertThat(result.value().text().get("Notes"))
                .isEqualTo("Also filed under:\nRisk Factors\n\nProblem Status:\n" + "s".repeat(51));
    }
}

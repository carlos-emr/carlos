/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeExtensionContract;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportNativeHistoryFixture;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsClinicalDiagnosticDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsFieldDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsInputLimitsDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsRecordDto;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A note or CPP item holding a character XML cannot carry, sent from one CARLOS to another: the
 * exporter's own document is parsed by the importer, which must file the stored text, prove the
 * carrier first, and never guess when it cannot.
 */
@Tag("unit")
@Tag("cds-import")
class CdsHistoryExactNarrativeUnitTest {
    private static final long LIMIT = 262144;
    /** A bell, a vertical tab and U+FFFF: none can stand in an XML document. */
    private static final String STORED = "Asthma\u0007 in mother;\u000b two  spaces ￿\r\nline two";

    @TempDir Path directory;
    private final CdsFieldParser fields = new CdsFieldParser();

    private CdsRecordDto record(byte[] document, String section) throws Exception {
        Path root = Files.createTempDirectory(directory, "history-");
        var records = new ArrayList<CdsRecordDto>();
        new CdsXmlParser()
                .parse(
                        Files.write(root.resolve("patient.xml"), document),
                        root.resolve("parsed"),
                        CdsInputLimitsDto.defaults(),
                        () -> false,
                        records::add);
        return records.stream().filter(r -> r.section().equals(section)).findFirst().orElseThrow();
    }

    private CdsFieldDto field(CdsRecordDto record, String path) throws Exception {
        CdsFieldDto[] found = {null};
        fields.forEachField(
                record,
                field -> {
                    if (CdsFieldParser.unindexed(field.path()).equals(path)) found[0] = field;
                });
        return found[0];
    }

    private CdsHistoryPersister persister() {
        return new CdsHistoryPersister(
                fields,
                null,
                null,
                null,
                null,
                org.mockito.Mockito.mock(
                        io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO.class),
                org.mockito.Mockito.mock(
                        io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO.class),
                org.mockito.Mockito.mock(
                        io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteExtDAO.class));
    }

    private String noteText(String... bodies) throws Exception {
        var record =
                record(
                        CdsExportNativeHistoryFixture.document(
                                CdsCategory.CLINICAL_NOTES, null, bodies),
                        "ClinicalNotes");
        return fields.readLogicalText(record, field(record, "MyClinicalNotesContent"), 1_000_000);
    }

    /** The sender's text with each stored body back in its place. */
    private static String expected(String shown, String... bodies) {
        String expected = shown;
        int from = 0;
        for (String body : bodies) {
            String written = CdsNativeExtensionContract.noteElementText(body);
            int at = expected.indexOf(written, from);
            assertThat(at).isGreaterThanOrEqualTo(0);
            expected = expected.substring(0, at) + body + expected.substring(at + written.length());
            from = at + body.length();
        }
        return expected;
    }

    @Test
    void shouldRestoreTheExactTextOfACppItem_fromTheDocumentTheExporterWrites() throws Exception {
        var record =
                record(
                        CdsExportNativeHistoryFixture.document(
                                CdsCategory.FAMILY_HISTORY, "FamHistory", STORED),
                        "FamilyHistory");
        var state = new CdsHistoryResidualReader(fields).read(record);
        assertThat(state.revisionDetails()).isNotNull();
        String shown =
                fields.readLogicalText(
                        record, field(record, "ProblemDiagnosisProcedureDescription"), 1000);
        assertThat(shown)
                .isEqualTo(CdsNativeExtensionContract.xmlElementText(STORED))
                .isNotEqualTo(STORED);
        var notices = new ArrayList<CdsClinicalDiagnosticDto>();

        String restored =
                persister().exactItemText(record, state.revisionDetails(), shown, LIMIT, notices::add);

        assertThat(restored).isEqualTo(STORED);
        assertThat(notices).isEmpty();
    }

    @Test
    void shouldRestoreTheExactText_whenTheItemTravelsInItsNarrativeCarrier() throws Exception {
        // PersonalHistory has no description element, and a problem longer than its element
        // (250) has none either: both travel in CARLOS.History.Narrative.v1, written with
        // U+FFFD, and the stored text is in the revision details.
        String longer = STORED + " " + "x".repeat(300);
        for (var sent :
                List.of(
                        new String[] {"PersonalHistory", "SocHistory", STORED},
                        new String[] {"ProblemList", "Concerns", longer})) {
            var category =
                    sent[0].equals("PersonalHistory")
                            ? CdsCategory.PERSONAL_HISTORY
                            : CdsCategory.PROBLEM_LIST;
            var record =
                    record(CdsExportNativeHistoryFixture.document(category, sent[1], sent[2]), sent[0]);
            var state = new CdsHistoryResidualReader(fields).read(record);
            assertThat(state.narrative()).as(sent[0]).isNotNull();
            String shown =
                    CdsNativeExtensionContract.decodeNarrative(
                            fields.readLogicalText(record, state.narrative(), 2_000_000));
            assertThat(shown).isEqualTo(CdsNativeExtensionContract.xmlElementText(sent[2]));
            var notices = new ArrayList<CdsClinicalDiagnosticDto>();

            assertThat(
                            persister()
                                    .exactItemText(
                                            record,
                                            state.revisionDetails(),
                                            shown,
                                            LIMIT,
                                            notices::add))
                    .as(sent[0])
                    .isEqualTo(sent[2]);
            assertThat(notices).isEmpty();
        }
    }

    @Test
    void shouldRestoreTheExactDescriptionOfADiagnosisListedOnItsOwn_fromTheExportersDocument()
            throws Exception {
        // A patient issue no CPP item files is exported as a ProblemList entry whose text is the
        // catalogue description. One pasted with a character XML cannot carry held the patient;
        // it is written with U+FFFD and its details carry it exactly. Longer than the element's
        // 250 characters (the column holds 255) it travels in the narrative carrier.
        String pasted = "Asthma\u0007 in  childhood \u000b \uffff";
        for (String description : List.of(pasted, pasted + " " + "x".repeat(228))) {
            var record =
                    record(
                            CdsExportNativeHistoryFixture.diagnosisDocument(
                                    "493", "icd9", description),
                            "ProblemList");
            var state = new CdsHistoryResidualReader(fields).read(record);
            assertThat(state.revisionDetails()).isNotNull();
            var element = field(record, "ProblemDiagnosisDescription");
            String shown =
                    element != null
                            ? fields.readLogicalText(record, element, 1000)
                            : CdsNativeExtensionContract.decodeNarrative(
                                    fields.readLogicalText(record, state.narrative(), 2_000_000));
            assertThat(element == null).isEqualTo(description.length() > 250);
            assertThat(shown).isEqualTo(CdsNativeExtensionContract.xmlElementText(description));
            var notices = new ArrayList<CdsClinicalDiagnosticDto>();

            assertThat(
                            persister()
                                    .exactItemText(
                                            record,
                                            state.revisionDetails(),
                                            shown,
                                            LIMIT,
                                            notices::add))
                    .isEqualTo(description);
            assertThat(notices).isEmpty();
        }
        // The description proves itself against the element: another text is never restored.
        var record =
                record(
                        CdsExportNativeHistoryFixture.diagnosisDocument("493", "icd9", pasted),
                        "ProblemList");
        var notices = new ArrayList<CdsClinicalDiagnosticDto>();
        assertThat(
                        persister()
                                .exactItemText(
                                        record,
                                        new CdsHistoryResidualReader(fields)
                                                .read(record)
                                                .revisionDetails(),
                                        "Eczema�",
                                        LIMIT,
                                        notices::add))
                .isEqualTo("Eczema�");
        assertThat(notices)
                .extracting(CdsClinicalDiagnosticDto::code)
                .containsExactly(CdsHistoryPersister.EXACT_NARRATIVE_NOT_APPLIED);
    }

    @Test
    void shouldRestoreTheCurrentText_whateverTheLengthOfAnEarlierRevision() throws Exception {
        // Every earlier revision's narrative travels in the details too. Only the current one is
        // read: an earlier one longer than any note the receiver stores does not stop it.
        String earlier = "Draft ".repeat(5000);
        var record =
                record(
                        CdsExportNativeHistoryFixture.document(
                                CdsCategory.FAMILY_HISTORY, "FamHistory", earlier, STORED),
                        "FamilyHistory");
        var state = new CdsHistoryResidualReader(fields).read(record);
        String shown = CdsNativeExtensionContract.xmlElementText(STORED);
        var notices = new ArrayList<CdsClinicalDiagnosticDto>();

        assertThat(persister().exactItemText(record, state.revisionDetails(), shown, 1000, notices::add))
                .isEqualTo(STORED);
        assertThat(notices).isEmpty();
    }

    @Test
    void shouldLeaveAnItemWithNothingToRestore_withoutAReport() throws Exception {
        var record =
                record(
                        CdsExportNativeHistoryFixture.document(
                                CdsCategory.FAMILY_HISTORY, "FamHistory", "Asthma in mother"),
                        "FamilyHistory");
        var state = new CdsHistoryResidualReader(fields).read(record);
        var notices = new ArrayList<CdsClinicalDiagnosticDto>();

        assertThat(
                        persister()
                                .exactItemText(
                                        record,
                                        state.revisionDetails(),
                                        "Asthma in mother",
                                        LIMIT,
                                        notices::add))
                .isEqualTo("Asthma in mother");
        // U+FFFD the sender typed itself: the details carry no other text for it.
        var typed =
                record(
                        CdsExportNativeHistoryFixture.document(
                                CdsCategory.FAMILY_HISTORY, "FamHistory", "Shown � here"),
                        "FamilyHistory");
        assertThat(
                        persister()
                                .exactItemText(
                                        typed,
                                        new CdsHistoryResidualReader(fields)
                                                .read(typed)
                                                .revisionDetails(),
                                        "Shown � here",
                                        LIMIT,
                                        notices::add))
                .isEqualTo("Shown � here");
        assertThat(notices).isEmpty();
    }

    @Test
    void shouldReportAndKeepTheElement_whenTheCarriedTextDoesNotProveItself() throws Exception {
        var record =
                record(
                        CdsExportNativeHistoryFixture.document(
                                CdsCategory.FAMILY_HISTORY, "FamHistory", STORED),
                        "FamilyHistory");
        var state = new CdsHistoryResidualReader(fields).read(record);
        var notices = new ArrayList<CdsClinicalDiagnosticDto>();
        // The element says something else than the carried text shows: nothing is guessed.
        assertThat(
                        persister()
                                .exactItemText(
                                        record,
                                        state.revisionDetails(),
                                        "Diabetes� in father",
                                        LIMIT,
                                        notices::add))
                .isEqualTo("Diabetes� in father");
        assertThat(notices)
                .extracting(CdsClinicalDiagnosticDto::code)
                .containsExactly(CdsHistoryPersister.EXACT_NARRATIVE_NOT_APPLIED);
        // Details that are not the document the exporter writes are reported the same way.
        notices.clear();
        String shown = CdsNativeExtensionContract.xmlElementText(STORED);
        var other =
                record(
                        new String(
                                        CdsExportNativeHistoryFixture.document(
                                                CdsCategory.FAMILY_HISTORY, "FamHistory", STORED),
                                        StandardCharsets.UTF_8)
                                .replace("{\"version\":1,", "{\"version\":2,")
                                .getBytes(StandardCharsets.UTF_8),
                        "FamilyHistory");
        assertThat(
                        persister()
                                .exactItemText(
                                        other,
                                        new CdsHistoryResidualReader(fields)
                                                .read(other)
                                                .revisionDetails(),
                                        shown,
                                        LIMIT,
                                        notices::add))
                .isEqualTo(shown);
        assertThat(notices).hasSize(1);
    }

    @Test
    void shouldRestoreEveryRevisionOfAnEncounterNote_fromTheDocumentTheExporterWrites()
            throws Exception {
        // Three revisions: the first and the last hold characters XML cannot carry, and the
        // second quotes a revision heading in its own text.
        String first = "Seen for cough\u0007.", second = "Quoted:\n\n[Revision 3]\nnot a heading",
                third = "Final\u000b text ￿";
        for (String[] bodies : List.of(new String[] {STORED}, new String[] {first, second, third})) {
            String shown = noteText(bodies);
            assertThat(shown).contains("�");
            var notices = new ArrayList<CdsClinicalDiagnosticDto>();

            String restored = CdsHistoryPersister.exactNoteText(shown, LIMIT, notices::add);

            assertThat(notices).isEmpty();
            assertThat(restored).isEqualTo(expected(shown, bodies));
            assertThat(restored.substring(0, restored.lastIndexOf("[CARLOS source note details]")))
                    .doesNotContain("�");
        }
    }

    @Test
    void shouldRestoreFormattedNotes_fromAnExportWrittenBeforeMarksWereTakenOut() throws Exception {
        // A file from a CARLOS export before #4349: the body kept its marks in the element (with
        // U+FFFD for the character XML cannot carry), and its bodyLength counts them.
        String body = "Seen\u0007 for *cough*";
        String current = noteText(body);
        String newWritten = CdsNativeExtensionContract.noteElementText(body);
        String oldWritten = CdsNativeExtensionContract.xmlElementText(body);
        assertThat(newWritten).isNotEqualTo(oldWritten);
        String shown = current.replace(newWritten, oldWritten)
                .replace("\"bodyLength\":" + newWritten.length(), "\"bodyLength\":" + oldWritten.length());
        assertThat(shown).contains(oldWritten);
        var notices = new ArrayList<CdsClinicalDiagnosticDto>();

        String restored = CdsHistoryPersister.exactNoteText(shown, LIMIT, notices::add);

        assertThat(notices).isEmpty();
        assertThat(restored).startsWith(body);
    }

    @Test
    void shouldRestoreFormattedNotes_writtenWithoutTheirMarks() throws Exception {
        // #4349: a body with Markdown marks is written as plain text (no U+FFFD anywhere) and
        // carried exactly; one also holding a character XML cannot carry is restored as well.
        String formatted = "FAKE called re **pain**\n## Plan\n- rest\n- fluids",
                plain = "Plan unchanged.",
                both = "Seen\u0007 for *cough*";
        for (String[] bodies :
                List.of(
                        new String[] {formatted},
                        new String[] {plain, formatted},
                        new String[] {formatted, both, plain})) {
            String shown = noteText(bodies);
            String written = shown.substring(0, shown.lastIndexOf("[CARLOS source note details]"));
            assertThat(written).doesNotContain("**", "## ", "*cough*").contains("FAKE called re pain");
            var notices = new ArrayList<CdsClinicalDiagnosticDto>();

            String restored = CdsHistoryPersister.exactNoteText(shown, LIMIT, notices::add);

            assertThat(notices).isEmpty();
            assertThat(restored).isEqualTo(expected(shown, bodies));
            for (String body : bodies) assertThat(restored).contains(body);
        }
    }

    @Test
    void shouldReportAndChangeNothing_whenACarriedFormattedBodyDoesNotProveItself() throws Exception {
        String shown = noteText("FAKE called re **pain**");
        // The written text altered: it is no longer what the exporter writes from the carried body.
        String altered = shown.replace("FAKE called re pain", "FAKE called re PAIN");
        assertThat(altered).isNotEqualTo(shown);
        var notices = new ArrayList<CdsClinicalDiagnosticDto>();

        assertThat(CdsHistoryPersister.exactNoteText(altered, LIMIT, notices::add)).isEqualTo(altered);
        assertThat(notices)
                .extracting(CdsClinicalDiagnosticDto::code)
                .containsExactly(CdsHistoryPersister.EXACT_NARRATIVE_NOT_APPLIED);
    }

    @Test
    void shouldPlaceEachBodyByItsLength_whenABodyQuotesItsOwnHeading() throws Exception {
        // The second revision quotes its own heading: found by its text alone, the heading would
        // point into that body. The lengths the exporter states put each body in its one place.
        String first = "Seen\u0007 today.",
                second = "Copied:\n\n[Revision 2]\nSeen today.\n\n[Revision 2]\nagain";
        String shown = noteText(first, second);
        var notices = new ArrayList<CdsClinicalDiagnosticDto>();

        String restored = CdsHistoryPersister.exactNoteText(shown, LIMIT, notices::add);

        assertThat(notices).isEmpty();
        assertThat(restored).isEqualTo(expected(shown, first, second));
    }

    @Test
    void shouldReportAndChangeNothing_whenTheBodiesCannotBePlaced() throws Exception {
        String first = "Seen\u0007 today.", second = "Plan unchanged.";
        String shown = noteText(first, second);
        var notices = new ArrayList<CdsClinicalDiagnosticDto>();
        // A body length that does not match the text, and details without lengths.
        for (String altered :
                List.of(
                        shown.replace("\"bodyLength\":15", "\"bodyLength\":14"),
                        shown.replaceAll(",\"bodyLength\":[0-9]+", ""))) {
            assertThat(altered).isNotEqualTo(shown);
            notices.clear();
            assertThat(CdsHistoryPersister.exactNoteText(altered, LIMIT, notices::add))
                    .isEqualTo(altered);
            assertThat(notices)
                    .extracting(CdsClinicalDiagnosticDto::code)
                    .containsExactly(CdsHistoryPersister.EXACT_NARRATIVE_NOT_APPLIED);
        }
    }

    @Test
    void shouldLeaveANoteThatIsNotACarlosExportAlone_andReportDetailsItCannotPlace()
            throws Exception {
        var notices = new ArrayList<CdsClinicalDiagnosticDto>();
        // Text from another sender, even one that ends like revision details: not a carrier.
        for (String text :
                List.of(
                        "Plain note",
                        "Note �" + CdsNativeExtensionContract.NOTE_DETAILS_HEADING + "not json",
                        "Note �"
                                + CdsNativeExtensionContract.NOTE_DETAILS_HEADING
                                + "{\"version\":1,\"revisions\":[{\"revision\":1}]}"))
            assertThat(CdsHistoryPersister.exactNoteText(text, LIMIT, notices::add)).isEqualTo(text);
        assertThat(notices).isEmpty();
        // Details that carry a body the text does not show are reported and nothing changes.
        String hostile =
                "Seen for cough�"
                        + CdsNativeExtensionContract.NOTE_DETAILS_HEADING
                        + "{\"version\":1,\"revisions\":[{\"revision\":1,\"exactNarrative\":"
                        + "\"Something else\\u0007\",\"bodyLength\":15}]}";
        assertThat(CdsHistoryPersister.exactNoteText(hostile, LIMIT, notices::add)).isEqualTo(hostile);
        assertThat(notices)
                .extracting(CdsClinicalDiagnosticDto::code)
                .containsExactly(CdsHistoryPersister.EXACT_NARRATIVE_NOT_APPLIED);
    }
    @Test
    void shouldRestoreCustomEncounterTypes_fromTheActualCarlosExport() throws Exception {
        for (String value : java.util.List.of("telephone encounter with client", "Custom visit",
                "Phone  call\t", "Telephone follow-up with the patient's substitute decision maker",
                "🩺".repeat(50), "🩺".repeat(100))) {
            var record = record(CdsExportNativeHistoryFixture.encounterDocument(value), "ClinicalNotes");
            var notices = new java.util.ArrayList<CdsClinicalDiagnosticDto>();
            String content = fields.firstText(record, "MyClinicalNotesContent", 10000);
            assertThat(persister().encounterType(record, null, content, notices::add)).isEqualTo(value);
            assertThat(notices).isEmpty();
        }
    }

    @Test
    void shouldUseTheReviewedNoteType_whenCarriedEncounterMetadataIsStale() throws Exception {
        String value = "telephone encounter with client";
        var document = new String(CdsExportNativeHistoryFixture.encounterDocument(value),
                java.nio.charset.StandardCharsets.UTF_8).replace(
                        ">" + value + "<", ">face to face encounter with client<");
        var record = record(document.getBytes(java.nio.charset.StandardCharsets.UTF_8), "ClinicalNotes");
        var notices = new java.util.ArrayList<CdsClinicalDiagnosticDto>();
        assertThat(persister().encounterType(record, null,
                fields.firstText(record, "MyClinicalNotesContent", 10000), notices::add))
                .isEqualTo("face to face encounter with client");
        assertThat(notices).extracting(CdsClinicalDiagnosticDto::code)
                .containsExactly("CDS_HISTORY_ENCOUNTER_CARRIER_NOT_APPLIED");
    }

    @Test
    void shouldReadOnlyTheCurrentEncounterType_fromWrappedRevisionDetails() throws Exception {
        String body = "x".repeat(500000);
        String details = "{\"version\":1,\"nativeHistory\":{\"version\":1,\"revisions\":["
                + "{\"encounterType\":\"Old\",\"narrative\":\"" + body + "\"},"
                + "{\"encounterType\":\"Current\"}]}}";
        assertThat(CdsHistoryEncounterReader.read(new java.io.StringReader(details))).isEqualTo("Current");
        assertThat(CdsHistoryEncounterReader.read(new java.io.StringReader(
                "{\"version\":1,\"revisions\":[{\"encounterType\":\"Old\"},{}]}"))).isNull();
    }

    @Test
    void shouldRefuseAmbiguousOrInvalidEncounterDetails_withoutDefaultingTheirValues() {
        for (String invalid : java.util.List.of(
                "{\"version\":2,\"revisions\":[{}]}",
                "{\"version\":1,\"revisions\":[{\"encounterType\":null}]}",
                "{\"version\":1,\"revisions\":[{\"encounterType\":\"A\",\"encounterType\":\"B\"}]}",
                "{\"version\":1,\"revisions\":[{\"encounterType\":\"" + "x".repeat(101) + "\"}]}",
                "{\"version\":1,\"revisions\":[{}],\"revisions\":[{}]}",
                "{\"version\":1,\"revisions\":[{}]}{}")) {
            assertThatThrownBy(() -> CdsHistoryEncounterReader.read(new java.io.StringReader(invalid)))
                    .hasMessage("CDS_HISTORY_ENCOUNTER_DETAILS_MALFORMED");
        }
    }

    @Test
    void shouldUseOnlyExactNativeChoices_whenTheSenderSuppliesNoCarlosCarrier() throws Exception {
        for (String type : java.util.List.of("telephone encounter with client", "Unknown type")) {
            var record = CdsClinicalFixture.record(directory, "ClinicalNotes",
                    java.util.Map.of("NoteType", type, "MyClinicalNotesContent", "Plain note"));
            var notices = new java.util.ArrayList<CdsClinicalDiagnosticDto>();
            String result = persister().encounterType(record, null, "Plain note", notices::add);
            if (type.equals("Unknown type")) {
                assertThat(result).isNull();
                assertThat(notices).extracting(CdsClinicalDiagnosticDto::code)
                        .containsExactly("CDS_HISTORY_ENCOUNTER_TYPE_RETAINED_IN_SOURCE");
            } else {
                assertThat(result).isEqualTo(type);
                assertThat(notices).isEmpty();
            }
        }
    }

}

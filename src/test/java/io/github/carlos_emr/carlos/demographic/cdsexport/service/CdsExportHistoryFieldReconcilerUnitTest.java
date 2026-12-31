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
import static org.mockito.Mockito.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.Plan;
import io.github.carlos_emr.carlos.demographic.cds.contract.*;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.*;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsTemporal;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.*;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportRetainedReceiptVerificationDto.CheckedReference;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportRetainedReceiptVerificationDto.Reason;
import io.github.carlos_emr.carlos.demographic.cdsexport.engine.CdsExportRunControl;
import io.github.carlos_emr.carlos.utility.CdsImportKeys;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.*;

@Tag("unit")
@Tag("cds-export")
class CdsExportHistoryFieldReconcilerUnitTest {
    private static final String HASH = "a".repeat(64),
            RUN = "11111111-1111-4111-8111-111111111111",
            UUID_A = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa";
    private CdsCategory category;
    private CdsHistoryNativeDto prepared;
    private CdsExportHistoryFieldReconciler.Row original, current;
    private final List<CdsExportHistoryFieldReconciler.Row> extensions = new ArrayList<>();
    private final List<CdsExportCapturedTextRowDto> links = new ArrayList<>();
    private final Map<String, CdsExportHistoryFieldReconciler.Row> patientIssues = new HashMap<>(),
            definitions = new HashMap<>();
    private final Map<String, CdsNativeRowState> baseline = new HashMap<>();
    private final List<CdsExportRetainedIndexDto.Reference> references = new ArrayList<>();
    private final List<CdsExportRetainedFieldDto> source = new ArrayList<>();

    @BeforeEach
    void setup() {
        fixture(CdsCategory.CLINICAL_NOTES);
    }

    private void fixture(CdsCategory selected) {
        category = selected;
        extensions.clear();
        links.clear();
        patientIssues.clear();
        definitions.clear();
        baseline.clear();
        references.clear();
        source.clear();
        String code =
                switch (selected) {
                    case FAMILY_HISTORY -> "FamHistory";
                    case PERSONAL_HISTORY -> "SocHistory";
                    default -> null;
                };
        var temporal = CdsTemporal.parse(null, null, "2020-01-01", null, "Date");
        prepared =
                new CdsHistoryNativeDto(
                        "Original <note> & exact text",
                        code,
                        1577836800000L,
                        null,
                        null,
                        temporal,
                        selected == CdsCategory.FAMILY_HISTORY ? "StartDate" : "EventDateTime",
                        List.of());
        var fields = blanks(Plan.CASE_NOTES);
        fields.put("note_id", "91");
        fields.put("demographic_no", "27");
        fields.put("note", prepared.content());
        fields.put("provider_no", "");
        fields.put("history", "");
        fields.put("signing_provider_no", "");
        fields.put("signed", "0");
        fields.put("archived", "0");
        fields.put("program_no", "");
        fields.put("reporter_caisi_role", "1");
        fields.put("reporter_program_team", "0");
        fields.put("position", "0");
        fields.put("include_issue_innote", "0");
        fields.put("appointmentNo", "0");
        fields.put("update_date", "2026-11-07 01:02:03");
        fields.put("observation_date", "2020-01-01 00:00:00");
        fields.put("uuid", UUID_A);
        fields.put("password", "Protected credential never emitted");
        original = current = row(Plan.CASE_NOTES, "91", fields);
        keep(original);
        int id = 101;
        for (var entry :
                new LinkedHashMap<>(
                                Map.of(
                                        "cdsDatePrecision",
                                        "FULL_DATE",
                                        "cdsDateOriginal",
                                        "2020-01-01",
                                        "cdsDateField",
                                        prepared.observationField()))
                        .entrySet()) {
            var extension = blanks(Plan.CASE_NOTE_EXT);
            extension.put("id", Integer.toString(id));
            extension.put("note_id", "91");
            extension.put("key_val", entry.getKey());
            extension.put("value", entry.getValue());
            var row = row(Plan.CASE_NOTE_EXT, Integer.toString(id++), extension);
            extensions.add(row);
            keep(row);
        }
        if (code != null) {
            var issue = blanks(Plan.CASE_ISSUES);
            issue.put("id", "41");
            issue.put("demographic_no", "27");
            issue.put("issue_id", "51");
            issue.put("type", "general");
            issue.put("acute", "0");
            issue.put("certain", "0");
            issue.put("major", "0");
            issue.put("resolved", "0");
            issue.put("update_date", "2026-11-07 01:02:03");
            var issueRow = row(Plan.CASE_ISSUES, "41", issue);
            patientIssues.put("41", issueRow);
            keep(issueRow);
            var definition = blanks(Plan.ISSUE_CATALOGUE);
            definition.put("issue_id", "51");
            definition.put("code", code);
            definition.put("description", "Local category label");
            definition.put("role", "doctor");
            definition.put("sortOrderId", "0");
            definition.put("update_date", "2026-11-07 01:02:03");
            definitions.put("51", row(Plan.ISSUE_CATALOGUE, "51", definition));
            var association =
                    row(Plan.CASE_NOTE_ISSUE_LINK, "91_41", Map.of("id", "41", "note_id", "91"));
            keep(association);
            links.add(association.value());
        }
        String body =
                selected == CdsCategory.FAMILY_HISTORY
                        ? "ProblemDiagnosisProcedureDescription"
                        : "MyClinicalNotesContent";
        var type =
                CdsWireSchema.schemaModel()
                        .element("cds", "OmdCds")
                        .child("cds", "PatientRecord")
                        .child("cds", selected.wireName())
                        .child("cds", body);
        source.add(
                new CdsExportRetainedFieldDto(
                        HASH,
                        RUN,
                        HASH,
                        HASH,
                        selected,
                        "/OmdCds[1]/PatientRecord[1]/"
                                + selected.wireName()
                                + "[1]/"
                                + body
                                + "[1]",
                        1,
                        "cds",
                        "{" + type.getTypeNamespace() + "}" + type.getTypeName(),
                        null,
                        prepared.content(),
                        prepared.content(),
                        null));
    }

    @Test
    void shouldPreserveAnUnchangedSource_andAccountForEveryCurrentField() throws Exception {
        var result = choose();
        assertThat(result.representable()).isTrue();
        assertThat(result.changes()).isEmpty();
        new CdsExportNativeFieldAssessmentValidator()
                .requireRepresentable(rows(), result.fields(), () -> {});
        assertThat(
                        result.fields()
                                .get(
                                        new CdsExportNativeFieldKeyDto(
                                                "casemgmt_note",
                                                current.value().recordKey(),
                                                "password"))
                                .rule())
                .isEqualTo("SECRET_NEVER_EXPORTED");
    }

    @Test
    void shouldUseOnlyTheEditedCurrentNarrative_preservingOtherOriginalSourceMeaning()
            throws Exception {
        editNote("note", "Edited & complete current text");
        var result = choose();
        assertThat(result.representable()).isTrue();
        assertThat(result.changes()).hasSize(1);
        var change = result.changes().getFirst();
        assertThat(change.relativePath()).isEqualTo("MyClinicalNotesContent[1]");
        assertThat(change.expectedPriorFields()).containsExactly(HASH);
        var xml = mock(CdsExportXmlComposer.ContentWriter.class);
        change.content().write(xml);
        verify(xml).text("Edited & complete current text");
    }

    @Test
    void shouldAcceptExactClonedDateHints_onANewCurrentRevision() throws Exception {
        var fields = new LinkedHashMap<>(current.value().fields());
        fields.put("note_id", "92");
        fields.put("note", "A genuine new revision");
        current = row(Plan.CASE_NOTES, "92", fields);
        for (int i = 0; i < extensions.size(); i++) {
            var value = new LinkedHashMap<>(extensions.get(i).value().fields());
            value.put("id", Integer.toString(201 + i));
            value.put("note_id", "92");
            extensions.set(i, row(Plan.CASE_NOTE_EXT, Integer.toString(201 + i), value));
        }
        var result = choose();
        assertThat(result.representable()).isTrue();
        assertThat(result.changes()).hasSize(1);
    }

    @Test
    void shouldRetainSourceDates_whenOnlyTheNativeUpdateTimeChanges() throws Exception {
        editNote("update_date", "2026-11-08 01:02:03");
        assertThat(choose().representable()).isTrue();
        assertThat(choose().changes()).isEmpty();
    }

    @Test
    void shouldRequireReviewForChangedObservation_withoutReplayingTheOldDate() throws Exception {
        editNote("observation_date", "2021-02-03 00:00:00");
        var result = choose();
        assertThat(result.representable()).isFalse();
        assertThat(
                        result.fields()
                                .get(
                                        new CdsExportNativeFieldKeyDto(
                                                "casemgmt_note",
                                                current.value().recordKey(),
                                                "observation_date"))
                                .outcome())
                .isEqualTo(CdsExportFieldAssessmentDto.Outcome.REQUIRES_REVIEW);
    }

    @Test
    void shouldRejectChangedDateHintValues_independentlyOfTheNoteBody() throws Exception {
        int index = index("cdsDateOriginal");
        var changed = new LinkedHashMap<>(extensions.get(index).value().fields());
        changed.put("value", "2021-01-01");
        extensions.set(index, row(Plan.CASE_NOTE_EXT, changed.get("id"), changed));
        assertThat(choose().representable()).isFalse();
    }

    @Test
    void shouldRejectNewClinicalExtensions_withoutSilentlyDroppingThem() throws Exception {
        var fields = blanks(Plan.CASE_NOTE_EXT);
        fields.put("id", "104");
        fields.put("note_id", "91");
        fields.put("key_val", "NewClinicalValue");
        fields.put("value", "Clinical content");
        extensions.add(row(Plan.CASE_NOTE_EXT, "104", fields));
        assertThat(choose().representable()).isFalse();
    }

    @Test
    void shouldRequireReviewForDeletedDateHints_withoutGuessingPrecision() {
        extensions.removeFirst();
        assertThatThrownBy(this::choose)
                .hasMessage("CDS_EXPORT_HISTORY_DATE_EXTENSION_DELETION_REQUIRES_REVIEW");
    }

    @Test
    void shouldRequireReviewForDuplicateDateKeys_withoutChoosingAnArbitraryRow() throws Exception {
        var fields = new LinkedHashMap<>(extensions.getFirst().value().fields());
        fields.put("id", "104");
        extensions.add(row(Plan.CASE_NOTE_EXT, "104", fields));
        assertThat(choose().representable()).isFalse();
    }

    @Test
    void shouldRequireAuthorAndSignatureReconciliation_afterEitherChanges() throws Exception {
        editNote("provider_no", "123456");
        assertThat(choose().representable()).isFalse();
        current = original;
        editNote("signed", "1");
        assertThat(choose().representable()).isFalse();
    }

    @Test
    void shouldKeepZeroEncounterDefaults_andBlockPopulatedClinicalTiming() throws Exception {
        editNote("hourOfEncounterTime", "0");
        assertThat(choose().representable()).isTrue();
        editNote("hourOfEncounterTime", "1");
        assertThat(choose().representable()).isFalse();
    }

    @Test
    void shouldRequireAnAuditCarrier_forPopulatedHistory() throws Exception {
        editNote("history", "Prior revision clinical text");
        assertThat(choose().representable()).isFalse();
    }

    @Test
    void shouldRejectClinicalTeamsAndArchivedContext_withoutInventingWireMeaning()
            throws Exception {
        editNote("reporter_program_team", "13");
        assertThat(choose().representable()).isFalse();
        current = original;
        editNote("archived", "1");
        assertThat(choose().representable()).isFalse();
    }

    @Test
    void shouldKeepUnchangedHistoryCategoryAssociations_andAccountForTheirFields()
            throws Exception {
        fixture(CdsCategory.FAMILY_HISTORY);
        var result = choose();
        assertThat(result.representable()).isTrue();
        new CdsExportNativeFieldAssessmentValidator()
                .requireRepresentable(rows(), result.fields(), () -> {});
    }

    @Test
    void shouldIgnoreOnlyAnIssueUpdateTimestamp_whileRetainingItsClinicalComparison()
            throws Exception {
        fixture(CdsCategory.FAMILY_HISTORY);
        var fields = new LinkedHashMap<>(patientIssues.get("41").value().fields());
        fields.put("update_date", "2026-11-08 01:02:03");
        patientIssues.put("41", row(Plan.CASE_ISSUES, "41", fields));
        assertThat(choose().representable()).isTrue();
        fields.put("resolved", "1");
        patientIssues.put("41", row(Plan.CASE_ISSUES, "41", fields));
        assertThatThrownBy(this::choose)
                .hasMessage("CDS_EXPORT_HISTORY_ISSUE_EDIT_REQUIRES_RECONCILIATION");
    }

    @Test
    void shouldReportATagRowWithNoBaseline_asUnprovenForTheOccurrenceService() throws Exception {
        // An import made before units kept field baselines has none for its category tag, and
        // the chart's issue list changes that row in place. It held the patient
        // (CDS_EXPORT_HISTORY_ISSUE_EDIT_REQUIRES_RECONCILIATION); the occurrence service now
        // exports the item from its native revisions. A baseline that disagrees with the receipt
        // is a damaged ledger and still a review.
        fixture(CdsCategory.FAMILY_HISTORY);
        baseline.remove("casemgmt_issue/41");
        assertThatThrownBy(this::choose)
                .hasMessage("CDS_EXPORT_HISTORY_ISSUE_BASELINE_REQUIRED");
        assertThat(CdsExportHistoryFieldReconciler.UNPROVEN_BASELINE)
                .containsExactlyInAnyOrder(
                        "CDS_EXPORT_HISTORY_ISSUE_BASELINE_REQUIRED",
                        "CDS_EXPORT_HISTORY_NATIVE_BASELINE_REQUIRED")
                .doesNotContain(
                        "CDS_EXPORT_HISTORY_ISSUE_EDIT_REQUIRES_RECONCILIATION",
                        "CDS_EXPORT_HISTORY_NATIVE_BASELINE_MISMATCH");
    }

    @Test
    void shouldRejectAChangedCatalogueCode_evenWhenThePatientIssueRowIsUnchanged() {
        fixture(CdsCategory.FAMILY_HISTORY);
        var fields = new LinkedHashMap<>(definitions.get("51").value().fields());
        fields.put("code", "Concerns");
        definitions.put("51", row(Plan.ISSUE_CATALOGUE, "51", fields));
        assertThatThrownBy(this::choose)
                .hasMessage("CDS_EXPORT_HISTORY_ISSUE_EDIT_REQUIRES_RECONCILIATION");
    }

    /**
     * The rows the CARLOS importer writes for an item its sender also filed under {@code code}:
     * that section's patient issue (42, catalogue entry 52) and the note's link to it, each named
     * in the unit's receipt with its baseline. The prepared item names the section only when
     * {@code linked}: when the import linked it.
     */
    private void alsoFiledUnder(String code, boolean linked) {
        var issue = new LinkedHashMap<>(patientIssues.get("41").value().fields());
        issue.put("id", "42");
        issue.put("issue_id", "52");
        var issueRow = row(Plan.CASE_ISSUES, "42", issue);
        patientIssues.put("42", issueRow);
        keep(issueRow);
        var definition = new LinkedHashMap<>(definitions.get("51").value().fields());
        definition.put("issue_id", "52");
        definition.put("code", code);
        definitions.put("52", row(Plan.ISSUE_CATALOGUE, "52", definition));
        var association =
                row(Plan.CASE_NOTE_ISSUE_LINK, "91_42", Map.of("id", "42", "note_id", "91"));
        keep(association);
        links.add(association.value());
        if (linked)
            prepared =
                    new CdsHistoryNativeDto(
                            prepared.content(),
                            prepared.issueCode(),
                            prepared.observationMillis(),
                            null,
                            null,
                            prepared.observationDate(),
                            prepared.observationField(),
                            List.of(),
                            false,
                            List.of(code));
    }

    @Test
    void shouldKeepAnImportedItemFiledUnderTwoSections_andAccountForBothTags() throws Exception {
        // CARLOS to CARLOS: the importer filed the item under the sender's other section too
        // (CdsHistoryPersister.otherSections). It held as a second link
        // (CDS_EXPORT_HISTORY_ISSUE_ASSOCIATION_REQUIRES_REVIEW).
        fixture(CdsCategory.FAMILY_HISTORY);
        alsoFiledUnder("MedHistory", true);
        var result = choose();
        assertThat(result.representable()).isTrue();
        new CdsExportNativeFieldAssessmentValidator()
                .requireRepresentable(rows(), result.fields(), () -> {});
        // Both links, column by column, are the unchanged imported association.
        assertThat(result.fields().entrySet())
                .filteredOn(entry -> entry.getKey().table().equals("casemgmt_issue_notes"))
                .extracting(entry -> entry.getValue().rule())
                .hasSize(4)
                .containsOnly("EXACT_UNCHANGED_PREPARED_HISTORY_CATEGORY_ASSOCIATION");
    }

    @Test
    void shouldRejectASecondSectionTheImportDidNotLink_outsideNativeContext() {
        // A receipt naming a section the prepared item does not: a damaged ledger.
        fixture(CdsCategory.FAMILY_HISTORY);
        alsoFiledUnder("MedHistory", false);
        assertThatThrownBy(this::choose)
                .hasMessage("CDS_EXPORT_HISTORY_ISSUE_ASSOCIATION_REQUIRES_REVIEW");
        // A prepared section whose rows the receipt does not name: likewise.
        fixture(CdsCategory.FAMILY_HISTORY);
        prepared =
                new CdsHistoryNativeDto(
                        prepared.content(),
                        prepared.issueCode(),
                        prepared.observationMillis(),
                        null,
                        null,
                        prepared.observationDate(),
                        prepared.observationField(),
                        List.of(),
                        false,
                        List.of("MedHistory"));
        assertThatThrownBy(this::choose)
                .hasMessage("CDS_EXPORT_HISTORY_ISSUE_ASSOCIATION_REQUIRES_REVIEW");
    }

    @Test
    void shouldRejectASecondSectionRepointedInTheChart_asAChangedAssociation() {
        // The imported row of the other section now names the item's own section: one tag twice.
        fixture(CdsCategory.FAMILY_HISTORY);
        alsoFiledUnder("MedHistory", true);
        var fields = new LinkedHashMap<>(definitions.get("52").value().fields());
        fields.put("code", "FamHistory");
        definitions.put("52", row(Plan.ISSUE_CATALOGUE, "52", fields));
        assertThatThrownBy(this::choose)
                .hasMessage("CDS_EXPORT_HISTORY_ISSUE_EDIT_REQUIRES_RECONCILIATION");
    }

    @Test
    void shouldRejectUnexpectedIssueLinks_insteadOfDroppingTheirMeaning() {
        links.add(
                new CdsExportCapturedTextRowDto(
                        "casemgmt_issue_notes", "unexpected", Map.of("id", "41", "note_id", "91")));
        assertThatThrownBy(this::choose)
                .hasMessage("CDS_EXPORT_HISTORY_ISSUE_ASSOCIATION_REQUIRES_REVIEW");
    }

    @Test
    void shouldRejectNarrativeTruncation_forBoundedHistoryWireFields() throws Exception {
        fixture(CdsCategory.FAMILY_HISTORY);
        editNote("note", "x".repeat(251));
        assertThat(choose().representable()).isFalse();
    }

    @Test
    void shouldRefuseASubstitutedProjection_whenItsFullRowWitnessDoesNotMatch() {
        var fields = new LinkedHashMap<>(current.value().fields());
        fields.put("note", "Substituted");
        current =
                new CdsExportHistoryFieldReconciler.Row(
                        new CdsExportCapturedTextRowDto(
                                "casemgmt_note", current.value().recordKey(), fields),
                        current.witness());
        assertThatThrownBy(this::choose)
                .hasMessage("CDS_EXPORT_CASE_MANAGEMENT_PROJECTION_INVALID");
    }

    @Test
    void shouldRefuseAnOriginalProjection_whenItsSealedPreparationDoesNotMatch() {
        prepared =
                new CdsHistoryNativeDto(
                        "Not the original projection",
                        null,
                        prepared.observationMillis(),
                        null,
                        null,
                        prepared.observationDate(),
                        prepared.observationField(),
                        List.of());
        assertThatThrownBy(this::choose)
                .hasMessage("CDS_EXPORT_HISTORY_RECONCILIATION_SCOPE_INVALID");
    }

    @Nested
    class ImportedCppExtensions {
        private static final String ROOT = "/OmdCds[1]/PatientRecord[1]/FamilyHistory[1]";
        private final String lineage = CdsImportKeys.hash("fixture", "source", "clinical");
        private final String parent = CdsImportKeys.hash(lineage, ROOT, "NATIVE", "0");
        private final String address = RUN + ":" + parent;
        private final Map<String, Map<String, CdsExportCapturedTextRowDto>> tables = new HashMap<>();
        private final Map<String, List<CdsExportRetainedIndexDto.Reference>> claims = new HashMap<>();
        private final Map<String, List<CheckedReference>> verified = new HashMap<>();
        private final CdsExportRunControl control = mock(CdsExportRunControl.class);
        private final CdsExportNoteAccessDto access = new CdsExportNoteAccessDto(91, 27, "", "1");

        @BeforeEach
        void imported() throws Exception {
            fixture(CdsCategory.FAMILY_HISTORY);
            put("cds_import_run", RUN, Map.of("id", RUN, "options_digest", HASH, "ruleset_digest", HASH));
            put("cds_import_patient", CdsImportKeys.hash(RUN, HASH),
                    Map.of("run_id", RUN, "patient_key", HASH, "lineage_key", lineage,
                            "target_demographic_no", "27"));
            unit(parent, "FamilyHistory", "1", prepared, references);
            sourceField("Relationship[1]", "Synthetic");
            sourceField("StartDate[1]/FullDate[1]", "2020-01-01");
            child(1, "Relationship", "Synthetic", null);
            child(2, "Start Date", null, "2020-01-01");
        }

        @Test
        void shouldAccountForBothChildReceipts_andKeepEveryOriginalElement() throws Exception {
            var result = reconcile();
            assertThat(result.representable()).isTrue();
            assertThat(result.changes()).isEmpty();
            assertThat(result.sourceFields()).containsExactlyInAnyOrderElementsOf(
                    source.stream().map(CdsExportRetainedFieldDto::id).toList());
            assertThat(result.fields().values())
                    .filteredOn(f -> f.rule().equals("VERIFIED_UNCHANGED_IMPORTED_CPP_EXTENSION"))
                    .extracting(CdsExportFieldAssessmentDto::destination)
                    .containsExactlyInAnyOrder("Relationship", "Relationship", "Relationship",
                            "StartDate", "StartDate", "StartDate");
            new CdsExportNativeFieldAssessmentValidator().requireRepresentable(rows(), result.fields(), () -> {});
            verify(control, atLeast(2)).authorizeNote(category, access);
        }

        @Test
        void shouldHoldAnExtensionChangedAfterImport_evenIfTheReceiptStillClaimsTheOldValue() {
            replaceExtension("value", "Changed");
            hold();
        }

        @Test
        void shouldHoldAnUnverifiedChild_evenWhenTheCurrentRowLooksUnchanged() {
            String child = RUN + ":" + childKey(1);
            verified.put(child, List.of(new CheckedReference(claims.get(child).getFirst(), null,
                    Reason.RECEIPT_METADATA_UNAVAILABLE)));
            hold();
        }

        @Test
        void shouldHoldAChangedReceipt_evenWhenTheRenderedElementLooksUnchanged() {
            String child = RUN + ":" + childKey(1);
            verified.put(child, List.of(new CheckedReference(
                    claims.get(child).getFirst(), "e".repeat(64), Reason.CHANGED_ROW)));
            hold();
        }

        @Test
        void shouldHoldAnExtension_whenItDisagreesWithTheVerifiedSourceElement() {
            source.removeIf(field -> field.sourcePath().endsWith("/Relationship[1]"));
            sourceField("Relationship[1]", "Different");
            hold();
        }

        @Test
        void shouldIgnoreHelperUnits_fromOtherCategories() throws Exception {
            unit("e".repeat(64), "Other_EXTENSION", "1", prepared, references);
            assertThat(reconcile().representable()).isTrue();
        }

        @Test
        void shouldHoldADeletedChild_insteadOfReplayingItsOldElement() {
            extensions.removeLast();
            hold();
        }

        @Test
        void shouldHoldAnExtension_whenItBelongsToAnotherNote() {
            replaceExtension("note_id", "92");
            hold();
        }

        @Test
        void shouldHoldAnExtension_whenItBelongsToAnotherPatient() {
            replace("cds_import_unit", CdsImportKeys.hash(RUN, childKey(1)), "patient_key", "b".repeat(64));
            hold();
        }

        @Test
        void shouldHoldAChild_withAnUnrelatedSourcePatient() {
            replace("cds_import_patient", CdsImportKeys.hash(RUN, HASH), "target_demographic_no", "28");
            hold();
        }

        @Test
        void shouldHoldAProjection_whenOrphanedOrAmbiguous() throws Exception {
            child(3, "Relationship", "Synthetic", null);
            hold();
            tables.get("cds_import_dependency").clear();
            hold();
        }

        @Test
        void shouldRefuseAChild_withADamagedPreparationSeal() {
            replace("cds_import_preparation", CdsImportKeys.hash(RUN, childKey(2)), "digest", HASH);
            assertThatThrownBy(this::reconcile).hasMessage("CDS_EXPORT_RETAINED_PREPARATION_INVALID");
        }

        private void hold() {
            assertThatThrownBy(this::reconcile).hasMessage("CDS_EXPORT_UNMAPPED_DATA");
        }

        private CdsExportHistoryFieldReconciler.Result reconcile() throws Exception {
            var index = new CdsExportRetainedIndexDto(HASH, 0, 0, tables, claims.keySet(), claims, Map.of());
            var unchanged = new HashSet<>(verified.keySet());
            var review = new HashSet<String>();
            verified.forEach((key, rows) -> {
                if (rows.stream().anyMatch(ref -> ref.reason() != Reason.UNCHANGED_ROW)) {
                    unchanged.remove(key);
                    review.add(key);
                }
            });
            var checked = new CdsExportRetainedReceiptVerificationDto(HASH, verified, unchanged, review);
            var chain = new CdsExportNoteRevisionPlanner.Chain(UUID_A, List.of(91L), 91);
            var inventory = new CdsExportNoteRevisionPlanner.Result(27, HASH, List.of(chain), Map.of(), 1);
            var context = mock(CdsExportHistoryCurrentContext.class);
            when(context.patient()).thenReturn(27);
            when(context.manifest()).thenReturn(HASH);
            when(context.scope(91)).thenReturn(access);
            when(context.note(91)).thenReturn(new CdsExportHistoryFieldReconciler.Current(
                    current, extensions, links, patientIssues, definitions));
            when(context.original(anyString(), anyString())).thenAnswer(call -> {
                var state = baseline.get(call.getArgument(0) + "/" + call.getArgument(1));
                var captured = rows().stream().filter(r -> r.table().equals(state.table())
                        && (r.table().equals("casemgmt_issue_notes")
                                || r.table().equals("casemgmt_note")
                                || state.id().equals(r.fields().get("id")))).findFirst().orElseThrow();
                return new CdsExportHistoryFieldReconciler.Row(captured, new CdsExportNativeRowReceiptDto(
                        state.table(), state.id(), captured.recordKey(), state.digest(), state));
            });
            var values = mock(CdsExportRetainedSectionWriter.Values.class);
            when(values.text(any())).thenAnswer(call -> new java.io.StringReader(
                    call.<CdsExportRetainedFieldDto>getArgument(0).originalInline()));
            var options = new CdsExportRetainedImportOptionsReader.Options(
                    RUN, HASH, HASH, HASH, "omd-5.2", false, 0);
            try (var pages = mockConstruction(CdsExportRetainedOccurrenceFields.class,
                            (reader, unused) -> when(reader.fieldsFor(
                                    eq(27), eq(category), eq(address), same(index), same(checked),
                                    same(source), any())).thenReturn(source));
                    var imports = mockConstruction(CdsExportRetainedImportOptionsReader.class,
                            (reader, unused) -> when(reader.fromCaptured(index, RUN)).thenReturn(options))) {
                return new CdsExportHistoryFieldReconciler().reconcile(27, category, address,
                        index, checked, inventory, access, context, source, values, control);
            }
        }

        private void put(String table, String key, Map<String, String> fields) {
            tables.computeIfAbsent(table, ignored -> new HashMap<>()).put(key,
                    new CdsExportCapturedTextRowDto(table, key, fields));
        }

        private void replace(String table, String key, String column, String value) {
            var fields = new HashMap<>(tables.get(table).get(key).fields());
            fields.put(column, value);
            put(table, key, fields);
        }

        private void replaceExtension(String column, String value) {
            int at = index("Relationship");
            var fields = new HashMap<>(extensions.get(at).value().fields());
            fields.put(column, value);
            extensions.set(at, row(Plan.CASE_NOTE_EXT, fields.get("id"), fields));
        }

        private String childKey(int ordinal) {
            return CdsImportKeys.hash(lineage, ROOT + "/CARLOSNativeExtension[" + ordinal + "]",
                    "_EXTENSION", Integer.toString(ordinal));
        }

        private void child(int ordinal, String key, String value, String date) throws Exception {
            String child = childKey(ordinal), edge = CdsImportKeys.hash(RUN, child, parent);
            put("cds_import_dependency", edge, Map.of("id", edge, "run_id", RUN,
                    "unit_key", child, "depends_on_unit_key", parent));
            String id = Integer.toString(200 + ordinal);
            var fields = blanks(Plan.CASE_NOTE_EXT);
            fields.put("id", id);
            fields.put("note_id", "91");
            fields.put("key_val", key);
            fields.put("value", value);
            fields.put("date_value", date);
            var extra = row(Plan.CASE_NOTE_EXT, id, fields);
            extensions.add(extra);
            var dto = new CdsHistoryExtensionNativeDto("FamilyHistory", 1, HASH, key, value,
                    date == null ? null : java.time.LocalDate.parse(date), true, List.of());
            unit(child, "FamilyHistory_EXTENSION", Integer.toString(ordinal), dto,
                    List.of(new CdsExportRetainedIndexDto.Reference(
                            "casemgmt_note_ext", id, extra.witness().digest())));
        }

        private void unit(String key, String category, String ordinal, Object dto,
                List<CdsExportRetainedIndexDto.Reference> refs) throws Exception {
            String id = CdsImportKeys.hash(RUN, key), type = dto.getClass().getName();
            String payload = new ObjectMapper().registerModule(new JavaTimeModule())
                    .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).writeValueAsString(dto);
            put("cds_import_unit", id, Map.of("run_id", RUN, "unit_key", key, "category", category,
                    "ordinal", ordinal, "patient_key", HASH, "lineage_key", lineage,
                    "source_digest", HASH, "state", "COMMITTED"));
            put("cds_import_preparation", id, Map.of("run_id", RUN, "unit_key", key,
                    "payload_type", type, "payload", payload, "source_digest", HASH,
                    "options_digest", HASH, "ruleset_digest", HASH, "digest",
                    CdsPreparationSeal.digest(type, HASH, HASH, HASH, payload)));
            claims.put(RUN + ":" + key, refs);
            verified.put(RUN + ":" + key, refs.stream().map(ref ->
                    new CheckedReference(ref, ref.digest(), Reason.UNCHANGED_ROW)).toList());
        }

        private void sourceField(String path, String value) {
            var type = CdsWireSchema.schemaModel().element("cds", "OmdCds")
                    .child("cds", "PatientRecord").child("cds", category.wireName());
            String namespace = "cds";
            for (String step : path.split("/")) {
                String name = step.substring(0, step.indexOf('['));
                namespace = type.childNames().stream().filter(c -> c.local().equals(name))
                        .findFirst().orElseThrow().namespace();
                type = type.child(namespace, name);
            }
            source.add(new CdsExportRetainedFieldDto(CdsImportKeys.hash(path), RUN, HASH, HASH,
                    category, ROOT + "/" + path, 1, namespace,
                    "{" + type.getTypeNamespace() + "}" + type.getTypeName(), null, value, value, null));
        }
    }

    private CdsExportHistoryFieldReconciler.Result choose() throws Exception {
        return new CdsExportHistoryFieldReconciler()
                .choose(
                        27,
                        category,
                        prepared,
                        original.witness().state(),
                        new CdsExportHistoryFieldReconciler.Current(
                                current, extensions, links, patientIssues, definitions),
                        references,
                        baseline,
                        source,
                        List.of(),
                        Set.of(HASH),
                        HASH,
                        RUN + ":" + HASH,
                        () -> {});
    }

    private List<CdsExportCapturedTextRowDto> rows() {
        var rows = new ArrayList<CdsExportCapturedTextRowDto>();
        rows.add(current.value());
        extensions.forEach(row -> rows.add(row.value()));
        links.forEach(rows::add);
        patientIssues.values().forEach(row -> rows.add(row.value()));
        definitions.values().forEach(row -> rows.add(row.value()));
        return rows;
    }

    private int index(String key) {
        for (int i = 0; i < extensions.size(); i++)
            if (key.equals(extensions.get(i).value().fields().get("key_val"))) return i;
        throw new AssertionError("Missing owned extension");
    }

    private void editNote(String key, String value) {
        var fields = new LinkedHashMap<>(current.value().fields());
        fields.put(key, value);
        current = row(Plan.CASE_NOTES, fields.get("note_id"), fields);
    }

    private void keep(CdsExportHistoryFieldReconciler.Row row) {
        var state = row.witness().state();
        baseline.put(state.table() + "/" + state.id(), state);
        references.add(
                new CdsExportRetainedIndexDto.Reference(state.table(), state.id(), state.digest()));
    }

    private Map<String, String> blanks(Plan plan) {
        var fields = new LinkedHashMap<String, String>();
        for (String name : plan.columns()) fields.put(name, null);
        return fields;
    }

    private CdsExportHistoryFieldReconciler.Row row(
            Plan plan, String id, Map<String, String> fields) {
        var columns = new ArrayList<CdsNativeRowDigest.Column>();
        var cells = new ArrayList<CdsNativeRowState.Cell>();
        for (var field : fields.entrySet()) {
            columns.add(new CdsNativeRowDigest.Column(field.getKey(), "VARCHAR", 255, 0));
            var value = field.getValue();
            byte[] bytes = value == null ? null : value.getBytes(StandardCharsets.UTF_8);
            cells.add(
                    new CdsNativeRowState.Cell(
                            value == null,
                            value == null ? 0 : bytes.length,
                            value == null
                                    ? null
                                    : HexFormat.of()
                                            .formatHex(CdsImportKeys.digest().digest(bytes))));
        }
        var state = new CdsNativeRowState(plan.table(), id, columns, cells);
        String recordKey =
                plan == Plan.CASE_NOTE_ISSUE_LINK
                        ? CdsExportPatientTableSourceReader.key(
                                        Long.parseLong(fields.get("note_id")))
                                + CdsExportPatientTableSourceReader.key(
                                        Long.parseLong(fields.get("id")))
                        : CdsExportPatientTableSourceReader.key(Long.parseLong(id));
        return new CdsExportHistoryFieldReconciler.Row(
                new CdsExportCapturedTextRowDto(plan.table(), recordKey, fields),
                new CdsExportNativeRowReceiptDto(
                        plan.table(), id, recordKey, state.digest(), state));
    }
}

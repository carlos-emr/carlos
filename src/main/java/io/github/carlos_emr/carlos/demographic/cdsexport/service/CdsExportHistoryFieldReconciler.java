/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import io.github.carlos_emr.carlos.demographic.cds.contract.*;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsHistoryNativeDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.*;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportFieldAssessmentDto.Outcome;
import io.github.carlos_emr.carlos.demographic.cdsexport.engine.CdsExportRunControl;
import io.github.carlos_emr.carlos.utility.CdsImportKeys;
import java.io.IOException;
import java.util.*;

/** Fieldwise current history selection; an unrelated edit never grants permission to replay an entire old occurrence. */
public final class CdsExportHistoryFieldReconciler {
    /** Expected mapping refusal, distinguishable from unreadable or unauthenticated source bytes. */
    public static final class MappingReview extends IOException {
        private MappingReview(String code) {
            super(code);
        }
    }

    public record Row(CdsExportCapturedTextRowDto value, CdsExportNativeRowReceiptDto witness) {
        public Row {
            Objects.requireNonNull(value);
            Objects.requireNonNull(witness);
        }

        @Override
        public String toString() {
            return "CdsExportHistoryFieldReconciler.Row[protected]";
        }
    }

    /**
     * Caller supplies every extension, issue link and note link of the current note, from
     * the same completely scanned source generation. {@code links} are the note's patient-issue
     * relations ({@code casemgmt_issue_notes}); {@code noteLinks} are the records the note is
     * attached to ({@code casemgmt_note_link}), each with its full-row witness.
     */
    record Current(
            Row note,
            List<Row> extensions,
            List<CdsExportCapturedTextRowDto> links,
            Map<String, Row> patientIssues,
            Map<String, Row> definitions,
            List<Row> noteLinks) {
        Current {
            Objects.requireNonNull(note);
            extensions = List.copyOf(extensions);
            links = List.copyOf(links);
            patientIssues = Map.copyOf(patientIssues);
            definitions = Map.copyOf(definitions);
            noteLinks = List.copyOf(noteLinks);
        }

        /** A note attached to no other record. */
        Current(
                Row note,
                List<Row> extensions,
                List<CdsExportCapturedTextRowDto> links,
                Map<String, Row> patientIssues,
                Map<String, Row> definitions) {
            this(note, extensions, links, patientIssues, definitions, List.of());
        }

        @Override
        public String toString() {
            return "CdsExportHistoryFieldReconciler.Current[protected]";
        }
    }

    public record Result(
            String sourceManifestSha256,
            String unitAddress,
            CdsCategory category,
            Map<CdsExportNativeFieldKeyDto, CdsExportFieldAssessmentDto> fields,
            List<CdsExportRetainedSectionWriter.Change> changes,
            Set<String> sourceFields) {
        public Result {
            fields = Map.copyOf(fields);
            changes = List.copyOf(changes);
            sourceFields = Set.copyOf(sourceFields);
        }

        public boolean representable() {
            return fields.values().stream()
                    .noneMatch(value -> value.outcome() == Outcome.REQUIRES_REVIEW);
        }

        @Override
        public String toString() {
            return "CdsExportHistoryFieldReconciler.Result[protected]";
        }
    }

    /** Binds original preparation, source fields, baseline and exact current revision before proposing any XML changes. */
    public Result reconcile(
            int patient,
            CdsCategory category,
            String address,
            CdsExportRetainedIndexDto index,
            CdsExportRetainedReceiptVerificationDto checked,
            CdsExportNoteRevisionPlanner.Result inventory,
            CdsExportNoteAccessDto access,
            CdsExportHistoryCurrentContext context,
            List<CdsExportRetainedFieldDto> retained,
            CdsExportRetainedSectionWriter.Values values,
            CdsExportRunControl control)
            throws IOException {
        return reconcile(
                patient, category, address, index, checked, inventory, access, context, retained,
                values, control, null, null);
    }

    Result reconcile(
            int patient,
            CdsCategory category,
            String address,
            CdsExportRetainedIndexDto index,
            CdsExportRetainedReceiptVerificationDto checked,
            CdsExportNoteRevisionPlanner.Result inventory,
            CdsExportNoteAccessDto access,
            CdsExportHistoryCurrentContext context,
            List<CdsExportRetainedFieldDto> retained,
            CdsExportRetainedSectionWriter.Values values,
            CdsExportRunControl control,
            CdsExportNativeHistoryMapper.Result nativeHistory,
            CdsExportHistoryExtensions extensions)
            throws IOException {
        Objects.requireNonNull(control);
        control.checkpoint();
        Objects.requireNonNull(values);
        values.requireActive();
        if (address == null
                || !address.matches("[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}:[0-9a-f]{64}")
                || index == null
                || checked == null
                || inventory == null
                || access == null
                || context == null
                || category == null
                || !CdsExportNoteSourceReader.CATEGORIES.contains(category)
                || patient != access.patient()
                || patient != inventory.patient()
                || !index.sourceManifestSha256().equals(checked.sourceManifestSha256())
                || !index.sourceManifestSha256().equals(inventory.sourceManifestSha256())
                || !index.appliedUnits().equals(checked.units().keySet())
                || !inventory.qualifiedLineages()
                || context.patient() != patient
                || !context.manifest().equals(index.sourceManifestSha256())
                || !access.equals(context.scope(access.noteId()))) scope();
        Current current = context.note(access.noteId());
        control.authorizeNote(category, access);
        var prepared =
                new CdsExportRetainedPreparationReader().history(index, address, category).value();
        var references = index.references().get(address);
        var compared = checked.units().get(address);
        if (references == null
                || compared == null
                || !references.equals(
                        compared.stream()
                                .map(
                                        CdsExportRetainedReceiptVerificationDto.CheckedReference
                                                ::expected)
                                .toList())) scope();
        var noteRefs =
                references.stream().filter(ref -> ref.table().equals("casemgmt_note")).toList();
        if (noteRefs.size() != 1) scope();
        String importedId = noteRefs.getFirst().id(),
                currentId = current.note().value().fields().get("note_id");
        if (!Long.toString(access.noteId()).equals(currentId)) scope();
        long importedNoteId = parseId(importedId);
        var chains =
                inventory.chains().stream()
                        .filter(
                                chain ->
                                        chain.revisions().contains(importedNoteId)
                                                && chain.currentNoteId() == access.noteId())
                        .toList();
        if (chains.size() != 1) review("CDS_EXPORT_HISTORY_CURRENT_REVISION_REQUIRES_REVIEW");
        var unit =
                index.tables()
                        .getOrDefault("cds_import_unit", Map.of())
                        .get(CdsImportKeys.hash(address.substring(0, 36), address.substring(37)));
        if (unit == null) scope();
        var baseline = new HashMap<String, CdsNativeRowState>();
        if (unit.fields().get("native_baseline") != null) {
            try {
                for (var row :
                        CdsNativeBaselineCodec.decode(
                                        unit.fields().get("native_baseline"),
                                        unit.fields().get("target_references"),
                                        unit.fields().get("target_digest"))
                                .rows())
                    if (baseline.putIfAbsent(key(row.table(), row.id()), row) != null) scope();
            } catch (IllegalArgumentException invalid) {
                scope();
            }
        }
        for (var ref : compared) {
            if (!Set.of(
                            "casemgmt_note",
                            "casemgmt_note_ext",
                            "casemgmt_issue",
                            "casemgmt_issue_notes")
                    .contains(ref.expected().table())) scope();
            Row actual = context.original(ref.expected().table(), ref.expected().id());
            if (!baseline.containsKey(key(ref.expected().table(), ref.expected().id()))
                    && actual != null
                    && ref.reason() == CdsExportRetainedReceiptVerificationDto.Reason.UNCHANGED_ROW
                    && ref.expected().digest().equals(actual.witness().digest()))
                baseline.put(
                        key(ref.expected().table(), ref.expected().id()), actual.witness().state());
        }
        var oldNote = baseline.get(key("casemgmt_note", importedId));
        // No baseline: the unit kept none (an import made before units kept field baselines)
        // and the imported row has changed in place since (the CPP box's reordering writes its
        // position). The occurrence service then exports the item as CARLOS holds it now
        // (UNPROVEN_BASELINE). A baseline other than the row the receipt names is a damaged ledger.
        if (oldNote == null) review("CDS_EXPORT_HISTORY_NATIVE_BASELINE_REQUIRED");
        if (!oldNote.digest().equals(noteRefs.getFirst().digest()))
            review("CDS_EXPORT_HISTORY_NATIVE_BASELINE_MISMATCH");
        var originalRow = context.original("casemgmt_note", importedId);
        if (originalRow == null) scope();
        String originalUuid = originalRow.value().fields().get("uuid"),
                currentUuid = current.note().value().fields().get("uuid");
        try {
            if (!UUID.fromString(originalUuid).toString().equals(chains.getFirst().canonicalUuid())
                    || !UUID.fromString(currentUuid)
                            .toString()
                            .equals(chains.getFirst().canonicalUuid())
                    || !CdsExportCaseManagementProjectionEvidence.matches(
                            oldNote, "uuid", originalUuid))
                review("CDS_EXPORT_HISTORY_REVISION_IDENTITY_REQUIRES_REVIEW");
        } catch (IllegalArgumentException | NullPointerException malformed) {
            scope();
        }

        var originalAccess = context.scope(importedNoteId);
        if (originalAccess == null) scope();
        var source =
                new CdsExportHistoryRetainedSource()
                        .read(
                                patient,
                                category,
                                address,
                                index,
                                checked,
                                retained,
                                originalAccess,
                                values,
                                control);
        var fields =
                new CdsExportRetainedOccurrenceFields()
                        .fieldsFor(
                                patient,
                                category,
                                address,
                                index,
                                checked,
                                retained,
                                control::checkpoint);
        if (extensions == null)
            extensions = new CdsExportHistoryExtensions(index, control::checkpoint);
        var result =
                nativeHistory == null
                        ? choose(
                                patient,
                                category,
                                prepared,
                                oldNote,
                                current,
                                references,
                                baseline,
                                fields,
                                source.changes(),
                                source.sourceFields(),
                                index.sourceManifestSha256(),
                                address,
                                control::checkpoint,
                                false,
                                extensions.verified(patient, category, address, checked, current,
                                        fields, source, values, control::checkpoint))
                        : reconcileNative(
                                patient,
                                category,
                                address,
                                index.sourceManifestSha256(),
                                prepared,
                                oldNote,
                                current,
                                references,
                                baseline,
                                fields,
                                source,
                                nativeHistory,
                                values,
                                control::checkpoint);
        if (result.representable())
            new CdsExportRetainedSectionWriter()
                    .prepareChanges(fields, values, result.changes(), control::checkpoint);
        values.requireActive();
        control.authorizeNote(category, access);
        control.checkpoint();
        return result;
    }

    /**
     * Rules the native revision context accounts for on an imported item that was edited in
     * CARLOS. Its {@code CARLOS.NativeHistory.v1} context carries every revision's note, extension,
     * issue and link rows exactly, and the native reconciler writes the current standard values
     * over the retained source:
     *
     * <ul>
     *   <li>archive state, audit columns, authors and signatures, the editing provider's program
     *       team (operational on every native note), and a PersonalHistory edit (which has no
     *       standard narrative element);
     *   <li>a CPP extension added or changed in the CPP editor (Start Date, Age at Onset, ...),
     *       written as its standard element or, when it does not fit, in Notes (B5);
     *   <li>a changed observation date of an encounter note, written as EventDateTime (B5);
     *   <li>an issue assigned to or removed from the item (B5): see {@link #checkIssues}.
     * </ul>
     *
     * <p>Beside these, a changed observation date
     * ({@code CHANGED_OBSERVATION_AND_PRECISION_REQUIRE_RECONCILIATION}) is accounted for in every
     * section: on a CPP item the REST note API sets it on each save (the CPP editor leaves it), a
     * CPP item's observation date has no element (it travels in the revision context), and the
     * native reconciler removes the source date element the import had projected into it.
     */
    static final Set<String> NATIVE_CONTEXT_RULES =
            Set.of(
                    "ARCHIVED_CLINICAL_CONTEXT_REQUIRES_REVIEW",
                    "CLINICAL_OR_AUDIT_CARRIER_REQUIRED",
                    "CHANGED_AUTHOR_OR_SIGNATURE_REQUIRES_RECONCILIATION",
                    "STRUCTURED_PERSONAL_HISTORY_EDIT_REQUIRES_REVIEW",
                    "CURRENT_NARRATIVE_NOT_REPRESENTABLE",
                    "CLINICAL_TEAM_RECONCILIATION_REQUIRED",
                    "NEW_OR_CHANGED_CLINICAL_EXTENSION_REQUIRES_RECONCILIATION",
                    "CHANGED_ISSUE_ASSOCIATION_IN_NATIVE_CONTEXT");

    /**
     * An imported item with CARLOS revisions: the strict guard first proves the item is still the
     * imported one (same preparation, baseline, category tag and import date metadata), tolerating
     * only {@link #NATIVE_CONTEXT_RULES}; the native reconciler then writes the current revision
     * over the retained source.
     */
    Result reconcileNative(
            int patient,
            CdsCategory category,
            String address,
            String manifest,
            CdsHistoryNativeDto prepared,
            CdsNativeRowState original,
            Current current,
            List<CdsExportRetainedIndexDto.Reference> references,
            Map<String, CdsNativeRowState> baseline,
            List<CdsExportRetainedFieldDto> fields,
            CdsExportHistoryRetainedSource.Result source,
            CdsExportNativeHistoryMapper.Result nativeHistory,
            CdsExportRetainedSectionWriter.Values values,
            Runnable checkpoint)
            throws IOException {
        // Native revision context qualifies audit, narrative, extension, issue and observation
        // date changes.
        var guard =
                choose(
                        patient,
                        category,
                        prepared,
                        original,
                        current,
                        references,
                        baseline,
                        fields,
                        source.changes(),
                        source.sourceFields(),
                        manifest,
                        address,
                        checkpoint,
                        true,
                        Map.of());
        if (guard.fields().values().stream()
                .anyMatch(
                        f ->
                                f.outcome() == Outcome.REQUIRES_REVIEW
                                        && !NATIVE_CONTEXT_RULES.contains(f.rule())
                                        // It held an imported CPP item
                                        // (CDS_EXPORT_HISTORY_NATIVE_SOURCE_RECONCILIATION_REQUIRED).
                                        && !f.rule()
                                                .equals(
                                                        "CHANGED_OBSERVATION_AND_PRECISION_REQUIRE_RECONCILIATION")))
            review("CDS_EXPORT_HISTORY_NATIVE_SOURCE_RECONCILIATION_REQUIRED");
        return new CdsExportHistoryNativeReconciler()
                .reconcile(
                        patient,
                        category,
                        address,
                        manifest,
                        prepared,
                        original,
                        current,
                        fields,
                        source,
                        nativeHistory,
                        values,
                        checkpoint);
    }

    /** The rule that carries a re-filed imported item's original section elements. */
    static final String REFILED_SOURCE_RULE = "REFILED_IMPORTED_ITEM_SOURCE_SECTION_CARRIED";

    /**
     * The rule that carries the imported elements of an item whose import unit has no field
     * baseline for a row CARLOS has since changed in place: the item is exported as CARLOS holds
     * it now and its import's elements travel beside it, as a re-filed item's do.
     */
    static final String UNPROVEN_SOURCE_RULE = "UNPROVEN_IMPORTED_ITEM_SOURCE_CARRIED";

    /**
     * The reviews {@link #reconcile} raises when a row of an imported item changed in place and
     * its import unit kept no baseline to compare it with. Units have kept baselines
     * ({@code cds_import_unit.native_baseline}) since that column was added; an import made
     * before it (2026.08.0-beta5 to beta7 shipped the importer without it) has none, and the
     * column is never backfilled from current rows. The CPP box's reordering writes the imported
     * note row's position, and the chart's issue list writes its category tag's flags. Such an
     * item held the patient; the occurrence service now exports it as CARLOS holds it
     * ({@link #UNPROVEN_SOURCE_RULE}). A baseline that disagrees with the receipt is a damaged
     * ledger and still holds ({@code ..._NATIVE_BASELINE_MISMATCH},
     * {@code ..._ISSUE_EDIT_REQUIRES_RECONCILIATION}).
     */
    static final Set<String> UNPROVEN_BASELINE =
            Set.of(
                    "CDS_EXPORT_HISTORY_NATIVE_BASELINE_REQUIRED",
                    "CDS_EXPORT_HISTORY_ISSUE_BASELINE_REQUIRED");

    /**
     * The retained elements of an imported item that a clinician re-filed into another CPP
     * section (B5), for its native context. Each element keeps its path under the import's own
     * section and its exact logical value, in source order; a date takes the verified import
     * shift the item would have been exported with ({@code dates}, from
     * {@link CdsExportHistoryRetainedSource}). Nothing is dropped or normalized; the receiving
     * system sees the item's current section and text in standard elements, and the original
     * record here.
     */
    static Map<String, Object> refiledSource(
            CdsCategory sourceCategory,
            List<CdsExportRetainedFieldDto> fields,
            Map<String, CdsExportDateDto> dates,
            CdsExportRetainedSectionWriter.Values values,
            Runnable checkpoint)
            throws IOException {
        return importedSource(REFILED_SOURCE_RULE, sourceCategory, fields, dates, values, checkpoint);
    }

    /**
     * {@link #refiledSource} under another rule: the retained elements of an imported item that
     * is exported from its native revisions ({@link #UNPROVEN_SOURCE_RULE}).
     */
    static Map<String, Object> importedSource(
            String rule,
            CdsCategory sourceCategory,
            List<CdsExportRetainedFieldDto> fields,
            Map<String, CdsExportDateDto> dates,
            CdsExportRetainedSectionWriter.Values values,
            Runnable checkpoint)
            throws IOException {
        Objects.requireNonNull(rule);
        Objects.requireNonNull(values);
        if (sourceCategory == null || fields == null || fields.isEmpty() || dates == null)
            scope();
        values.requireActive();
        String root = CdsExportRetainedOccurrencePath.root(fields.getFirst(), sourceCategory);
        var elements = new ArrayList<Map<String, String>>();
        for (var field : fields) {
            checkpoint.run();
            if (!field.sourcePath().equals(root) && !field.sourcePath().startsWith(root + "/"))
                scope();
            String path =
                    field.sourcePath().equals(root)
                            ? ""
                            : field.sourcePath().substring(root.length() + 1);
            String value = null;
            for (var date : dates.entrySet())
                if (path.startsWith(date.getKey() + "/")) value = date.getValue().lexical();
            if (value == null) value = text(values, field, checkpoint);
            var element = new LinkedHashMap<String, String>();
            element.put("path", path);
            element.put("value", value);
            elements.add(element);
        }
        var carried = new LinkedHashMap<String, Object>();
        carried.put("rule", rule);
        carried.put("section", sourceCategory.wireName());
        carried.put("elements", elements);
        return carried;
    }

    static String text(
            CdsExportRetainedSectionWriter.Values values,
            CdsExportRetainedFieldDto field,
            Runnable checkpoint)
            throws IOException {
        var result = new StringBuilder();
        char[] block = new char[4096];
        try (var input = values.text(field)) {
            for (int count; (count = input.read(block)) != -1; ) {
                checkpoint.run();
                result.append(block, 0, count);
            }
        } finally {
            Arrays.fill(block, '\0');
        }
        // One imported element, as long as the import stored it: no length is refused, and its
        // text came from an XML document, so the carrier can hold every character of it.
        return result.toString();
    }

    Result choose(
            int patient,
            CdsCategory category,
            CdsHistoryNativeDto prepared,
            CdsNativeRowState original,
            Current current,
            List<CdsExportRetainedIndexDto.Reference> references,
            Map<String, CdsNativeRowState> baseline,
            List<CdsExportRetainedFieldDto> sourceFields,
            List<CdsExportRetainedSectionWriter.Change> initialChanges,
            Set<String> completeSourceFields,
            String manifest,
            String address,
            Runnable checkpoint)
            throws IOException {
        return choose(
                patient,
                category,
                prepared,
                original,
                current,
                references,
                baseline,
                sourceFields,
                initialChanges,
                completeSourceFields,
                manifest,
                address,
                checkpoint,
                false,
                Map.of());
    }

    private Result choose(
            int patient,
            CdsCategory category,
            CdsHistoryNativeDto prepared,
            CdsNativeRowState original,
            Current current,
            List<CdsExportRetainedIndexDto.Reference> references,
            Map<String, CdsNativeRowState> baseline,
            List<CdsExportRetainedFieldDto> sourceFields,
            List<CdsExportRetainedSectionWriter.Change> initialChanges,
            Set<String> completeSourceFields,
            String manifest,
            String address,
            Runnable checkpoint,
            boolean nativeContext,
            Map<String, String> projections)
            throws IOException {
        checkpoint.run();
        var note = current.note().value();
        CdsExportCaseManagementProjectionEvidence.verify(note, current.note().witness());
        if (!Integer.toString(patient).equals(note.fields().get("demographic_no"))
                || !CdsExportCaseManagementProjectionEvidence.matches(
                        original, "demographic_no", Integer.toString(patient))
                || !CdsExportCaseManagementProjectionEvidence.matches(
                        original, "note", prepared.content())
                || !CdsExportCaseManagementProjectionEvidence.matches(
                        original,
                        "provider_no",
                        prepared.providerNo() == null ? "" : prepared.providerNo())) scope();
        var comparison = compare(original, current.note().witness().state());
        if (comparison.schemaChanged() || !comparison.unqualifiedColumns().isEmpty())
            review("CDS_EXPORT_HISTORY_FIELD_CODEC_REQUIRES_REVIEW");
        var decisions =
                new LinkedHashMap<CdsExportNativeFieldKeyDto, CdsExportFieldAssessmentDto>();
        var assessed = new CdsExportNativeFieldAssessments(note, decisions);
        for (String column :
                List.of(
                        "note_id",
                        "demographic_no",
                        "uuid",
                        "program_no",
                        "reporter_caisi_role",
                        "position",
                        "include_issue_innote",
                        "update_date"))
            assessed.operational(column, "NATIVE_IDENTITY_ACCESS_AND_LOCAL_PRESENTATION");
        String team = note.fields().get("reporter_program_team");
        if (team == null || team.isEmpty() || team.equals("0"))
            assessed.operational("reporter_program_team", "NO_RECORDED_CLINICAL_TEAM");
        else
            assessed.review(
                    "reporter_program_team",
                    "ParticipatingProviders",
                    "CLINICAL_TEAM_RECONCILIATION_REQUIRED");
        // Credentials are never a clinical wire value or a supplementary source field.
        assessed.operational("password", "SECRET_NEVER_EXPORTED");
        if (note.fields().get("locked") == null || "0".equals(note.fields().get("locked")))
            assessed.operational("locked", "LIVE_UNLOCKED_NOTE_ACCESS_REQUIRED");
        else assessed.review("locked", "", "LOCKED_NOTE_REQUIRES_AUTHORIZATION_REVIEW");
        if (note.fields().get("archived") == null || "0".equals(note.fields().get("archived")))
            assessed.operational("archived", "UNCHANGED_ACTIVE_LOCAL_PRESENTATION");
        else assessed.review("archived", "", "ARCHIVED_CLINICAL_CONTEXT_REQUIRES_REVIEW");
        for (String column :
                List.of(
                        "history",
                        "encounter_type",
                        "billing_code",
                        "appointmentNo",
                        "hourOfEncounterTime",
                        "minuteOfEncounterTime",
                        "hourOfEncTransportationTime",
                        "minuteOfEncTransportationTime")) {
            String value = note.fields().get(column);
            if (value != null && !value.isEmpty()) {
                if (!Set.of("history", "encounter_type", "billing_code").contains(column)
                        && value.equals("0"))
                    assessed.operational(column, "NO_RECORDED_ENCOUNTER_ASSOCIATION_OR_DURATION");
                else assessed.review(column, "", "CLINICAL_OR_AUDIT_CARRIER_REQUIRED");
            }
        }
        for (String column : List.of("provider_no", "signed", "signing_provider_no")) {
            if (comparison.changedColumns().contains(column))
                assessed.review(
                        column,
                        "ParticipatingProviders",
                        "CHANGED_AUTHOR_OR_SIGNATURE_REQUIRES_RECONCILIATION");
            else
                assessed.set(
                        column,
                        column.equals("signed") || column.equals("signing_provider_no")
                                ? Outcome.OPERATIONAL
                                : Outcome.MAPPED,
                        "ParticipatingProviders",
                        "ORIGINAL_RECORDED_AUTHORS_PRESERVED");
        }
        var changes = new ArrayList<>(initialChanges);
        String body = body(category);
        if (!comparison.changedColumns().contains("note"))
            assessed.set(
                    "note",
                    Outcome.MAPPED,
                    category.wireName(),
                    "VERIFIED_UNCHANGED_PREPARED_NARRATIVE_OR_STRUCTURED_SOURCE");
        else if (body == null)
            assessed.review(
                    "note", "ResidualInfo", "STRUCTURED_PERSONAL_HISTORY_EDIT_REQUIRES_REVIEW");
        else {
            String text = note.fields().get("note");
            int maximum = maximum(category);
            // Reached on its own only when the imported note row's text changed in place. No
            // CARLOS screen or API does that: the CPP editor (issueNoteSave, issueNoteSaveJson),
            // the REST note service (saveIssueNote) and the encounter editor save every edit as
            // a new revision with the same uuid (CaseManagementManagerImpl.saveNoteRevision), and
            // the in-place writes they make (position, issues, the first history copy) change no
            // text. A revised item takes the native path (requiresNativeContext), where this
            // rule is one the native reconciler accounts for: a narrative longer than its
            // element is left out of it whole and travels exactly in
            // CARLOS.History.Narrative.v1, which a receiving CARLOS restores. Only a row changed
            // directly in the database comes here, and it is held for review.
            if (text == null || !CdsExportNativeFieldAssessments.legal(text, maximum))
                assessed.review("note", body, "CURRENT_NARRATIVE_NOT_REPRESENTABLE");
            else {
                var prior = new HashSet<String>();
                String root =
                        sourceFields.isEmpty()
                                ? ""
                                : CdsExportRetainedOccurrencePath.root(
                                        sourceFields.getFirst(), category);
                for (var field : sourceFields)
                    if (field.sourcePath().equals(root + "/" + body + "[1]")) prior.add(field.id());
                changes.add(
                        new CdsExportRetainedSectionWriter.Change(
                                body + "[1]", prior, xml -> xml.text(text)));
                assessed.set("note", Outcome.MAPPED, body, "EXACT_CURRENT_NATIVE_NARRATIVE");
            }
        }
        if (prepared.observationMillis() == null
                && !CdsExportCaseManagementProjectionEvidence.matches(
                        original, "observation_date", null)) scope();
        boolean dateChanged = comparison.changedColumns().contains("observation_date");
        assessed.set(
                "observation_date",
                dateChanged
                        ? Outcome.REQUIRES_REVIEW
                        : prepared.observationField() == null ? Outcome.ABSENT : Outcome.MAPPED,
                prepared.observationField() == null ? "" : prepared.observationField(),
                dateChanged
                        ? "CHANGED_OBSERVATION_AND_PRECISION_REQUIRE_RECONCILIATION"
                        : "UNCHANGED_ORIGINAL_SOURCE_TEMPORAL_PRECISION_PRESERVED");
        checkExtensions(
                prepared,
                current,
                references,
                baseline,
                dateChanged,
                nativeContext && (category == CdsCategory.CLINICAL_NOTES || dateChanged),
                projections,
                decisions,
                checkpoint);
        checkIssues(
                patient,
                prepared,
                current,
                references,
                baseline,
                nativeContext,
                decisions,
                checkpoint);
        checkpoint.run();
        return new Result(manifest, address, category, decisions, changes, completeSourceFields);
    }

    /**
     * @param nativeDate in native context, an encounter note, or a CPP item whose observation
     *     date changed: the current date is written by the native rule (EventDateTime; no element
     *     for a CPP item, whose imported date element is removed), and the import's date metadata
     *     rows travel, exactly, in the revision context, so they need not survive unchanged
     */
    private static void checkExtensions(
            CdsHistoryNativeDto prepared,
            Current current,
            List<CdsExportRetainedIndexDto.Reference> references,
            Map<String, CdsNativeRowState> baseline,
            boolean dateChanged,
            boolean nativeDate,
            Map<String, String> projections,
            Map<CdsExportNativeFieldKeyDto, CdsExportFieldAssessmentDto> decisions,
            Runnable checkpoint)
            throws IOException {
        var expected = new HashMap<String, String>();
        if (prepared.observationDate() != null) {
            expected.put("cdsDatePrecision", prepared.observationDate().precision().name());
            if (prepared.observationDate().original() != null)
                expected.put("cdsDateOriginal", prepared.observationDate().original());
            if (prepared.observationField() != null)
                expected.put("cdsDateField", prepared.observationField());
        }
        var originals = new HashMap<String, CdsNativeRowState>();
        String originalNoteId =
                references.stream()
                        .filter(ref -> ref.table().equals("casemgmt_note"))
                        .findFirst()
                        .orElseThrow()
                        .id();
        for (var ref : references)
            if (ref.table().equals("casemgmt_note_ext")) {
                var old = baseline.get(key("casemgmt_note_ext", ref.id()));
                if (old == null
                        || !old.digest().equals(ref.digest())
                        || !CdsExportCaseManagementProjectionEvidence.matches(
                                old, "note_id", originalNoteId))
                    review("CDS_EXPORT_HISTORY_DATE_BASELINE_REQUIRED");
                String matched = null;
                for (String name : expected.keySet())
                    if (CdsExportCaseManagementProjectionEvidence.matches(old, "key_val", name)) {
                        if (matched != null) scope();
                        matched = name;
                    }
                if (matched == null
                        || originals.putIfAbsent(matched, old) != null
                        || !CdsExportCaseManagementProjectionEvidence.matches(
                                old, "value", expected.get(matched))
                        || !CdsExportCaseManagementProjectionEvidence.matches(
                                old, "date_value", null))
                    review("CDS_EXPORT_HISTORY_DATE_BASELINE_REQUIRED");
            }
        if (!originals.keySet().equals(expected.keySet()))
            review("CDS_EXPORT_HISTORY_DATE_BASELINE_REQUIRED");
        var seen = new HashSet<String>();
        var actualIds = new HashSet<String>();
        for (var extension : current.extensions()) {
            checkpoint.run();
            CdsExportCaseManagementProjectionEvidence.verify(
                    extension.value(), extension.witness());
            var row = extension.value();
            String id = row.fields().get("id"), name = row.fields().get("key_val");
            if (!actualIds.add(id)
                    || !Objects.equals(
                            row.fields().get("note_id"),
                            current.note().value().fields().get("note_id"))) scope();
            var fields = new CdsExportNativeFieldAssessments(row, decisions);
            fields.operational("id", "EXACT_NATIVE_EXTENSION_IDENTITY");
            fields.operational("note_id", "EXACT_CURRENT_REVISION_PARENT");
            String projection = projections.get(id);
            if (projection != null) {
                for (String column : List.of("key_val", "value", "date_value"))
                    fields.set(column, Outcome.MAPPED, projection,
                            "VERIFIED_UNCHANGED_IMPORTED_CPP_EXTENSION");
                continue;
            }
            boolean preserved =
                    expected.containsKey(name)
                            && seen.add(name)
                            && !dateChanged
                            && Objects.equals(expected.get(name), row.fields().get("value"))
                            && row.fields().get("date_value") == null;
            for (String column : List.of("key_val", "value", "date_value"))
                fields.set(
                        column,
                        preserved ? Outcome.OPERATIONAL : Outcome.REQUIRES_REVIEW,
                        "",
                        preserved
                                ? "VERIFIED_ORIGINAL_SOURCE_DATE_METADATA"
                                : "NEW_OR_CHANGED_CLINICAL_EXTENSION_REQUIRES_RECONCILIATION");
        }
        if (!seen.equals(expected.keySet()) && !nativeDate)
            review("CDS_EXPORT_HISTORY_DATE_EXTENSION_DELETION_REQUIRES_REVIEW");
    }

    /**
     * The imported item's section tags must be the unchanged imported ones. The CARLOS importer
     * links an item to no other issue: to its own section's tag, and to each other CPP section a
     * CARLOS sender filed it under ({@link CdsHistoryNativeDto#additionalIssueCodes}, from the
     * sender's {@code sections}), one patient issue and one link each, which its receipt names. In
     * native context (B5), an issue a clinician assigned to or removed from the item since the
     * import is accepted: the native revision context carries every revision's links, patient
     * issues and catalogue rows exactly, and the native reconciler writes the current diagnosis
     * codes. A removed or changed category tag is decided by the native mapper's category check;
     * that includes the imported tag row itself pointed at another issue definition in the
     * chart's issue list while the item carries its section's tag through another row (it was a
     * hold).
     *
     * <p>A changed flag of a tag row (acute, certain, major, resolved: the chart's issue list
     * edits them on any issue, CPP tags included) travels in the revision context too, so the
     * occurrence service gives such an item native context even when the item itself has no
     * CARLOS revision ({@link #issueContextChanged}).
     */
    private static void checkIssues(
            int patient,
            CdsHistoryNativeDto prepared,
            Current current,
            List<CdsExportRetainedIndexDto.Reference> references,
            Map<String, CdsNativeRowState> baseline,
            boolean nativeContext,
            Map<CdsExportNativeFieldKeyDto, CdsExportFieldAssessmentDto> decisions,
            Runnable checkpoint)
            throws IOException {
        var tags = new HashSet<String>(prepared.additionalIssueCodes());
        if (prepared.issueCode() != null) tags.add(prepared.issueCode());
        var expected =
                references.stream().filter(ref -> ref.table().equals("casemgmt_issue")).toList();
        var expectedLinks =
                references.stream()
                        .filter(ref -> ref.table().equals("casemgmt_issue_notes"))
                        .toList();
        var expectedIds = new HashSet<String>();
        for (var ref : expected) expectedIds.add(ref.id());
        if (expected.size() != tags.size()
                || expectedLinks.size() != tags.size()
                || expectedIds.size() != expected.size())
            review("CDS_EXPORT_HISTORY_ISSUE_ASSOCIATION_REQUIRES_REVIEW");
        var importedLinks =
                current.links().stream()
                        .filter(link -> expectedIds.contains(link.fields().get("id")))
                        .toList();
        if (importedLinks.size() != expected.size()
                || current.links().size() != expected.size()) {
            if (!nativeContext) review("CDS_EXPORT_HISTORY_ISSUE_ASSOCIATION_REQUIRES_REVIEW");
            for (var link : current.links())
                if (!importedLinks.contains(link)) {
                    var fields = new CdsExportNativeFieldAssessments(link, decisions);
                    for (String column : link.fields().keySet())
                        fields.review(
                                column,
                                "ResidualInfo",
                                "CHANGED_ISSUE_ASSOCIATION_IN_NATIVE_CONTEXT");
                }
        }
        String importedNote =
                references.stream()
                        .filter(ref -> ref.table().equals("casemgmt_note"))
                        .findFirst()
                        .orElseThrow()
                        .id();
        // Each section tag once: two links whose catalogue entries carry one code are a changed
        // association, as a code the import did not link is.
        var linkedTags = new HashSet<String>();
        for (var link : importedLinks) {
            checkpoint.run();
            if (!link.table().equals("casemgmt_issue_notes")
                    || !link.fields().keySet().equals(Set.of("id", "note_id"))
                    || !link.exactNumbers().isEmpty()
                    || !Objects.equals(
                            link.fields().get("note_id"),
                            current.note().value().fields().get("note_id"))) scope();
            var issueRef =
                    expected.stream()
                            .filter(ref -> ref.id().equals(link.fields().get("id")))
                            .findFirst()
                            .orElseThrow();
            var linkRef =
                    expectedLinks.stream()
                            .filter(
                                    ref ->
                                            ref.id()
                                                    .equals(
                                                            importedNote
                                                                    + "_"
                                                                    + link.fields().get("id")))
                            .findFirst()
                            .orElse(null);
            var oldLink =
                    linkRef == null ? null : baseline.get(key("casemgmt_issue_notes", linkRef.id()));
            if (linkRef == null
                    || oldLink == null
                    || !oldLink.digest().equals(linkRef.digest())
                    || !Set.copyOf(
                                    oldLink.columns().stream()
                                            .map(CdsNativeRowDigest.Column::name)
                                            .toList())
                            .equals(Set.of("id", "note_id"))
                    || !CdsExportCaseManagementProjectionEvidence.matches(
                            oldLink, "id", link.fields().get("id"))
                    || !CdsExportCaseManagementProjectionEvidence.matches(
                            oldLink, "note_id", importedNote))
                review("CDS_EXPORT_HISTORY_ISSUE_LINK_BASELINE_REQUIRED");
            var issue = current.patientIssues().get(link.fields().get("id"));
            if (issue == null) scope();
            CdsExportCaseManagementProjectionEvidence.verify(issue.value(), issue.witness());
            var row = issue.value();
            if (!Integer.toString(patient).equals(row.fields().get("demographic_no"))) scope();
            var definition = current.definitions().get(row.fields().get("issue_id"));
            if (definition == null) scope();
            CdsExportCaseManagementProjectionEvidence.verify(
                    definition.value(), definition.witness());
            var old = baseline.get(key("casemgmt_issue", row.fields().get("id")));
            // As for the note row: a category-tag row changed in place (the chart's issue list
            // edits its flags) with no baseline in an import made before units kept them.
            if (old == null) review("CDS_EXPORT_HISTORY_ISSUE_BASELINE_REQUIRED");
            var difference = compare(old, issue.witness().state());
            String code = definition.value().fields().get("code");
            boolean redefined = !tags.contains(code) || !linkedTags.add(code);
            if (!old.digest().equals(issueRef.digest())
                    || difference.schemaChanged()
                    || !difference.unqualifiedColumns().isEmpty()
                    // In native context a changed flag or definition of the patient issue
                    // travels exactly in the revision context.
                    || !nativeContext
                            && (redefined
                                    || difference.changedColumns().stream()
                                            .anyMatch(column -> !column.equals("update_date"))))
                review("CDS_EXPORT_HISTORY_ISSUE_EDIT_REQUIRES_RECONCILIATION");
            for (var evidence : List.of(row, definition.value(), link)) {
                var fields = new CdsExportNativeFieldAssessments(evidence, decisions);
                for (String column : evidence.fields().keySet())
                    if (redefined)
                        fields.review(
                                column,
                                "ResidualInfo",
                                "CHANGED_ISSUE_ASSOCIATION_IN_NATIVE_CONTEXT");
                    else
                        fields.operational(
                                column, "EXACT_UNCHANGED_PREPARED_HISTORY_CATEGORY_ASSOCIATION");
            }
        }
    }

    /**
     * Whether a patient issue row of an imported item changed since the import in a column other
     * than its update time (the entity stamps that on every save). The chart's issue list edits
     * the flags and the definition of any patient issue, CPP section tags included, without a
     * new revision of the items the issue files; only the native revision context carries the
     * row, so such an item is given it. A change the receipt check could not compare column by
     * column counts as one, and the reconciler then decides it against the baseline as before.
     */
    static boolean issueContextChanged(
            List<CdsExportRetainedReceiptVerificationDto.CheckedReference> references) {
        if (references == null) return false;
        for (var reference : references)
            if (reference.expected().table().equals("casemgmt_issue")
                    && reference.reason()
                            == CdsExportRetainedReceiptVerificationDto.Reason.CHANGED_ROW
                    && (reference.fields() == null
                            || reference.fields().schemaChanged()
                            || !reference.fields().unqualifiedColumns().isEmpty()
                            || reference.fields().changedColumns().stream()
                                    .anyMatch(column -> !column.equals("update_date"))))
                return true;
        return false;
    }

    private static CdsNativeRowComparison compare(CdsNativeRowState old, CdsNativeRowState actual) {
        return CdsNativeRowComparison.compare(
                old,
                old.id().equals(actual.id())
                        ? actual
                        : new CdsNativeRowState(
                                actual.table(), old.id(), actual.columns(), actual.cells()));
    }

    private static String body(CdsCategory category) {
        return switch (category) {
            case PERSONAL_HISTORY -> null;
            case FAMILY_HISTORY -> "ProblemDiagnosisProcedureDescription";
            case PAST_HEALTH -> "PastHealthProblemDescriptionOrProcedures";
            case PROBLEM_LIST -> "ProblemDiagnosisDescription";
            case RISK_FACTORS -> "RiskFactor";
            case ALERTS_AND_SPECIAL_NEEDS -> "AlertDescription";
            case CLINICAL_NOTES -> "MyClinicalNotesContent";
            default -> throw new IllegalArgumentException("CDS_EXPORT_HISTORY_CATEGORY_INVALID");
        };
    }

    private static int maximum(CdsCategory category) {
        return switch (category) {
            case RISK_FACTORS -> 120;
            case FAMILY_HISTORY, PAST_HEALTH, PROBLEM_LIST -> 250;
            // AlertDescription is a text1K: a current narrative is CARLOS text, so it keeps the
            // data dictionary's 1,000 characters, as the native mapper's does (bodyMaximum).
            case ALERTS_AND_SPECIAL_NEEDS -> CdsExportDictionaryLength.TEXT_1K;
            // MyClinicalNotesContent has no length facet.
            case CLINICAL_NOTES -> Integer.MAX_VALUE;
            default -> 0;
        };
    }

    private static long parseId(String value) throws IOException {
        try {
            long id = Long.parseLong(value);
            if (id < 1 || !Long.toString(id).equals(value)) throw new NumberFormatException();
            return id;
        } catch (NumberFormatException malformed) {
            throw new IOException("CDS_EXPORT_HISTORY_NATIVE_ID_INVALID");
        }
    }

    private static String key(String table, String id) {
        return table + "/" + id;
    }

    private static void scope() throws IOException {
        throw new IOException("CDS_EXPORT_HISTORY_RECONCILIATION_SCOPE_INVALID");
    }

    private static void review(String code) throws MappingReview {
        throw new MappingReview(code);
    }
}

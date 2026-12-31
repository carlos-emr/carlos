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
package io.github.carlos_emr.carlos.demographic.cdsexport.dto;

import java.util.Set;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column;

/** Exact captured table scope and source-count receipt; semantic completeness needs the independent clinical inventory. */
public record CdsExportCapturedTableDto(
        Set<String> columns,
        long rows,
        String schemaSha256,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<Column> receiptColumns,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<CdsExportNoteAccessDto> noteAccess,
        @JsonInclude(JsonInclude.Include.NON_NULL) ReportRevision reportRevision,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<ReportRevision> formRevisions) {

    /** Original capture shape, including the single revision of a mapped form. */
    public CdsExportCapturedTableDto(Set<String> columns, long rows, String schemaSha256, List<Column> receiptColumns,
                                    List<CdsExportNoteAccessDto> noteAccess, ReportRevision revision) {
        this(columns, rows, schemaSha256, receiptColumns, noteAccess, revision, List.of());
    }

    /**
     * Only the latest revision produces a printed form. Capture its identity together with the
     * optional immutable release pin. An absent revision means a pre-provenance capture. A legacy
     * visit has no ledger digest, even when an approved package is selected to print it.
     */
    public record ReportRevision(
            int patient, String table, int record, String form, String edition, String digest,
            @JsonInclude(JsonInclude.Include.NON_NULL) ReportRendering rendering,
            @JsonInclude(JsonInclude.Include.NON_NULL) String source,
            @JsonInclude(JsonInclude.Include.NON_NULL) String created) {
        /** Mapped records and older authenticated captures have no engine instance metadata. */
        public ReportRevision(int patient, String table, int record, String form, String edition, String digest, ReportRendering rendering) {
            this(patient, table, record, form, edition, digest, rendering, null, null);
        }

        /** The ledger identity alone, including manifests captured before rendering pins. */
        public ReportRevision(int patient, String table, int record, String form, String edition, String digest) {
            this(patient, table, record, form, edition, digest, null);
        }

        public ReportRevision {
            if (patient <= 0 || record <= 0 || table == null || !COLUMN.matcher(table).matches()
                    || ((form != null || edition != null || digest != null)
                            && (form == null || edition == null || digest == null
                                    || !form.matches("[A-Za-z0-9][A-Za-z0-9_.-]{0,127}")
                                    || !edition.matches("[A-Za-z0-9][A-Za-z0-9_.-]{0,127}") || !SHA256.matcher(digest).matches()))) {
                throw new IllegalArgumentException("CDS_EXPORT_CAPTURE_REPORT_REVISION_INVALID");
            }
        }

        /** Keep the visit's provenance unchanged even when a different release presents it. */
        public ReportRevision withRendering(ReportRendering choice) {
            return new ReportRevision(patient, table, record, form, edition, digest, choice, source, created);
        }

        @Override public String toString() { return "ReportRevision[protected]"; }
    }

    /**
     * The approved reader and report selection at capture, or a fixed print refusal. The protected
     * chart fingerprint includes refusals for visits without an installed package. Installing one
     * later cannot turn a refused print into a PDF when replaying the capture.
     */
    public record ReportRendering(
            String form, String edition, String digest, String source, String report, String selection, String refusal) {
        // Outside the spec identifier alphabet. The original six-field pin stays complete.
        public static final String ANSWERS = ":answers";
        public static final String DEFAULT = ":default";
        public static final String DATA_ONLY = ":data-only";

        /**
         * Records exactly one outcome. An approved rendering has all six package and report fields and a
         * null refusal. A refusal has only a reason code. Identifiers start with an ASCII letter or digit
         * and allow letters, digits, dots, underscores and hyphens up to 128 characters.
         *
         * @param form String identifier of the presenting form
         * @param edition String identifier of the edition read from the source
         * @param digest String SHA-256 of the presenting manifest in lowercase hexadecimal
         * @param source String identifier of the granted source
         * @param report String report name, or {@link #ANSWERS}
         * @param selection String named selection or {@link #DEFAULT}
         * @param refusal String reason matching {@code [A-Z][A-Z0-9_]{0,63}} or null on success
         * @throws IllegalArgumentException if the outcome is incomplete, contradictory or malformed
         */
        public ReportRendering {
            if (refusal == null) {
                if (!identifier(form) || !identifier(edition) || digest == null || !SHA256.matcher(digest).matches()
                        || !identifier(source) || !(identifier(report) || ANSWERS.equals(report) || DATA_ONLY.equals(report))
                        || !(identifier(selection) || DEFAULT.equals(selection))
                        || (ANSWERS.equals(report) || DATA_ONLY.equals(report)) && !DEFAULT.equals(selection)) {
                    throw new IllegalArgumentException("CDS_EXPORT_CAPTURE_REPORT_RENDERING_INVALID");
                }
            } else if (form != null || edition != null || digest != null || source != null || report != null
                    || selection != null || !refusal.matches("[A-Z][A-Z0-9_]{0,63}")) {
                throw new IllegalArgumentException("CDS_EXPORT_CAPTURE_REPORT_RENDERING_INVALID");
            }
        }

        private static boolean identifier(String value) {
            return value != null && value.matches("[A-Za-z0-9][A-Za-z0-9_.-]{0,127}");
        }

        /**
         * Records a print refusal that the summary can repeat on replay.
         *
         * @param code String reason matching {@code [A-Z][A-Z0-9_]{0,63}}
         * @return a {@link ReportRendering} with that refusal and all six rendering fields null
         * @throws IllegalArgumentException if the code is null or malformed
         */
        public static ReportRendering refused(String code) {
            return new ReportRendering(null, null, null, null, null, null, code);
        }

        @Override public String toString() { return "ReportRendering[protected]"; }
    }

    public CdsExportCapturedTableDto(
            Set<String> columns, long rows, String schemaSha256, List<Column> receiptColumns,
            List<CdsExportNoteAccessDto> noteAccess) {
        this(columns, rows, schemaSha256, receiptColumns, noteAccess, null);
    }

    // Compiled once: a capture manifest is read back by every reader of the patient's capture.
    private static final java.util.regex.Pattern COLUMN = java.util.regex.Pattern.compile("[A-Za-z0-9_]{1,128}");
    private static final java.util.regex.Pattern SHA256 = java.util.regex.Pattern.compile("[0-9a-f]{64}");
    /** Existing source tables keep their original manifest shape when they have no note access dependencies. */
    public CdsExportCapturedTableDto(
            Set<String> columns, long rows, String schemaSha256, List<Column> receiptColumns) {
        this(columns, rows, schemaSha256, receiptColumns, List.of());
    }

    /** Previously captured manifests retain their missing-metadata meaning; no current metadata is substituted. */
    public CdsExportCapturedTableDto(Set<String> columns, long rows, String schemaSha256) {
        this(columns, rows, schemaSha256, List.of());
    }

    public CdsExportCapturedTableDto {
        columns = Set.copyOf(columns);
        formRevisions = formRevisions == null ? List.of() : List.copyOf(formRevisions);
        boolean snapshots = columns.containsAll(Set.of("revision_id", "demographic_no", "snapshot", "snapshot_sha256"));
        if (!formRevisions.isEmpty() && (formRevisions.size() > rows
                || !snapshots && (!columns.contains("demographic_no") || !columns.contains("ID") && !columns.contains("id"))
                || snapshots && (reportRevision != null || formRevisions.stream().anyMatch(pin -> pin.digest() == null))
                || formRevisions.stream().map(ReportRevision::record).distinct().count() != formRevisions.size()
                || reportRevision != null && !reportRevision.equals(formRevisions.getLast())))
            throw new IllegalArgumentException("CDS_EXPORT_CAPTURE_REPORT_REVISION_INVALID");
        if (reportRevision != null && (rows < 1 || !columns.contains("demographic_no")
                || !columns.contains("ID") && !columns.contains("id"))) {
            throw new IllegalArgumentException("CDS_EXPORT_CAPTURE_REPORT_REVISION_INVALID");
        }
        receiptColumns = receiptColumns == null ? List.of() : List.copyOf(receiptColumns);
        noteAccess = noteAccess == null ? List.of() : List.copyOf(noteAccess);
        // Any number of notes: a chart is not refused for how many it has. The scopes must be
        // exactly the table's rows, one for each note.
        if (!noteAccess.isEmpty()
                        && (noteAccess.size() != rows
                                || !columns.containsAll(
                                        Set.of(
                                                "note_id",
                                                "demographic_no",
                                                "program_no",
                                                "reporter_caisi_role",
                                                "locked"))
                                || noteAccess.stream()
                                                .map(CdsExportNoteAccessDto::noteId)
                                                .distinct()
                                                .count()
                                        != noteAccess.size())) {
            throw new IllegalArgumentException("CDS_EXPORT_CAPTURE_NOTE_ACCESS_INVALID");
        }
        if (!receiptColumns.isEmpty()
                && (receiptColumns.size() > 4096
                        || receiptColumns.size()
                                != Set.copyOf(receiptColumns.stream().map(Column::name).toList())
                                        .size()
                        || !columns.containsAll(
                                receiptColumns.stream().map(Column::name).toList()))) {
            throw new IllegalArgumentException("CDS_EXPORT_CAPTURE_RECEIPT_RECIPE_INVALID");
        }
        if (columns.isEmpty()
                || columns.size() > 4096
                || rows < 0
                || columns.stream().anyMatch(column -> !COLUMN.matcher(column).matches())
                || schemaSha256 == null
                || !SHA256.matcher(schemaSha256).matches()) {
            throw new IllegalArgumentException("CDS_EXPORT_CAPTURE_PLAN_INVALID");
        }
    }
}

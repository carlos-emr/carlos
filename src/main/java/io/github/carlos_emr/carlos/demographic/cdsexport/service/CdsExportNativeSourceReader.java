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

import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTableDto.ReportRevision;
import io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory;
import java.io.IOException;
import java.util.Set;

/**
 * One explicit native-table reader. Schema, independent count and rows execute in one owning
 * read-only patient transaction. Implementations must not open another source transaction,
 * materialize an unbounded row/LOB collection, or read unauthorized sensitive occurrences.
 * Readers alone do not qualify an export profile or establish the complete source catalogue.
 */
public interface CdsExportNativeSourceReader {
    /** Categories this registered reader can serve before its immutable request projection is made. */
    default Set<CdsCategory> supportedCategories() {
        return categories();
    }

    /** Immutable request-specific projection. Unselected category payloads must not enter source capture. */
    default CdsExportNativeSourceReader forRequest(
            io.github.carlos_emr.carlos.demographic.cdsexport.command.CdsExportCommand command) {
        return this;
    }

    /**
     * Immutable patient scope prepared after category authorization and before the source
     * transaction. A dependency-scoped reader must compare its prepared identities with the
     * actual source snapshot before reading payloads. Never retain this scope on a singleton.
     */
    default CdsExportNativeSourceReader forCapture(
            int patient,
            io.github.carlos_emr.carlos.demographic.cdsexport.engine.CdsExportRunControl control)
            throws IOException {
        return this;
    }

    /**
     * Encrypted scratch members of one capture attempt, for work a reader must do before the
     * source transaction (an eForm rendered in a browser). Members are staged under the job's
     * storage key, readable only through this spool, never published, and discarded when the
     * capture ends, successful or not.
     */
    interface Spool {
        io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportStagedFileDto stage(
                String purpose, CdsExportStagingService.Content content) throws IOException;

        java.io.InputStream open(
                io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportStagedFileDto file)
                throws IOException;
    }

    /**
     * {@link #forCapture(int, io.github.carlos_emr.carlos.demographic.cdsexport.engine.CdsExportRunControl)}
     * with an encrypted spool for bounded pre-capture output. A reader that spools must still
     * compare what it prepared with the actual source snapshot before writing it.
     */
    default CdsExportNativeSourceReader forCapture(
            int patient,
            io.github.carlos_emr.carlos.demographic.cdsexport.engine.CdsExportRunControl control,
            Spool spool)
            throws IOException {
        return forCapture(patient, control);
    }

    /** Per-version provenance for captured answer attachments, in record order. */
    default java.util.List<ReportRevision> formRevisions(int patient) {
        var version = reportRevision(patient);
        return version == null ? java.util.List.of() : java.util.List.of(version);
    }

    /** Optional latest form revision for the protected print receipt, read in the source snapshot. */
    default ReportRevision reportRevision(int patient) {
        return null;
    }

    /** Exact note dependencies carried in the authenticated manifest, never saved permission grants. */
    default java.util.List<
                    io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportNoteAccessDto>
            noteAccess() {
        return java.util.List.of();
    }

    /** Additional live fact-scope checks, after ordinary category/patient rights and outside the captured source transaction. */
    default void authorizeReadScope(
            int patient,
            io.github.carlos_emr.carlos.demographic.cdsexport.engine.CdsExportRunControl control) {}

    /** Explicit evidence dependencies; selection cannot omit a configuration/parent/lookup required by this reader. */
    default Set<String> requiredTables() {
        return Set.of();
    }

    String table();

    Set<String> columns();

    Set<CdsCategory> categories();

    /** True when this projection can contain retained sensitive laboratory content without per-row classification. */
    default boolean requiresSensitiveLaboratoryRead() {
        return false;
    }

    /** No inference from SQL type strings: only actual ordered driver metadata can reproduce a historical receipt. */
    default java.util.List<
                    io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column>
            receiptColumns() {
        return java.util.List.of();
    }

    CdsExportTableSchemaDto schema();

    long count(int patient);

    /**
     * Checks a patient's row count before its rows are captured. The capture itself has no size
     * limit (rows are streamed to staging), so this refuses only a count that is not a count,
     * which is a failure of the read. {@code maximumFields} is the caller's former field bound;
     * it is no longer applied here.
     */
    default void requireCapacity(long rows, long maximumFields) throws IOException {
        if (rows < 0) throw new IOException("CDS_EXPORT_CAPTURE_COUNT_INVALID");
    }

    /** Bounded pre-capture discovery uses the same cancellation/ownership control as value streaming. */
    default long count(int patient, Runnable checkpoint) {
        return count(patient);
    }

    /**
     * Ends whatever this reader bound to the capture's transaction for one chart, once that
     * chart's rows are written, so the next chart of a merged group is read in the same
     * snapshot. Most readers bind nothing; a single chart's capture never calls it.
     */
    default void endChart(int patient) {}

    /** Bounded source/file work can observe cancellation before a row is emitted. */
    default void capture(
            int patient, CdsExportNativeCaptureComposer.Writer output, Runnable checkpoint)
            throws IOException {
        java.util.Objects.requireNonNull(checkpoint).run();
        capture(patient, output);
        checkpoint.run();
    }

    void capture(int patient, CdsExportNativeCaptureComposer.Writer output) throws IOException;
}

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
package io.github.carlos_emr.carlos.clinical.summary;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.Blob;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * Raw access to {@code clinical_saved_summary} and {@code clinical_saved_summary_opt_out}. It stores and returns sealed
 * bytes only and never opens them; rights, audit, the owner and document re-checks, and sealing all live in
 * {@link SavedDocumentSummaryService}, which owns the transactions (every method here joins the caller's).
 *
 * <p>Native SQL on purpose: the insert must be idempotent on the summary key without swallowing other errors, which
 * {@code INSERT ... ON DUPLICATE KEY UPDATE} with a no-op does (unlike {@code INSERT IGNORE}, which would also turn a
 * failed CHECK constraint into a warning). Each statement is one whole constant, every value a bound parameter.</p>
 *
 * @since 2026-12-03
 */
@Repository
public class SavedDocumentSummaryDao {
    private static final String INSERT = """
            insert into clinical_saved_summary (summary_id, document_no, demographic_no, source_sha256, pipeline_version,
                prompt_version, model_identity, notice_language, origin, requested_by_provider_no, sealed_draft,
                sealed_reviewed, reviewed_by_provider_no, reviewed_at_epoch, trace_counts, created_at_epoch, row_version)
            values (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11, null, null, null, ?12, ?13, 0)
            on duplicate key update summary_id = summary_id""";
    private static final String FIND_BY_KEY = """
            select summary_id, document_no, demographic_no, source_sha256, pipeline_version, prompt_version, model_identity,
                notice_language, origin, requested_by_provider_no, sealed_draft, sealed_reviewed, reviewed_by_provider_no,
                reviewed_at_epoch, trace_counts, created_at_epoch, row_version
            from clinical_saved_summary
            where document_no = ?1 and source_sha256 = ?2 and pipeline_version = ?3 and prompt_version = ?4
                and model_identity = ?5 and notice_language = ?6""";
    private static final String FIND_BY_ID = """
            select summary_id, document_no, demographic_no, source_sha256, pipeline_version, prompt_version, model_identity,
                notice_language, origin, requested_by_provider_no, sealed_draft, sealed_reviewed, reviewed_by_provider_no,
                reviewed_at_epoch, trace_counts, created_at_epoch, row_version
            from clinical_saved_summary
            where summary_id = ?1""";
    private static final String FIND_FOR_DOCUMENT = """
            select summary_id, document_no, demographic_no, source_sha256, pipeline_version, prompt_version, model_identity,
                notice_language, origin, requested_by_provider_no, sealed_draft, sealed_reviewed, reviewed_by_provider_no,
                reviewed_at_epoch, trace_counts, created_at_epoch, row_version
            from clinical_saved_summary
            where document_no = ?1
            order by created_at_epoch desc, summary_id""";
    private static final String APPROVE = """
            update clinical_saved_summary
            set sealed_reviewed = ?1, reviewed_by_provider_no = ?2, reviewed_at_epoch = ?3, row_version = row_version + 1
            where summary_id = ?4 and row_version = ?5""";
    private static final String DELETE_FOR_DOCUMENT = "delete from clinical_saved_summary where document_no = ?1";
    private static final String DELETE_FOR_PATIENT = "delete from clinical_saved_summary where demographic_no = ?1";
    private static final String OPTED_OUT = "select demographic_no from clinical_saved_summary_opt_out where demographic_no = ?1";
    private static final String OPTED_OUT_FOR_UPDATE =
            "select demographic_no from clinical_saved_summary_opt_out where demographic_no = ?1 for update";
    private static final String ADD_OPT_OUT = """
            insert into clinical_saved_summary_opt_out (demographic_no, set_by_provider_no, set_at_epoch)
            values (?1, ?2, ?3)
            on duplicate key update demographic_no = demographic_no""";
    private static final String REMOVE_OPT_OUT = "delete from clinical_saved_summary_opt_out where demographic_no = ?1";
    private static final String OPT_OUT_TABLE_EXISTS = """
            select count(*) from information_schema.tables
            where table_schema = database() and table_name = 'clinical_saved_summary_opt_out'""";

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    /** One row as stored: the sealed columns are still sealed. */
    public record StoredRow(String summaryId, DocumentSummaryKey key, int demographicNo, Origin origin, String requestedBy,
            byte[] sealedDraft, byte[] sealedReviewed, String reviewedBy, Long reviewedAtEpoch, String traceCounts,
            long createdAtEpoch, int rowVersion) {
        /** Never the sealed bytes. */
        @Override
        public String toString() {
            return "StoredRow[" + summaryId + "]";
        }
    }

    /**
     * Inserts {@code row} unless a row with the same summary key exists.
     *
     * @return {@code true} when this call inserted it; {@code false} when the key was already taken (read the
     *     existing row with {@link #findByKey})
     */
    public boolean insertIfAbsent(StoredRow row) {
        if (row.sealedReviewed() != null || row.rowVersion() != 0) {
            throw new IllegalArgumentException("A new saved summary starts unreviewed at version 0");
        }
        DocumentSummaryKey key = row.key();
        entityManager.createNativeQuery(INSERT)
                .setParameter(1, row.summaryId()).setParameter(2, key.documentNo()).setParameter(3, row.demographicNo())
                .setParameter(4, key.sourceSha256()).setParameter(5, key.pipelineVersion())
                .setParameter(6, key.promptVersion()).setParameter(7, key.modelIdentity())
                .setParameter(8, key.noticeLanguage()).setParameter(9, row.origin().name())
                .setParameter(10, row.requestedBy()).setParameter(11, row.sealedDraft())
                .setParameter(12, row.traceCounts()).setParameter(13, row.createdAtEpoch())
                .executeUpdate();
        // The update count cannot tell an insert from a no-op duplicate: MariaDB Connector/J reports found rows by
        // default, so both read 1. The row now under the key says which happened.
        return findByKey(key).map(stored -> stored.summaryId().equals(row.summaryId())).orElseThrow(
                () -> new IllegalStateException("A saved summary was neither inserted nor found under its key"));
    }

    /** @return the row current for exactly {@code key}, if any */
    public Optional<StoredRow> findByKey(DocumentSummaryKey key) {
        return rows(entityManager.createNativeQuery(FIND_BY_KEY)
                .setParameter(1, key.documentNo()).setParameter(2, key.sourceSha256())
                .setParameter(3, key.pipelineVersion()).setParameter(4, key.promptVersion())
                .setParameter(5, key.modelIdentity()).setParameter(6, key.noticeLanguage())
                .getResultList()).stream().findFirst();
    }

    /** @return the row with this id, if any */
    public Optional<StoredRow> findById(String summaryId) {
        return rows(entityManager.createNativeQuery(FIND_BY_ID).setParameter(1, summaryId).getResultList()).stream().findFirst();
    }

    /** @return every row of the document, newest first (the service decides which one, if any, is current) */
    public List<StoredRow> findForDocument(int documentNo) {
        return rows(entityManager.createNativeQuery(FIND_FOR_DOCUMENT).setParameter(1, documentNo).getResultList());
    }

    /**
     * Records an approval when the row is still at {@code expectedRowVersion}.
     *
     * @return {@code true} when it was recorded; {@code false} when the row is gone or another approval came first
     */
    public boolean approve(String summaryId, int expectedRowVersion, byte[] sealedReviewed, String reviewedBy, long reviewedAtEpoch) {
        return entityManager.createNativeQuery(APPROVE)
                .setParameter(1, sealedReviewed).setParameter(2, reviewedBy).setParameter(3, reviewedAtEpoch)
                .setParameter(4, summaryId).setParameter(5, expectedRowVersion).executeUpdate() == 1;
    }

    /** Hard-deletes every saved summary of the document. @return how many rows went */
    public int deleteForDocument(int documentNo) {
        return entityManager.createNativeQuery(DELETE_FOR_DOCUMENT).setParameter(1, documentNo).executeUpdate();
    }

    /** Hard-deletes every saved summary of the patient. @return how many rows went */
    public int deleteForPatient(int demographicNo) {
        return entityManager.createNativeQuery(DELETE_FOR_PATIENT).setParameter(1, demographicNo).executeUpdate();
    }

    /**
     * Whether the opt-out table is installed. Before the migration no patient can have opted out, so the summary routes
     * may run; once it exists the opt-out is read on every route, whatever {@code clinical_summary.saved.enabled} says.
     */
    public boolean optOutTableExists() {
        return ((Number) entityManager.createNativeQuery(OPT_OUT_TABLE_EXISTS).getSingleResult()).intValue() == 1;
    }

    /** @return {@code true} when the patient opted out of saved summaries */
    public boolean optedOut(int demographicNo) {
        return !entityManager.createNativeQuery(OPTED_OUT).setParameter(1, demographicNo).getResultList().isEmpty();
    }

    /**
     * Locks the patient's opt-out row, if any, until the transaction ends, so a save and a concurrent opt-out cannot
     * both succeed. @return {@code true} when the patient is opted out
     */
    public boolean optedOutForUpdate(int demographicNo) {
        return !entityManager.createNativeQuery(OPTED_OUT_FOR_UPDATE).setParameter(1, demographicNo).getResultList().isEmpty();
    }

    /** Records the opt-out; already opted out keeps the first record (who set it and when). */
    public void addOptOut(int demographicNo, String setBy, long setAtEpoch) {
        entityManager.createNativeQuery(ADD_OPT_OUT)
                .setParameter(1, demographicNo).setParameter(2, setBy).setParameter(3, setAtEpoch).executeUpdate();
    }

    /** Removes the opt-out. @return {@code true} when there was one */
    public boolean removeOptOut(int demographicNo) {
        return entityManager.createNativeQuery(REMOVE_OPT_OUT).setParameter(1, demographicNo).executeUpdate() == 1;
    }

    @SuppressWarnings("unchecked")
    private static List<StoredRow> rows(List<?> result) {
        return ((List<Object[]>) result).stream().map(SavedDocumentSummaryDao::row).toList();
    }

    private static StoredRow row(Object[] c) {
        var key = new DocumentSummaryKey(number(c[1]).intValue(), (String) c[3], (String) c[4], (String) c[5], (String) c[6],
                (String) c[7]);
        return new StoredRow((String) c[0], key, number(c[2]).intValue(), Origin.valueOf((String) c[8]), (String) c[9],
                bytes(c[10]), bytes(c[11]), (String) c[12], c[13] == null ? null : number(c[13]).longValue(), (String) c[14],
                number(c[15]).longValue(), number(c[16]).intValue());
    }

    private static Number number(Object value) {
        return (Number) value;
    }

    /** Drivers return a BLOB as {@code byte[]} or as {@link Blob}; both become bytes. */
    private static byte[] bytes(Object value) {
        if (value == null || value instanceof byte[]) return (byte[]) value;
        try {
            Blob blob = (Blob) value;
            return blob.getBytes(1, Math.toIntExact(blob.length()));
        } catch (SQLException failure) {
            throw new IllegalStateException("A saved summary column could not be read", failure);
        }
    }
}

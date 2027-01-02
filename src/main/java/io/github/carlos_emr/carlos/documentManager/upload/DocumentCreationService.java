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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.upload;

import java.util.Date;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DocumentStorageDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.DocumentStorage;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;

/**
 * Transactional persistence service for adding new documents, their optional chart notes
 * and note links, new document types, and database-backed document binary records.
 *
 * <p>File I/O stays outside every database transaction. When {@link #createDocument} fails,
 * it throws {@link CreationFailure} indicating whether rollback was confirmed so the caller
 * deletes a newly written file only after a confirmed rollback.</p>
 *
 * @since 2026-12-31
 */
@Service
public class DocumentCreationService {

    /**
     * Metadata for the automatic system chart note attached when a document is uploaded under
     * a patient demographic.
     *
     * @param demographicNo String the patient demographic number
     * @param programNo String the active program number for the uploader
     * @param docCreator String the creator provider number
     * @param now Date the timestamp recorded on the note
     * @param observationDate String the document observation date string
     * @param description String the saved document description
     */
    public record ChartNoteRequest(
            String demographicNo,
            String programNo,
            String docCreator,
            Date now,
            String observationDate,
            String description) {
    }

    /**
     * Signals that document creation did not commit cleanly.
     */
    public static final class CreationFailure extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final boolean rollbackConfirmed;

        CreationFailure(RuntimeException cause, boolean rollbackConfirmed) {
            super("Document creation was not confirmed", cause);
            this.rollbackConfirmed = rollbackConfirmed;
        }

        /**
         * Returns whether the database transaction was confirmed as rolled back.
         *
         * @return boolean true only when transaction synchronization reported rollback completion
         */
        public boolean rollbackConfirmed() {
            return rollbackConfirmed;
        }
    }

    private final DocumentStorageDao documentStorageDao;
    private final SecRoleDao secRoleDao;
    private final CaseManagementManager caseManagementManager;
    private final PlatformTransactionManager transactionManager;

    /**
     * Constructs the creation service with its required DAOs, managers, and transaction manager.
     *
     * @param documentStorageDao DocumentStorageDao persistence for binary document storage rows
     * @param secRoleDao SecRoleDao lookup for the clinic's {@code doctor} role
     * @param caseManagementManager CaseManagementManager persistence for automatic document chart notes
     * @param transactionManager PlatformTransactionManager transaction coordinator
     */
    public DocumentCreationService(DocumentStorageDao documentStorageDao,
            SecRoleDao secRoleDao,
            CaseManagementManager caseManagementManager,
            PlatformTransactionManager transactionManager) {
        this.documentStorageDao = documentStorageDao;
        this.secRoleDao = secRoleDao;
        this.caseManagementManager = caseManagementManager;
        this.transactionManager = transactionManager;
    }

    /**
     * Creates a document type (if absent), persists the document and its module link, and
     * optionally creates and links the system chart note inside one {@code REQUIRES_NEW}
     * transaction.
     *
     * <p>If the clinic has renamed or removed the stock {@code doctor} role, the system chart
     * note is still stored with reporter role {@code "0"} instead of failing with a
     * {@link NullPointerException}.</p>
     *
     * @param newDoc EDoc the document metadata to persist
     * @param module String the normalized target module ({@code demographic}, {@code provider}, or {@code providers})
     * @param docType String the document type to ensure exists for {@code module}
     * @param chartNote ChartNoteRequest optional chart note parameters, or {@code null} for non-demographic modules
     * @return String the generated document number
     * @throws CreationFailure when persistence or commit fails, carrying rollback confirmation state
     */
    public String createDocument(EDoc newDoc, String module, String docType, ChartNoteRequest chartNote) {
        AtomicInteger completion = new AtomicInteger(-1);
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        template.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        try {
            return template.execute(status -> {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int result) {
                        completion.set(result);
                    }
                });
                if (docType != null && !docType.isEmpty() && !EDocUtil.getDoctypes(module).contains(docType)) {
                    EDocUtil.addDocTypeSQL(docType, module);
                }
                String docNo = EDocUtil.addDocumentSQL(newDoc);
                if (chartNote != null) {
                    saveDocumentChartNote(docNo, chartNote);
                }
                return docNo;
            });
        } catch (RuntimeException failure) {
            throw new CreationFailure(failure, completion.get() == TransactionSynchronization.STATUS_ROLLED_BACK);
        }
    }

    /**
     * Persists the raw bytes of a document in the {@code document_storage} table in one
     * transaction.
     *
     * @param fileContents byte[] the document bytes already read outside the transaction
     * @param documentNo int the owning document number
     * @return int the generated storage record ID, or {@code 0} if none was assigned
     */
    public int storeDocumentInDatabase(byte[] fileContents, int documentNo) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        Integer id = template.execute(status -> {
            DocumentStorage docStor = new DocumentStorage();
            docStor.setFileContents(fileContents);
            docStor.setDocumentNo(documentNo);
            docStor.setUploadDate(new Date());
            documentStorageDao.persist(docStor);
            return docStor.getId();
        });
        return id == null ? 0 : id;
    }

    private void saveDocumentChartNote(String docNo, ChartNoteRequest chartNote) {
        Date now = chartNote.now() != null ? chartNote.now() : EDocUtil.getDmsDateTimeAsDate();
        // New system-generated attachment note (providerNo "-1", signed, unlocked) — never edits an
        // existing note or holds a casemgmt_note_lock entry (see docs/chart-note-locks.md).
        CaseManagementNote cmn = new CaseManagementNote();
        cmn.setUpdate_date(now);
        java.sql.Date observationSqlDate = MyDateFormat.getSysDate(chartNote.observationDate());
        cmn.setObservation_date(observationSqlDate);
        cmn.setDemographic_no(chartNote.demographicNo());
        cmn.setProviderNo("-1");

        Provider provider = EDocUtil.getProvider(chartNote.docCreator());
        String provFirstName = provider == null ? "" : Objects.toString(provider.getFirstName(), "");
        String provLastName = provider == null ? "" : Objects.toString(provider.getLastName(), "");

        String strNote = "Document " + chartNote.description() + " created at " + now + " by "
                + provFirstName + " " + provLastName + ".";

        cmn.setNote(strNote);
        cmn.setSigned(true);
        cmn.setSigning_provider_no("-1");
        cmn.setProgram_no(chartNote.programNo());

        SecRole doctorRole = secRoleDao.findByName("doctor");
        // A clinic can rename or remove the stock "doctor" role; file the note without a role
        // rather than throwing NullPointerException after the document row was already inserted.
        cmn.setReporter_caisi_role(doctorRole == null || doctorRole.getId() == null ? "0" : doctorRole.getId().toString());

        cmn.setReporter_program_team("0");
        cmn.setLocked(false);
        cmn.setHistory(strNote);
        cmn.setPosition(0);

        Long noteId = caseManagementManager.saveNoteSimpleReturnID(cmn);

        CaseManagementNoteLink cmnl = new CaseManagementNoteLink();
        cmnl.setTableName(CaseManagementNoteLink.DOCUMENT);
        cmnl.setTableId(Long.parseLong(docNo));
        cmnl.setNoteId(noteId);

        EDocUtil.addCaseMgmtNoteLink(cmnl);
    }
}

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
package io.github.carlos_emr.carlos.documentManager.mutation;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentMutationLock;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision;
import io.github.carlos_emr.carlos.documentManager.actions.ManageDocumentController;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import io.github.carlos_emr.carlos.documentManager.mutation.DocumentMutationExceptions.DocumentNotFoundException;
import io.github.carlos_emr.carlos.documentManager.mutation.DocumentMutationExceptions.InvalidMutationInputException;
import io.github.carlos_emr.carlos.documentManager.mutation.DocumentPageMutationCommand.Operation;
import io.github.carlos_emr.carlos.documentManager.mutation.StoredDocumentMutationPersistenceService.CommitOutcome;
import io.github.carlos_emr.carlos.documentManager.mutation.StoredDocumentPdfStagingService.StagedPdfResult;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.servlet.http.HttpServletResponse;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Orchestrator service for stored-document page mutations ({@code split}, {@code rotate90},
 * {@code rotate180}, and {@code removeFirstPage}).
 *
 * <p>Enforces triple authorization (pre-lock, post-lease, and inside the locked
 * {@code REQUIRES_NEW}/{@code READ_COMMITTED} transaction), optimistic revision checks,
 * bounded PDF staging, pre-publication cache invalidation, and clean staging removal
 * prior to emitting HTTP 200.</p>
 *
 * @since 2026-12-19
 */
@Service
public class StoredDocumentPageMutationService {

    private static final String MODULE_DEMOGRAPHIC = "demographic";
    private static final String ALLOW_UPDATE_PROPERTY = "ALLOW_UPDATE_DOCUMENT_CONTENT";

    private static final String MSG_FORBIDDEN = "Document mutation access denied.";
    private static final String MSG_NOT_FOUND = "Document is no longer available.";
    private static final String MSG_CONFLICT =
            "The document changed. Reload it and check the pages before trying again.";
    private static final String MSG_BUSY =
            "The server is busy processing documents. Try again in a moment.";
    private static final String MSG_UNPROCESSABLE =
            "The document could not be processed. No changes were accepted.";
    private static final String MSG_UNCERTAIN =
            "The document change could not be confirmed. Check the document before trying again.";

    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final DocumentDao documentDao;
    private final CtlDocumentDao ctlDocumentDao;
    private final PatientLabRoutingDao patientLabRoutingDao;
    private final StoredDocumentPdfStagingService stagingService;
    private final StoredDocumentMutationPersistenceService persistenceService;
    private final PageCacheInvalidator cacheInvalidator;

    /**
     * Functional seam for pre-publication cached page image invalidation.
     */
    @FunctionalInterface
    public interface PageCacheInvalidator {
        void invalidatePage(Document document, int pageNumber) throws IOException;
    }

    /**
     * Constructs the mutation orchestrator with Spring-managed collaborators.
     */
    @Autowired
    public StoredDocumentPageMutationService(
            SecurityInfoManager securityInfoManager,
            DocumentDao documentDao,
            CtlDocumentDao ctlDocumentDao,
            PatientLabRoutingDao patientLabRoutingDao,
            StoredDocumentPdfStagingService stagingService,
            StoredDocumentMutationPersistenceService persistenceService) {
        this(
                securityInfoManager,
                documentDao,
                ctlDocumentDao,
                patientLabRoutingDao,
                stagingService,
                persistenceService,
                ManageDocumentController::deleteCacheVersionChecked);
    }

    /**
     * Package-accessible constructor allowing deterministic unit test seams.
     */
    public StoredDocumentPageMutationService(
            SecurityInfoManager securityInfoManager,
            DocumentDao documentDao,
            CtlDocumentDao ctlDocumentDao,
            PatientLabRoutingDao patientLabRoutingDao,
            StoredDocumentPdfStagingService stagingService,
            StoredDocumentMutationPersistenceService persistenceService,
            PageCacheInvalidator cacheInvalidator) {
        this.securityInfoManager = securityInfoManager;
        this.documentDao = documentDao;
        this.ctlDocumentDao = ctlDocumentDao;
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.stagingService = stagingService;
        this.persistenceService = persistenceService;
        this.cacheInvalidator = cacheInvalidator;
    }

    /**
     * Executes a validated stored-document page mutation end to end.
     *
     * @param command immutable mutation command
     * @return structured HTTP/JSON response envelope
     */
    public DocumentPageMutationResult execute(DocumentPageMutationCommand command) {
        try {
            LoggedInInfo info = command.loggedInInfo();
            if (info == null || !securityInfoManager.hasPrivilege(info, "_edoc", "w", null)) {
                throw new SecurityException("missing required sec object (_edoc)");
            }
            Document initialDoc = documentDao.find(command.documentId());
            if (initialDoc == null) {
                return DocumentPageMutationResult.error(
                        HttpServletResponse.SC_NOT_FOUND, false, false, false, null, null, MSG_NOT_FOUND);
            }
            // Authorization Check #1 (pre-lock).
            verifyFullAuthorization(command);

            if (initialDoc.getStatus() == 'D') {
                return DocumentPageMutationResult.error(
                        HttpServletResponse.SC_NOT_FOUND, false, false, false, null, null, MSG_NOT_FOUND);
            }
            if (initialDoc.getDocfilename() == null || initialDoc.getDocfilename().isBlank()) {
                return DocumentPageMutationResult.error(
                        HttpServletResponse.SC_NOT_FOUND, false, false, false, null, null, MSG_NOT_FOUND);
            }

            File documentDir = PathValidationUtils.validateConfiguredDirectory(
                    CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"), "DOCUMENT_DIR");
            File sourceFile = StoredDocumentRevision.resolveStoredChild(documentDir, initialDoc.getDocfilename());
            if (!Files.exists(sourceFile.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                return DocumentPageMutationResult.error(
                        HttpServletResponse.SC_NOT_FOUND, false, false, false, null, null, MSG_NOT_FOUND);
            }

            try (IncomingDocumentMutationLock.Lease lease =
                    IncomingDocumentMutationLock.acquire(sourceFile, documentDir)) {
                return executeUnderLease(command, documentDir, lease);
            }
        } catch (InvalidMutationInputException ex) {
            return DocumentPageMutationResult.error(
                    HttpServletResponse.SC_BAD_REQUEST, false, false, false, null, null, ex.getMessage());
        } catch (SecurityException ex) {
            return DocumentPageMutationResult.error(
                    HttpServletResponse.SC_FORBIDDEN, false, false, false, null, null, MSG_FORBIDDEN);
        } catch (DocumentNotFoundException | NoSuchFileException ex) {
            return DocumentPageMutationResult.error(
                    HttpServletResponse.SC_NOT_FOUND, false, false, false, null, null, MSG_NOT_FOUND);
        } catch (StoredDocumentRevision.ConflictException ex) {
            return DocumentPageMutationResult.sourceConflict(MSG_CONFLICT);
        } catch (BoundedPdfTask.BusyException ex) {
            return DocumentPageMutationResult.busy(MSG_BUSY);
        } catch (IOException | RuntimeException ex) {
            logger.error("Stored document mutation failed before publication: {}", LogSafe.exceptionTrace(ex));
            return DocumentPageMutationResult.error(
                    HttpServletResponse.SC_UNPROCESSABLE_CONTENT, false, false, false, null, null, MSG_UNPROCESSABLE);
        }
    }

    private DocumentPageMutationResult executeUnderLease(
            DocumentPageMutationCommand command,
            File documentDir,
            IncomingDocumentMutationLock.Lease lease) throws IOException {
        // Authorization Check #2 (under source mutation lease).
        verifyFullAuthorization(command);

        Document lockedDoc = documentDao.find(command.documentId());
        if (lockedDoc == null || lockedDoc.getStatus() == 'D') {
            throw new DocumentNotFoundException(MSG_NOT_FOUND);
        }
        if (lockedDoc.getDocfilename() == null || lockedDoc.getDocfilename().isBlank()) {
            throw new DocumentNotFoundException(MSG_NOT_FOUND);
        }
        File canonicalCurrent = StoredDocumentRevision.resolveStoredChild(documentDir, lockedDoc.getDocfilename())
                .getCanonicalFile();
        if (!lease.source().equals(canonicalCurrent)) {
            throw new SecurityException("Canonical document path identity changed under lease");
        }

        // Pre-preparation optimistic revision check.
        StoredDocumentRevision.requireMatch(lease.source().toPath(), command.sourceRevision());

        // Bounded disk-backed PDFBox preparation in private 0700 staging directory.
        StagedPdfResult staged = stagingService.prepare(
                lease.source(), documentDir, command.operation(), command.pageSelections());

        boolean keepStagingForRecovery = false;
        try {
            // Pre-publication cache invalidation for in-place mutations.
            if (command.operation().isInPlace()) {
                for (int page = 1; page <= staged.sourcePageCount(); page++) {
                    cacheInvalidator.invalidatePage(lockedDoc, page);
                }
            }

            // Isolated REQUIRES_NEW / ISOLATION_READ_COMMITTED transaction with Authorization Check #3.
            CommitOutcome outcome = persistenceService.publishAndCommit(
                    command,
                    lease,
                    documentDir,
                    staged,
                    () -> verifyFullAuthorization(command));

            if (outcome.uncertain()) {
                keepStagingForRecovery = true;
                return DocumentPageMutationResult.uncertainPostPublication(MSG_UNCERTAIN);
            }

            if (outcome.committed()) {
                // Clean staging BEFORE emitting HTTP 200 so cleanup errors are not masked.
                try {
                    stagingService.deleteStagingChecked(staged.stagingDir());
                } catch (IOException | RuntimeException cleanupFailure) {
                    logger.error("Staging cleanup failed after committed document mutation: {}",
                            LogSafe.exceptionTrace(cleanupFailure));
                    return DocumentPageMutationResult.uncertainPostPublication(MSG_UNCERTAIN);
                }
                if (command.operation() == Operation.SPLIT) {
                    return DocumentPageMutationResult.splitSucceeded(outcome.resultRevision(), outcome.newDocNum());
                }
                return DocumentPageMutationResult.inPlaceSucceeded(
                        outcome.resultRevision(), outcome.resultPageCount(), command.documentId());
            }

            // Pre-publication or cleanly compensated rollback failure.
            return mapPrePublicationFailure(outcome.failure());
        } finally {
            if (!keepStagingForRecovery) {
                stagingService.cleanupStagingQuietly(staged.stagingDir());
            }
        }
    }

    /**
     * Enforces complete stored-document mutation authorization: {@code _edoc w},
     * refile source access, target queue access on split, {@code ALLOW_UPDATE_DOCUMENT_CONTENT}
     * on assigned documents, and per-patient chart & {@code _edoc w} checks.
     *
     * @param command mutation command
     */
    void verifyFullAuthorization(DocumentPageMutationCommand command) {
        LoggedInInfo info = command.loggedInInfo();
        if (info == null || !securityInfoManager.hasPrivilege(info, "_edoc", "w", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }
        IncomingDocumentCapacityResponse.requireRefileSourceAccess(securityInfoManager, info, command.documentId());
        if (command.operation() == Operation.SPLIT) {
            IncomingDocumentCapacityResponse.requireQueueAccess(securityInfoManager, info, command.queueId());
        }

        Set<Integer> linkedPatients = collectLinkedPositiveDemographics(command.documentId());
        if (!linkedPatients.isEmpty()) {
            boolean updatesAllowed = CarlosProperties.getInstance().getBooleanProperty(ALLOW_UPDATE_PROPERTY, "true");
            if (!updatesAllowed) {
                throw new SecurityException("Updating assigned document content is disabled by clinic policy");
            }
            for (Integer patientId : linkedPatients) {
                if (!securityInfoManager.isAllowedAccessToPatientRecord(info, patientId)
                        || !securityInfoManager.hasPrivilege(info, "_edoc", "w", String.valueOf(patientId))) {
                    throw new SecurityException("Patient document write access denied");
                }
            }
        }
    }

    private Set<Integer> collectLinkedPositiveDemographics(int documentId) {
        Set<Integer> patients = new LinkedHashSet<>();
        List<CtlDocument> ctlLinks = ctlDocumentDao.findByDocumentNoAndModule(documentId, MODULE_DEMOGRAPHIC);
        if (ctlLinks != null) {
            for (CtlDocument link : ctlLinks) {
                if (link != null && link.getId() != null) {
                    Integer demoId = link.getId().getModuleId();
                    if (demoId != null && demoId > 0) {
                        patients.add(demoId);
                    }
                }
            }
        }
        List<PatientLabRouting> labRoutes = patientLabRoutingDao.findDocByDemographic(documentId);
        if (labRoutes != null) {
            for (PatientLabRouting route : labRoutes) {
                if (route != null) {
                    Integer demoId = route.getDemographicNo();
                    if (demoId != null && demoId > 0) {
                        patients.add(demoId);
                    }
                }
            }
        }
        return patients;
    }

    private DocumentPageMutationResult mapPrePublicationFailure(Throwable failure) {
        if (failure instanceof InvalidMutationInputException invalid) {
            return DocumentPageMutationResult.error(
                    HttpServletResponse.SC_BAD_REQUEST, false, false, false, null, null, invalid.getMessage());
        }
        if (failure instanceof SecurityException) {
            return DocumentPageMutationResult.error(
                    HttpServletResponse.SC_FORBIDDEN, false, false, false, null, null, MSG_FORBIDDEN);
        }
        if (failure instanceof DocumentNotFoundException || failure instanceof NoSuchFileException) {
            return DocumentPageMutationResult.error(
                    HttpServletResponse.SC_NOT_FOUND, false, false, false, null, null, MSG_NOT_FOUND);
        }
        if (failure instanceof StoredDocumentRevision.ConflictException) {
            return DocumentPageMutationResult.sourceConflict(MSG_CONFLICT);
        }
        if (failure instanceof BoundedPdfTask.BusyException) {
            return DocumentPageMutationResult.busy(MSG_BUSY);
        }
        if (failure != null) {
            logger.error("Stored document mutation rolled back before publication: {}",
                    LogSafe.exceptionTrace(failure));
        }
        return DocumentPageMutationResult.error(
                HttpServletResponse.SC_UNPROCESSABLE_CONTENT, false, false, false, null, null, MSG_UNPROCESSABLE);
    }
}

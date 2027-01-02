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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.ProviderInboxItem;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentMutationLock;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision;
import io.github.carlos_emr.carlos.documentManager.mutation.DocumentMutationExceptions.DocumentNotFoundException;
import io.github.carlos_emr.carlos.documentManager.mutation.DocumentPageMutationCommand.Operation;
import io.github.carlos_emr.carlos.documentManager.mutation.StoredDocumentPdfStagingService.StagedPdfResult;
import io.github.carlos_emr.carlos.lab.ca.all.upload.ProviderLabRouting;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFileAttributes;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Isolated transactional publication and persistence collaborator for stored-document
 * page mutations ({@code PROPAGATION_REQUIRES_NEW} + {@code ISOLATION_READ_COMMITTED}).
 *
 * <p>Tracks whether on-disk publication succeeded strictly after filesystem replacement or link
 * creation, compensates confirmed pre-commit rollbacks atomically, and writes an exclusive
 * recovery marker inside the staging directory on any uncertain post-publication outcome.</p>
 *
 * @since 2026-12-19
 */
@Service
public class StoredDocumentMutationPersistenceService {

    private static final String LAB_TYPE_DOC = "DOC";
    private static final String MODULE_DEMOGRAPHIC = "demographic";
    private static final String PDF_CONTENT_TYPE = "application/pdf";
    private static final String BACKUP_PDF_NAME = "original-backup.pdf";
    private static final String RECOVERY_MARKER_NAME = "RECOVERY-REQUIRED.txt";
    private static final Set<PosixFilePermission> OWNER_FILE_PERMISSIONS =
            PosixFilePermissions.fromString("rw-------");

    private static final Logger logger = MiscUtils.getLogger();

    private final PlatformTransactionManager transactionManager;
    private final DocumentDao documentDao;
    private final CtlDocumentDao ctlDocumentDao;
    private final PatientLabRoutingDao patientLabRoutingDao;
    private final ProviderInboxRoutingDao providerInboxRoutingDao;
    private final ProviderLabRoutingDao providerLabRoutingDao;
    private final QueueDocumentLinkDao queueDocumentLinkDao;
    private final ProviderLabRouter providerLabRouter;
    private final SplitDocumentCreator splitDocumentCreator;

    /**
     * Functional seam for routing a split document through {@link ProviderLabRouting#routeMagic}.
     */
    @FunctionalInterface
    public interface ProviderLabRouter {
        void route(int documentNo, String providerNo, String labType);
    }

    /**
     * Functional seam for creating the split {@link EDoc} row via {@link EDocUtil#addDocumentSQL}.
     */
    @FunctionalInterface
    public interface SplitDocumentCreator {
        String persistSplitDocument(EDoc newDocument);
    }

    /**
     * Lock-scoped authorization callback invoked inside the {@code REQUIRES_NEW} transaction
     * immediately after acquiring the pessimistic database row lock.
     */
    @FunctionalInterface
    public interface TransactionalAuthorizationCheck {
        void verifyInsideTransaction();
    }

    /**
     * Outcome of transactional publication and commit.
     *
     * @param committed {@code true} when {@code STATUS_COMMITTED} was confirmed without uncertainty
     * @param publishedOnDisk {@code true} if on-disk publication occurred and was NOT compensated
     * @param uncertain {@code true} when commit outcome or rollback restoration is uncertain
     * @param newDocNum newly persisted document ID (non-null for {@link Operation#SPLIT})
     * @param resultRevision committed source revision (original SHA-256 for split, new SHA-256 for in-place)
     * @param resultPageCount committed page count
     * @param failure exception thrown during transaction execution, if any
     */
    public record CommitOutcome(
            boolean committed,
            boolean publishedOnDisk,
            boolean uncertain,
            Integer newDocNum,
            String resultRevision,
            int resultPageCount,
            Throwable failure) {
    }

    /**
     * Constructs the persistence service with Spring-managed collaborators.
     */
    @Autowired
    public StoredDocumentMutationPersistenceService(
            PlatformTransactionManager transactionManager,
            DocumentDao documentDao,
            CtlDocumentDao ctlDocumentDao,
            PatientLabRoutingDao patientLabRoutingDao,
            ProviderInboxRoutingDao providerInboxRoutingDao,
            ProviderLabRoutingDao providerLabRoutingDao,
            QueueDocumentLinkDao queueDocumentLinkDao) {
        this(
                transactionManager,
                documentDao,
                ctlDocumentDao,
                patientLabRoutingDao,
                providerInboxRoutingDao,
                providerLabRoutingDao,
                queueDocumentLinkDao,
                (docNo, provNo, labType) -> new ProviderLabRouting(providerLabRoutingDao, transactionManager)
                        .routeMagic(docNo, provNo, labType),
                EDocUtil::addDocumentSQL);
    }

    /**
     * Package-accessible constructor allowing deterministic unit test seams.
     */
    public StoredDocumentMutationPersistenceService(
            PlatformTransactionManager transactionManager,
            DocumentDao documentDao,
            CtlDocumentDao ctlDocumentDao,
            PatientLabRoutingDao patientLabRoutingDao,
            ProviderInboxRoutingDao providerInboxRoutingDao,
            ProviderLabRoutingDao providerLabRoutingDao,
            QueueDocumentLinkDao queueDocumentLinkDao,
            ProviderLabRouter providerLabRouter,
            SplitDocumentCreator splitDocumentCreator) {
        this.transactionManager = transactionManager;
        this.documentDao = documentDao;
        this.ctlDocumentDao = ctlDocumentDao;
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.providerInboxRoutingDao = providerInboxRoutingDao;
        this.providerLabRoutingDao = providerLabRoutingDao;
        this.queueDocumentLinkDao = queueDocumentLinkDao;
        this.providerLabRouter = providerLabRouter;
        this.splitDocumentCreator = splitDocumentCreator;
    }

    /**
     * Executes lock-scoped re-verification, atomic disk publication, and database updates
     * inside an isolated {@code PROPAGATION_REQUIRES_NEW} + {@code ISOLATION_READ_COMMITTED}
     * transaction.
     *
     * @param command validated mutation command
     * @param lease active mutation lease on the source PDF
     * @param documentDir validated {@code DOCUMENT_DIR}
     * @param staged prepared PDF staging output
     * @param authzCheck lock-scoped authorization check executed under the DB row lock
     * @return commit outcome distinguishing pre-publication failures, compensated rollbacks,
     *         confirmed commits, and uncertain post-publication failures
     */
    public CommitOutcome publishAndCommit(
            DocumentPageMutationCommand command,
            IncomingDocumentMutationLock.Lease lease,
            File documentDir,
            StagedPdfResult staged,
            TransactionalAuthorizationCheck authzCheck) {
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        txTemplate.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);

        MutableTxState state = new MutableTxState();
        Throwable failure = null;

        try {
            txTemplate.executeWithoutResult(status -> {
                if (!TransactionSynchronizationManager.isSynchronizationActive()) {
                    throw new IllegalStateException("Transaction synchronization must be active prior to publication");
                }
                Document lockedDoc = documentDao.findForPageMutation(command.documentId());
                if (lockedDoc == null || lockedDoc.getStatus() == 'D') {
                    throw new DocumentNotFoundException("Document is missing or deleted.");
                }
                verifyCanonicalIdentity(documentDir, lockedDoc, lease);
                authzCheck.verifyInsideTransaction();
                verifyRevisionMatch(lease.source().toPath(), command.sourceRevision());

                TransactionSynchronizationManager.registerSynchronization(
                        createPublicationSynchronization(command, lease, staged, state));

                if (command.operation().isInPlace()) {
                    publishInPlaceAndPersist(command, lease, staged, lockedDoc, state);
                } else {
                    publishSplitAndPersist(command, documentDir, lease, staged, lockedDoc, state);
                }
                recordChange(command, staged, state.newDocNum);
            });
        } catch (Throwable ex) {
            failure = unwrapIoFailure(ex);
        }

        boolean uncertain = state.uncertain || (state.publishedOnDisk && !state.committed);
        if (uncertain) {
            writeRecoveryMarkerQuietly(staged.stagingDir(), command);
            logger.error("Stored document page mutation outcome is uncertain after publication; recovery artifacts preserved");
        }

        return new CommitOutcome(
                state.committed && !uncertain,
                state.publishedOnDisk,
                uncertain,
                state.newDocNum,
                state.resultRevision,
                staged.resultPageCount(),
                failure);
    }

    /**
     * Records the change with the change itself, once for every patient the document is filed to: the pages it had
     * cannot be recovered from the document afterwards.
     */
    private void recordChange(DocumentPageMutationCommand command, StagedPdfResult staged, Integer newDocument) {
        boolean split = newDocument != null;
        // A split leaves the document as it was, so its page count is the same before and after.
        String detail = command.operation().methodName() + "; pages before: " + staged.sourcePageCount()
                + "; after: " + (split ? staged.sourcePageCount() : staged.resultPageCount())
                + (split ? "; new document: " + newDocument : "");
        for (String patient : patientsOf(command.documentId())) {
            LogAction.addLogStrict(command.loggedInInfo(), LogConst.UPDATE, LogConst.CON_DOCUMENT,
                    String.valueOf(command.documentId()), patient, detail);
            if (split) {
                LogAction.addLogStrict(command.loggedInInfo(), LogConst.ADD, LogConst.CON_DOCUMENT,
                        String.valueOf(newDocument), patient,
                        "split from document " + command.documentId() + "; pages: " + staged.resultPageCount());
            }
        }
    }

    /** Returns the patients a document is filed to, or one {@code null} for a document of no patient. */
    private Set<String> patientsOf(int document) {
        Set<String> patients = new LinkedHashSet<>();
        for (CtlDocument link : ctlDocumentDao.findByDocumentNoAndModule(document, MODULE_DEMOGRAPHIC)) {
            if (link.getId().getModuleId() > 0) patients.add(String.valueOf(link.getId().getModuleId()));
        }
        for (PatientLabRouting route : patientLabRoutingDao.findDocByDemographic(document)) {
            if (route.getDemographicNo() != null && route.getDemographicNo() > 0) {
                patients.add(String.valueOf(route.getDemographicNo()));
            }
        }
        if (patients.isEmpty()) patients.add(null);
        return patients;
    }

    private TransactionSynchronization createPublicationSynchronization(
            DocumentPageMutationCommand command,
            IncomingDocumentMutationLock.Lease lease,
            StagedPdfResult staged,
            MutableTxState state) {
        return new TransactionSynchronization() {
            @Override
            public void beforeCommit(boolean readOnly) {
                state.inCommitPhase = true;
            }

            @Override
            public void afterCompletion(int completionStatus) {
                if (completionStatus == STATUS_COMMITTED) {
                    state.committed = true;
                    return;
                }
                if (!state.publishedOnDisk) {
                    return;
                }
                if (completionStatus == STATUS_ROLLED_BACK && !state.inCommitPhase) {
                    try {
                        compensateOnDiskPublication(command, lease, staged, state);
                        state.publishedOnDisk = false;
                    } catch (IOException | RuntimeException compensationFailure) {
                        state.uncertain = true;
                        logger.error("Failed to compensate on-disk publication after transaction rollback");
                    }
                } else {
                    // STATUS_UNKNOWN or failure during/after commit phase.
                    state.uncertain = true;
                }
            }
        };
    }

    private void publishInPlaceAndPersist(
            DocumentPageMutationCommand command,
            IncomingDocumentMutationLock.Lease lease,
            StagedPdfResult staged,
            Document lockedDoc,
            MutableTxState state) {
        Path sourcePath = lease.source().toPath();
        Path backupPath = staged.stagingDir().resolve(BACKUP_PDF_NAME);
        try {
            preservePosixMetadata(sourcePath, staged.stagedFile());
            createBackup(sourcePath, backupPath);
            state.backupPath = backupPath;
            atomicReplace(staged.stagedFile(), sourcePath);
            // Strictly record post-publication state AFTER atomic replacement succeeds.
            state.publishedOnDisk = true;
        } catch (IOException ex) {
            throw new PublicationIoException(ex);
        }

        documentDao.updatePageCount(command.documentId(), staged.resultPageCount());
        lockedDoc.setNumberofpages(staged.resultPageCount());
        lockedDoc.setUpdatedatetime(new Date());
        documentDao.merge(lockedDoc);
        state.resultRevision = staged.stagedSha256();
    }

    private void publishSplitAndPersist(
            DocumentPageMutationCommand command,
            File documentDir,
            IncomingDocumentMutationLock.Lease lease,
            StagedPdfResult staged,
            Document lockedDoc,
            MutableTxState state) {
        String publishedFileName = generateSplitFileName();
        Path publishedPath = PathValidationUtils.validateGeneratedChildPath(publishedFileName, documentDir).toPath();
        try {
            preservePosixMetadata(lease.source().toPath(), staged.stagedFile());
            Files.createLink(publishedPath, staged.stagedFile());
            state.publishedSplitPath = publishedPath;
            // Strictly record post-publication state AFTER atomic hard-link creation succeeds.
            state.publishedOnDisk = true;
        } catch (UnsupportedOperationException unsupported) {
            throw new PublicationIoException(
                    new IOException("Document storage does not support atomic link publication", unsupported));
        } catch (IOException ex) {
            throw new PublicationIoException(ex);
        }

        CtlDocument primaryLink = ctlDocumentDao.getCtrlDocument(command.documentId());
        String primaryModule = (primaryLink != null && primaryLink.getId() != null
                && primaryLink.getId().getModule() != null && !primaryLink.getId().getModule().isBlank())
                ? primaryLink.getId().getModule()
                : MODULE_DEMOGRAPHIC;
        String primaryModuleId = (primaryLink != null && primaryLink.getId() != null
                && primaryLink.getId().getModuleId() != null)
                ? String.valueOf(primaryLink.getId().getModuleId())
                : "-1";

        String actingProvider = command.loggedInInfo().getLoggedInProviderNo();
        // The new document is dated today, not with the source's date (FR-SPL-6).
        String obsDate = LocalDate.now().toString();

        EDoc splitDoc = new EDoc(
                "",
                "",
                publishedFileName,
                "",
                actingProvider,
                lockedDoc.getDoccreator(),
                "",
                'A',
                obsDate,
                "",
                "",
                primaryModule,
                primaryModuleId,
                false);
        Date now = new Date();
        splitDoc.setDateTimeStamp(EDocUtil.getDmsDateTime());
        splitDoc.setDateTimeStampAsDate(now);
        splitDoc.setContentDateTime(now);
        splitDoc.setDocPublic("0");
        splitDoc.setContentType(PDF_CONTENT_TYPE);
        splitDoc.setNumberOfPages(staged.resultPageCount());
        if (lockedDoc.getProgramId() != null) {
            splitDoc.setProgramId(lockedDoc.getProgramId());
        }
        splitDoc.setRestrictToProgram(Boolean.TRUE.equals(lockedDoc.isRestrictToProgram()));

        String createdDocNoStr = splitDocumentCreator.persistSplitDocument(splitDoc);
        if (createdDocNoStr == null || createdDocNoStr.isBlank()) {
            throw new IllegalStateException("Split document creation returned no document number");
        }
        int createdDocNo = Integer.parseInt(createdDocNoStr);

        copyCtlDocumentLinks(command.documentId(), createdDocNo, primaryLink);
        copyProviderInboxRoutings(command.documentId(), createdDocNo, actingProvider);
        queueDocumentLinkDao.addActiveQueueDocumentLink(Integer.parseInt(command.queueId()), createdDocNo);
        copyProviderLabRoutings(command.documentId(), createdDocNo);
        copyPatientLabRoutings(command.documentId(), createdDocNo);

        state.newDocNum = createdDocNo;
        state.resultRevision = command.sourceRevision();
    }

    private void copyCtlDocumentLinks(int sourceDocId, int createdDocNo, CtlDocument primaryLink) {
        Set<String> mergedKeys = new LinkedHashSet<>();
        if (primaryLink != null && primaryLink.getId() != null
                && primaryLink.getId().getModule() != null && primaryLink.getId().getModuleId() != null) {
            CtlDocument copy = new CtlDocument();
            copy.setId(new CtlDocumentPK(
                    primaryLink.getId().getModule(),
                    primaryLink.getId().getModuleId(),
                    createdDocNo));
            copy.setStatus(primaryLink.getStatus());
            ctlDocumentDao.merge(copy);
            mergedKeys.add(primaryLink.getId().getModule() + ":" + primaryLink.getId().getModuleId());
        }

        List<CtlDocument> demoLinks = ctlDocumentDao.findByDocumentNoAndModule(sourceDocId, MODULE_DEMOGRAPHIC);
        if (demoLinks != null) {
            for (CtlDocument link : demoLinks) {
                if (link == null || link.getId() == null || link.getId().getModuleId() == null) {
                    continue;
                }
                String key = MODULE_DEMOGRAPHIC + ":" + link.getId().getModuleId();
                if (mergedKeys.add(key)) {
                    CtlDocument copy = new CtlDocument();
                    copy.setId(new CtlDocumentPK(MODULE_DEMOGRAPHIC, link.getId().getModuleId(), createdDocNo));
                    copy.setStatus(link.getStatus());
                    ctlDocumentDao.merge(copy);
                }
            }
        }
    }

    private void copyProviderInboxRoutings(int sourceDocId, int createdDocNo, String actingProvider) {
        Set<String> recipients = new LinkedHashSet<>();
        List<ProviderInboxItem> existingItems =
                providerInboxRoutingDao.getProvidersWithRoutingForDocument(LAB_TYPE_DOC, sourceDocId);
        if (existingItems != null) {
            for (ProviderInboxItem item : existingItems) {
                if (item != null && item.getProviderNo() != null && !item.getProviderNo().isBlank()) {
                    recipients.add(item.getProviderNo());
                }
            }
        }
        if (actingProvider != null && !actingProvider.isBlank()) {
            recipients.add(actingProvider);
        }
        for (String providerNo : recipients) {
            providerInboxRoutingDao.addToProviderInboxStrict(providerNo, createdDocNo, LAB_TYPE_DOC);
        }
    }

    private void copyProviderLabRoutings(int sourceDocId, int createdDocNo) {
        if (providerLabRoutingDao == null) {
            return;
        }
        List<ProviderLabRoutingModel> routes =
                providerLabRoutingDao.findAllLabRoutingByIdandType(sourceDocId, LAB_TYPE_DOC);
        if (routes == null || routes.isEmpty()) {
            return;
        }
        Set<String> providers = new LinkedHashSet<>();
        for (ProviderLabRoutingModel route : routes) {
            if (route != null && route.getProviderNo() != null && !route.getProviderNo().isBlank()) {
                providers.add(route.getProviderNo());
            }
        }
        for (String providerNo : providers) {
            providerLabRouter.route(createdDocNo, providerNo, LAB_TYPE_DOC);
        }
    }

    private void copyPatientLabRoutings(int sourceDocId, int createdDocNo) {
        List<PatientLabRouting> routes = patientLabRoutingDao.findDocByDemographic(sourceDocId);
        if (routes == null || routes.isEmpty()) {
            return;
        }
        Set<Integer> seenDemographics = new LinkedHashSet<>();
        Date now = new Date();
        for (PatientLabRouting route : routes) {
            if (route == null || route.getDemographicNo() == null) {
                continue;
            }
            if (seenDemographics.add(route.getDemographicNo())) {
                PatientLabRouting copy = new PatientLabRouting();
                copy.setDemographicNo(route.getDemographicNo());
                copy.setLabNo(createdDocNo);
                copy.setLabType(LAB_TYPE_DOC);
                copy.setDateModified(now);
                patientLabRoutingDao.persist(copy);
            }
        }
    }

    private void compensateOnDiskPublication(
            DocumentPageMutationCommand command,
            IncomingDocumentMutationLock.Lease lease,
            StagedPdfResult staged,
            MutableTxState state) throws IOException {
        if (command.operation().isInPlace()) {
            if (state.backupPath == null || !Files.exists(state.backupPath, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Backup file unavailable for rollback compensation");
            }
            atomicReplace(state.backupPath, lease.source().toPath());
        } else {
            if (state.publishedSplitPath != null
                    && Files.isRegularFile(state.publishedSplitPath, LinkOption.NOFOLLOW_LINKS)
                    && Files.isSameFile(state.publishedSplitPath, staged.stagedFile())) {
                Files.delete(state.publishedSplitPath);
            }
        }
    }

    private void verifyCanonicalIdentity(
            File documentDir, Document doc, IncomingDocumentMutationLock.Lease lease) {
        if (doc.getDocfilename() == null || doc.getDocfilename().isBlank()) {
            throw new SecurityException("Document filename missing under mutation lock");
        }
        try {
            File current = StoredDocumentRevision.resolveStoredChild(documentDir, doc.getDocfilename())
                    .getCanonicalFile();
            if (!lease.source().equals(current)) {
                throw new SecurityException("Document canonical file identity changed");
            }
        } catch (IOException ex) {
            throw new SecurityException("Unable to verify canonical file identity", ex);
        }
    }

    private void verifyRevisionMatch(Path sourcePath, String clientRevision) {
        try {
            StoredDocumentRevision.requireMatch(sourcePath, clientRevision);
        } catch (IOException ex) {
            throw new PublicationIoException(ex);
        }
    }

    private void preservePosixMetadata(Path sourcePath, Path stagedFile) throws IOException {
        PosixFileAttributeView sourceView =
                Files.getFileAttributeView(sourcePath, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (sourceView == null) {
            return;
        }
        try {
            PosixFileAttributes sourceAttrs = sourceView.readAttributes();
            PosixFileAttributeView stagedView =
                    Files.getFileAttributeView(stagedFile, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
            if (stagedView == null) {
                throw new IOException("Staged file cannot preserve POSIX metadata");
            }
            stagedView.setPermissions(sourceAttrs.permissions());
            PosixFileAttributes stagedAttrs = stagedView.readAttributes();
            if (!Objects.equals(stagedAttrs.group(), sourceAttrs.group())) {
                stagedView.setGroup(sourceAttrs.group());
            }
            if (!Objects.equals(stagedAttrs.owner(), sourceAttrs.owner())) {
                stagedView.setOwner(sourceAttrs.owner());
            }
        } catch (UnsupportedOperationException nonPosix) {
            // Non-POSIX filesystem; continue safely.
        }
    }

    private void createBackup(Path sourcePath, Path backupPath) throws IOException {
        try {
            Files.createLink(backupPath, sourcePath);
        } catch (UnsupportedOperationException unsupported) {
            Files.copy(sourcePath, backupPath, StandardCopyOption.COPY_ATTRIBUTES, LinkOption.NOFOLLOW_LINKS);
        }
    }

    private void atomicReplace(Path replacement, Path target) throws IOException {
        Files.move(replacement, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private String generateSplitFileName() {
        return "split-" + UUID.randomUUID() + ".pdf";
    }

    @SuppressFBWarnings(
            value = "PATH_TRAVERSAL_IN",
            justification = "Recovery marker is written using a constant filename inside the private staging directory")
    private void writeRecoveryMarkerQuietly(Path stagingDir, DocumentPageMutationCommand command) {
        if (stagingDir == null || !Files.isDirectory(stagingDir, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        Path marker = stagingDir.resolve(RECOVERY_MARKER_NAME);
        String body = "status=UNCERTAIN\n"
                + "operation=" + command.operation().methodName() + "\n"
                + "documentId=" + command.documentId() + "\n"
                + "recordedAt=" + Instant.now() + "\n";
        try {
            try {
                Files.createFile(marker, PosixFilePermissions.asFileAttribute(OWNER_FILE_PERMISSIONS));
            } catch (UnsupportedOperationException nonPosix) {
                Files.createFile(marker);
            }
            try (OutputStream out = Files.newOutputStream(
                    marker, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }
        } catch (IOException | RuntimeException ex) {
            logger.error("Failed to create exclusive recovery marker inside mutation staging directory");
        }
    }

    private Throwable unwrapIoFailure(Throwable ex) {
        if (ex instanceof PublicationIoException wrapped) {
            return wrapped.getCause();
        }
        return ex;
    }

    private static final class MutableTxState {
        private boolean publishedOnDisk;
        private boolean inCommitPhase;
        private boolean committed;
        private boolean uncertain;
        private Path backupPath;
        private Path publishedSplitPath;
        private Integer newDocNum;
        private String resultRevision;
    }

    private static final class PublicationIoException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        private PublicationIoException(IOException cause) {
            super(cause);
        }
    }
}

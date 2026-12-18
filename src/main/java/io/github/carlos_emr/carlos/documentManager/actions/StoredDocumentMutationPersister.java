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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFileAttributes;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.CarlosProperties;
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
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision;
import io.github.carlos_emr.carlos.lab.ca.all.upload.ProviderLabRouting;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Executes the strict 6-step {@code PROPAGATION_REQUIRES_NEW} + {@code ISOLATION_READ_COMMITTED}
 * atomic disk publication and database persistence protocol for stored-document page mutations.
 *
 * @since 2026-12-18
 */
@Service
public class StoredDocumentMutationPersister {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final DateTimeFormatter ISO_DATE = DateTimeFormatter.ISO_LOCAL_DATE;

    private final SecurityInfoManager securityInfoManager;
    private final DocumentDao documentDao;
    private final CtlDocumentDao ctlDocumentDao;
    private final PatientLabRoutingDao patientLabRoutingDao;
    private final ProviderInboxRoutingDao providerInboxRoutingDao;
    private final ProviderLabRoutingDao providerLabRoutingDao;
    private final QueueDocumentLinkDao queueDocumentLinkDao;
    private final PlatformTransactionManager transactionManager;

    /** Result of a confirmed persisted mutation. */
    public record PersistenceOutcome(
            int documentId,
            Integer newDocNum,
            String sourceRevision,
            int pageCount) {
    }

    /** Signals a missing or soft-deleted document (HTTP 404). */
    public static final class DocumentNotFoundException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public DocumentNotFoundException(String message) {
            super(message);
        }
    }

    /** Signals an uncertain post-publication commit or rollback restoration failure (HTTP 500, accepted=true). */
    public static final class PostMutationFailureException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public PostMutationFailureException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    @Autowired
    public StoredDocumentMutationPersister(
            SecurityInfoManager securityInfoManager,
            DocumentDao documentDao,
            CtlDocumentDao ctlDocumentDao,
            PatientLabRoutingDao patientLabRoutingDao,
            ProviderInboxRoutingDao providerInboxRoutingDao,
            ProviderLabRoutingDao providerLabRoutingDao,
            QueueDocumentLinkDao queueDocumentLinkDao,
            PlatformTransactionManager transactionManager) {
        this.securityInfoManager = securityInfoManager;
        this.documentDao = documentDao;
        this.ctlDocumentDao = ctlDocumentDao;
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.providerInboxRoutingDao = providerInboxRoutingDao;
        this.providerLabRoutingDao = providerLabRoutingDao;
        this.queueDocumentLinkDao = queueDocumentLinkDao;
        this.transactionManager = transactionManager;
    }

    /**
     * Enforces complete document mutation authorization (called at all 3 authorization points).
     */
    public void authorizeDocumentMutation(
            LoggedInInfo loggedInInfo,
            int documentId,
            StoredDocumentPdfStagingService.MutationKind kind,
            String targetQueueId) {
        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }
        IncomingDocumentCapacityResponse.requireRefileSourceAccess(securityInfoManager, loggedInInfo, documentId);
        if (kind == StoredDocumentPdfStagingService.MutationKind.SPLIT) {
            IncomingDocumentCapacityResponse.requireQueueAccess(securityInfoManager, loggedInInfo, targetQueueId);
        }

        Set<Integer> linkedPatients = collectPositiveLinkedDemographics(documentId);
        if (!linkedPatients.isEmpty()) {
            boolean allowUpdate = CarlosProperties.getInstance()
                    .getBooleanProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "true");
            if (!allowUpdate) {
                throw new SecurityException("Updating assigned document content is disabled.");
            }
            for (Integer demoNo : linkedPatients) {
                if (!securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demoNo)
                        || !securityInfoManager.hasPrivilege(
                                loggedInInfo, "_edoc", SecurityInfoManager.WRITE, Integer.toString(demoNo))) {
                    throw new SecurityException("missing required sec object (_edoc)");
                }
            }
        }
    }

    /**
     * Executes the strict 6-step atomic publication and DB persistence transaction.
     */
    public PersistenceOutcome publishAndPersist(
            LoggedInInfo loggedInInfo,
            int documentId,
            StoredDocumentPdfStagingService.MutationKind kind,
            String observedRevision,
            String targetQueueId,
            File documentDir,
            File leasedSource,
            StoredDocumentPdfStagingService.StagedPdf staged,
            AtomicBoolean postMutationEntered) {

        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);

        AtomicBoolean commitPhaseReached = new AtomicBoolean(false);
        AtomicBoolean completionUncertain = new AtomicBoolean(false);
        AtomicBoolean rollbackRestoreFailed = new AtomicBoolean(false);

        final Path[] publishedTargetRef = new Path[1];
        final Path[] backupLinkRef = new Path[1];
        final Path[] publishedLinkRef = new Path[1];

        PersistenceOutcome outcome;
        try {
            outcome = tx.execute(status -> {
                // Step 1: Lock source row & verify canonical file identity.
                Document lockedDoc = documentDao.findForPageMutation(documentId);
                if (lockedDoc == null || lockedDoc.getStatus() == 'D') {
                    throw new DocumentNotFoundException("Document not found.");
                }
                String docFilename = lockedDoc.getDocfilename();
                if (docFilename == null || docFilename.isBlank()) {
                    throw new DocumentNotFoundException("Document source file is missing.");
                }
                File resolved = StoredDocumentRevision.resolveStoredChild(documentDir, docFilename);
                try {
                    if (!Files.exists(resolved.toPath())
                            || !Files.isSameFile(resolved.toPath(), leasedSource.toPath())) {
                        throw new SecurityException("Document file identity changed.");
                    }
                } catch (NoSuchFileException missing) {
                    throw new DocumentNotFoundException("Document source file is missing.");
                } catch (IOException ex) {
                    throw new IllegalStateException("Unable to verify canonical document identity.", ex);
                }

                // Step 2: Lock-scoped authorization and optimistic SHA-256 revision check.
                authorizeDocumentMutation(loggedInInfo, documentId, kind, targetQueueId);
                try {
                    StoredDocumentRevision.requireMatch(resolved.toPath(), observedRevision);
                } catch (NoSuchFileException missing) {
                    throw new DocumentNotFoundException("Document source file is missing.");
                } catch (IOException ex) {
                    throw new IllegalStateException("Unable to verify source document revision.", ex);
                }

                // Step 3: Assert active synchronization and register rollback/commit compensation BEFORE touching disk.
                if (!TransactionSynchronizationManager.isSynchronizationActive()) {
                    throw new IllegalStateException("Transaction synchronization is not active.");
                }
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void beforeCommit(boolean readOnly) {
                        commitPhaseReached.set(true);
                    }

                    @Override
                    public void afterCompletion(int completionStatus) {
                        if (completionStatus == TransactionSynchronization.STATUS_COMMITTED) {
                            return;
                        }
                        if (!postMutationEntered.get()) {
                            return;
                        }
                        if (completionStatus == TransactionSynchronization.STATUS_ROLLED_BACK
                                && !commitPhaseReached.get()) {
                            boolean restored = compensateDiskPublication(
                                    kind.isInPlace(),
                                    publishedTargetRef[0],
                                    backupLinkRef[0],
                                    publishedLinkRef[0]);
                            if (restored) {
                                postMutationEntered.set(false);
                            } else {
                                rollbackRestoreFailed.set(true);
                                writeRecoveryMarker(staged, publishedTargetRef[0], kind.isInPlace());
                            }
                        } else {
                            completionUncertain.set(true);
                            writeRecoveryMarker(staged, publishedTargetRef[0], kind.isInPlace());
                        }
                    }
                });

                // Step 4: Atomic disk publication — mark postMutationEntered strictly AFTER disk call returns.
                Path targetPath;
                try {
                    if (kind.isInPlace()) {
                        targetPath = resolved.toPath();
                        preservePosixAttributesIfSupported(targetPath, staged.outputFile());
                        Path backupLink = staged.stagingDir().resolve("backup-" + UUID.randomUUID() + ".pdf");
                        Path publishedLink = staged.stagingDir().resolve("published-" + UUID.randomUUID() + ".pdf");
                        Files.createLink(backupLink, targetPath);
                        Files.createLink(publishedLink, staged.outputFile());
                        backupLinkRef[0] = backupLink;
                        publishedLinkRef[0] = publishedLink;
                        publishedTargetRef[0] = targetPath;
                        Files.move(
                                staged.outputFile(),
                                targetPath,
                                StandardCopyOption.ATOMIC_MOVE,
                                StandardCopyOption.REPLACE_EXISTING);
                    } else {
                        String splitName = "split-" + UUID.randomUUID() + ".pdf";
                        targetPath = documentDir.toPath().resolve(splitName);
                        Path publishedLink = staged.stagingDir().resolve("published-" + UUID.randomUUID() + ".pdf");
                        Files.createLink(publishedLink, staged.outputFile());
                        publishedLinkRef[0] = publishedLink;
                        publishedTargetRef[0] = targetPath;
                        Files.createLink(targetPath, staged.outputFile());
                    }
                } catch (IOException ex) {
                    throw new IllegalStateException("Atomic disk publication failed.", ex);
                }
                postMutationEntered.set(true);

                // Step 5: Database persistence.
                if (kind.isInPlace()) {
                    documentDao.updatePageCount(documentId, staged.resultingPageCount());
                    lockedDoc.setNumberofpages(staged.resultingPageCount());
                    lockedDoc.setUpdatedatetime(new Date());
                    documentDao.merge(lockedDoc);
                    return new PersistenceOutcome(
                            documentId, null, staged.newSha256(), staged.resultingPageCount());
                } else {
                    int newDocNum = persistSplitDocument(
                            loggedInInfo, lockedDoc, targetPath.getFileName().toString(),
                            staged.resultingPageCount(), targetQueueId);
                    return new PersistenceOutcome(
                            documentId, newDocNum, observedRevision, staged.resultingPageCount());
                }
            });
        } catch (RuntimeException ex) {
            if (postMutationEntered.get() || completionUncertain.get() || rollbackRestoreFailed.get()) {
                writeRecoveryMarker(staged, publishedTargetRef[0], kind.isInPlace());
                throw new PostMutationFailureException(
                        "Stored document mutation outcome could not be confirmed after publication.", ex);
            }
            throw ex;
        }

        if (completionUncertain.get() || rollbackRestoreFailed.get()) {
            writeRecoveryMarker(staged, publishedTargetRef[0], kind.isInPlace());
            throw new PostMutationFailureException(
                    "Stored document mutation outcome could not be confirmed.", null);
        }
        return outcome;
    }

    private int persistSplitDocument(
            LoggedInInfo loggedInInfo,
            Document sourceDoc,
            String splitFileName,
            int pageCount,
            String targetQueueId) {
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        EDoc splitDoc = new EDoc(
                "",
                "",
                splitFileName,
                "",
                providerNo,
                providerNo,
                "",
                'A',
                LocalDate.now().format(ISO_DATE),
                "",
                "",
                "demographic",
                "-1",
                false);
        splitDoc.setFileName(splitFileName);
        splitDoc.setDescription("");
        splitDoc.setType("");
        splitDoc.setSource("");
        splitDoc.setDocPublic("0");
        splitDoc.setContentType("application/pdf");
        splitDoc.setNumberOfPages(pageCount);
        splitDoc.setProgramId(sourceDoc.getProgramId());
        splitDoc.setRestrictToProgram(Boolean.TRUE.equals(sourceDoc.isRestrictToProgram()));

        String newDocIdStr = EDocUtil.addDocumentSQL(splitDoc);
        int newDocNum = Integer.parseInt(newDocIdStr.trim());
        int sourceDocId = sourceDoc.getDocumentNo();

        // Copy ProviderInboxRouting rows + acting provider via strict add.
        Set<String> inboxProviders = new LinkedHashSet<>();
        List<ProviderInboxItem> existingInbox =
                providerInboxRoutingDao.getProvidersWithRoutingForDocument("DOC", sourceDocId);
        if (existingInbox != null) {
            for (ProviderInboxItem item : existingInbox) {
                if (item != null && item.getProviderNo() != null && !item.getProviderNo().isBlank()) {
                    inboxProviders.add(item.getProviderNo());
                }
            }
        }
        if (providerNo != null && !providerNo.isBlank()) {
            inboxProviders.add(providerNo);
        }
        for (String prov : inboxProviders) {
            providerInboxRoutingDao.addToProviderInboxStrict(prov, newDocNum, "DOC");
        }

        // Link active queue.
        int queueId = Integer.parseInt(targetQueueId.trim());
        queueDocumentLinkDao.addActiveQueueDocumentLink(queueId, newDocNum);

        // Copy first ProviderLabRouting when present.
        ProviderLabRoutingModel labRouting = providerLabRoutingDao.findByLabNoAndLabType(sourceDocId, "DOC");
        if (labRouting != null && labRouting.getProviderNo() != null && !labRouting.getProviderNo().isBlank()) {
            new ProviderLabRouting().routeMagic(newDocNum, labRouting.getProviderNo(), "DOC");
        }

        // Copy deduplicated PatientLabRouting rows (labType = "DOC").
        Set<Integer> copiedPatients = new LinkedHashSet<>();
        List<PatientLabRouting> existingPatientRoutes = patientLabRoutingDao.findDocByDemographic(sourceDocId);
        if (existingPatientRoutes != null) {
            for (PatientLabRouting plr : existingPatientRoutes) {
                if (plr != null && plr.getDemographicNo() != null && copiedPatients.add(plr.getDemographicNo())) {
                    PatientLabRouting copy = new PatientLabRouting();
                    copy.setDemographicNo(plr.getDemographicNo());
                    copy.setLabNo(newDocNum);
                    copy.setLabType("DOC");
                    patientLabRoutingDao.persist(copy);
                }
            }
        }

        // Copy primary CtlDocument link preserving (module, moduleId, status) and all demographic links.
        Set<String> copiedCtlKeys = new LinkedHashSet<>();
        CtlDocument primaryCtl = ctlDocumentDao.getCtrlDocument(sourceDocId);
        if (primaryCtl != null && primaryCtl.getId() != null) {
            mergeCtlDocumentCopy(primaryCtl, newDocNum, copiedCtlKeys);
        }
        List<CtlDocument> demoCtls = ctlDocumentDao.findByDocumentNoAndModule(sourceDocId, "demographic");
        if (demoCtls != null) {
            for (CtlDocument ctl : demoCtls) {
                if (ctl != null && ctl.getId() != null) {
                    mergeCtlDocumentCopy(ctl, newDocNum, copiedCtlKeys);
                }
            }
        }

        return newDocNum;
    }

    private void mergeCtlDocumentCopy(CtlDocument sourceCtl, int newDocNum, Set<String> copiedKeys) {
        String module = sourceCtl.getId().getModule();
        Integer moduleId = sourceCtl.getId().getModuleId();
        String key = module + ":" + moduleId;
        if (!copiedKeys.add(key)) {
            return;
        }
        CtlDocument copy = new CtlDocument();
        CtlDocumentPK pk = new CtlDocumentPK();
        pk.setDocumentNo(newDocNum);
        pk.setModule(module);
        pk.setModuleId(moduleId);
        copy.setId(pk);
        copy.setStatus(sourceCtl.getStatus());
        ctlDocumentDao.merge(copy);
    }

    private Set<Integer> collectPositiveLinkedDemographics(int documentId) {
        Set<Integer> patients = new LinkedHashSet<>();
        List<CtlDocument> ctlDocs = ctlDocumentDao.findByDocumentNoAndModule(documentId, "demographic");
        if (ctlDocs != null) {
            for (CtlDocument ctl : ctlDocs) {
                if (ctl != null && ctl.getId() != null
                        && ctl.getId().getModuleId() != null && ctl.getId().getModuleId() > 0) {
                    patients.add(ctl.getId().getModuleId());
                }
            }
        }
        List<PatientLabRouting> labRoutes = patientLabRoutingDao.findDocByDemographic(documentId);
        if (labRoutes != null) {
            for (PatientLabRouting route : labRoutes) {
                if (route != null && route.getDemographicNo() != null && route.getDemographicNo() > 0) {
                    patients.add(route.getDemographicNo());
                }
            }
        }
        return patients;
    }

    private static void preservePosixAttributesIfSupported(Path existingTarget, Path stagedOutput)
            throws IOException {
        PosixFileAttributeView targetView =
                Files.getFileAttributeView(existingTarget, PosixFileAttributeView.class);
        PosixFileAttributeView stagedView =
                Files.getFileAttributeView(stagedOutput, PosixFileAttributeView.class);
        if (targetView == null || stagedView == null) {
            return;
        }
        try {
            PosixFileAttributes attrs = targetView.readAttributes();
            stagedView.setPermissions(attrs.permissions());
            try {
                stagedView.setOwner(attrs.owner());
                stagedView.setGroup(attrs.group());
            } catch (IOException | UnsupportedOperationException ownershipEx) {
                // Non-root processes cannot chown to another UID; preserve permissions and log if owner differs.
                if (!attrs.owner().equals(stagedView.readAttributes().owner())) {
                    throw new IOException("Unable to preserve POSIX file ownership", ownershipEx);
                }
            }
        } catch (UnsupportedOperationException nonPosix) {
            LOGGER.debug("Non-POSIX filesystem; skipping POSIX attribute preservation");
        }
    }

    private static boolean compensateDiskPublication(
            boolean inPlace, Path target, Path backupLink, Path publishedLink) {
        if (target == null || publishedLink == null) {
            return false;
        }
        try {
            if (!Files.exists(target) || !Files.isSameFile(target, publishedLink)) {
                return false;
            }
            if (inPlace) {
                if (backupLink == null || !Files.exists(backupLink)) {
                    return false;
                }
                Files.move(backupLink, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                return true;
            }
            Files.deleteIfExists(target);
            return true;
        } catch (IOException ex) {
            LOGGER.error("Rollback compensation failed for stored document mutation ({})", ex.getClass().getName());
            return false;
        }
    }

    private static void writeRecoveryMarker(
            StoredDocumentPdfStagingService.StagedPdf staged, Path target, boolean replacement) {
        staged.markRetainForRecovery();
        try {
            Path marker = staged.stagingDir().resolve("recovery-marker-" + UUID.randomUUID() + ".txt");
            String targetName = target == null || target.getFileName() == null
                    ? "unknown" : target.getFileName().toString();
            String content = "target=" + targetName + "\nreplacement=" + replacement + "\n";
            Files.writeString(
                    marker, content, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            LOGGER.error("Uncertain stored-document mutation retained staging directory with recovery marker");
        } catch (IOException ex) {
            LOGGER.error("Failed to write uncertain-commit recovery marker ({})", ex.getClass().getName());
        }
    }
}

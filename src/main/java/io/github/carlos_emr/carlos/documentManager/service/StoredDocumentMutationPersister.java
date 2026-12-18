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
package io.github.carlos_emr.carlos.documentManager.service;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFileAttributes;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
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
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentMutationLock;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision;
import io.github.carlos_emr.carlos.lab.ca.all.upload.ProviderLabRouting;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Clean-room transactional persister enforcing triple authorization, canonical file identity
 * verification, atomic publication, rollback restoration, and uncertain-commit recovery for
 * stored document mutations.
 *
 * @since 2026-12-18
 */
public class StoredDocumentMutationPersister {

    private static final Logger logger = MiscUtils.getLogger();
    private static final DateTimeFormatter ISO_DATE = DateTimeFormatter.ISO_LOCAL_DATE;

    private final SecurityInfoManager securityInfoManager;
    private final DocumentDao documentDao;
    private final CtlDocumentDao ctlDocumentDao;
    private final PatientLabRoutingDao patientLabRoutingDao;
    private final QueueDocumentLinkDao queueDocumentLinkDao;
    private final ProviderInboxRoutingDao providerInboxRoutingDao;
    private final ProviderLabRoutingDao providerLabRoutingDao;
    private final PlatformTransactionManager transactionManager;

    public StoredDocumentMutationPersister(
            SecurityInfoManager securityInfoManager,
            DocumentDao documentDao,
            CtlDocumentDao ctlDocumentDao,
            PatientLabRoutingDao patientLabRoutingDao,
            QueueDocumentLinkDao queueDocumentLinkDao,
            ProviderInboxRoutingDao providerInboxRoutingDao,
            ProviderLabRoutingDao providerLabRoutingDao,
            PlatformTransactionManager transactionManager) {
        this.securityInfoManager = securityInfoManager;
        this.documentDao = documentDao;
        this.ctlDocumentDao = ctlDocumentDao;
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.queueDocumentLinkDao = queueDocumentLinkDao;
        this.providerInboxRoutingDao = providerInboxRoutingDao;
        this.providerLabRoutingDao = providerLabRoutingDao;
        this.transactionManager = transactionManager;
    }

    /**
     * Tracks whether file publication has begun and whether a commit outcome became uncertain.
     */
    public static final class MutationTracker {
        private boolean mutationStarted;
        private boolean commitStarted;
        private boolean uncertain;
        private String publishedFileName;

        public boolean isMutationStarted() {
            return mutationStarted;
        }

        public boolean isUncertain() {
            return uncertain;
        }

        void markMutationStarted(String targetFileName) {
            this.mutationStarted = true;
            this.publishedFileName = targetFileName;
        }

        void markCommitStarted() {
            this.commitStarted = true;
        }

        void clearMutationStartedAfterRollback() {
            this.mutationStarted = false;
        }

        void markUncertain(StoredDocumentPdfStagingService.StagedPdfMutation staged, boolean replacement) {
            this.uncertain = true;
            this.mutationStarted = true;
            staged.markUncertain(publishedFileName, replacement);
        }
    }

    /**
     * Result of a committed document mutation.
     */
    public record PersistenceOutcome(Integer newDocNum, int pageCount, String resultingRevision) {
    }

    /**
     * Enforces document write privilege, queue/source access, {@code ALLOW_UPDATE_DOCUMENT_CONTENT}
     * on assigned documents, and per-patient write authorization across both {@code ctl_document}
     * and {@code patientLabRouting}.
     */
    public void authorizeDocumentMutation(LoggedInInfo loggedInInfo, int documentNo) {
        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }
        IncomingDocumentCapacityResponse.requireRefileSourceAccess(
                securityInfoManager, loggedInInfo, documentNo);

        Set<Integer> linkedPatients = new LinkedHashSet<>();
        List<CtlDocument> ctlLinks = ctlDocumentDao.findByDocumentNoAndModule(documentNo, "demographic");
        if (ctlLinks != null) {
            for (CtlDocument link : ctlLinks) {
                if (link != null && link.getId() != null && link.getId().getModuleId() != null
                        && link.getId().getModuleId() > 0) {
                    linkedPatients.add(link.getId().getModuleId());
                }
            }
        }
        List<PatientLabRouting> labRoutes = patientLabRoutingDao.findDocByDemographic(documentNo);
        if (labRoutes != null) {
            for (PatientLabRouting route : labRoutes) {
                if (route != null && route.getDemographicNo() != null && route.getDemographicNo() > 0) {
                    linkedPatients.add(route.getDemographicNo());
                }
            }
        }

        if (!linkedPatients.isEmpty()) {
            boolean allowUpdateAssigned = CarlosProperties.getInstance()
                    .getBooleanProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "true");
            if (!allowUpdateAssigned) {
                throw new SecurityException("Modifying assigned document content is disabled");
            }
            for (Integer patientId : linkedPatients) {
                if (!securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, patientId)
                        || !securityInfoManager.hasPrivilege(
                                loggedInInfo, "_edoc", "w", String.valueOf(patientId))) {
                    throw new SecurityException("Patient document write access denied");
                }
            }
        }
    }

    /**
     * Persists a split or in-place mutation inside a {@code REQUIRES_NEW} / {@code READ_COMMITTED}
     * transaction with canonical identity checks, revision guard, and rollback/uncertain handling.
     */
    @SuppressFBWarnings(
            value = "PATH_TRAVERSAL_IN",
            justification = "All document paths are validated inside DOCUMENT_DIR via StoredDocumentRevision.resolveStoredChild and PathValidationUtils.validateGeneratedChildPath")
    public PersistenceOutcome persistMutation(
            LoggedInInfo loggedInInfo,
            int sourceNo,
            int targetQueueId,
            File documentDir,
            IncomingDocumentMutationLock.Lease lease,
            StoredDocumentPdfStagingService.Operation operation,
            StoredDocumentPdfStagingService.StagedPdfMutation staged,
            MutationTracker tracker) throws IOException {
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        txTemplate.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);

        try {
            return txTemplate.execute(status -> {
                try {
                    return executeInsideTransaction(
                            loggedInInfo, sourceNo, targetQueueId, documentDir, lease, operation, staged, tracker);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        } catch (UncheckedIOException wrapped) {
            if (tracker.isMutationStarted() && !tracker.isUncertain()) {
                tracker.markUncertain(staged, operation.isInPlace());
            }
            throw wrapped.getCause();
        } catch (RuntimeException | Error failure) {
            if (tracker.isMutationStarted() && !tracker.isUncertain()) {
                tracker.markUncertain(staged, operation.isInPlace());
            }
            throw failure;
        }
    }

    private PersistenceOutcome executeInsideTransaction(
            LoggedInInfo loggedInInfo,
            int sourceNo,
            int targetQueueId,
            File documentDir,
            IncomingDocumentMutationLock.Lease lease,
            StoredDocumentPdfStagingService.Operation operation,
            StoredDocumentPdfStagingService.StagedPdfMutation staged,
            MutationTracker tracker) throws IOException {
        // 3rd authorization check inside the transaction
        authorizeDocumentMutation(loggedInInfo, sourceNo);

        Document source = documentDao.findForPageMutation(sourceNo);
        if (source == null || source.getStatus() == 'D'
                || source.getDocfilename() == null || source.getDocfilename().isBlank()) {
            throw new NoSuchFileException("Stored document is no longer available");
        }

        File currentCanonical = StoredDocumentRevision.resolveStoredChild(documentDir, source.getDocfilename())
                .getCanonicalFile();
        if (!currentCanonical.toPath().equals(lease.source().toPath())) {
            throw new SecurityException("Stored document canonical identity changed during mutation");
        }

        StoredDocumentRevision.requireMatch(lease.source().toPath(), staged.observedRevision());

        boolean replacement = operation.isInPlace();
        if (replacement) {
            Path target = lease.source().toPath();
            String targetName = target.getFileName() == null ? source.getDocfilename() : target.getFileName().toString();
            preservePosixAttributes(target, staged.preparedPdf());
            Files.createLink(staged.originalBackupLink(), target);
            Files.createLink(staged.publishedLink(), staged.preparedPdf());

            registerRollbackSynchronization(target, staged, tracker, true);
            tracker.markMutationStarted(targetName);
            Files.move(
                    staged.preparedPdf(),
                    target,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);

            documentDao.updatePageCount(sourceNo, staged.resultingPageCount());
            return new PersistenceOutcome(null, staged.resultingPageCount(), staged.newRevision());
        } else {
            String splitFilename = "split-" + UUID.randomUUID() + ".pdf";
            File splitFile = PathValidationUtils.validateGeneratedChildPath(splitFilename, documentDir);
            Path target = splitFile.toPath();
            Files.createLink(staged.publishedLink(), staged.preparedPdf());

            registerRollbackSynchronization(target, staged, tracker, false);
            tracker.markMutationStarted(splitFilename);
            Files.createLink(target, staged.preparedPdf());

            int newDocNo = persistSplitDocumentMetadata(
                    loggedInInfo, sourceNo, source, splitFilename, staged.resultingPageCount(), targetQueueId);
            return new PersistenceOutcome(newDocNo, staged.resultingPageCount(), staged.observedRevision());
        }
    }

    private int persistSplitDocumentMetadata(
            LoggedInInfo loggedInInfo,
            int sourceNo,
            Document source,
            String splitFilename,
            int pageCount,
            int targetQueueId) {
        String actingProvider = loggedInInfo.getLoggedInProviderNo();
        String obsDate = source.getObservationdate() == null
                ? ISO_DATE.format(LocalDate.now())
                : new java.text.SimpleDateFormat("yyyy-MM-dd").format(source.getObservationdate());

        EDoc newDoc = new EDoc(
                nullToEmpty(source.getDocdesc()),
                nullToEmpty(source.getDoctype()),
                splitFilename,
                "",
                actingProvider,
                nullToEmpty(source.getResponsible()).isBlank() ? actingProvider : source.getResponsible(),
                nullToEmpty(source.getSource()),
                'A',
                obsDate,
                "",
                "",
                "demographic",
                "-1",
                pageCount);
        // Overwrite auto-generated filename from EDoc constructor with exact published split filename
        newDoc.setFileName(splitFilename);
        newDoc.setDocPublic("0");
        newDoc.setContentType("application/pdf");
        newDoc.setNumberOfPages(pageCount);
        if (source.getProgramId() != null) {
            newDoc.setProgramId(source.getProgramId());
        }
        newDoc.setRestrictToProgram(Boolean.TRUE.equals(source.isRestrictToProgram()));

        String newDocNoStr = EDocUtil.addDocumentSQL(newDoc);
        if (newDocNoStr == null || newDocNoStr.isBlank()) {
            throw new IllegalStateException("Split document SQL insert returned no ID");
        }
        int newDocNo = Integer.parseInt(newDocNoStr.trim());

        // Copy all ProviderInboxRoutingDao routings + acting provider via addToProviderInboxStrict
        Set<String> inboxProviders = new LinkedHashSet<>();
        List<ProviderInboxItem> existingInbox =
                providerInboxRoutingDao.getProvidersWithRoutingForDocument("DOC", sourceNo);
        if (existingInbox != null) {
            for (ProviderInboxItem item : existingInbox) {
                if (item != null && item.getProviderNo() != null && !item.getProviderNo().isBlank()) {
                    inboxProviders.add(item.getProviderNo().trim());
                }
            }
        }
        if (actingProvider != null && !actingProvider.isBlank()) {
            inboxProviders.add(actingProvider.trim());
        }
        for (String provNo : inboxProviders) {
            providerInboxRoutingDao.addToProviderInboxStrict(provNo, newDocNo, "DOC");
        }

        // Link active queue
        queueDocumentLinkDao.addActiveQueueDocumentLink(targetQueueId, newDocNo);

        // Copy first ProviderLabRoutingDao routing via ProviderLabRouting.routeMagic when present
        ProviderLabRoutingModel existingProviderLabRouting =
                providerLabRoutingDao.findByLabNoAndLabType(sourceNo, "DOC");
        if (existingProviderLabRouting != null
                && existingProviderLabRouting.getProviderNo() != null
                && !existingProviderLabRouting.getProviderNo().isBlank()) {
            new ProviderLabRouting().routeMagic(newDocNo, existingProviderLabRouting.getProviderNo(), "DOC");
        }

        // Copy deduplicated PatientLabRouting rows (labType = "DOC")
        List<PatientLabRouting> existingPatientRoutes =
                patientLabRoutingDao.findByLabNoAndLabType(sourceNo, "DOC");
        if (existingPatientRoutes != null) {
            Set<Integer> copiedDemoIds = new HashSet<>();
            for (PatientLabRouting route : existingPatientRoutes) {
                if (route == null || route.getDemographicNo() == null) {
                    continue;
                }
                if (copiedDemoIds.add(route.getDemographicNo())) {
                    PatientLabRouting copy = new PatientLabRouting();
                    copy.setDemographicNo(route.getDemographicNo());
                    copy.setLabNo(newDocNo);
                    copy.setLabType("DOC");
                    copy.setDateModified(new Date());
                    patientLabRoutingDao.persist(copy);
                }
            }
        }

        // Copy primary CtlDocument link + all "demographic" CtlDocument links
        Set<String> copiedCtlKeys = new HashSet<>();
        CtlDocument primaryCtl = ctlDocumentDao.getCtrlDocument(sourceNo);
        if (primaryCtl != null && primaryCtl.getId() != null) {
            copyCtlDocumentIfAbsent(primaryCtl, newDocNo, copiedCtlKeys);
        }
        List<CtlDocument> demoCtls = ctlDocumentDao.findByDocumentNoAndModule(sourceNo, "demographic");
        if (demoCtls != null) {
            for (CtlDocument demoCtl : demoCtls) {
                if (demoCtl != null && demoCtl.getId() != null) {
                    copyCtlDocumentIfAbsent(demoCtl, newDocNo, copiedCtlKeys);
                }
            }
        }

        return newDocNo;
    }

    private void copyCtlDocumentIfAbsent(CtlDocument sourceCtl, int newDocNo, Set<String> copiedKeys) {
        String module = sourceCtl.getId().getModule();
        Integer moduleId = sourceCtl.getId().getModuleId();
        String key = module + ":" + moduleId;
        if (!copiedKeys.add(key)) {
            return;
        }
        CtlDocument copy = new CtlDocument();
        CtlDocumentPK pk = new CtlDocumentPK();
        pk.setModule(module);
        pk.setModuleId(moduleId);
        pk.setDocumentNo(newDocNo);
        copy.setId(pk);
        copy.setStatus(sourceCtl.getStatus());
        ctlDocumentDao.persist(copy);
    }

    private void registerRollbackSynchronization(
            Path target,
            StoredDocumentPdfStagingService.StagedPdfMutation staged,
            MutationTracker tracker,
            boolean replacement) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void beforeCommit(boolean readOnly) {
                tracker.markCommitStarted();
            }

            @Override
            public void afterCompletion(int status) {
                if (status == TransactionSynchronization.STATUS_COMMITTED) {
                    return;
                }
                if (status == TransactionSynchronization.STATUS_ROLLED_BACK && !tracker.commitStarted) {
                    try {
                        if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)
                                || !Files.isSameFile(target, staged.publishedLink())) {
                            logger.error("Stored-document rollback skipped because published inode no longer matches");
                            tracker.markUncertain(staged, replacement);
                            return;
                        }
                        if (replacement) {
                            Files.move(
                                    staged.originalBackupLink(),
                                    target,
                                    StandardCopyOption.ATOMIC_MOVE,
                                    StandardCopyOption.REPLACE_EXISTING);
                        } else {
                            Files.deleteIfExists(target);
                        }
                        tracker.clearMutationStartedAfterRollback();
                    } catch (IOException e) {
                        logger.error("Stored-document filesystem rollback failed ({})",
                                e.getClass().getSimpleName());
                        tracker.markUncertain(staged, replacement);
                    }
                } else {
                    logger.error("Stored-document transaction outcome uncertain (status={} commitStarted={})",
                            status, tracker.commitStarted);
                    tracker.markUncertain(staged, replacement);
                }
            }
        });
    }

    private static void preservePosixAttributes(Path target, Path stagedFile) throws IOException {
        PosixFileAttributeView targetView =
                Files.getFileAttributeView(target, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        PosixFileAttributeView stagedView =
                Files.getFileAttributeView(stagedFile, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (targetView == null || stagedView == null) {
            return;
        }
        PosixFileAttributes targetAttrs = targetView.readAttributes();
        PosixFileAttributes stagedAttrs = stagedView.readAttributes();
        stagedView.setPermissions(targetAttrs.permissions());
        if (!targetAttrs.owner().equals(stagedAttrs.owner())) {
            stagedView.setOwner(targetAttrs.owner());
        }
        if (!targetAttrs.group().equals(stagedAttrs.group())) {
            stagedView.setGroup(targetAttrs.group());
        }
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}

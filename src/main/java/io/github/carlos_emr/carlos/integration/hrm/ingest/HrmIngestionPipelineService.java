/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.hrm.ingest;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionOrdering;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmFacilitySubClassRule;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmRoutingService;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmUnmatchedProviders;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmDecryptionException;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmPayloadDecryptor;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollItem.Outcome;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmRemoteFile;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmRemoteFilenameValidator;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpClient;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpException;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.text.Normalizer;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.logging.log4j.Logger;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Atomic per-file OntarioMD HRM ingestion pipeline composing decryption, XSD 1.1.2 validation,
 * OSCAR 19 MD5 deduplication, durable {@code DOCUMENT_DIR} storage, Track 1 entity/routing
 * persistence, and strict post-commit remote SFTP acknowledgement ({@code rm}).
 *
 * <p><strong>Fail-closed ordering invariant:</strong> remote SFTP {@code deleteFile} is NEVER
 * invoked until decryption, schema validation, durable local file write, and the surrounding
 * database transaction commit have ALL succeeded. If the database commit rolls back, any newly
 * written local file is cleaned up and the remote file remains untouched on the server. When a
 * commit fails without saying whether it took effect, the stored row decides.</p>
 *
 * @since 2026-12-20
 */
public class HrmIngestionPipelineService {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String UNCLAIMED_PROVIDER_NO = "-1";

    private final HrmPayloadDecryptor payloadDecryptor;
    private final HrmSchemaValidator schemaValidator;
    private final HRMDocumentDao hrmDocumentDao;
    private final HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private final HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private final HrmFacilitySubClassRuleRepository subClassRuleRepository;
    private final HRMCategoryDao hrmCategoryDao;
    private final HrmRoutingService hrmRoutingService;
    private final HrmDocumentStorageHelper storageHelper;
    private final PlatformTransactionManager transactionManager;
    private final Clock clock;

    /**
     * Constructs the HRM ingestion pipeline with all required cryptographic, schema,
     * persistence, routing, and storage collaborators.
     *
     * @param payloadDecryptor            HrmPayloadDecryptor AES-128-ECB decryptor
     * @param schemaValidator             HrmSchemaValidator HRM 1.1.2 XSD validator
     * @param hrmDocumentDao              HRMDocumentDao HRM document repository
     * @param hrmDocumentToDemographicDao HRMDocumentToDemographicDao patient link repository
     * @param hrmDocumentToProviderDao    HRMDocumentToProviderDao provider routing repository
     * @param subClassRuleRepository      HrmFacilitySubClassRuleRepository facility/wildcard rule repository
     * @param hrmCategoryDao              HRMCategoryDao category repository
     * @param hrmRoutingService           HrmRoutingService Track 1 clinical routing service
     * @param storageHelper               HrmDocumentStorageHelper atomic {@code DOCUMENT_DIR} writer
     * @param transactionManager          PlatformTransactionManager Spring transaction manager
     * @param clock                       Clock UTC clock
     */
    public HrmIngestionPipelineService(
            HrmPayloadDecryptor payloadDecryptor,
            HrmSchemaValidator schemaValidator,
            HRMDocumentDao hrmDocumentDao,
            HRMDocumentToDemographicDao hrmDocumentToDemographicDao,
            HRMDocumentToProviderDao hrmDocumentToProviderDao,
            HrmFacilitySubClassRuleRepository subClassRuleRepository,
            HRMCategoryDao hrmCategoryDao,
            HrmRoutingService hrmRoutingService,
            HrmDocumentStorageHelper storageHelper,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.payloadDecryptor = Objects.requireNonNull(payloadDecryptor);
        this.schemaValidator = Objects.requireNonNull(schemaValidator);
        this.hrmDocumentDao = Objects.requireNonNull(hrmDocumentDao);
        this.hrmDocumentToDemographicDao = Objects.requireNonNull(hrmDocumentToDemographicDao);
        this.hrmDocumentToProviderDao = Objects.requireNonNull(hrmDocumentToProviderDao);
        this.subClassRuleRepository = Objects.requireNonNull(subClassRuleRepository);
        this.hrmCategoryDao = Objects.requireNonNull(hrmCategoryDao);
        this.hrmRoutingService = Objects.requireNonNull(hrmRoutingService);
        this.storageHelper = Objects.requireNonNull(storageHelper);
        this.transactionManager = Objects.requireNonNull(transactionManager);
        this.clock = Objects.requireNonNull(clock);
    }

    /**
     * Processes a single remote HRM SFTP file end-to-end with strict post-commit remote deletion.
     *
     * @param sftpClient              HrmSftpClient connected SFTP transport session
     * @param remoteDirectory         String remote SFTP inbox directory
     * @param remoteFile              HrmRemoteFile remote file descriptor
     * @param aesDecryptionKeyHex     String 32-char hex AES-128 decryption key
     * @param maxFileSizeBytes        int maximum permitted file size in bytes
     * @param deleteRemoteAfterCommit boolean whether to issue SFTP {@code rm} after DB commit
     * @param pollRunId               Long optional parent poll run ID for PHI-free warning context
     * @return HrmIngestionResult PHI-free processing summary
     */
    public HrmIngestionResult ingestRemoteFile(
            HrmSftpClient sftpClient,
            String remoteDirectory,
            HrmRemoteFile remoteFile,
            String aesDecryptionKeyHex,
            int maxFileSizeBytes,
            boolean deleteRemoteAfterCommit,
            Long pollRunId) {
        String rawFilename = remoteFile == null ? null : remoteFile.filename();
        String filenameHash = HrmRemoteFilenameValidator.sha256Hex(rawFilename);

        String validatedFilename;
        try {
            validatedFilename = HrmRemoteFilenameValidator.validateRemoteFilename(rawFilename);
        } catch (HrmSftpException e) {
            logger.warn("HRM pollRun={} rejected invalid remote filename hash={} category={}",
                    pollRunId, filenameHash, e.getCategory());
            return new HrmIngestionResult(
                    Outcome.STORAGE_FAILED, null, null, filenameHash, null, false, e.getCategory().name());
        }

        // 1. Download encrypted bytes with size bound enforcement.
        byte[] encryptedBytes;
        try {
            encryptedBytes = sftpClient.downloadFile(remoteDirectory, validatedFilename, maxFileSizeBytes);
        } catch (HrmSftpException e) {
            logger.warn("HRM pollRun={} failed to download remote file hash={} category={}",
                    pollRunId, filenameHash, e.getCategory());
            return new HrmIngestionResult(
                    Outcome.STORAGE_FAILED, null, null, filenameHash, null, false, e.getCategory().name());
        }

        // 2. Decrypt AES-128-ECB wire payload (strictly before any disk write).
        byte[] decryptedXmlBytes;
        String convertedFrom;
        try {
            HrmPayloadDecryptor.DecryptedReport decrypted =
                    payloadDecryptor.decryptReport(encryptedBytes, aesDecryptionKeyHex, maxFileSizeBytes);
            decryptedXmlBytes = decrypted.xml();
            convertedFrom = decrypted.convertedFrom();
        } catch (HrmDecryptionException e) {
            logger.warn("HRM pollRun={} decryption failed for remote file hash={} reason={}",
                    pollRunId, filenameHash, e.getReason());
            return new HrmIngestionResult(
                    Outcome.DECRYPT_FAILED, null, null, filenameHash, null, false, e.getReason().name());
        }

        // 3. Validate decrypted XML against OntarioMD HRM 1.1.2 XSD and unmarshal.
        HRMReport report;
        try {
            report = schemaValidator.validateAndUnmarshal(decryptedXmlBytes, maxFileSizeBytes, null);
        } catch (HrmSchemaValidationException e) {
            logger.warn("HRM pollRun={} schema validation failed for remote file hash={} reason={}",
                    pollRunId, filenameHash, e.getReason());
            return new HrmIngestionResult(
                    Outcome.SCHEMA_INVALID, null, null, filenameHash, null, false, e.getReason().name());
        }

        // 4. Compute OSCAR 19 MD5 deduplication digests + SHA-256 audit hash.
        HrmReportDigests digests = HrmDigestCalculator.compute(decryptedXmlBytes);

        // 5. Execute atomic DB persistence + durable DOCUMENT_DIR write inside REQUIRES_NEW transaction.
        Attempt attempt = new Attempt();
        CommittedPersistence committed;
        try {
            committed = persistAtomically(report, decryptedXmlBytes, digests, attempt);
        } catch (UncheckedIOException ioEx) {
            storageHelper.deleteQuietly(attempt.writtenFile);
            logger.warn("HRM pollRun={} durable DOCUMENT_DIR write failed for remote file hash={}",
                    pollRunId, filenameHash);
            return new HrmIngestionResult(
                    Outcome.STORAGE_FAILED, null, null, filenameHash, digests.payloadSha256(), false, "DOCUMENT_DIR_WRITE_FAILED");
        } catch (RuntimeException dbEx) {
            logger.warn("HRM pollRun={} transactional persistence failed for remote file hash={} type={}",
                    pollRunId, filenameHash, dbEx.getClass().getSimpleName());
            committed = settleFailedTransaction(attempt, pollRunId, filenameHash);
            if (committed == null) {
                return new HrmIngestionResult(
                        Outcome.PERSIST_FAILED, null, null, filenameHash, digests.payloadSha256(), false, "DB_COMMIT_FAILED");
            }
        }

        // 6. STRICTLY POST-COMMIT: remote SFTP rm executes only after TransactionTemplate commit returned.
        if (!deleteRemoteAfterCommit) {
            return new HrmIngestionResult(
                    committed.outcome(),
                    committed.outcome(),
                    committed.documentId(),
                    filenameHash,
                    digests.payloadSha256(),
                    false,
                    null,
                    convertedFrom);
        }

        try {
            sftpClient.deleteFile(remoteDirectory, validatedFilename);
            return new HrmIngestionResult(
                    committed.outcome(),
                    committed.outcome(),
                    committed.documentId(),
                    filenameHash,
                    digests.payloadSha256(),
                    true,
                    null,
                    convertedFrom);
        } catch (HrmSftpException ackEx) {
            logger.warn("HRM pollRun={} local commit succeeded for documentId={} but remote rm failed for hash={} category={}",
                    pollRunId, committed.documentId(), filenameHash, ackEx.getCategory());
            return new HrmIngestionResult(
                    Outcome.COMMITTED_ACK_FAILED,
                    committed.outcome(),
                    committed.documentId(),
                    filenameHash,
                    digests.payloadSha256(),
                    false,
                    "REMOTE_RM_FAILED",
                    convertedFrom);
        }
    }

    /** What a transaction has done outside the database, to be settled when it fails. */
    private static final class Attempt {
        private File writtenFile;
        /** The report the written file belongs to; it has an identifier once it was sent to the database. */
        private HRMDocument document;
        private boolean restored;
    }

    private CommittedPersistence persistAtomically(
            HRMReport report,
            byte[] decryptedXmlBytes,
            HrmReportDigests digests,
            Attempt attempt) {
        return java.util.Objects.requireNonNull(
                newTransaction().execute(status -> persistWithinTransaction(report, decryptedXmlBytes, digests, attempt)),
                "HRM persistence transaction returned null outcome");
    }

    private TransactionTemplate newTransaction() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        template.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return template;
    }

    /**
     * Removes the file of a transaction that was rolled back. A connection lost during the commit raises the same
     * kind of exception although the report can be in the database, and its file must not be deleted then. The
     * locking read waits for a commit that the server is still working on.
     *
     * @return CommittedPersistence the new report when it is stored after all, otherwise {@code null}
     */
    private CommittedPersistence settleFailedTransaction(Attempt attempt, Long pollRunId, String filenameHash) {
        if (attempt.writtenFile == null) {
            return null;
        }
        Integer documentId = attempt.document == null ? null : attempt.document.getId();
        AtomicReference<Boolean> stored = new AtomicReference<>(documentId == null ? Boolean.FALSE : null);
        if (documentId != null) {
            try {
                newTransaction().executeWithoutResult(status -> {
                    HRMDocument row = hrmDocumentDao.findForUpdate(documentId.intValue());
                    stored.set(row != null && attempt.writtenFile.getName().equals(row.getReportFile()));
                });
            } catch (RuntimeException lookupEx) {
                logger.warn("HRM pollRun={} lookup after the failed transaction of remote file hash={} failed: type={}",
                        pollRunId, filenameHash, lookupEx.getClass().getSimpleName());
            }
        }
        if (stored.get() == null) {
            logger.warn("HRM pollRun={} cannot tell whether the report of remote file hash={} was stored; "
                    + "its local file is kept", pollRunId, filenameHash);
            return null;
        }
        if (!stored.get()) {
            storageHelper.deleteQuietly(attempt.writtenFile);
            return null;
        }
        // The row of a file that was only written again proves nothing about the rest of the transaction.
        return attempt.restored ? null : new CommittedPersistence(Outcome.INGESTED, documentId);
    }

    private CommittedPersistence persistWithinTransaction(
            HRMReport report,
            byte[] decryptedXmlBytes,
            HrmReportDigests digests,
            Attempt attempt) {
        HrmReportDigests formerStyle = HrmDigestCalculator.computeFormerImporterStyle(decryptedXmlBytes);

        // Case A: Exact duplicate (full-document MD5 match).
        // Case B: Same clinical report addressed to another clinic recipient (transaction-free MD5 match).
        KnownContent known = findKnownContent(report, digests, formerStyle);
        if (known != null && !known.sentAnew()) {
            return known.exactCopy()
                    ? countExactDuplicate(known.version(), decryptedXmlBytes, attempt)
                    : routeToAnotherRecipient(known.version(), report, decryptedXmlBytes, attempt);
        }

        // Resolve patient demographic before version-chain lookup so parent matching is patient-scoped.
        Demographic matchedDemo = hrmRoutingService.matchDemographic(report);
        VersionLink version = known == null
                ? resolveVersionLink(report, digests, formerStyle, matchedDemo)
                : versionOf(rootIdOf(known.version()));
        Integer parentReportId = version.originalId();

        // Durable atomic write to DOCUMENT_DIR immediately prior to persisting the new HRMDocument row.
        File storedFile;
        try {
            storedFile = storageHelper.writeValidatedXmlAtomically(decryptedXmlBytes);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        attempt.writtenFile = storedFile;

        Date now = Date.from(clock.instant());
        HRMDocument document = buildDocumentEntity(report, digests, storedFile.getName(), parentReportId, now);
        document.setIndependent(version.independent());
        attempt.document = document;
        hrmDocumentDao.persist(document);
        hrmDocumentDao.flush();

        Integer documentId = document.getId();
        hrmRoutingService.persistSubClasses(documentId, report);
        linkMatchedDemographic(documentId, parentReportId, matchedDemo, now);
        deliverAndRecordRecipient(document, documentId, report);

        return new CommittedPersistence(Outcome.INGESTED, documentId);
    }

    /**
     * The stored version whose content a message repeats.
     *
     * @param version   the newest stored version with this content
     * @param exactCopy whether only the message number differs, otherwise the message is another recipient's copy
     * @param sentAnew  whether another version, such as a cancellation, replaced {@code version}, and the message is
     *                  newer than that one. It is a version of its own then: as a mere copy, it would leave the
     *                  report shown as cancelled.
     */
    private record KnownContent(HRMDocument version, boolean exactCopy, boolean sentAnew) { }

    /** Returns {@code null} when no stored version has the content of the message. */
    private KnownContent findKnownContent(
            HRMReport report, HrmReportDigests digests, HrmReportDigests formerStyle) {
        Map<Integer, HRMDocument> exactCopies = new LinkedHashMap<>();
        for (Integer id : hrmDocumentDao.findByHash(digests.fullReportMd5())) {
            HRMDocument stored = hrmDocumentDao.findForUpdate(id.intValue());
            if (stored != null) {
                exactCopies.put(id, stored);
            }
        }
        Map<Integer, HRMDocument> sameContent = new LinkedHashMap<>(exactCopies);
        for (String hash : List.of(digests.transactionFreeMd5(), formerStyle.transactionFreeMd5())) {
            for (HRMDocument stored : hrmDocumentDao.findByTransactionFreeHash(hash)) {
                sameContent.putIfAbsent(stored.getId(), stored);
            }
        }

        // Rows with the same content are one report, except those that a user has marked as independent.
        Map<Integer, List<HRMDocument>> reports = new LinkedHashMap<>();
        for (HRMDocument stored : sameContent.values()) {
            reports.computeIfAbsent(stored.isIndependent() ? rootIdOf(stored) : null, first -> new ArrayList<>())
                    .add(stored);
        }
        KnownContent replaced = null;
        for (List<HRMDocument> copies : reports.values()) {
            List<HrmVersionOrdering.VersionKey> newestFirst = newestVersionFirst(copies);
            HRMDocument repeated = newestFirst.stream().map(key -> sameContent.get(key.documentId()))
                    .filter(Objects::nonNull).findFirst().orElseThrow();
            HrmVersionOrdering.VersionKey newest = newestFirst.getFirst();
            boolean current = newest.documentId().equals(repeated.getId());
            KnownContent content = new KnownContent(repeated, exactCopies.containsKey(repeated.getId()),
                    !current && isNewer(report, newest));
            if (current) {
                return content;
            }
            if (replaced == null) {
                replaced = content;
            }
        }
        return replaced;
    }

    /**
     * The versions of a report in the order the reader sees them.
     *
     * @param copies the stored versions that have the content of the message
     */
    private List<HrmVersionOrdering.VersionKey> newestVersionFirst(List<HRMDocument> copies) {
        Map<Integer, HRMDocument> versions = new LinkedHashMap<>();
        copies.forEach(copy -> versions.put(copy.getId(), copy));
        for (Integer original : copies.stream().map(HrmIngestionPipelineService::rootIdOf).distinct().toList()) {
            HRMDocument first = hrmDocumentDao.find(original.intValue());
            if (first != null) {
                versions.putIfAbsent(original, first);
            }
            hrmDocumentDao.findChildrenOfParent(original)
                    .forEach(version -> versions.putIfAbsent(version.getId(), version));
        }
        List<HrmVersionOrdering.VersionKey> keys = new ArrayList<>();
        versions.forEach((id, version) -> {
            // A single version needs no date, and its file can be large.
            HRMReport stored = versions.size() == 1 ? null : HRMReportParser.parseReport(null, version.getReportFile());
            // A version that cannot be read is no newest version. A copy still counts: the message has its content,
            // and can replace its file.
            if (stored != null || copies.contains(version)) {
                keys.add(HrmVersionOrdering.VersionKey.of(id, stored));
            }
        });
        return HrmVersionOrdering.newestFirst(keys, key -> key);
    }

    /**
     * Whether a date says that the message follows a stored version. Without that, it may be a copy that arrives late
     * or a file that is read again: having no document ID, it comes last where no date decides.
     */
    private static boolean isNewer(HRMReport report, HrmVersionOrdering.VersionKey version) {
        HrmVersionOrdering.VersionKey received = HrmVersionOrdering.VersionKey.of(null, report);
        return HrmVersionOrdering.newestFirst(List.of(version, received), key -> key).getFirst() == received;
    }

    private CommittedPersistence countExactDuplicate(
            HRMDocument existing, byte[] decryptedXmlBytes, Attempt attempt) {
        int currentCount = existing.getNumDuplicatesReceived() == null
                ? 0 : existing.getNumDuplicatesReceived().intValue();
        existing.setNumDuplicatesReceived(Integer.valueOf(currentCount + 1));
        restoreMissingFile(existing, decryptedXmlBytes, attempt);
        hrmDocumentDao.merge(existing);
        return new CommittedPersistence(Outcome.DUPLICATE_EXACT, existing.getId());
    }

    /**
     * Writes the file of a stored report again when it is gone. The hospital's copy, which is deleted next, would
     * otherwise be the last one. Another recipient's copy differs only in the transaction information.
     */
    private void restoreMissingFile(HRMDocument existing, byte[] decryptedXmlBytes, Attempt attempt) {
        File restored;
        try {
            restored = storageHelper.restoreIfMissing(existing.getReportFile(), decryptedXmlBytes);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (restored == null) {
            return;
        }
        attempt.writtenFile = restored;
        attempt.document = existing;
        attempt.restored = true;
        existing.setReportFile(truncate(restored.getName(), 255));
        logger.warn("HRM documentId={} had lost its stored file; it is written again from the copy just received",
                existing.getId());
    }

    private CommittedPersistence routeToAnotherRecipient(
            HRMDocument existing, HRMReport report, byte[] decryptedXmlBytes, Attempt attempt) {
        Integer existingId = existing.getId();
        // Only the version that was sent: the original may be filed to another patient, and this recipient
        // would get it as a report still to be reviewed.
        if (!hrmRoutingService.deliverToProviders(existingId, report)) {
            leaveUnclaimed(existing, existingId, report);
        }
        restoreMissingFile(existing, decryptedXmlBytes, attempt);
        if (attempt.restored) {
            hrmDocumentDao.merge(existing);
        }
        return new CommittedPersistence(Outcome.ROUTED_EXISTING, existingId);
    }

    private void linkMatchedDemographic(
            Integer documentId, Integer parentReportId, Demographic matchedDemo, Date now) {
        if (matchedDemo == null || matchedDemo.getDemographicNo() == null) {
            return;
        }
        Integer demoNo = matchedDemo.getDemographicNo();
        HRMDocumentToDemographic link = new HRMDocumentToDemographic();
        link.setHrmDocumentId(documentId);
        link.setDemographicNo(demoNo);
        link.setTimeAssigned(now);
        hrmDocumentToDemographicDao.persist(link);

        // If this is a corrected-demographic child and the root report was never matched,
        // propagate the patient link to the root so it surfaces matched in the inbox.
        // A root that a user took out of this chart stays out of it.
        if (parentReportId != null && !parentReportId.equals(documentId)) {
            List<HRMDocumentToDemographic> rootLinks =
                    hrmDocumentToDemographicDao.findByHrmDocumentId(parentReportId);
            if ((rootLinks == null || rootLinks.isEmpty())
                    && !hrmDocumentToDemographicDao.wasTakenOutOfChart(parentReportId, demoNo)) {
                HRMDocumentToDemographic rootLink = new HRMDocumentToDemographic();
                rootLink.setHrmDocumentId(parentReportId);
                rootLink.setDemographicNo(demoNo);
                rootLink.setTimeAssigned(now);
                hrmDocumentToDemographicDao.persist(rootLink);
            }
        }
    }

    /**
     * Puts the stored report, unsigned, in the inbox of the provider it is addressed to and, for a new
     * version, of everyone who held an earlier one. The earlier versions' routing rows stay as they are:
     * they are the only record of who reviewed which version and when.
     */
    private void deliverAndRecordRecipient(HRMDocument document, Integer documentId, HRMReport report) {
        boolean routed = hrmRoutingService.deliverToProviders(documentId, report);
        if (routed) {
            List<HRMDocumentToProvider> routes = hrmDocumentToProviderDao.findByHrmDocumentId(documentId);
            if (routes != null) {
                for (HRMDocumentToProvider route : routes) {
                    if (route != null
                            && route.getProviderNo() != null
                            && !UNCLAIMED_PROVIDER_NO.equals(route.getProviderNo())) {
                        document.setRecipientProviderNo(truncate(route.getProviderNo(), 25));
                        hrmDocumentDao.merge(document);
                        break;
                    }
                }
            }
        } else {
            leaveUnclaimed(document, documentId, report);
        }
        if (document.getParentReport() != null) {
            hrmRoutingService.deliverToEarlierHolders(documentId, document.getParentReport());
        }
    }

    /**
     * The report a new message is a version of.
     *
     * @param originalId  first version, null when the message is a report of its own
     * @param independent whether only this link names its other versions, because the report number does not
     */
    private record VersionLink(Integer originalId, boolean independent) { }

    private VersionLink resolveVersionLink(
            HRMReport report, HrmReportDigests digests, HrmReportDigests formerStyle, Demographic matchedDemo) {
        // Check changed-demographic parent linkage first.
        for (String demographicFreeMd5 :
                List.of(digests.demographicFreeMd5(), formerStyle.demographicFreeMd5())) {
            List<HRMDocument> nonDemoMatches = hrmDocumentDao.findByNonDemographicHash(demographicFreeMd5);
            if (nonDemoMatches != null && !nonDemoMatches.isEmpty()) {
                List<HRMDocument> roots = hrmDocumentDao.findRootReportsByNonDemographicHash(demographicFreeMd5);
                if (roots != null && !roots.isEmpty()) {
                    return versionOf(roots.get(0).getId());
                }
                return versionOf(rootIdOf(nonDemoMatches.get(0)));
            }
        }

        // Check amended/cancelled version linkage sharing facility + facility report number,
        // scoped to the same patient (matching exact reportDate first, then tolerating reportDate drift).
        if (report.getSendingFacilityId() != null
                && !report.getSendingFacilityId().isBlank()
                && report.getSendingFacilityReportNo() != null
                && !report.getSendingFacilityReportNo().isBlank()) {
            Date reportDate = resolveReportDate(report);
            List<HRMDocument> sameDate = reportDate == null
                    ? List.of()
                    : hrmDocumentDao.findByFacilityReportKey(
                            report.getSendingFacilityId(),
                            report.getSendingFacilityReportNo(),
                            reportDate);
            List<HRMDocument> sameNumber = hrmDocumentDao.findByFacilityAndReportNo(
                    report.getSendingFacilityId(),
                    report.getSendingFacilityReportNo());
            if (sameNumber.stream().anyMatch(stored -> stored.isIndependent()
                    && matchesCandidatePatient(stored, report, matchedDemo))) {
                // The hospital uses this number for two reports of the patient. Only the report date can tell which
                // one the message amends. Without that it stays by itself: linked to the wrong one, it would hide it.
                List<Integer> originals = sameDate.stream()
                        .filter(stored -> matchesCandidatePatient(stored, report, matchedDemo))
                        .map(HrmIngestionPipelineService::rootIdOf)
                        .distinct()
                        .toList();
                return originals.size() == 1 ? versionOf(originals.getFirst()) : new VersionLink(null, true);
            }
            Integer exactDateParent = selectPatientScopedParent(sameDate, report, matchedDemo);
            return versionOf(exactDateParent != null
                    ? exactDateParent
                    : selectPatientScopedParent(sameNumber, report, matchedDemo));
        }
        return versionOf(null);
    }

    private VersionLink versionOf(Integer originalId) {
        HRMDocument original = originalId == null ? null : hrmDocumentDao.find(originalId.intValue());
        return new VersionLink(originalId, original != null && original.isIndependent());
    }

    private Integer selectPatientScopedParent(
            List<HRMDocument> candidates, HRMReport report, Demographic matchedDemo) {
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }
        HRMDocument firstMatched = null;
        for (HRMDocument candidate : candidates) {
            if (!matchesCandidatePatient(candidate, report, matchedDemo)) {
                continue;
            }
            if (candidate.getParentReport() == null || candidate.getParentReport().intValue() <= 0) {
                return candidate.getId();
            }
            if (firstMatched == null) {
                firstMatched = candidate;
            }
        }
        return firstMatched == null ? null : rootIdOf(firstMatched);
    }

    /**
     * Whether a stored report with the same report number is about the patient of the new one. Something must show
     * it: a hospital can use a number for two patients, and a report linked to the wrong one hides it in the lists.
     */
    private boolean matchesCandidatePatient(HRMDocument candidate, HRMReport report, Demographic matchedDemo) {
        if (candidate == null || candidate.getId() == null) {
            return false;
        }
        // The stored values can be shortened, see buildDocumentEntity.
        Agreement birthDate = compare(truncate(report.getDateOfBirthAsString(), 10), candidate.getDob());
        Agreement name = compare(truncate(report.getLegalName(), 100), candidate.getFormattedName());
        Agreement healthNumber = compare(truncate(report.getHCN(), 20), candidate.getHcn());
        if (matchedDemo != null && matchedDemo.getDemographicNo() != null) {
            List<HRMDocumentToDemographic> links =
                    hrmDocumentToDemographicDao.findByHrmDocumentId(candidate.getId());
            if (links != null && !links.isEmpty()) {
                for (HRMDocumentToDemographic link : links) {
                    if (link != null && matchedDemo.getDemographicNo().equals(link.getDemographicNo())) {
                        return true;
                    }
                }
                // Filed to another patient. When the hospital sends exactly the details it sent before, only the
                // chart differs: staff corrected it, and the new message is still a version of that report.
                Agreement sex = compare(truncate(report.getGender(), 1), candidate.getGender());
                return birthDate == Agreement.SAME && name == Agreement.SAME
                        && healthNumber == Agreement.SAME && sex == Agreement.SAME;
            }
        }
        if (birthDate == Agreement.DIFFERENT || name == Agreement.DIFFERENT) {
            return false;
        }
        // Two patients can share a name, or a birth date, as newborns without a name do. Both together count, also
        // for a corrected health number.
        return healthNumber == Agreement.SAME || (birthDate == Agreement.SAME && name == Agreement.SAME);
    }

    /** {@code UNKNOWN} when one of the two reports does not give the detail, or only a part of the birth date. */
    private enum Agreement { SAME, DIFFERENT, UNKNOWN }

    private static Agreement compare(String received, String stored) {
        String first = normalizeToken(received);
        String second = normalizeToken(stored);
        if (first.isEmpty() || second.isEmpty()) {
            return Agreement.UNKNOWN;
        }
        return first.equals(second) ? Agreement.SAME : Agreement.DIFFERENT;
    }

    /** Leaves out spaces and punctuation, and keeps the letters and digits of every script. */
    private static String normalizeToken(String raw) {
        if (raw == null) {
            return "";
        }
        return Normalizer.normalize(raw, Normalizer.Form.NFKC)
                .replaceAll("[^\\p{L}\\p{M}\\p{N}]", "").toUpperCase(java.util.Locale.ROOT);
    }

    private static Integer rootIdOf(HRMDocument doc) {
        if (doc == null) {
            return null;
        }
        if (doc.getParentReport() != null && doc.getParentReport().intValue() > 0) {
            return doc.getParentReport();
        }
        return doc.getId();
    }

    private HRMDocument buildDocumentEntity(
            HRMReport report,
            HrmReportDigests digests,
            String storedBasename,
            Integer parentReportId,
            Date now) {
        HRMDocument doc = new HRMDocument();
        doc.setTimeReceived(now);
        doc.setReportType(truncate(report.getFirstReportClass(), 50));
        doc.setReportHash(digests.fullReportMd5());
        doc.setReportLessTransactionInfoHash(digests.transactionFreeMd5());
        doc.setReportLessDemographicInfoHash(digests.demographicFreeMd5());
        doc.setReportStatus(truncate(report.getResultStatus(), 10));
        doc.setReportFile(truncate(storedBasename, 255));
        doc.setNumDuplicatesReceived(Integer.valueOf(0));
        Date resolvedDate = resolveReportDate(report);
        // Always a full date, or searches by date would never find the report. HrmReportDate tells the reader what
        // the hospital really gave.
        doc.setReportDate(resolvedDate != null ? resolvedDate : now);
        doc.setParentReport(parentReportId);
        doc.setSourceFacility(truncate(report.getSendingFacilityId(), 120));
        doc.setSourceFacilityReportNo(truncate(report.getSendingFacilityReportNo(), 100));
        doc.setFormattedName(truncate(report.getLegalName(), 100));
        doc.setDob(truncate(report.getDateOfBirthAsString(), 10));
        doc.setGender(truncate(report.getGender(), 1));
        doc.setHcn(truncate(report.getHCN(), 20));
        doc.setRecipientId(truncate(report.getDeliverToUserId(), 15));
        doc.setRecipientName(truncate(report.getRecipientDisplayName(), 255));
        doc.setClassName(truncate(report.getFirstReportClass(), 255));
        doc.setSubClassName(truncate(report.getFirstReportSubClass(), 255));
        doc.setHrmCategoryId(resolveCategoryId(report));
        doc.setDescription("");
        return doc;
    }

    private Integer resolveCategoryId(HRMReport report) {
        String className = report.getFirstReportClass();
        String subClassName = report.getFirstReportSubClass();
        String facilityId = report.getSendingFacilityId();
        String mnemonic = extractFirstObservationMnemonic(report);

        // Imaging and cardio-respiratory reports carry their sub-class in the observation block. The first one
        // counts, as in the report viewer.
        if (isImagingOrCardioClass(className) && !report.getAccompanyingObservations().isEmpty()) {
            HRMReport.AccompanyingObservation first = report.getAccompanyingObservations().getFirst();
            HrmFacilitySubClassRule accompanyingRule = subClassRuleRepository.findApplicable(
                    className, first.subClass(), facilityId, first.mnemonic());
            if (accompanyingRule != null && accompanyingRule.getHrmCategory() != null) {
                return accompanyingRule.getHrmCategory().getId();
            }
        }

        if (className != null && subClassName != null) {
            if (mnemonic != null) {
                HrmFacilitySubClassRule ruleWithMnemonic =
                        subClassRuleRepository.findApplicable(className, subClassName, facilityId, mnemonic);
                if (ruleWithMnemonic != null && ruleWithMnemonic.getHrmCategory() != null) {
                    return ruleWithMnemonic.getHrmCategory().getId();
                }
            }
            HrmFacilitySubClassRule rule =
                    subClassRuleRepository.findApplicable(className, subClassName, facilityId, null);
            if (rule != null && rule.getHrmCategory() != null) {
                return rule.getHrmCategory().getId();
            }
        }

        if (mnemonic != null) {
            HRMCategory cat = hrmCategoryDao.findByFacilityAndMnemonic(facilityId, mnemonic);
            if (cat != null) {
                return cat.getId();
            }
            HRMCategory fallback = hrmCategoryDao.findByFacilityAndMnemonic(null, mnemonic);
            if (fallback != null) {
                return fallback.getId();
            }
        }
        return null;
    }

    private static boolean isImagingOrCardioClass(String reportClass) {
        return "Diagnostic Imaging Report".equalsIgnoreCase(reportClass)
                || "Cardio Respiratory Report".equalsIgnoreCase(reportClass);
    }

    private static String extractFirstObservationMnemonic(HRMReport report) {
        List<HRMReport.AccompanyingObservation> observations = report.getAccompanyingObservations();
        if (observations == null || observations.isEmpty()) {
            return null;
        }
        for (HRMReport.AccompanyingObservation obs : observations) {
            if (obs != null && obs.mnemonic() != null && !obs.mnemonic().isBlank()) {
                return obs.mnemonic().trim();
            }
        }
        return null;
    }

    /** Keeps the report on the unclaimed list for a recipient CARLOS does not know, whoever else has it. */
    private void leaveUnclaimed(HRMDocument document, Integer documentId, HRMReport report) {
        HrmUnmatchedProviders.add(document, report);
        hrmDocumentDao.merge(document);
        List<HRMDocumentToProvider> unclaimedRoutes =
                hrmDocumentToProviderDao.findByHrmDocumentIdAndProviderNoList(documentId, UNCLAIMED_PROVIDER_NO);
        if (unclaimedRoutes != null && !unclaimedRoutes.isEmpty()) {
            return;
        }
        HRMDocumentToProvider unclaimed = new HRMDocumentToProvider();
        unclaimed.setHrmDocumentId(documentId);
        unclaimed.setProviderNo(UNCLAIMED_PROVIDER_NO);
        unclaimed.setSignedOff(Integer.valueOf(0));
        unclaimed.setViewed(Integer.valueOf(0));
        unclaimed.setMrpDemographicNo(null);
        hrmDocumentToProviderDao.persist(unclaimed);
    }

    private static Date resolveReportDate(HRMReport report) {
        if (report == null) {
            return null;
        }
        if (isImagingOrCardioClass(report.getFirstReportClass())) {
            for (HRMReport.AccompanyingObservation obs : report.getAccompanyingObservations()) {
                if (obs.observationTime() != null) {
                    return obs.observationTime().getTime();
                }
            }
        }
        Calendar eventTime = report.getFirstReportEventTime();
        if (eventTime != null) {
            return eventTime.getTime();
        }
        Calendar receivedTime = report.getFirstReportReceivedTime();
        return receivedTime != null ? receivedTime.getTime() : null;
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private record CommittedPersistence(Outcome outcome, Integer documentId) {
    }
}

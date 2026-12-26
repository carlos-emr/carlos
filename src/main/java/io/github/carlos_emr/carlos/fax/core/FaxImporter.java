/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2017-2024. Juno EMR. All Rights Reserved.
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
 * Originally written for the Department of Family Medicine, McMaster University.
 * Portions contributed by Juno EMR.
 * Now maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.fax.core;


import io.github.carlos_emr.carlos.fax.provider.FaxRouting;
import io.github.carlos_emr.carlos.fax.provider.FaxDestination;
import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.apache.commons.lang3.time.DateFormatUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.FaxJobDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderClient;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderClientFactory;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderException;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import org.openpdf.text.pdf.PdfReader;

import io.github.carlos_emr.CarlosProperties;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Service responsible for polling remote fax providers and importing inbound faxes into CARLOS EMR.
 *
 * <p>Uses a quarantine-based import strategy: faxes are first saved to a local incoming directory,
 * then marked as read on the remote provider, then imported into the EMR document system. This
 * ensures no fax data is lost even if the import step fails — files remain in the incoming
 * directory and are automatically retried on the next poll cycle.</p>
 *
 * <p><strong>Three-Phase Import Strategy:</strong></p>
 * <ol>
 *   <li><strong>Phase 1 (Download):</strong> Download from provider, decode, validate PDF,
 *       save to {@code FAX_INCOMING_DIR/{configId}/}</li>
 *   <li><strong>Phase 2 (Acknowledge):</strong> Mark fax as read on provider (content is safe locally)</li>
 *   <li><strong>Phase 3 (Import):</strong> Move to DOCUMENT_DIR, register in EMR, route to inbox</li>
 * </ol>
 *
 * <p>If Phase 3 fails, the file stays in the incoming directory. On the next poll cycle,
 * {@link #retryPendingImports(List)} scans for pending files and retries the import.</p>
 *
 * <p><strong>Configuration Properties:</strong></p>
 * <pre>
 * # carlos.properties
 * FAX_INCOMING_DIR=/path/to/fax/incoming  # Optional; defaults resolved by CarlosProperties:
 *                                         #   1. FAX_INCOMING_DIR (this property, if set)
 *                                         #   2. BASE_DOCUMENT_DIR/fax-incoming (preferred default)
 *                                         #   3. ${catalina.base}/fax-incoming (Tomcat fallback;
 *                                         #      may be unwritable on Debian/Ubuntu package installs)
 *                                         #   4. ${java.io.tmpdir}/carlos-fax-incoming (non-Tomcat)
 * DOCUMENT_DIR=/path/to/documents         # Required, final document storage location
 * </pre>
 *
 * @see FaxProviderClient
 * @see FaxConfig
 * @see FaxJob
 * @since 2014-08-29
 */
@Service
public class FaxImporter {

    private static boolean isPdf(Path file) {
        return file.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".pdf");
    }


    private final FaxPollBackoff pollBackoff;

    /**
     * Resolved once per instance rather than once per class. CarlosProperties remains a read-once
     * singleton (property changes still require a Tomcat restart), so behaviour is unchanged in
     * production — but an instance field is settable from a test, which a {@code static final}
     * initialized at class load is not. That was the sole reason the import-failure test coverage in
     * {@code FaxImporterCriticalGapsTest} sat {@code @Disabled}.
     */
    private final String documentDir;

    /** Atomic counter for collision-free filename sequencing */
    private static final AtomicLong fileCounter = new AtomicLong(0);

    private static final String DEFAULT_USER = "-1";

    /** Closes the status text of a fax that could not be fetched; the row is where the count is kept. */
    private static final String ATTEMPT_NOTE =
            " Attempt %d; CARLOS tries again while the fax is unread at the fax service.";
    private static final java.util.regex.Pattern ATTEMPT_COUNT = java.util.regex.Pattern.compile(" Attempt (\\d{1,8});");
    private final FaxConfigDao faxConfigDao;
    private final FaxJobDao faxJobDao;
    private final QueueDocumentLinkDao queueDocumentLinkDao;
    private final ProviderLabRoutingDao providerLabRoutingDao;
    private final FaxProviderClientFactory faxProviderClientFactory;
    private Logger log = MiscUtils.getLogger();

    /** Incoming directory for quarantined fax files, initialized at startup */
    private Path faxIncomingDir;

    /**
     * Set to true only when {@link #initialize()} succeeds. Polling and all import
     * operations are skipped when false so a misconfigured fax service never prevents
     * the rest of CARLOS EMR from starting or functioning.
     */
    private boolean initialized = false;

    /**
     * Guards against repeated "not initialized" log warnings on every poll cycle.
     * The actionable warning is already emitted once during {@link #initialize()}, so
     * subsequent poll cycles only need to log it once more to remain visible.
     */
    private volatile boolean pollInitializationWarningLogged = false;

    @Autowired
    public FaxImporter(FaxConfigDao faxConfigDao, FaxJobDao faxJobDao, QueueDocumentLinkDao queueDocumentLinkDao,
            ProviderLabRoutingDao providerLabRoutingDao, FaxProviderClientFactory faxProviderClientFactory) {
        this(faxConfigDao, faxJobDao, queueDocumentLinkDao, providerLabRoutingDao, faxProviderClientFactory,
                CarlosProperties.getInstance().getDocumentDirectory());
    }

    /** Test seam: lets a test point the importer at a scratch document directory. */
    FaxImporter(FaxConfigDao faxConfigDao, FaxJobDao faxJobDao, QueueDocumentLinkDao queueDocumentLinkDao,
            ProviderLabRoutingDao providerLabRoutingDao, FaxProviderClientFactory faxProviderClientFactory,
            String documentDir) {
        this(faxConfigDao, faxJobDao, queueDocumentLinkDao, providerLabRoutingDao, faxProviderClientFactory,
                documentDir, java.time.Clock.systemUTC());
    }

    FaxImporter(FaxConfigDao faxConfigDao, FaxJobDao faxJobDao, QueueDocumentLinkDao queueDocumentLinkDao,
            ProviderLabRoutingDao providerLabRoutingDao, FaxProviderClientFactory faxProviderClientFactory,
            String documentDir, java.time.Clock clock) {
        this.faxConfigDao = faxConfigDao;
        this.faxJobDao = faxJobDao;
        this.queueDocumentLinkDao = queueDocumentLinkDao;
        this.providerLabRoutingDao = providerLabRoutingDao;
        this.faxProviderClientFactory = faxProviderClientFactory;
        this.documentDir = documentDir;
        this.pollBackoff = new FaxPollBackoff(clock);
    }

    /**
     * Validates directories and initializes the incoming fax directory at startup.
     *
     * <p>This method is intentionally non-fatal: configuration problems are logged as
     * warnings rather than thrown as exceptions. A misconfigured fax service must not
     * prevent CARLOS EMR from starting — fax is an optional feature. If initialization
     * fails, {@link #initialized} remains {@code false} and all poll/import operations
     * are silently skipped until the configuration is corrected and Tomcat is restarted.</p>
     *
     * <p>To resolve startup warnings, set {@code BASE_DOCUMENT_DIR} or {@code FAX_INCOMING_DIR}
     * in {@code carlos.properties}.</p>
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived from trusted configuration/constant/DB value, not user-controllable input")
    @PostConstruct
    public void initialize() {
        if (documentDir == null || documentDir.trim().isEmpty()) {
            log.warn("FaxImporter: DOCUMENT_DIR is not configured. Fax import is disabled. "
                    + "Configure DOCUMENT_DIR or BASE_DOCUMENT_DIR in carlos.properties.");
            return;
        }

        String incomingDirPath = CarlosProperties.getInstance().getFaxIncomingDirectory();
        if (incomingDirPath == null || incomingDirPath.trim().isEmpty()) {
            log.warn("FaxImporter: FAX_INCOMING_DIR cannot be resolved. Fax import is disabled. "
                    + "Configure FAX_INCOMING_DIR or BASE_DOCUMENT_DIR in carlos.properties.");
            return;
        }

        try {
            Path resolvedDir = Paths.get(incomingDirPath.trim());
            Files.createDirectories(resolvedDir);
            faxIncomingDir = resolvedDir;
            initialized = true;
            log.info("Fax incoming directory initialized");
        } catch (IOException | RuntimeException e) {
            // Log as error but do NOT throw — fax is optional and must not bring down the app.
            // Catches IOException (permission/disk errors), InvalidPathException (bad path strings),
            // and SecurityException (security manager rejection) to ensure startup is never blocked.
            log.error("FaxImporter: Cannot create fax incoming directory ({}). Fax import is disabled. "
                    + "Check permissions and disk space. Set FAX_INCOMING_DIR in carlos.properties "
                    + "to a directory writable by the application server.", e.getClass().getSimpleName());
        }
    }

    /**
     * Returns whether this service was successfully initialized at startup.
     *
     * @return true if the fax incoming directory is configured and writable
     */
    public boolean isInitialized() {
        return initialized;
    }

    /**
     * Polls all active fax provider accounts for inbound faxes and imports them into CARLOS EMR.
     *
     * <p>Before polling providers, retries any pending imports from the incoming directory
     * that failed on previous cycles. Then downloads new faxes using the three-phase strategy:
     * save locally, mark as read on provider, import into EMR.</p>
     *
     * @since 2014-08-29
     */
    public synchronized void poll() {

        if (!initialized) {
            if (!pollInitializationWarningLogged) {
                log.warn("FaxImporter is not initialized — fax directory configuration is missing or "
                        + "unwritable. Skipping poll. Check startup log for details and set "
                        + "BASE_DOCUMENT_DIR or FAX_INCOMING_DIR in carlos.properties.");
                pollInitializationWarningLogged = true;
            }
            return;
        }

        log.info("CHECKING REMOTE FOR INCOMING FAXES");

        long pollCheckpoint = pollBackoff.checkpoint();
        List<FaxConfig> faxConfigList = FaxRouting.supportedAccounts(faxConfigDao.findAll(null, null));
        pollBackoff.retainAccounts(faxConfigList.stream()
                .filter(fc -> fc.isActive() && fc.isDownload())
                .map(FaxConfig::getId).collect(java.util.stream.Collectors.toSet()));

        if (faxConfigList.isEmpty()) {
            log.warn("No fax accounts configured - scheduler running but nothing to poll");
            return;
        }

        // Retry any pending imports from previous failures before pulling new faxes
        retryPendingImports(faxConfigList);

        // Count active configs with download enabled
        long activeDownloadCount = faxConfigList.stream()
                .filter(fc -> fc.isActive() && fc.isDownload())
                .count();

        if (activeDownloadCount == 0) {
            log.warn("No active fax accounts with download enabled - scheduler running but nothing to poll");
            return;
        }

        for (FaxConfig faxConfig : faxConfigList) {
            Integer accountId = faxConfig.getId();
            if (!faxConfig.isActive() || !faxConfig.isDownload() || !pollBackoff.isDue(accountId, pollCheckpoint)) {
                continue;
            }

            if (faxConfigList.stream().anyMatch(other -> other != faxConfig
                    && FaxRouting.downloadsInbox(other, faxConfig.getFaxUser()))) {
                log.warn("Skipping fax account {} because multiple downloaders share its inbox", accountId);
                continue;
            }

            FaxProviderClient providerClient;
            List<FaxJob> faxList;
            try {
                providerClient = faxProviderClientFactory.getClient(faxConfig);
                if (!pollBackoff.isCurrent(accountId, pollCheckpoint)) {
                    continue;
                }
                faxList = providerClient.listInboundFaxes(faxConfig);
            } catch (FaxProviderException | RuntimeException e) {
                recordPollFailure(faxConfig, e, pollCheckpoint);
                continue;
            }
            if (!pollBackoff.isCurrent(accountId, pollCheckpoint)) {
                continue;
            }
            if (pollBackoff.recovered(accountId)) {
                log.warn("Inbound fax polling recovered for account {} ({})", accountId, faxConfig.getProviderType());
            }

            // Only account setup/listing failures back off the account. A local document failure
            // must not delay the next provider poll or turn a healthy connection into an outage.
            try {
                pollBackoff.retainFaxes(accountId, faxList.stream().map(FaxImporter::providerFaxKey)
                        .collect(java.util.stream.Collectors.toSet()));
                for (FaxJob receivedFax : faxList) {

                    receivedFax.setDirection(FaxJob.Direction.IN);
                    // Stamp the receiving account (its fax line) so duplicate
                    // detection can scope to this account and the row is
                    // attributable later. Providers do not set this on the
                    // listing.
                    receivedFax.setFax_line(faxConfig.getFaxNumber());

                    // Duplicate-import prevention keyed on the provider job id (SRFax FaxDetailsID):
                    // when mark-as-read failed on a previous cycle the fax stays in the UNREAD pull,
                    // and generateUniqueFilename() would happily file it as a brand-new document.
                    // Skip the download entirely and just retry clearing the unread flag.
                    // The lookup stays GLOBAL (so rows imported before this release, which have no
                    // fax_line, are still found); isAlreadyImported() does the account scoping,
                    // treating a row whose fax_line matches THIS account -- or is blank (legacy) --
                    // as ours, and a row bearing a DIFFERENT account's fax_line as not ours (two
                    // accounts/backends can reuse the same numeric job id).
                    if (receivedFax.getJobId() != null
                            && isAlreadyImported(faxJobDao.findByProviderJobId(receivedFax.getJobId()),
                                    faxConfig.getFaxNumber())) {
                        log.info("Skipping already-imported fax with provider job id {} - retrying provider acknowledgement",
                                receivedFax.getJobId());
                        try {
                            providerClient.markFaxAsRead(faxConfig, receivedFax);
                        } catch (FaxProviderException e) {
                            log.warn("Failed to mark already-imported fax as read - will retry next poll (HTTP {}, type={})",
                                    e.getHttpStatus(), e.getClass().getSimpleName());
                        }
                        continue;
                    }

                    String faxKey = providerFaxKey(receivedFax);
                    if (!pollBackoff.isFaxDue(accountId, faxKey)) {
                        continue;
                    }

                    FaxJob faxFile = null;

                    if (!FaxJob.STATUS.ERROR.equals(receivedFax.getStatus())) {
                        try {
                            faxFile = providerClient.downloadFax(faxConfig, receivedFax);
                        } catch (FaxProviderException e) {
                            log.error("Failed to download incoming fax from provider {} - marking as ERROR (HTTP {}, type={})",
                                    faxConfig.getProviderType(), e.getHttpStatus(), e.getClass().getSimpleName());
                            receivedFax.setStatus(FaxJob.STATUS.ERROR);
                            receivedFax.setStatusString("Incoming fax download failed. Check the fax service configuration and retry.");
                            pollBackoff.holdFax(accountId, faxKey, recordFailedAttempt(receivedFax), pollCheckpoint);
                            continue;
                        }
                    }

                    // Phase 1: Save to incoming directory (quarantine)
                    Path incomingFile = null;
                    if (faxFile != null) {
                        incomingFile = saveToIncoming(faxConfig, receivedFax, faxFile);
                    }

                    if (incomingFile == null) {
                        // Download or save failed - leave fax unread on provider for retry
                        if (receivedFax.getStatus() == null) {
                            receivedFax.setStatus(FaxJob.STATUS.ERROR);
                        }
                        if (receivedFax.getStatusString() == null) {
                            receivedFax.setStatusString("Download or save to incoming directory failed");
                        }
                        pollBackoff.holdFax(accountId, faxKey, recordFailedAttempt(receivedFax), pollCheckpoint);
                        continue;
                    }

                    // Phase 2: Content is safe locally - mark as read on provider.
                    // If this fails, the fax may be re-downloaded on next poll.
                    // The file already exists in incoming dir so dedup is handled by filename uniqueness.
                    try {
                        providerClient.markFaxAsRead(faxConfig, receivedFax);
                    } catch (FaxProviderException e) {
                        log.warn("Failed to mark fax as read on provider - may re-download on next poll (HTTP {}, type={})",
                                e.getHttpStatus(), e.getClass().getSimpleName());
                    }

                    // Phase 3: Import from incoming directory into EMR
                    String fileName = null;
                    EDoc edoc = importFromIncoming(incomingFile, faxConfig, receivedFax);

                    if (edoc != null) {
                        fileName = edoc.getFileName();

                        // Route to provider inbox
                        try {
                            int docId = Integer.parseInt(edoc.getDocId());
                            providerRouting(docId);
                        } catch (NumberFormatException e) {
                            log.error("Invalid document ID - document saved but routing failed ({})",
                                    e.getClass().getSimpleName());
                            receivedFax.setStatus(FaxJob.STATUS.ERROR);
                            receivedFax.setStatusString("Imported but routing failed - manual assignment required");
                        } catch (RuntimeException e) {
                            log.error("Provider routing failed - document exists but not in provider inbox ({})",
                                    e.getClass().getSimpleName());
                            receivedFax.setStatus(FaxJob.STATUS.ERROR);
                            receivedFax.setStatusString("IMPORTED BUT ROUTING FAILED - NEEDS MANUAL ASSIGNMENT");
                        }
                    } else {
                        // Import failed but file is safe in incoming directory for retry
                        receivedFax.setStatus(FaxJob.STATUS.ERROR);
                        receivedFax.setStatusString("Downloaded but import failed - pending retry from incoming directory");
                    }

                    // Looked up under the provider's file name, which the next lines replace.
                    FaxJob failedRow = findFailedRow(receivedFax);
                    if (fileName != null) {
                        receivedFax.setFile_name(fileName);
                    } else {
                        // Import failed: keep a usable reference (the quarantined file) instead of
                        // persisting a row with a null filename.
                        receivedFax.setFile_name(incomingFile.getFileName().toString());
                    }
                    if (failedRow == null) {
                        saveFaxJob(new FaxJob(receivedFax));
                    } else {
                        // The fax has arrived after all, so its error row must not stay behind.
                        failedRow.setStatus(receivedFax.getStatus());
                        failedRow.setStatusString(clampStatusString(receivedFax.getStatusString(), ""));
                        failedRow.setFile_name(receivedFax.getFile_name());
                        failedRow.setStamp(receivedFax.getStamp());
                        faxJobDao.merge(failedRow);
                    }
                }

            } catch (RuntimeException e) {
                log.error("Unexpected error processing faxes for account {} ({}) - continuing with next account ({})",
                        faxConfig.getId(), faxConfig.getProviderType(), e.getClass().getSimpleName());
            }
        }

    }

    /** Identifies one unread fax of an account from poll to poll. */
    private static String providerFaxKey(FaxJob fax) {
        return fax.getJobId() != null ? "id " + fax.getJobId() : "name " + fax.getFile_name();
    }

    /**
     * Records that an unread fax could not be fetched. The fax is listed again by every poll, so its
     * one row is updated instead of joined by another; the time it was first seen stays.
     *
     * @return how often the fax was tried, this time included
     */
    private int recordFailedAttempt(FaxJob receivedFax) {
        FaxJob row = findFailedRow(receivedFax);
        int attempts = 1;
        if (row != null && row.getStatusString() != null) {
            var earlier = ATTEMPT_COUNT.matcher(row.getStatusString());
            if (earlier.find()) {
                attempts += Integer.parseInt(earlier.group(1));
            }
        }
        String status = clampStatusString(receivedFax.getStatusString(), String.format(ATTEMPT_NOTE, attempts));
        if (row == null) {
            receivedFax.setStatusString(status);
            saveFaxJob(new FaxJob(receivedFax));
        } else {
            row.setStatusString(status);
            // Staff who resolved the row know about this fax; only its arrival changes the row again.
            if (row.getStatus() != FaxJob.STATUS.RESOLVED) {
                row.setStatus(FaxJob.STATUS.ERROR);
            }
            faxJobDao.merge(row);
        }
        return attempts;
    }

    /**
     * Finds the row of an earlier failed try of the same fax on the same line. Only called once
     * {@link #isAlreadyImported} has ruled out a row that shows the fax is already held.
     */
    private FaxJob findFailedRow(FaxJob receivedFax) {
        List<FaxJob> rows = receivedFax.getJobId() != null
                ? faxJobDao.findByProviderJobId(receivedFax.getJobId())
                : faxJobDao.findByFileName(receivedFax.getFile_name());
        String line = receivedFax.getFax_line();
        return rows.stream()
                .filter(row -> row.getDirection() == FaxJob.Direction.IN)
                .filter(row -> row.getStatus() == FaxJob.STATUS.ERROR || row.getStatus() == FaxJob.STATUS.RESOLVED)
                .filter(row -> blank(line) ? blank(row.getFax_line()) : FaxRouting.sameLine(line, row.getFax_line()))
                .max(java.util.Comparator.comparing(FaxJob::getId)).orElse(null);
    }

    private void recordPollFailure(FaxConfig faxConfig, Exception failure, long pollCheckpoint) {
        if (pollBackoff.failed(faxConfig.getId(), pollCheckpoint)) {
            String httpStatus = failure instanceof FaxProviderException providerFailure && providerFailure.getHttpStatus() > 0
                    ? Integer.toString(providerFailure.getHttpStatus()) : "n/a";
            log.error("Inbound fax polling failed for account {} ({}, HTTP {}, type={}); retries will back off up to one hour. "
                            + "Check credentials and configuration in Administration > Faxes > Configure Fax.",
                    faxConfig.getId(), faxConfig.getProviderType(), httpStatus, failure.getClass().getSimpleName());
        } else {
            PollingFailure state = pollBackoff.snapshot().get(faxConfig.getId());
            // Attempts 2-7 follow delays of 1, 2, 4, 8, 16 and 32 minutes.
            // Attempt 8 is the first retry after the one-hour cap was reached.
            // A configuration reset can discard a stale poll's failure state.
            if (state != null && state.attempts() >= 8) {
                log.warn("Inbound fax polling still failing for account {} ({}) after {} consecutive failed polls; "
                                + "retries remain one hour apart. Check Administration > Faxes > Configure Fax.",
                        faxConfig.getId(), faxConfig.getProviderType(), state.attempts());
            }
        }
    }

    /**
     * Returns failing inbound accounts for the privileged fax administration view. Resets on application restart.
     *
     * @return immutable {@code Map<Integer, PollingFailure>} keyed by persisted fax account ID
     */
    public Map<Integer, PollingFailure> getPollingFailures() {
        return pollBackoff.snapshot();
    }

    /**
     * Allows an account to retry at the next scheduled poll after an administrator
     * saves its configuration or successfully verifies its connection.
     *
     * @param accountId Integer fax configuration ID. Null and non-positive IDs are ignored.
     * @since 2026-11-16
     */
    public void resetPollingBackoff(Integer accountId) {
        if (accountId != null && accountId > 0) {
            pollBackoff.reset(accountId);
        }
    }

    /**
     * Tracks a saved account while an administrator verifies its credentials.
     *
     * @param accountId the persisted account identifier
     * @return a probe to close when verification finishes
     * @throws NullPointerException if no account identifier is supplied
     */
    public PollingBackoffProbe beginPollingBackoffProbe(Integer accountId) {
        return new PollingBackoffProbe(accountId);
    }

    /** Keeps the account's reset marker available until a credential probe ends. */
    public final class PollingBackoffProbe implements AutoCloseable {
        private final Integer accountId;
        private final long checkpoint;
        private boolean closed;

        private PollingBackoffProbe(Integer accountId) {
            this.accountId = java.util.Objects.requireNonNull(accountId);
            checkpoint = pollBackoff.beginProbe(accountId);
        }

        /** Clear the retry deadline only if the verified configuration generation is current. */
        public synchronized void resetIfCurrent() {
            if (!closed) {
                pollBackoff.resetAfterProbe(accountId, checkpoint);
            }
        }

        @Override
        public synchronized void close() {
            if (!closed) {
                closed = true;
                pollBackoff.endProbe(accountId);
            }
        }
    }

    /**
     * Safe operational metadata; never contains credentials or provider response text.
     *
     * @param attempts int number of consecutive failed polls
     * @param firstFailure Instant when the current failure streak began
     * @param nextRetry Instant at or after which the next poll may be attempted
     */
    public record PollingFailure(int attempts, java.time.Instant firstFailure, java.time.Instant nextRetry) { }

    /**
     * Saves a downloaded fax to the incoming directory (quarantine) with validation.
     *
     * <p>Decodes base64 content, validates PDF integrity, and saves with a collision-free
     * filename under {@code FAX_INCOMING_DIR/{configId}/}. Uses a temp file + atomic move
     * pattern to prevent partial writes.</p>
     *
     * @param faxConfig the fax account configuration (provides config ID for subdirectory)
     * @param receivedFax fax metadata from provider (status updated on error)
     * @param faxFile fax content with base64-encoded PDF document
     * @return Path to the saved file in the incoming directory, or null if save failed
     */
    private Path saveToIncoming(FaxConfig faxConfig, FaxJob receivedFax, FaxJob faxFile) {
        File tempFile = null;
        Path downloadedPath = faxFile.getDocumentPath();

        try {
            // Create config-specific subdirectory
            Path configDir = faxIncomingDir.resolve(String.valueOf(faxConfig.getId()));
            Files.createDirectories(configDir);

            // Generate collision-free filename
            String uniqueFilename = generateUniqueFilename(receivedFax.getFile_name());

            // Validate path security
            File validatedPathFile = PathValidationUtils.validatePath(uniqueFilename, configDir.toFile());
            Path targetFile = validatedPathFile.toPath();

            // The final rename always publishes from this same-filesystem temporary file.
            tempFile = Files.createTempFile(configDir, "fax-tmp-", ".pdf").toFile();
            if (downloadedPath != null) {
                stageDownloadedSpool(downloadedPath, tempFile.toPath());
            } else {
                String document = faxFile.getDocument();
                if (document == null) {
                    log.warn("Incoming fax Base64 document payload is missing");
                    receivedFax.setStatus(FaxJob.STATUS.ERROR);
                    receivedFax.setStatusString("Base64 decode failed: missing fax document payload");
                    return null;
                }
                decodeLegacyDocument(document, tempFile.toPath());
            }

            if (tempFile.length() == 0) {
                throw new FaxProviderException("Decoded file is empty (0 bytes)");
            }

            int numberOfPages = validateAndCountPages(tempFile);
            if (numberOfPages == 0) {
                throw new FaxProviderException("PDF validation failed - 0 pages");
            }

            // Atomic move to final location within incoming directory
            Files.move(tempFile.toPath(), targetFile, StandardCopyOption.ATOMIC_MOVE);
            tempFile = null; // Moved successfully
            log.info("Fax saved to incoming directory for account {}", faxConfig.getId());
            return targetFile;

        } catch (FaxProviderException e) {
            log.error("Fax validation failed ({})", e.getClass().getSimpleName());
            receivedFax.setStatus(FaxJob.STATUS.ERROR);
            receivedFax.setStatusString("Incoming fax content validation failed (Base64 or PDF).");
            return null;
        } catch (IOException e) {
            log.error("File I/O error saving fax to incoming directory ({})", e.getClass().getSimpleName());
            receivedFax.setStatus(FaxJob.STATUS.ERROR);
            receivedFax.setStatusString("Unable to save the incoming fax file.");
            return null;
        } catch (SecurityException e) {
            log.error("SECURITY: Path validation failed for fax ({})", e.getClass().getSimpleName());
            receivedFax.setStatus(FaxJob.STATUS.ERROR);
            receivedFax.setStatusString("Security validation failed - suspicious filename");
            return null;
        } finally {
            faxFile.setDocumentPath(null);
            deleteDownloadedSpool(downloadedPath);
            deleteStagingFile(tempFile);
        }
    }

    private void stageDownloadedSpool(Path source, Path target) throws IOException {
        File spoolFile = source.toFile();
        if (!PathValidationUtils.isInAllowedTempDirectory(spoolFile)) {
            throw new SecurityException("Fax spool is outside the temporary directory");
        }
        PathValidationUtils.validateExistingPath(spoolFile, new File(System.getProperty("java.io.tmpdir")));
        // A cross-filesystem copy/delete fallback targets a name the retry scanner ignores.
        moveFile(source, target);
    }

    private void decodeLegacyDocument(String document, Path target) throws IOException, FaxProviderException {
        try (var text = org.apache.commons.io.input.ReaderInputStream.builder()
                    .setReader(new java.io.StringReader(document))
                    .setCharset(java.nio.charset.StandardCharsets.US_ASCII).get();
                var decoded = java.util.Base64.getMimeDecoder().wrap(text);
                var output = Files.newOutputStream(target)) {
            byte[] buffer = new byte[8192];
            while (true) {
                int read;
                try {
                    read = decoded.read(buffer);
                } catch (IOException e) {
                    throw new FaxProviderException("Base64 decode failed", e);
                }
                if (read < 0) {
                    break;
                }
                output.write(buffer, 0, read);
            }
        }
    }

    private void deleteDownloadedSpool(Path path) {
        if (path != null && PathValidationUtils.isInAllowedTempDirectory(path.toFile())) {
            try {
                Files.deleteIfExists(path);
            } catch (IOException _) {
                log.warn("Failed to delete incoming fax spool file");
            }
        }
    }

    private void deleteStagingFile(File file) {
        if (file != null && file.exists() && !file.delete()) {
            log.warn("Failed to delete temporary incoming fax file");
        }
    }

    /**
     * Imports a fax file from the incoming directory into the EMR document system.
     *
     * <p>Moves the file from the incoming directory to DOCUMENT_DIR, creates a document record
     * in the database, and adds it to the document review queue. If import fails, the file
     * is left in (or moved back to) the incoming directory for retry on the next poll cycle.</p>
     *
     * @param incomingFile path to the PDF file in the incoming directory
     * @param faxConfig fax account configuration (provides queue ID)
     * @param receivedFax fax metadata (status updated on error)
     * @return EDoc if import succeeded, null if failed (file remains in incoming dir)
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    private EDoc importFromIncoming(Path incomingFile, FaxConfig faxConfig, FaxJob receivedFax) {
        String uniqueFilename = incomingFile.getFileName().toString();

        try {
            // Validate PDF and count pages
            int numberOfPages = validateAndCountPages(incomingFile.toFile());

            // Create the EDoc first: its constructor prepends the DMS yyyyMMddHHmmss prefix to the
            // filename, and the physical file MUST be stored under that final name. Moving the file
            // under the unprefixed name (the previous behavior) produced document rows whose files
            // could never be found by the viewer.
            EDoc newDoc = new EDoc("Received Fax", "Received Fax", uniqueFilename, "",
                    DEFAULT_USER, DEFAULT_USER, "", 'A',
                    DateFormatUtils.format(receivedFax.getStamp() != null ? receivedFax.getStamp() : new Date(), "yyyy-MM-dd"),
                    "", "", "demographic", DEFAULT_USER, numberOfPages);
            newDoc.setDocPublic("0");
            newDoc.setContentType("application/pdf");
            newDoc.setNumberOfPages(numberOfPages);

            // Validate and resolve the final (DMS-prefixed) path in DOCUMENT_DIR
            File finalFile = PathValidationUtils.validatePath(newDoc.getFileName(), new File(documentDir));

            // Move from incoming to DOCUMENT_DIR under the exact name the document row will carry
            moveFile(incomingFile, finalFile.toPath());

            String doc_no;
            try {
                doc_no = EDocUtil.addDocumentSQL(newDoc);
            } catch (RuntimeException e) {
                // The DAO persist path throws unchecked (PersistenceException, NPE on a null id)
                // rather than returning null, and at this point the PDF has already been moved out
                // of the incoming directory. Without this compensation the exception would escape
                // to poll()'s log-only account catch with the file stranded in DOCUMENT_DIR: no
                // document row, no fax row, and (mark-as-read having already run) no re-download —
                // the fax would become permanently invisible. Move the file back so
                // retryPendingImports can recover it next cycle.
                log.error("Failed to persist document record for fax - moving file back to incoming directory ({})",
                        e.getClass().getSimpleName());
                receivedFax.setStatus(FaxJob.STATUS.ERROR);
                receivedFax.setStatusString("Downloaded but import failed - pending retry from incoming directory");
                try {
                    moveFile(finalFile.toPath(), incomingFile);
                } catch (IOException moveBackEx) {
                    log.error("CRITICAL: Cannot move fax back to incoming directory; manual recovery required ({})",
                            moveBackEx.getClass().getSimpleName());
                }
                return null;
            }
            if (doc_no == null || doc_no.trim().isEmpty()) {
                log.error("Failed to create document record for fax - moving file back to incoming directory");
                receivedFax.setStatus(FaxJob.STATUS.ERROR);
                receivedFax.setStatusString("FAILED TO CREATE DOCUMENT RECORD - pending retry");
                // Move back to incoming for retry
                try {
                    moveFile(finalFile.toPath(), incomingFile);
                } catch (IOException moveBackEx) {
                    log.error("CRITICAL: Cannot move fax back to incoming directory; manual recovery required ({})",
                            moveBackEx.getClass().getSimpleName());
                }
                return null;
            }

            // Add to document queue for staff review
            Integer queueId = faxConfig.getQueue();
            if (queueId == null || queueId < 1) {
                queueId = 1;
                log.warn("FaxConfig has no valid queue ID, defaulting to queue 1");
            }
            int docNum;
            try {
                docNum = Integer.parseInt(doc_no);
            } catch (NumberFormatException e) {
                log.error("Invalid document ID from EDocUtil ({})", e.getClass().getSimpleName());
                receivedFax.setStatus(FaxJob.STATUS.ERROR);
                receivedFax.setStatusString("Internal error: invalid document ID format");
                return null;
            }

            try {
                queueDocumentLinkDao.addActiveQueueDocumentLink(queueId, docNum);
                log.info("Added fax to document queue: queue_id={}, doc_id={}", queueId, docNum);
            } catch (RuntimeException e) {
                // The DAO now propagates persist failures instead of swallowing them (a swallowed
                // failure left the fax outside its work queue, looking successful). By this point the
                // file has already been moved out of the incoming directory and the document row is
                // committed, so there is nothing left to retry and no compensation to run: rethrowing
                // would escape every handler below, skip the move-back, and abort the whole sweep for
                // the remaining faxes. Record the partial import instead, and keep the document — an
                // imported-but-unqueued fax is recoverable by an operator; a lost one is not.
                log.error("Fax document {} was imported but could not be linked to queue {}; "
                        + "it will not appear in the queue until linked manually ({})",
                        docNum, queueId, e.getClass().getSimpleName());
                receivedFax.setStatus(FaxJob.STATUS.ERROR);
                receivedFax.setStatusString("IMPORTED BUT NOT QUEUED - link document " + docNum
                        + " to queue " + queueId + " manually");
            }

            newDoc.setDocId(doc_no);
            return newDoc;

        } catch (FaxProviderException e) {
            log.error("PDF validation failed during import ({})", e.getClass().getSimpleName());
            receivedFax.setStatus(FaxJob.STATUS.ERROR);
            receivedFax.setStatusString("Incoming fax PDF validation failed during import.");
            return null;
        } catch (IOException e) {
            log.error("File I/O error during import from incoming ({})", e.getClass().getSimpleName());
            receivedFax.setStatus(FaxJob.STATUS.ERROR);
            receivedFax.setStatusString("File system error during import - pending retry");
            return null;
        } catch (SecurityException e) {
            log.error("SECURITY: Path validation failed during import ({})", e.getClass().getSimpleName());
            receivedFax.setStatus(FaxJob.STATUS.ERROR);
            receivedFax.setStatusString("Security validation failed during import");
            return null;
        }
    }

    /**
     * Retries importing any PDF files left in the incoming directory from previous failed cycles.
     *
     * <p>Scans each config-ID subdirectory under FAX_INCOMING_DIR for PDF files and attempts
     * to import them into the EMR. Successfully imported files are moved to DOCUMENT_DIR;
     * files that still fail are left in place for the next retry cycle.</p>
     *
     * @param faxConfigList all fax configurations (for queue routing lookup)
     */
    private void retryPendingImports(List<FaxConfig> faxConfigList) {
        if (faxIncomingDir == null || !Files.exists(faxIncomingDir)) {
            return;
        }

        Map<Integer, FaxConfig> configMap = new HashMap<>();
        for (FaxConfig fc : faxConfigList) {
            if (fc.getId() != null) {
                configMap.put(fc.getId(), fc);
            }
        }

        try (DirectoryStream<Path> configDirs = Files.newDirectoryStream(faxIncomingDir)) {
            for (Path configDir : configDirs) {
                if (!Files.isDirectory(configDir)) {
                    continue;
                }

                Integer configId;
                try {
                    configId = Integer.parseInt(configDir.getFileName().toString());
                } catch (NumberFormatException e) {
                    continue; // Not a config ID directory
                }

                FaxConfig faxConfig = configMap.get(configId);
                if (faxConfig == null) {
                    log.warn("Pending fax files in incoming/{} but no eligible SRFax configuration - manual review required", configId);
                    continue;
                }

                try (DirectoryStream<Path> pdfFiles = Files.newDirectoryStream(configDir, FaxImporter::isPdf)) {
                    for (Path pdfFile : pdfFiles) {
                        // Skip temp files from interrupted saves
                        if (pdfFile.getFileName().toString().startsWith("fax-tmp-")) {
                            continue;
                        }

                        log.info("Retrying import of pending fax for account {}", configId);

                        // Per-file isolation: an unchecked failure on one pending fax must not abort
                        // the sweep for every fax behind it in the directory. The enclosing catch only
                        // handles IOException, so before this guard a single RuntimeException escaping
                        // importFromIncoming stranded the rest of the backlog until the next cycle --
                        // and if it recurred, indefinitely.
                        try {
                            FaxJob retryFax = new FaxJob();
                            retryFax.setFile_name(pdfFile.getFileName().toString());
                            retryFax.setDirection(FaxJob.Direction.IN);
                            // Stamp the receiving account like the poll path, so
                            // dedup scoping and attribution apply to retry rows too.
                            retryFax.setFax_line(faxConfig.getFaxNumber());
                            try {
                                retryFax.setStamp(new Date(Files.getLastModifiedTime(pdfFile).toMillis()));
                            } catch (IOException e) {
                                retryFax.setStamp(new Date());
                            }

                            EDoc edoc = importFromIncoming(pdfFile, faxConfig, retryFax);
                            if (edoc != null) {
                                try {
                                    providerRouting(Integer.parseInt(edoc.getDocId()));
                                } catch (RuntimeException e) {
                                    log.error("Routing failed for retried fax import ({})",
                                            e.getClass().getSimpleName());
                                    retryFax.setStatus(FaxJob.STATUS.ERROR);
                                    retryFax.setStatusString("IMPORTED ON RETRY BUT ROUTING FAILED - NEEDS MANUAL ASSIGNMENT");
                                }

                                if (retryFax.getStatus() == null) {
                                    retryFax.setStatus(FaxJob.STATUS.RECEIVED);
                                }
                                retryFax.setFile_name(edoc.getFileName());
                                saveFaxJob(retryFax);
                                resolvePendingRetryRows(pdfFile.getFileName().toString(), edoc.getFileName());
                                log.info("Successfully imported pending fax on retry for account {}", configId);
                            } else {
                                // Still failing - leave for next cycle, don't create duplicate FaxJob records
                                log.warn("Retry import still failing for account {}", configId);
                            }
                        } catch (RuntimeException e) {
                            log.error("Unexpected failure retrying pending fax for account {}; continuing with the "
                                    + "remaining pending faxes ({})", configId, e.getClass().getSimpleName());
                        }
                    }
                }
            }
        } catch (IOException e) {
            log.error("Error scanning incoming fax directory for retry ({})", e.getClass().getSimpleName());
        }
    }

    /** Local evidence only. A retired remote inbox must be checked separately by its operator. */
    public record BlockedAccount(int accountId, FaxJobDao.BlockedWork work, Long pendingFiles) {}

    public List<BlockedAccount> blockedAccounts(List<FaxConfig> accounts) {
        List<FaxConfig> supported = FaxRouting.supportedAccounts(accounts);
        List<BlockedAccount> blocked = new ArrayList<>();
        for (FaxConfig account : accounts) {
            if (supported.contains(account)) continue;
            Long pending = pendingFileCount(account.getId());
            String line = account.getFaxNumber();
            // Fresh installations include a blank, inactive seed row. Never reuse its ID.
            if (!account.isActive() && blank(line) && blank(account.getFaxUser()) && blank(account.getUrl())
                    && Long.valueOf(0).equals(pending)) continue;
            blocked.add(new BlockedAccount(account.getId(), faxJobDao.countBlockedWork(line), pending));
        }
        return blocked;
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private Long pendingFileCount(int accountId) {
        if (faxIncomingDir == null || !Files.isDirectory(faxIncomingDir)) return null;
        Path directory = faxIncomingDir.resolve(Integer.toString(accountId));
        if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) return 0L;
        try {
            return scanPendingFiles(directory, (file, attributes) -> {});
        } catch (IOException | DirectoryIteratorException | SecurityException failure) {
            log.warn("Could not count pending faxes for disabled account {} ({})", accountId,
                    failure.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * Enumerate completed local downloads once per view. Never follow an account or PDF link.
     * Keep readable entries when an individual file is unavailable, but withhold the total.
     */
    private Long scanPendingFiles(Path directory, BiConsumer<Path, BasicFileAttributes> visitor)
            throws IOException {
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) return null;
        long count = 0;
        boolean complete = true;
        try (var files = Files.newDirectoryStream(directory, FaxImporter::isPdf)) {
            for (Path file : files) {
                if (file.getFileName().toString().startsWith("fax-tmp-")) continue;
                BasicFileAttributes attributes;
                try {
                    attributes = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                } catch (IOException | SecurityException failure) {
                    complete = false;
                    log.warn("Cannot inspect pending fax metadata ({})", failure.getClass().getSimpleName());
                    continue;
                }
                if (!attributes.isRegularFile()) {
                    complete = false;
                    continue;
                }
                visitor.accept(file, attributes);
                count++;
            }
        }
        return complete ? count : null;
    }

    /** Only a complete scan establishes the total. Keep readable files available for review. */
    public record PendingInbox(List<Map<String, Object>> files, boolean complete) {}

    public PendingInbox listPendingIncomingFaxes() {
        List<Map<String, Object>> pending = new ArrayList<>();
        if (faxIncomingDir == null) return new PendingInbox(List.of(), false);
        boolean complete = true;

        try (DirectoryStream<Path> configDirs = Files.newDirectoryStream(faxIncomingDir)) {
            for (Path configDir : configDirs) {
                String configIdStr = configDir.getFileName().toString();
                try {
                    Integer.parseInt(configIdStr);
                } catch (NumberFormatException e) {
                    continue;
                }

                try {
                    Long count = scanPendingFiles(configDir, (file, attributes) -> pending.add(Map.of(
                            "fileName", file.getFileName().toString(),
                            "configId", configIdStr,
                            "sizeBytes", attributes.size(),
                            "lastModifiedMs", attributes.lastModifiedTime().toMillis())));
                    if (count == null) complete = false;
                } catch (IOException | DirectoryIteratorException | SecurityException e) {
                    complete = false;
                    log.warn("Could not list an incoming fax folder ({})", e.getClass().getSimpleName());
                }
            }
        } catch (IOException | DirectoryIteratorException | SecurityException e) {
            complete = false;
            log.warn("Could not list the incoming fax directory ({})", e.getClass().getSimpleName());
        }

        return new PendingInbox(pending, complete);
    }

    /**
     * Moves a file, preferring atomic move but falling back to copy+delete for cross-filesystem moves.
     *
     * @param source source path
     * @param target target path
     * @throws IOException if the move fails
     */
    // Package-private seam for simulating a failed cross-filesystem staging copy.
    void moveFile(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            log.warn("Atomic move not supported - falling back to copy+delete (cross-filesystem?)");
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
            Files.delete(source);
        }
    }

    /**
     * Generates collision-free unique filename.
     *
     * <p>Format: {@code yyyyMMdd-HHmmss-NNNNN-originalname.pdf} where NNNNN is an atomic
     * sequence counter that prevents same-second collisions across threads.</p>
     *
     * @param originalFilename Original filename from fax provider (may not be unique)
     * @return Guaranteed unique filename
     */
    private String generateUniqueFilename(String originalFilename) {
        String timestamp = new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date());
        long sequence = fileCounter.incrementAndGet();
        String sanitized = sanitizeFilename(originalFilename);

        return String.format("%s-%05d-%s", timestamp, sequence, sanitized);
    }

    /**
     * Sanitizes filename by removing dangerous characters and ensuring .pdf extension.
     *
     * @param filename Original filename
     * @return Sanitized filename safe for filesystem
     */
    private String sanitizeFilename(String filename) {
        if (filename == null || filename.trim().isEmpty()) {
            return "fax-" + System.currentTimeMillis() + ".pdf";
        }

        String sanitized = filename.trim()
            .replace("..", "")
            .replace("|", "-")
            .replace("\\", "-")
            .replace("/", "-")
            .replace(":", "-")
            .replace("*", "-")
            .replace("?", "-")
            .replace("\"", "-")
            .replace("<", "-")
            .replace(">", "-")
            .replace(".tif", ".pdf")
            .replace(".TIF", ".pdf")
            .replace(".TIFF", ".pdf");

        if (!sanitized.toLowerCase().endsWith(".pdf")) {
            sanitized += ".pdf";
        }

        return sanitized;
    }

    /**
     * Validates PDF and counts pages using OpenPDF's PdfReader.
     *
     * @param pdfFile PDF file to validate
     * @return number of pages if valid PDF
     * @throws FaxProviderException if PDF is corrupted, password-protected, or has 0 pages
     */
    private int validateAndCountPages(File pdfFile) throws FaxProviderException {
        // Keep the file scoped even if PdfReader's constructor rejects a corrupt PDF.
        // Partial reading prevents validation from materializing the streamed document.
        try (var file = new org.openpdf.text.pdf.RandomAccessFileOrArray(pdfFile.getAbsolutePath(), false, true);
                var reader = new PdfReader(file, null)) {
            int pages = reader.getNumberOfPages();

            if (pages == 0) {
                throw new FaxProviderException("PDF has 0 pages");
            }

            log.debug("PDF validation successful: {} pages", pages);
            return pages;

        } catch (org.openpdf.text.exceptions.BadPasswordException e) {
            throw new FaxProviderException("PDF is password-protected - cannot process");
        } catch (IOException e) {
            throw new FaxProviderException("Cannot read PDF file for incoming fax");
        }
    }

    /**
     * Decides whether a remote fax (matched by provider job id) is already held locally —
     * imported into the EMR or safely quarantined for the retry path — and therefore must
     * not be downloaded again.
     *
     * <p>Rows that count as "already held": a successful import (status RECEIVED); a routing
     * failure after import (statusString starts with "imported" — two casings exist in this
     * class, so the comparison is case-insensitive); and a download that quarantined the file
     * but failed the EMR import (statusString starts with "downloaded but import failed").
     * The quarantined file belongs to {@code retryPendingImports}, whose retry row carries no
     * provider job id — re-pulling from the provider here would file a duplicate document once
     * that retry succeeds.</p>
     *
     * <p>Pre-download failures ("Download failed...", "Download or save to incoming directory
     * failed") do NOT count: no local copy exists, so a re-download is the correct retry.</p>
     *
     * <p>Outbound rows never count: provider job ids from different sources (an old middleware
     * relay's local ids, SRFax FaxDetailsIDs) share the {@code jobId} column, so an OUT row
     * that merely collides on the number must not suppress importing a genuinely new inbound
     * fax — a false positive here means the fax is marked read and silently never imported.
     * Legacy rows with a null direction are still considered (pre-direction inbound rows).</p>
     *
     * @param priorRows previously persisted rows sharing the provider job id
     * @return true when any prior inbound row proves the document is already held locally
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    boolean isAlreadyImported(List<FaxJob> priorRows, String accountFaxLine) {
        if (priorRows == null) {
            return false;
        }
        for (FaxJob prior : priorRows) {
            if (FaxJob.Direction.OUT.equals(prior.getDirection())) {
                continue;
            }
            // Account scoping on the receiving fax line: two accounts or
            // backends can reuse the same numeric provider job id, so a prior
            // row that names a DIFFERENT account is not ours. Comparison is on
            // the last 10 digits so a provider-supplied 11-digit line (e.g. a
            // middleware backend) still matches a 10-digit configured number.
            // A blank/null prior fax_line is a legacy row (imports did not
            // stamp it before this release) — treat it as ours so an upgrade
            // never re-imports an already-held fax. If THIS account has no
            // fax line to scope by, a row bearing some other account's line
            // cannot be confirmed ours, so it is skipped. fax_line is the best
            // account key on the row today; a number genuinely shared by two
            // backends cannot be told apart without a per-config identity.
            String priorLine = prior.getFax_line();
            if (priorLine != null && !priorLine.trim().isEmpty()
                    && !sameFaxLine(priorLine, accountFaxLine)) {
                continue;
            }
            if (FaxJob.STATUS.RECEIVED.equals(prior.getStatus())) {
                return true;
            }
            String statusString = prior.getStatusString();
            if (statusString == null) {
                continue;
            }
            String normalized = statusString.trim().toLowerCase();
            if (normalized.startsWith("imported") || normalized.startsWith("downloaded but import failed")) {
                return true;
            }
        }
        return false;
    }

    /** Only North American protocol lines can scope the same received document. */
    private static boolean sameFaxLine(String a, String b) {
        return FaxDestination.sameAccount(a, b);
    }

    /**
     * Marks the original "Downloaded but import failed - pending retry" rows as imported once
     * the pending-file retry has succeeded.
     *
     * <p>The retry row created by {@code retryPendingImports} carries no provider job id and no
     * linkage to the original failed row, so without this the queue view keeps a permanent ERROR
     * row promising a retry that already happened. The original row was persisted under the
     * quarantined file's name, which is how it is found here. RECEIVED keeps the row matching
     * {@link #isAlreadyImported} (dedup unaffected) and removes it from the action-button paths.</p>
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private void resolvePendingRetryRows(String quarantinedFileName, String importedFileName) {
        try {
            for (FaxJob prior : faxJobDao.findByFileName(quarantinedFileName)) {
                if (FaxJob.Direction.OUT.equals(prior.getDirection())) {
                    continue;
                }
                String statusString = prior.getStatusString();
                if (statusString != null
                        && statusString.trim().toLowerCase().startsWith("downloaded but import failed")) {
                    prior.setStatus(FaxJob.STATUS.RECEIVED);
                    prior.setStatusString("Imported from incoming directory by retry as " + importedFileName);
                    faxJobDao.merge(prior);
                }
            }
        } catch (RuntimeException e) {
            log.warn("Could not resolve pending-retry fax rows - queue view may show a stale retry row ({})",
                    e.getClass().getSimpleName());
        }
    }

    /**
     * Persists FaxJob record to database for tracking and audit.
     *
     * @param saveFax FaxJob to persist
     * @return FaxJob ID from database
     */
    /** faxes.statusString is varchar(255) and the deployment runs MariaDB in
     *  strict sql_mode, where an over-length value throws (Data too long)
     *  rather than truncating — which would abandon the rest of the import
     *  batch. Provider messages (a bounded-reader remedy, a stack detail)
     *  can exceed 255, so clamp here, the single persistence choke point. */
    private static final int STATUS_STRING_MAX = 255;

    private Integer saveFaxJob(FaxJob saveFax) {
        saveFax.setUser(DEFAULT_USER);
        saveFax.setStatusString(clampStatusString(saveFax.getStatusString(), ""));
        faxJobDao.persist(saveFax);
        return saveFax.getId();
    }

    /** Shortens {@code status} so that it fits the column together with a note that must stay whole. */
    private static String clampStatusString(String status, String note) {
        if (status == null) {
            return note.isEmpty() ? null : note.trim();
        }
        int room = STATUS_STRING_MAX - note.length();
        if (status.length() > room) {
            // Truncate on a CODE-POINT boundary: a plain substring can
            // split a surrogate pair, and utf8mb4 has no encoding for a lone
            // surrogate — under strict sql_mode that INSERT throws "Incorrect
            // string value" and abandons the batch, the very failure this
            // clamp exists to avoid. offsetByCodePoints backs off to the last
            // whole code point at or before the limit.
            int end = status.offsetByCodePoints(0,
                    Math.min(room, status.codePointCount(0, status.length())));
            return status.substring(0, end) + note;
        }
        return status + note;
    }

    /**
     * Routes fax document to provider inbox system.
     *
     * @param labNo Document ID from EDocUtil.addDocumentSQL()
     */
    private void providerRouting(Integer labNo) {
        ProviderLabRoutingModel providerLabRouting = new ProviderLabRoutingModel();
        providerLabRouting.setLabNo(labNo);
        providerRouting(providerLabRouting);
    }

    /**
     * Routes fax document to provider inbox system using UNCLAIMED strategy.
     *
     * <p>Incoming faxes are routed to the UNCLAIMED inbox (provider_no="0") rather than to
     * specific providers. This ensures all providers see the unclaimed indicator and staff
     * can manually assign faxes after review.</p>
     *
     * @param providerLabRouting Routing model with labNo (document ID) set
     */
    private void providerRouting(ProviderLabRoutingModel providerLabRouting) {
        providerLabRouting.setLabType(ProviderLabRoutingDao.LAB_TYPE.DOC.name());
        providerLabRouting.setProviderNo(ProviderLabRoutingDao.UNCLAIMED_PROVIDER);
        providerLabRouting.setStatus(ProviderLabRoutingDao.STATUS.N.name());
        providerLabRouting.setTimestamp(new Date(System.currentTimeMillis()));
        providerLabRoutingDao.persist(providerLabRouting);

        Integer id = providerLabRouting.getId();
        if (id == null || id < 1) {
            throw new RuntimeException("Failed to add Fax document id " + providerLabRouting.getLabNo()
                    + " to provider lab routing - database did not generate routing ID");
        }
    }

}

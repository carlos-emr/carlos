/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.integration.patientportal.scan.VirusScannerSettings;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.utility.DeamonThreadFactory;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFSigningConfig;
import io.github.carlos_emr.carlos.utility.PDFSigningUtil;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.persistence.EntityManagerFactory;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import org.apache.logging.log4j.Logger;
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Runs the myCarlos upload-sync job (issue #282, slice 1e) every {@value #INTERVAL_SECONDS} seconds: collect
 * what patients sent from the portal, scan what waits for the scanner, file what scanned clean, then record the
 * upload requests that closed without a send (slice 2a). Each step owns its transactions
 * ({@link PortalMyCarlosSendCollectionService}, {@link PortalMyCarlosSendScanService},
 * {@link PortalMyCarlosSendFilingService}, {@link PortalUploadRequestClosingService}); this class only assembles
 * them from CARLOS's settings and runs them in that order.
 *
 * <p>Off unless the send feature is on, the portal is configured and the upload-sync job key is set. A
 * setting the steps need (the quarantine directory, the scanner) that is missing or invalid keeps the job
 * off with one warning. A step that fails is logged by its class only and the next step still runs; each
 * run's counts are logged by outcome name only: no message id, patient, file name or path.
 *
 * <p>Requires the V1.0.111 migration (numbered V1.0.100 before it merged: the any-time switches, the new states, the stored answers and the file
 * description column) and the slice 2a kit's closed-request cursor table; with the feature off nothing here
 * touches the database.
 *
 * @since 2026-12-16
 */
@Service
public class PortalMyCarlosUploadSyncService {
    static final int INTERVAL_SECONDS = 300;
    static final int FIRST_RUN_SECONDS = 150;
    /** The scanner the file rows name; the only one CARLOS speaks to (an unconfigured one never answers). */
    static final String SCAN_BACKEND = "clamd";
    private static final Logger LOGGER = MiscUtils.getLogger();

    /** One step of a run, returning its count per outcome (collecting fails with IOException when the claim does). */
    @FunctionalInterface
    interface Step {
        Map<? extends Enum<?>, Integer> runOnce() throws IOException;
    }

    /** The four steps, in the order a run takes them. */
    record Steps(Step collect, Step scan, Step file, Step close) {
        Steps {
            Objects.requireNonNull(collect);
            Objects.requireNonNull(scan);
            Objects.requireNonNull(file);
            Objects.requireNonNull(close);
        }
    }

    private final BooleanSupplier enabled;
    private final BooleanSupplier portalConfigured;
    private final Function<PortalJob, Optional<PortalJobKey>> jobKeys;
    private final Function<PortalJobAssertionSigner, Steps> assemble;
    private ScheduledExecutorService executor;
    private boolean assembled;
    private Steps steps;

    @Autowired
    public PortalMyCarlosUploadSyncService(PortalMyCarlosDeviceApprovalTransactions transactions,
            EntityManagerFactory factory, ProviderInboxRoutingDao routing) {
        this(PortalMyCarlosSendSettings::isEnabled, PatientPortalSettings::isConfigured,
                PortalJobKey::fromCarlosProperties, job -> assemble(job, transactions, factory, routing));
    }

    PortalMyCarlosUploadSyncService(BooleanSupplier enabled, BooleanSupplier portalConfigured,
            Function<PortalJob, Optional<PortalJobKey>> jobKeys, Function<PortalJobAssertionSigner, Steps> assemble) {
        this.enabled = Objects.requireNonNull(enabled);
        this.portalConfigured = Objects.requireNonNull(portalConfigured);
        this.jobKeys = Objects.requireNonNull(jobKeys);
        this.assemble = Objects.requireNonNull(assemble);
    }

    /**
     * Schedules the job when the feature is on and the portal configured; otherwise leaves it off. The steps are
     * assembled at the first run, not here: they look up the portal service, which may not be ready while the
     * context is still starting. The decision is made once: switching the feature on later needs a restart
     * (switching it off takes effect at the next run).
     */
    @PostConstruct
    public synchronized void start() {
        if (executor != null || !enabled.getAsBoolean() || !portalConfigured.getAsBoolean()) {
            return;
        }
        executor = Executors.newSingleThreadScheduledExecutor(
                new DeamonThreadFactory(getClass().getSimpleName(), Thread.NORM_PRIORITY));
        executor.scheduleWithFixedDelay(this::tick, FIRST_RUN_SECONDS, INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    /** One scheduled run: assembles the steps the first time, and stops the schedule if they cannot be. */
    synchronized void tick() {
        try {
            if (!assembled) {
                assembled = true;
                steps = configured();
            }
            if (steps == null) {
                if (executor != null) {
                    executor.shutdown();
                }
                return;
            }
            runOnce(steps);
        } catch (Throwable failure) {
            // A scheduled task that throws is never run again, silently; an Error (a missing library class,
            // say) ends this run only, and is logged by class name.
            LOGGER.error("myCarlos upload sync run did not finish; exceptionClass={}",
                    failure.getClass().getSimpleName());
        }
    }

    /** Whether a schedule is set and not stopped. */
    synchronized boolean scheduled() {
        return executor != null && !executor.isShutdown();
    }

    /** The assembled steps, or {@code null} (with one warning when it is a configuration problem) to stay off. */
    Steps configured() {
        try {
            // Short-circuit before reading any key, keyring, directory or client.
            if (!enabled.getAsBoolean() || !portalConfigured.getAsBoolean()) {
                return null;
            }
            PortalJobAssertionSigner job = jobKeys.apply(PortalJob.UPLOAD_SYNC)
                    .map(PortalJobAssertionSigner::from).orElse(null);
            if (job == null) {
                LOGGER.warn("myCarlos upload sync is off: the upload-sync job key is not configured");
                return null;
            }
            return assemble.apply(job);
        } catch (RuntimeException failure) {
            LOGGER.warn("myCarlos upload sync is off; check its settings (quarantine directory, scanner, keyring);"
                    + " exceptionClass={}", failure.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * One run: collect, scan, file, then record the requests that closed without a send. A step that throws is
     * logged and the next one still runs.
     *
     * @return each step's counts by outcome, in run order; empty when the feature is off (a step that threw has
     *     no entry)
     */
    Map<String, Map<? extends Enum<?>, Integer>> runOnce(Steps steps) {
        Map<String, Map<? extends Enum<?>, Integer>> counts = new LinkedHashMap<>();
        if (!enabled.getAsBoolean()) {
            return counts;
        }
        run(counts, "collect", steps.collect());
        run(counts, "scan", steps.scan());
        run(counts, "file", steps.file());
        run(counts, "close", steps.close());
        if (counts.values().stream().anyMatch(step -> !step.isEmpty())) {
            LOGGER.info("myCarlos upload sync: {}", counts);
        }
        return counts;
    }

    private static void run(Map<String, Map<? extends Enum<?>, Integer>> counts, String name, Step step) {
        try {
            counts.put(name, step.runOnce());
        } catch (IOException | RuntimeException failure) {
            LOGGER.warn("myCarlos upload sync step did not finish; step={} exceptionClass={}", name,
                    failure.getClass().getSimpleName());
        }
    }

    @PreDestroy
    public synchronized void close() {
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    /**
     * The clinic's inbox keys from the keyring file, read again at each use so a rotated keyring is taken
     * without a restart. The public half of a held key is derived from its private half.
     */
    static final class KeyringKeys implements PortalMyCarlosSendOpener.InboxKeys {
        private final Supplier<PortalMyCarlosInboxKeyring> keyring;

        KeyringKeys(Supplier<PortalMyCarlosInboxKeyring> keyring) {
            this.keyring = Objects.requireNonNull(keyring);
        }

        @Override
        public byte[] privateKey(String kid) {
            return keyring.get().privateKey(kid);
        }

        @Override
        public byte[] publicKey(String kid) {
            byte[] secret = keyring.get().privateKey(kid);
            if (secret == null) {
                return null;
            }
            try {
                return new X25519PrivateKeyParameters(secret, 0).generatePublicKey().getEncoded();
            } finally {
                Arrays.fill(secret, (byte) 0);
            }
        }

        @Override
        public boolean revoked(String kid) {
            return keyring.get().revoked().stream().anyMatch(entry -> entry.kid().equals(kid));
        }
    }

    /** The production steps, from CARLOS's settings. */
    private static Steps assemble(PortalJobAssertionSigner job, PortalMyCarlosDeviceApprovalTransactions approval,
            EntityManagerFactory factory, ProviderInboxRoutingDao routing) {
        String clinicId = PatientPortalSettings.fromCarlosProperties().clinicId();
        PortalMyCarlosSendCollectionService.Transactions transactions = approval::withApprovalState;
        PortalMyCarlosInboundSendDao sends = new PortalMyCarlosInboundSendDao(factory);
        PortalUploadRequestDao requests = new PortalUploadRequestDao(factory);
        PortalMyCarlosSendDeviceDao devices = new PortalMyCarlosSendDeviceDao(factory);
        PortalMyCarlosSendQuarantine quarantine;
        File documentDirectory;
        try {
            quarantine = PortalMyCarlosSendQuarantine.fromSettings(PatientPortalSettings::rawProperty);
            documentDirectory = PathValidationUtils.getRequiredDocumentDirectory();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        PortalMyCarlosSendCompactComposer signer = clinicSigner();
        PortalMyCarlosSendOpener.InboxKeys keys = new KeyringKeys(() -> PortalMyCarlosInboxKeyring.load(
                PatientPortalSettings.rawProperty(PortalMyCarlosInboxKeyring.PROPERTY)));
        // The opener runs outside any transaction, so the device lookup takes its own.
        PortalMyCarlosSendOpener.Devices accepted =
                kid -> transactions.inTransaction(() -> devices.accepted(clinicId, kid));
        // Called inside the scan and filing steps' transactions.
        PortalMyCarlosSendScanService.Recipients recipients = kid -> devices.recipient(clinicId, kid);
        BooleanSupplier on = PortalMyCarlosSendSettings::isEnabled;
        LongSupplier now = () -> Instant.now().getEpochSecond();

        PortalMyCarlosSendJobClient client = new PortalMyCarlosSendJobClient(
                SpringUtils.getBean(PatientPortalService.class).uploadSyncExchange(job));
        PortalMyCarlosSendCollectionService collect = new PortalMyCarlosSendCollectionService(clinicId, client,
                sends, requests, transactions,
                (outer, anytime, at, parts, gate) -> PortalMyCarlosSendOpener.open(outer, clinicId,
                        PortalMyCarlosSendEnvelope.PHASE1, anytime, at, parts, keys, accepted, gate, quarantine),
                quarantine, signer, on, now, new SecureRandom());
        PortalMyCarlosSendScanService scan = new PortalMyCarlosSendScanService(clinicId, sends, requests,
                transactions, VirusScannerSettings.scanner(PatientPortalSettings::rawProperty), SCAN_BACKEND,
                quarantine, recipients, signer, on, now, new SecureRandom());
        PortalMyCarlosSendFilingService file = new PortalMyCarlosSendFilingService(clinicId, sends, requests,
                transactions, quarantine, documentDirectory,
                chartDocuments(routing),
                (demographicNo, documentNos) -> documentNos.forEach(
                        documentNo -> PortalMyCarlosAuditTrail.sendFiled(demographicNo, documentNo)),
                recipients, signer, on, now, () -> LocalDate.now(ZoneId.systemDefault()).toString(),
                new SecureRandom());
        PortalUploadRequestClosingService close = new PortalUploadRequestClosingService(clinicId, client, requests,
                transactions, on, now);
        return new Steps(collect::runOnce, scan::runOnce, file::runOnce, close::runOnce);
    }

    /**
     * Adds a filed file as a chart document and puts it in the requesting provider's inbox (following their
     * forwarding rules). Both writes join the caller's transaction, the filing step's, so a rollback leaves
     * neither the document nor its inbox rows.
     */
    static PortalMyCarlosSendFiler.Documents chartDocuments(ProviderInboxRoutingDao routing) {
        Objects.requireNonNull(routing);
        return (document, providerNo) -> {
            int documentNo = Integer.parseInt(EDocUtil.addDocumentSQL(document));
            routing.addToProviderInboxStrict(providerNo, documentNo, LabResultData.DOCUMENT);
            return documentNo;
        };
    }

    private static PortalMyCarlosSendCompactComposer clinicSigner() {
        PDFSigningConfig signing = PDFSigningConfig.fromCarlosProperties();
        return new PortalMyCarlosSendCompactComposer(PortalMyCarlosSigningIdentity.currentPublicKey(),
                (payload, kid) -> PDFSigningUtil.signMyCarlosPayload(payload, kid, signing));
    }
}

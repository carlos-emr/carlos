/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosInboundSendDao.Send;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosInboundSendDao.SendFile;
import io.github.carlos_emr.carlos.integration.patientportal.scan.VirusScanner;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import org.apache.logging.log4j.Logger;

/**
 * The upload-sync job's scan step (issue #282, slice 1e; the contract's "Virus scanning"): scans the files
 * of the messages the collect step quarantined, and decides each message as clean, rejected or waiting for
 * the scanner.
 *
 * <p>For each message waiting for the scanner:
 * <ul>
 *   <li>past the time the device gave it, and not yet scanned clean or rejected: refused as
 *       {@code scan_unavailable}, its files dropped from the quarantine;</li>
 *   <li>otherwise each file not yet clean is scanned, outside any transaction (a scan is slow); then, in one
 *       transaction that first checks no one changed the message meanwhile, each file's result is recorded
 *       and the message moves on: {@code clean} when every file is, {@code rejected} at the first file the
 *       scanner finds something in (and the message is refused as {@code scan_rejected}), else
 *       {@code scanner_unavailable} to try again next run.</li>
 * </ul>
 *
 * <p>A refusal here is stored with its signed answer and closes the request it answered when the
 * contract's rule says so; the portal receives the stored bytes when it next offers the message (the collect
 * step re-sends a finished message's answer). The quarantine copies of a refused message are deleted after
 * the transaction commits. The file rows no longer name them by then, so a copy whose delete fails is only
 * logged; a sweep of the quarantine directory for copies no row names is a planned follow-up. A clean
 * message waits for the filing step.
 *
 * @since 2026-12-16
 */
final class PortalMyCarlosSendScanService {
    private static final Logger LOGGER = MiscUtils.getLogger();

    /** How many waiting messages one run takes. */
    static final int BATCH = 10;

    /** What happened to one waiting message. */
    enum Outcome {
        /** Every file scanned clean; the message waits for filing. */
        CLEAN,
        /** The scanner found something; the message was refused as {@code scan_rejected}. */
        REJECTED,
        /** The scanner could not give an answer for some file; tried again next run. */
        UNAVAILABLE,
        /** Past its time before a clean scan; refused as {@code scan_unavailable}. */
        EXPIRED,
        /** Someone else changed the message first, or something failed; left for next run. */
        SKIPPED,
        /**
         * A refusal could not be signed: the sending device has no recipient (its binding is gone). Rolled
         * back and tried again every run, so a non-zero count needs an operator's look.
         */
        NO_RECIPIENT
    }

    /** The recipient id a device key belongs to (through the device's patient binding). */
    interface Recipients {
        Optional<String> of(String deviceKeyId);
    }

    /** No recipient for the sending device, so no answer can be signed; the transaction rolls back. */
    static final class NoRecipient extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        NoRecipient() {
            super("no recipient for the device");
        }
    }

    private final String clinicId;
    private final PortalMyCarlosInboundSendDao sends;
    private final PortalUploadRequestDao requests;
    private final PortalMyCarlosSendCollectionService.Transactions transactions;
    private final VirusScanner scanner;
    private final String scanBackend;
    private final PortalMyCarlosSendQuarantine quarantine;
    private final Recipients recipients;
    private final PortalMyCarlosSendCompactComposer signer;
    private final BooleanSupplier enabled;
    private final LongSupplier nowSeconds;
    private final SecureRandom random;

    /**
     * @param scanBackend the scanner's name as each clean or rejected file records it ({@code clamd})
     */
    PortalMyCarlosSendScanService(String clinicId, PortalMyCarlosInboundSendDao sends, PortalUploadRequestDao requests,
            PortalMyCarlosSendCollectionService.Transactions transactions, VirusScanner scanner, String scanBackend,
            PortalMyCarlosSendQuarantine quarantine, Recipients recipients, PortalMyCarlosSendCompactComposer signer,
            BooleanSupplier enabled, LongSupplier nowSeconds, SecureRandom random) {
        this.clinicId = Objects.requireNonNull(clinicId);
        this.sends = Objects.requireNonNull(sends);
        this.requests = Objects.requireNonNull(requests);
        this.transactions = Objects.requireNonNull(transactions);
        this.scanner = Objects.requireNonNull(scanner);
        if (scanBackend == null || scanBackend.isEmpty()) {
            throw new IllegalArgumentException("scanBackend");
        }
        this.scanBackend = scanBackend;
        this.quarantine = Objects.requireNonNull(quarantine);
        this.recipients = Objects.requireNonNull(recipients);
        this.signer = Objects.requireNonNull(signer);
        this.enabled = Objects.requireNonNull(enabled);
        this.nowSeconds = Objects.requireNonNull(nowSeconds);
        this.random = Objects.requireNonNull(random);
    }

    /** One run: decides up to {@link #BATCH} waiting messages. */
    Map<Outcome, Integer> runOnce() {
        Map<Outcome, Integer> counts = new EnumMap<>(Outcome.class);
        if (!enabled.getAsBoolean()) {
            return counts;
        }
        for (Send waiting : transactions.inTransaction(() -> sends.waitingForScanForUpdate(clinicId, BATCH))) {
            Outcome outcome;
            try {
                outcome = decide(waiting);
            } catch (NoRecipient unsignable) {
                outcome = Outcome.NO_RECIPIENT;
            } catch (RuntimeException failure) {
                LOGGER.warn("myCarlos message was not scanned; exceptionClass={}", failure.getClass().getSimpleName());
                outcome = Outcome.SKIPPED;
            }
            counts.merge(outcome, 1, Integer::sum);
        }
        return counts;
    }

    private Outcome decide(Send read) {
        long now = nowSeconds.getAsLong();
        PortalMyCarlosSendScan.State state = PortalMyCarlosInboundSendDao.SCANNER_UNAVAILABLE.equals(read.state())
                ? PortalMyCarlosSendScan.State.SCANNER_UNAVAILABLE : PortalMyCarlosSendScan.State.PENDING_SCAN;
        Optional<String> expired = PortalMyCarlosSendScan.refusalAtExpiry(state, read.deviceExpiresAt(), now);
        if (expired.isPresent()) {
            List<String> tokens = transactions.inTransaction(() -> {
                Send locked = unchanged(read);
                return locked == null ? null : refuse(locked, expired.get(), now);
            });
            return dropped(tokens, Outcome.EXPIRED);
        }
        Send pending = state == PortalMyCarlosSendScan.State.SCANNER_UNAVAILABLE
                ? transactions.inTransaction(() -> sends.move(read, PortalMyCarlosInboundSendDao.PENDING_SCAN))
                : read;
        List<SendFile> files = transactions.inTransaction(() -> sends.filesForUpdate(pending.id()));

        // Scan outside any transaction, one file at a time, so each file keeps its own result.
        List<SendFile> scanned = new ArrayList<>();
        List<PortalMyCarlosSendScan.Outcome> results = new ArrayList<>();
        boolean rejected = false;
        boolean unavailable = false;
        for (SendFile file : files) {
            if (PortalMyCarlosInboundSendDao.CLEAN.equals(file.scanState())) {
                continue;
            }
            PortalMyCarlosSendScan.Outcome result =
                    PortalMyCarlosSendScan.scan(List.of(file.quarantineToken()), scanner, quarantine::open);
            scanned.add(file);
            results.add(result);
            if (result.state() == PortalMyCarlosSendScan.State.REJECTED) {
                rejected = true;
                break;
            }
            unavailable |= result.state() == PortalMyCarlosSendScan.State.SCANNER_UNAVAILABLE;
        }
        String next = rejected ? PortalMyCarlosInboundSendDao.REJECTED
                : unavailable ? PortalMyCarlosInboundSendDao.SCANNER_UNAVAILABLE : PortalMyCarlosInboundSendDao.CLEAN;

        List<String> tokens = transactions.inTransaction(() -> {
            Send locked = unchanged(pending);
            if (locked == null) {
                return null;
            }
            for (int i = 0; i < scanned.size(); i++) {
                PortalMyCarlosSendScan.State result = results.get(i).state();
                boolean answered = result.isFinal();
                sends.fileScanned(scanned.get(i), result.wire(), answered ? scanBackend : null,
                        answered ? Long.valueOf(now) : null);
            }
            Send moved = sends.move(locked, next);
            return PortalMyCarlosInboundSendDao.REJECTED.equals(next)
                    ? refuse(moved, PortalMyCarlosSendAck.SCAN_REJECTED, now) : List.of();
        });
        if (tokens == null) {
            return Outcome.SKIPPED;
        }
        if (rejected) {
            return dropped(tokens, Outcome.REJECTED);
        }
        return unavailable ? Outcome.UNAVAILABLE : Outcome.CLEAN;
    }

    /** The message as it is now, locked, if no one changed it since {@code read}; else {@code null}. */
    private Send unchanged(Send read) {
        return sends.findForUpdate(clinicId, read.deviceKeyId(), read.messageId(), read.chainHead())
                .filter(now -> now.rowVersion() == read.rowVersion() && now.state().equals(read.state()))
                .orElse(null);
    }

    /**
     * Inside the caller's transaction: finishes the message as refused with its signed answer, releases its
     * files and closes the request it answered when the contract's rule says so.
     *
     * @return the quarantine tokens to delete once the transaction commits
     * @throws NoRecipient when the answer cannot be signed (no recipient for the device): the transaction
     *     rolls back and the message is left for the next run, counted as {@link Outcome#NO_RECIPIENT}
     */
    private List<String> refuse(Send locked, String reason, long now) {
        Optional<String> recipient = recipients.of(locked.deviceKeyId());
        if (recipient.isEmpty()) {
            LOGGER.warn("myCarlos refusal could not be signed: the sending device has no recipient");
            throw new NoRecipient();
        }
        String ack = PortalMyCarlosSendAck.compose(signer, new PortalMyCarlosSendAck.Facts(
                UUID.fromString(locked.messageId()), clinicId, recipient.get(), locked.deviceKeyId(),
                locked.chainHead(), PortalMyCarlosSendAck.REFUSED, reason, PortalMyCarlosSendAck.newRef(random), now));
        byte[] bytes = ack.getBytes(StandardCharsets.US_ASCII);
        sends.finish(locked, PortalMyCarlosInboundSendDao.REFUSED, reason, null, null, now,
                PortalMyCarlosSendChain.sha256(bytes), bytes);
        List<String> tokens = new ArrayList<>();
        for (SendFile file : sends.filesForUpdate(locked.id())) {
            if (file.quarantineToken() != null) {
                tokens.add(file.quarantineToken());
            }
            sends.fileDiscarded(file);
        }
        if (locked.requestId() != null) {
            Optional<PortalUploadRequestDao.Row> request = requests.findByIdForUpdate(clinicId, locked.requestId())
                    .filter(row -> row.demographicNo() == locked.demographicNo());
            boolean open = request.filter(row -> PortalUploadRequestDao.OPEN.equals(row.state())).isPresent();
            // The message was authenticated when it was collected, so the rule applies as after the signature.
            if (PortalMyCarlosSendRefusal.closesRequest(PortalMyCarlosSendOpener.Stage.CONTENT, reason, open)) {
                requests.closeOpen(request.get(), PortalUploadRequestDao.ANSWER_REFUSED, now);
            }
        }
        return tokens;
    }

    private Outcome dropped(List<String> tokens, Outcome outcome) {
        if (tokens == null) {
            return Outcome.SKIPPED;
        }
        for (String token : tokens) {
            try {
                quarantine.delete(token);
            } catch (IOException failure) {
                LOGGER.warn("myCarlos quarantined file was not removed; exceptionClass={}",
                        failure.getClass().getSimpleName());
            }
        }
        return outcome;
    }
}

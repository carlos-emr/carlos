/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosInboundSendDao.Send;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosInboundSendDao.SendFile;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import org.apache.logging.log4j.Logger;

/**
 * The upload-sync job's filing step (issue #282, slice 1e; the contract's "CARLOS: where it lands"): files
 * each clean message that answered a request as documents in the patient's chart, waiting in the
 * requesting provider's inbox, and finishes the message as {@code filed} with its signed answer.
 *
 * <p>For each clean message:
 * <ol>
 *   <li>the request it answered (locked, and the same patient's) names the provider; its files are copied
 *       out of the quarantine into the document directory before the transaction ({@link
 *       PortalMyCarlosSendFiler#copy}), since a copy is slow;</li>
 *   <li>then, in one transaction that first checks no one changed the message meanwhile, each copy becomes a
 *       document routed to that provider under the name the file row kept, each file row records its
 *       document and drops that name, the message is finished as {@code filed} with its signed answer, and
 *       the request, if still open, is closed as {@code answered};</li>
 *   <li>after the commit the quarantine copies are deleted. On a rollback the copies whose rows were added
 *       are removed by the filer's rollback hook, and the others here. A quarantine copy whose delete fails
 *       after the commit is only logged (its row no longer names it); a sweep of the quarantine directory is
 *       a planned follow-up.</li>
 * </ol>
 * The portal receives the stored answer when it next offers the message (the collect step re-sends a
 * finished message's answer).
 *
 * <p>Two kinds of clean message wait, as named gaps of this slice: one that answered no request (an
 * any-time message, for the clinic's shared queue, not built yet) and one of words alone (it becomes the
 * Messenger message "from the patient", not designed yet; the DAO refuses to file a message with nothing
 * that lands).
 *
 * <p>The filing transaction runs under the owner's timeout (15 seconds), and adds every document of a message
 * in it. A message with many files on a slow database can time out. That rolls back like any failure (it is
 * not a retried conflict), so the message comes back SKIPPED at each run with only the generic warning until
 * the timeout or the message size limits are revisited.
 *
 * @since 2026-12-16
 */
final class PortalMyCarlosSendFilingService {
    private static final Logger LOGGER = MiscUtils.getLogger();

    /** How many clean messages one run files. */
    static final int BATCH = 10;

    /** What happened to one clean message. */
    enum Outcome {
        /** Filed, its signed answer stored. */
        FILED,
        /** An any-time message: waits for the clinic's shared queue (not built yet). */
        WAITING_FOR_QUEUE,
        /** A message of words alone: waits for the Messenger note (not designed yet). */
        WAITING_FOR_NOTE,
        /** Changed meanwhile, unreadable, or its rows do not match; left for the next run. */
        SKIPPED,
        /** The request names no provider to route the documents to; left unfiled until an operator looks. */
        NO_PROVIDER,
        /** The answer cannot be signed: the sending device has no recipient; rolled back, tried each run. */
        NO_RECIPIENT
    }

    private final String clinicId;
    private final PortalMyCarlosInboundSendDao sends;
    private final PortalUploadRequestDao requests;
    private final PortalMyCarlosSendCollectionService.Transactions transactions;
    private final PortalMyCarlosSendQuarantine quarantine;
    private final File documentDirectory;
    private final PortalMyCarlosSendFiler.Documents documents;
    private final PortalMyCarlosSendScanService.Recipients recipients;
    private final PortalMyCarlosSendCompactComposer signer;
    private final BooleanSupplier enabled;
    private final LongSupplier nowSeconds;
    private final Supplier<String> clinicDate;
    private final SecureRandom random;
    private final Audit audit;

    /** Told after the commit of each filed message: the patient and the documents its files became. */
    interface Audit {
        void filed(int demographicNo, List<Integer> documentNos);
    }

    /**
     * @param clinicDate the clinic's date today as {@code yyyy-MM-dd}, the documents' observation date
     * @param audit told only after a commit, never for work that rolled back
     */
    PortalMyCarlosSendFilingService(String clinicId, PortalMyCarlosInboundSendDao sends,
            PortalUploadRequestDao requests, PortalMyCarlosSendCollectionService.Transactions transactions,
            PortalMyCarlosSendQuarantine quarantine, File documentDirectory,
            PortalMyCarlosSendFiler.Documents documents, Audit audit,
            PortalMyCarlosSendScanService.Recipients recipients, PortalMyCarlosSendCompactComposer signer,
            BooleanSupplier enabled, LongSupplier nowSeconds, Supplier<String> clinicDate, SecureRandom random) {
        this.audit = Objects.requireNonNull(audit);
        this.clinicId = Objects.requireNonNull(clinicId);
        this.sends = Objects.requireNonNull(sends);
        this.requests = Objects.requireNonNull(requests);
        this.transactions = Objects.requireNonNull(transactions);
        this.quarantine = Objects.requireNonNull(quarantine);
        this.documentDirectory = Objects.requireNonNull(documentDirectory);
        this.documents = Objects.requireNonNull(documents);
        this.recipients = Objects.requireNonNull(recipients);
        this.signer = Objects.requireNonNull(signer);
        this.enabled = Objects.requireNonNull(enabled);
        this.nowSeconds = Objects.requireNonNull(nowSeconds);
        this.clinicDate = Objects.requireNonNull(clinicDate);
        this.random = Objects.requireNonNull(random);
    }

    /** One run: files up to {@link #BATCH} clean messages. */
    Map<Outcome, Integer> runOnce() {
        Map<Outcome, Integer> counts = new EnumMap<>(Outcome.class);
        if (!enabled.getAsBoolean()) {
            return counts;
        }
        for (Send clean : transactions.inTransaction(() -> sends.cleanForFilingForUpdate(clinicId, BATCH))) {
            Outcome outcome;
            try {
                outcome = decide(clean);
            } catch (PortalMyCarlosSendScanService.NoRecipient unsignable) {
                LOGGER.warn("myCarlos filing answer could not be signed: the sending device has no recipient");
                outcome = Outcome.NO_RECIPIENT;
            } catch (RuntimeException failure) {
                LOGGER.warn("myCarlos message was not filed; exceptionClass={}", failure.getClass().getSimpleName());
                outcome = Outcome.SKIPPED;
            }
            counts.merge(outcome, 1, Integer::sum);
        }
        return counts;
    }

    /** What filing needs, read in one short transaction. */
    private record Prepared(PortalUploadRequestDao.Row request, List<SendFile> files) {}

    private Outcome decide(Send read) {
        if (read.requestId() == null) {
            return Outcome.WAITING_FOR_QUEUE;
        }
        if (read.fileCount() == 0) {
            return Outcome.WAITING_FOR_NOTE;
        }
        Prepared prepared = transactions.inTransaction(() -> new Prepared(
                requests.findByIdForUpdate(clinicId, read.requestId())
                        .filter(row -> row.demographicNo() == read.demographicNo()).orElse(null),
                sends.filesForUpdate(read.id())));
        if (prepared.request() == null || prepared.files().size() != read.fileCount()
                || !prepared.files().stream().allMatch(file -> file.documentNo() == null
                        && file.quarantineToken() != null
                        && PortalMyCarlosInboundSendDao.CLEAN.equals(file.scanState()))) {
            LOGGER.warn("myCarlos clean message does not match its request or files; left unfiled");
            return Outcome.SKIPPED;
        }
        String providerNo = prepared.request().providerNo();
        if (providerNo == null || providerNo.isEmpty()) {
            // Checked before any copy: the documents would have no one's inbox to wait in.
            LOGGER.warn("myCarlos clean message's request names no provider; left unfiled");
            return Outcome.NO_PROVIDER;
        }

        List<PortalMyCarlosSendFiler.Copied> copies = new ArrayList<>();
        try {
            for (SendFile file : prepared.files()) {
                copies.add(PortalMyCarlosSendFiler.copy(quarantine, new PortalMyCarlosSendOpener.StoredFile(
                        UUID.fromString(file.attachmentId()), file.mediaType(), file.plainBytes(), file.plainSha256(),
                        file.quarantineToken()), documentDirectory));
            }
        } catch (IOException | RuntimeException failure) {
            discard(copies, 0);
            LOGGER.warn("myCarlos clean file could not be copied for filing; exceptionClass={}",
                    failure.getClass().getSimpleName());
            return Outcome.SKIPPED;
        }

        long now = nowSeconds.getAsLong();
        String date = clinicDate.get();
        int[] reached = {0};
        List<Integer> documentNos = new ArrayList<>();
        Boolean filed;
        try {
            filed = transactions.inTransaction(() -> {
                documentNos.clear();
                // The transaction owner re-runs this work after a rollback conflict (a deadlock or lock wait),
                // and a rollback removes the copies whose rows were added. A re-run must not add documents
                // for copies that are gone: it stops here, unretried (an IllegalArgumentException), and the
                // next run copies again.
                if (!copies.stream().allMatch(copy -> copy.file().isFile())) {
                    throw new IllegalArgumentException("a copy made for filing is gone");
                }
                Send locked = sends.findForUpdate(clinicId, read.deviceKeyId(), read.messageId(), read.chainHead())
                        .filter(current -> current.rowVersion() == read.rowVersion()
                                && current.state().equals(read.state()))
                        .orElse(null);
                if (locked == null) {
                    return false;
                }
                String recipient = recipients.of(locked.deviceKeyId())
                        .orElseThrow(PortalMyCarlosSendScanService.NoRecipient::new);
                for (int i = 0; i < copies.size(); i++) {
                    SendFile file = prepared.files().get(i);
                    reached[0] = i + 1;
                    PortalMyCarlosSendFiler.Filed document;
                    try {
                        document = PortalMyCarlosSendFiler.add(copies.get(i), file.description(),
                                locked.demographicNo(), providerNo, date, documentDirectory, documents);
                    } catch (IOException failure) {
                        throw new UncheckedIOException(failure);
                    }
                    sends.fileFiled(file, document.documentNo());
                    documentNos.add(document.documentNo());
                }
                String ack = PortalMyCarlosSendAck.compose(signer, new PortalMyCarlosSendAck.Facts(
                        UUID.fromString(locked.messageId()), clinicId, recipient, locked.deviceKeyId(),
                        locked.chainHead(), PortalMyCarlosSendAck.FILED, null, PortalMyCarlosSendAck.newRef(random),
                        now));
                byte[] bytes = ack.getBytes(StandardCharsets.US_ASCII);
                sends.finish(locked, PortalMyCarlosInboundSendDao.FILED, null, providerNo, null, now,
                        PortalMyCarlosSendChain.sha256(bytes), bytes);
                if (PortalUploadRequestDao.OPEN.equals(prepared.request().state())) {
                    requests.closeOpen(prepared.request(), PortalUploadRequestDao.ANSWERED, now);
                }
                return true;
            });
        } catch (RuntimeException failure) {
            // Copies whose rows were added are the filer's (removed on rollback); the rest are ours.
            discard(copies, reached[0]);
            throw failure;
        }
        if (!filed) {
            discard(copies, 0);
            return Outcome.SKIPPED;
        }
        try {
            audit.filed(read.demographicNo(), List.copyOf(documentNos));
        } catch (RuntimeException failure) {
            // The documents are filed and the answer stored; a failed audit write must not undo that.
            LOGGER.warn("myCarlos filing audit was not written; exceptionClass={}", failure.getClass().getSimpleName());
        }
        for (SendFile file : prepared.files()) {
            try {
                quarantine.delete(file.quarantineToken());
            } catch (IOException failure) {
                LOGGER.warn("myCarlos quarantined file was not removed after filing; exceptionClass={}",
                        failure.getClass().getSimpleName());
            }
        }
        return Outcome.FILED;
    }

    private void discard(List<PortalMyCarlosSendFiler.Copied> copies, int from) {
        for (int i = from; i < copies.size(); i++) {
            PortalMyCarlosSendFiler.discard(copies.get(i), documentDirectory);
        }
    }
}

/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendJobClient.Claimed;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendJobClient.ResultAnswer;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendOpener.Device;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendOpener.Result;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendOpener.Stage;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendOpener.StoredFile;
import io.github.carlos_emr.carlos.documentManager.DocumentDescription;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import org.apache.logging.log4j.Logger;

/**
 * The upload-sync job's collect step (issue #282, slice 1e): claims the messages patients sent through the
 * portal, opens each under its lease and gives the portal CARLOS's signed answer.
 *
 * <p>One claimed message gets one of these:
 * <ul>
 *   <li><b>Already answered here</b> (the same device, message id and chain head): the stored answer is
 *       posted again, byte for byte. ES256 signatures are randomised, so an answer is never signed twice.
 *       A message that is collected but not yet finished posts its stored {@code collected} only while the
 *       portal still holds it as {@code received}; otherwise the lease is left to lapse.</li>
 *   <li><b>Opened</b>: in one transaction the message row and its file rows are added, the message moves
 *       through {@code quarantined} to {@code pending_scan} (the scan step's queue) and its signed
 *       {@code collected} is stored; then it is posted. The request
 *       rule is checked again inside that transaction, with the request row locked, because the check
 *       during opening ran in its own short transactions while the chunks downloaded.</li>
 *   <li><b>Refused after the device's signature verified</b>: in one transaction the message row is added
 *       and finished as {@code refused}, and the request it answered is closed when the contract's rule
 *       says so ({@link PortalMyCarlosSendRefusal#closesRequest}).</li>
 *   <li><b>Refused before the signature verified</b>: the refusal is signed and posted but not stored,
 *       since nothing proves which patient sent it. The next claim decides it again.</li>
 * </ul>
 *
 * <p>A message whose outer record does not even name the ids an answer needs gets no answer; its lease
 * lapses and the portal expires it. The detailed check reason becomes the signed one in
 * {@link PortalMyCarlosSendRefusal#signedReason} alone.
 *
 * <p>Not here yet: scanning, filing and the Messenger note (later steps of the same job), and the wiring
 * of the job's schedule, inbox keys and accepted devices.
 *
 * @since 2026-12-16
 */
final class PortalMyCarlosSendCollectionService {
    private static final Logger LOGGER = MiscUtils.getLogger();

    /** How many messages one run claims, and for how long. */
    static final int CLAIM_LIMIT = 10;
    static final int LEASE_SECONDS = 900;
    /** The any-time daily cap counts the patient's any-time messages over the last day. */
    static final long ANY_TIME_WINDOW_SECONDS = 86_400;

    private static final String RECEIVED = "received";

    /** What happened to one claimed message. */
    enum Outcome {
        /** Opened, recorded and quarantined; {@code collected} posted. */
        COLLECTED,
        /** A refusal posted (stored too, when the device's signature verified). */
        REFUSED,
        /** An answer given earlier, posted again. */
        REPLAYED,
        /** Nothing to post now: the lease lapses and the message waits for the next step or claim. */
        WAITING,
        /** The outer record does not name the ids an answer needs. */
        UNANSWERABLE,
        /** The portal did not store the answer (lease lost, conflict, transport); it goes again next claim. */
        NOT_DELIVERED
    }

    /**
     * Runs work in one database transaction (the myCarlos approval transaction in production). The owner may
     * run the same work again after a rollback conflict (a deadlock or a lock wait), so work must not depend
     * on anything outside the database that a rollback changes; the filing step checks its copies for that.
     */
    interface Transactions {
        <T> T inTransaction(Supplier<T> work);
    }

    /** The opener with the clinic's keys, devices, phase and quarantine bound. */
    interface Opening {
        Result open(Map<?, ?> outer, boolean anytime, long now, PortalMyCarlosSendOpener.Parts parts,
                PortalMyCarlosSendOpener.Gate gate) throws IOException;
    }

    /** The ids an answer is about, from the outer record. */
    private record Ids(UUID messageId, String recipientId, String deviceKeyId, String chainHead) {}

    /** An answer decided and, when authenticated, stored. */
    private record Decided(String outcome, String ack) {}

    /** The portal took the lease back while the message was being read. */
    static final class LeaseLost extends IOException {
        private static final long serialVersionUID = 1L;

        LeaseLost() {
            super("the upload-sync lease was lost");
        }
    }

    private final String clinicId;
    private final PortalMyCarlosSendJobClient client;
    private final PortalMyCarlosInboundSendDao sends;
    private final PortalUploadRequestDao requests;
    private final Transactions transactions;
    private final Opening opening;
    private final PortalMyCarlosSendQuarantine quarantine;
    private final PortalMyCarlosSendCompactComposer signer;
    private final BooleanSupplier enabled;
    private final LongSupplier nowSeconds;
    private final SecureRandom random;

    PortalMyCarlosSendCollectionService(String clinicId, PortalMyCarlosSendJobClient client,
            PortalMyCarlosInboundSendDao sends, PortalUploadRequestDao requests, Transactions transactions,
            Opening opening, PortalMyCarlosSendQuarantine quarantine, PortalMyCarlosSendCompactComposer signer,
            BooleanSupplier enabled, LongSupplier nowSeconds, SecureRandom random) {
        this.clinicId = Objects.requireNonNull(clinicId);
        this.client = Objects.requireNonNull(client);
        this.sends = Objects.requireNonNull(sends);
        this.requests = Objects.requireNonNull(requests);
        this.transactions = Objects.requireNonNull(transactions);
        this.opening = Objects.requireNonNull(opening);
        this.quarantine = Objects.requireNonNull(quarantine);
        this.signer = Objects.requireNonNull(signer);
        this.enabled = Objects.requireNonNull(enabled);
        this.nowSeconds = Objects.requireNonNull(nowSeconds);
        this.random = Objects.requireNonNull(random);
    }

    /**
     * One run: claims up to {@link #CLAIM_LIMIT} messages and answers each.
     *
     * @return how many messages had each outcome; empty when the feature is off or nothing was waiting
     * @throws IOException when the claim itself could not be made
     * @throws PortalMyCarlosSendJobClient.JobRefused when the portal refuses the job (stops the run)
     * @throws PortalMyCarlosSendJobClient.ContractBroken when the portal answers off its route file
     */
    Map<Outcome, Integer> runOnce() throws IOException {
        Map<Outcome, Integer> counts = new EnumMap<>(Outcome.class);
        if (!enabled.getAsBoolean()) {
            return counts;
        }
        for (Claimed claimed : client.claim(CLAIM_LIMIT, LEASE_SECONDS)) {
            counts.merge(answer(claimed), 1, Integer::sum);
        }
        return counts;
    }

    /** Answers one claimed message; a fault with it never stops the others. */
    Outcome answer(Claimed claimed) {
        try {
            return decide(claimed);
        } catch (IOException | UncheckedIOException failure) {
            return Outcome.NOT_DELIVERED;
        } catch (PortalMyCarlosSendJobClient.JobRefused | PortalMyCarlosSendJobClient.ContractBroken stop) {
            throw stop;
        } catch (RuntimeException failure) {
            LOGGER.warn("myCarlos claimed message was not answered; exceptionClass={}",
                    failure.getClass().getSimpleName());
            return Outcome.NOT_DELIVERED;
        }
    }

    private Outcome decide(Claimed claimed) throws IOException {
        PortalMyCarlosSendJson.Parsed parsed = PortalMyCarlosSendJson.parseCanonical(claimed.outer());
        if (parsed.refused() != null || !(parsed.value() instanceof Map<?, ?> outer)) {
            return Outcome.UNANSWERABLE;
        }
        Ids ids = ids(outer);
        if (ids == null) {
            return Outcome.UNANSWERABLE;
        }
        Optional<PortalMyCarlosInboundSendDao.Send> seen = transactions.inTransaction(() -> seen(ids));
        if (seen.isPresent()) {
            return replay(claimed, seen.get());
        }
        long now = nowSeconds.getAsLong();
        boolean anytime = transactions.inTransaction(() -> sends.clinicSwitches(clinicId)).anyTimeOn();
        Result result = opening.open(outer, anytime, now, parts(claimed),
                PortalMyCarlosSendRequestRule.gate(inOwnTransactions(lookups(now)), ids.chainHead()));
        if (result.stage() == Stage.OPENED) {
            return recordOpened(claimed, ids, result, now);
        }
        if (result.device() != null) {
            Decided decided = transactions.inTransaction(() -> seen(ids).isPresent() ? null
                    : refuseRecorded(ids, result.stage(), result.reason(), result.outer(), result.envelope(),
                            result.device(), now));
            return decided == null ? Outcome.WAITING : post(claimed, decided, Outcome.REFUSED);
        }
        String ack;
        try {
            ack = compose(ids, PortalMyCarlosSendAck.REFUSED,
                    PortalMyCarlosSendRefusal.signedReason(result.stage(), result.reason()), now);
        } catch (IllegalArgumentException unsignable) {
            return Outcome.UNANSWERABLE;
        }
        return post(claimed, new Decided(PortalMyCarlosSendAck.REFUSED, ack), Outcome.REFUSED);
    }

    private Outcome replay(Claimed claimed, PortalMyCarlosInboundSendDao.Send send) throws IOException {
        if (PortalMyCarlosInboundSendDao.FINISHED.contains(send.state())) {
            return post(claimed, new Decided(send.state(), ascii(send.signedAck())), Outcome.REPLAYED);
        }
        if (!RECEIVED.equals(claimed.state())) {
            return Outcome.WAITING;
        }
        Optional<byte[]> collected = transactions.inTransaction(() -> sends.collectedAck(send.id()));
        if (collected.isEmpty()) {
            return Outcome.WAITING;
        }
        return post(claimed, new Decided(PortalMyCarlosSendAck.COLLECTED, ascii(collected.get())), Outcome.REPLAYED);
    }

    private Outcome recordOpened(Claimed claimed, Ids ids, Result opened, long now) throws IOException {
        Decided decided;
        try {
            decided = transactions.inTransaction(() -> {
                if (seen(ids).isPresent()) {
                    return null;
                }
                String reason;
                try {
                    reason = PortalMyCarlosSendRequestRule.gate(lookups(now), ids.chainHead())
                            .check(opened.envelope(), opened.device());
                } catch (IOException failure) {
                    throw new UncheckedIOException(failure);
                }
                if (reason != null) {
                    return refuseRecorded(ids, Stage.REQUEST, reason, opened.outer(), opened.envelope(),
                            opened.device(), now);
                }
                PortalMyCarlosInboundSendDao.Send send = sends.insertClaimed(newSend(ids, opened.outer(),
                        opened.envelope(), opened.device(), request(opened.envelope(), opened.device())
                                .map(PortalUploadRequestDao.Row::id).orElse(null), now));
                // The signed envelope lists the files in the order the opener stored them. Each one's name
                // is kept, fitted to the document column, until it is filed: the envelope is gone by then.
                List<?> described = (List<?>) opened.envelope().get("attachments");
                int ordinal = 0;
                for (StoredFile file : opened.files()) {
                    String name = DocumentDescription.fitFileName((String) ((Map<?, ?>) described.get(ordinal))
                            .get("name"));
                    sends.insertFile(new PortalMyCarlosInboundSendDao.SendFile(0, send.id(), ordinal++,
                            file.attachmentId().toString(), file.mediaType(),
                            name == null || name.isEmpty() ? null : name, file.plainBytes(), file.sha256(),
                            PortalMyCarlosInboundSendDao.PENDING_SCAN, null, null, file.token(), null));
                }
                send = sends.move(send, PortalMyCarlosInboundSendDao.QUARANTINED);
                // On to the scanner's queue in the same transaction: the scan step takes pending_scan.
                send = sends.move(send, PortalMyCarlosInboundSendDao.PENDING_SCAN);
                String ack = compose(ids, PortalMyCarlosSendAck.COLLECTED, null, now);
                byte[] bytes = ack.getBytes(StandardCharsets.US_ASCII);
                sends.collected(send, now, PortalMyCarlosSendChain.sha256(bytes), bytes);
                return new Decided(PortalMyCarlosSendAck.COLLECTED, ack);
            });
        } catch (RuntimeException failure) {
            discard(opened.files());
            throw failure;
        }
        if (decided == null) {
            discard(opened.files());
            return Outcome.WAITING;
        }
        if (!PortalMyCarlosSendAck.COLLECTED.equals(decided.outcome())) {
            discard(opened.files());
            return post(claimed, decided, Outcome.REFUSED);
        }
        if (!RECEIVED.equals(claimed.state())) {
            // The portal already holds this message as collected (CARLOS lost its row): posting collected
            // again is a conflict there. The stored answer stands; the lease lapses.
            return Outcome.WAITING;
        }
        return post(claimed, decided, Outcome.COLLECTED);
    }

    /** Inside the caller's transaction: adds the message as refused and closes its request when the rule says. */
    private Decided refuseRecorded(Ids ids, Stage stage, String checkReason, Map<?, ?> outer, Map<?, ?> envelope,
            Device device, long now) {
        String signed = PortalMyCarlosSendRefusal.signedReason(stage, checkReason);
        Optional<PortalUploadRequestDao.Row> request = request(envelope, device);
        boolean open = request.filter(row -> PortalUploadRequestDao.OPEN.equals(row.state())).isPresent();
        PortalMyCarlosInboundSendDao.Send send = sends.insertClaimed(
                newSend(ids, outer, envelope, device, request.map(PortalUploadRequestDao.Row::id).orElse(null), now));
        String ack = compose(ids, PortalMyCarlosSendAck.REFUSED, signed, now);
        byte[] bytes = ack.getBytes(StandardCharsets.US_ASCII);
        sends.finish(send, PortalMyCarlosInboundSendDao.REFUSED, signed, null, null, now,
                PortalMyCarlosSendChain.sha256(bytes), bytes);
        if (PortalMyCarlosSendRefusal.closesRequest(stage, signed, open)) {
            requests.closeOpen(request.get(), PortalUploadRequestDao.ANSWER_REFUSED, now);
        }
        return new Decided(PortalMyCarlosSendAck.REFUSED, ack);
    }

    /** The request the signed envelope names, locked, if CARLOS issued it for this device's patient and recipient. */
    private Optional<PortalUploadRequestDao.Row> request(Map<?, ?> envelope, Device device) {
        if (envelope == null || !(envelope.get("request_ref") instanceof String ref)) {
            return Optional.empty();
        }
        return requests.findByRefForUpdate(clinicId, ref).filter(row -> row.demographicNo() == device.demographicNo()
                && row.recipientId().equals(device.recipientId()));
    }

    /** The row to add: what the device signed (sizes from the signed envelope, when it was read). */
    private PortalMyCarlosInboundSendDao.Send newSend(Ids ids, Map<?, ?> outer, Map<?, ?> envelope, Device device,
            Long requestId, long now) {
        int fileCount = 0;
        long totalBytes = 0;
        if (envelope != null) {
            List<?> files = (List<?>) envelope.get("attachments");
            fileCount = files.size();
            for (Object item : files) {
                totalBytes += ((Number) ((Map<?, ?>) item).get("size")).longValue();
            }
        }
        return new PortalMyCarlosInboundSendDao.Send(0, clinicId, ids.deviceKeyId(), ids.messageId().toString(),
                ids.chainHead(), requestId, device.demographicNo(), device.id(), PortalMyCarlosInboundSendDao.CLAIMED,
                null, fileCount, totalBytes, null, null, ((Number) outer.get("created_at")).longValue(),
                ((Number) outer.get("expires_at")).longValue(), now, null, null, null, 0);
    }

    private Optional<PortalMyCarlosInboundSendDao.Send> seen(Ids ids) {
        return sends.findForUpdate(clinicId, ids.deviceKeyId(), ids.messageId().toString(), ids.chainHead());
    }

    /** The request rule's lookups, run in the caller's transaction (the request row locked). */
    private PortalMyCarlosSendRequestRule.Lookups lookups(long now) {
        return new PortalMyCarlosSendRequestRule.Lookups() {
            @Override
            public Optional<PortalUploadRequestDao.Row> request(String requestRef) {
                return requests.findByRefForUpdate(clinicId, requestRef);
            }

            @Override
            public PortalMyCarlosSendRequestRule.AnyTime anyTime(int demographicNo) {
                return sends.anyTime(clinicId, demographicNo, Math.max(0, now - ANY_TIME_WINDOW_SECONDS), 0);
            }

            @Override
            public boolean seenWithAnotherHead(String deviceKeyId, String messageId, String chainHead) {
                return sends.findMessageForUpdate(clinicId, deviceKeyId, messageId).stream()
                        .anyMatch(send -> !send.chainHead().equals(chainHead));
            }
        };
    }

    /** The same lookups, each in its own short transaction: used while the chunks download. */
    private PortalMyCarlosSendRequestRule.Lookups inOwnTransactions(PortalMyCarlosSendRequestRule.Lookups locked) {
        return new PortalMyCarlosSendRequestRule.Lookups() {
            @Override
            public Optional<PortalUploadRequestDao.Row> request(String requestRef) {
                return transactions.inTransaction(() -> unchecked(() -> locked.request(requestRef)));
            }

            @Override
            public PortalMyCarlosSendRequestRule.AnyTime anyTime(int demographicNo) {
                return transactions.inTransaction(() -> unchecked(() -> locked.anyTime(demographicNo)));
            }

            @Override
            public boolean seenWithAnotherHead(String deviceKeyId, String messageId, String chainHead) {
                return transactions.inTransaction(
                        () -> unchecked(() -> locked.seenWithAnotherHead(deviceKeyId, messageId, chainHead)));
            }
        };
    }

    private interface IoSupplier<T> {
        T get() throws IOException;
    }

    private static <T> T unchecked(IoSupplier<T> work) {
        try {
            return work.get();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private PortalMyCarlosSendOpener.Parts parts(Claimed claimed) {
        return new PortalMyCarlosSendOpener.Parts() {
            @Override
            public byte[] envelope() throws IOException {
                return client.envelope(claimed.id(), claimed.leaseToken()).orElseThrow(LeaseLost::new);
            }

            @Override
            public byte[] chunk(int position, long index) throws IOException {
                return client.chunk(claimed.id(), position, Math.toIntExact(index), claimed.leaseToken())
                        .orElseThrow(LeaseLost::new);
            }
        };
    }

    private Outcome post(Claimed claimed, Decided decided, Outcome delivered) throws IOException {
        ResultAnswer answer = client.result(claimed.id(), claimed.leaseToken(), decided.outcome(), decided.ack());
        if (answer == ResultAnswer.RECORDED || answer == ResultAnswer.ALREADY_RECORDED) {
            return delivered;
        }
        if (answer == ResultAnswer.BAD_ACK) {
            LOGGER.warn("myCarlos portal could not match CARLOS's answer to the claimed message; outcome={}",
                    decided.outcome());
        }
        return Outcome.NOT_DELIVERED;
    }

    private String compose(Ids ids, String state, String reason, long now) {
        return PortalMyCarlosSendAck.compose(signer, new PortalMyCarlosSendAck.Facts(ids.messageId(), clinicId,
                ids.recipientId(), ids.deviceKeyId(), ids.chainHead(), state, reason,
                PortalMyCarlosSendAck.newRef(random), now));
    }

    private void discard(List<StoredFile> files) {
        for (StoredFile file : files) {
            try {
                quarantine.delete(file.token());
            } catch (IOException failure) {
                LOGGER.warn("myCarlos quarantined file was not removed; exceptionClass={}",
                        failure.getClass().getSimpleName());
            }
        }
    }

    /** The outer record's ids, when it names them all in their canonical forms; else {@code null}. */
    private static Ids ids(Map<?, ?> outer) {
        if (!(outer.get("message_id") instanceof String message)
                || !(outer.get("recipient_id") instanceof String recipient)
                || !(outer.get("device_key_id") instanceof String deviceKey)
                || !(outer.get("chain_head") instanceof String head)) {
            return null;
        }
        UUID messageId;
        try {
            messageId = UUID.fromString(message);
        } catch (IllegalArgumentException notUuid) {
            return null;
        }
        // UUID.fromString accepts short groups; an answer must name the message exactly as it was sent.
        return messageId.toString().equals(message) ? new Ids(messageId, recipient, deviceKey, head) : null;
    }

    private static String ascii(byte[] bytes) {
        return new String(bytes, StandardCharsets.US_ASCII);
    }
}

/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeliveryCodec.invalid;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalService.Current;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalTypes.DeviceKeys;
import java.time.Clock;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * One authoritative clinic collector; proof, exact pages and checkpoint commit BEFORE ack.
 *
 * <p><b>A lasting audit-log failure stalls the whole feed.</b> A device removal the portal reports is applied together
 * with its audit entry, in the transaction that moves the cursor. If the entry cannot be written, the whole page is
 * rolled back and nothing on it is applied, for any patient of the clinic; the next check fetches the same page again.
 * That is deliberate: CARLOS never stops sending to a device without a record of why. Each stalled check logs one
 * warning (fixed text and the failure's class name only), releases the collector so the next check can retry at once,
 * and answers the staff page as unavailable. The feed moves again by itself once the audit log accepts writes.
 *
 * <p>Nothing here loops on a stall. There is no scheduled collector: {@link #poll()} runs only when staff press Check
 * status (a POST), and it never retries a stalled page itself. The only retry is the transaction owner's, at most
 * {@code PortalMyCarlosInventoryTransactions.MAX_ATTEMPTS} attempts and only for a database lock conflict. A lasting
 * failure therefore costs one rolled-back page and one warning per staff check.</p>
 */
final class PortalMyCarlosDeliverySyncService {
    private static final Logger LOGGER = MiscUtils.getLogger();
    private final PortalMyCarlosDeviceApprovalTransactions transactions;
    private final PortalMyCarlosDeliveryEventDao events;
    private final PortalMyCarlosDeliveryOutboxDao outbox;
    private final PortalMyCarlosDeliveryOutboxService sender;
    private final PortalMyCarlosAcceptedDeviceDao devices;
    private final PortalMyCarlosPatientBindingDao bindings;
    private final PortalMyCarlosDeliveryClient client;
    private final PortalMyCarlosDeliveryCipher cipher;
    private final Supplier<Current> configuration;
    private final Clock clock;
    private final PropertyDao properties;
    private final SkipAudit audit;
    /**
     * Audit of an accepted device the portal reports removed; written inside the collection that applies it, so the entry
     * commits with the removal or both are rolled back and collected again. The consumer must write in the caller's
     * transaction and throw when it cannot.
     */
    private final java.util.function.Consumer<PortalMyCarlosDeviceApprovalService.Audit> removalAudit;
    private static final String COLLECTOR_BINDING = "mycarlos.delivery.collector.binding.v1";
    /**
     * How old an event about something CARLOS has no record of must be before it is passed over:
     * the longest a device approval request can stay open (600 s, {@code PortalMyCarlosDeviceApprovalCodec})
     * plus 300 s for the difference between the two clocks. It is a courtesy delay, not a bound: an
     * event can reach the feed while the device it names is still being approved, so a younger one
     * is held as before, but {@code occurred_at} is the portal's and a device can still be accepted
     * later. Passing over is safe because none of them has anything to apply: an anchor applies
     * nothing, a delivery CARLOS does not hold has no copy to change, and a device CARLOS never
     * accepted has no copies to stop; its later acceptance needs the device's own signed request.
     */
    static final long UNKNOWN_SETTLED_SECONDS = 900;

    /** Audit of an event passed over; written only after the collection that passed it commits. */
    @FunctionalInterface
    interface SkipAudit { void skipped(String clinic, long sequence, String kind); }

    PortalMyCarlosDeliverySyncService(PortalMyCarlosDeviceApprovalTransactions transactions,
            PortalMyCarlosDeliveryEventDao events, PortalMyCarlosDeliveryOutboxDao outbox,
            PortalMyCarlosDeliveryOutboxService sender, PortalMyCarlosAcceptedDeviceDao devices,
            PortalMyCarlosPatientBindingDao bindings, PortalMyCarlosDeliveryClient client,
            PortalMyCarlosDeliveryCipher cipher, Supplier<Current> configuration, Clock clock, PropertyDao properties) {
        this(transactions, events, outbox, sender, devices, bindings, client, cipher, configuration, clock, properties,
                (clinic, sequence, kind) -> LogAction.addLog("-1", LogConst.UPDATE, "mycarlosDeliveryEventSkipped",
                        Long.toString(sequence), null, null, "kind=" + kind + " reason=nothing_accepted"));
    }

    PortalMyCarlosDeliverySyncService(PortalMyCarlosDeviceApprovalTransactions transactions,
            PortalMyCarlosDeliveryEventDao events, PortalMyCarlosDeliveryOutboxDao outbox,
            PortalMyCarlosDeliveryOutboxService sender, PortalMyCarlosAcceptedDeviceDao devices,
            PortalMyCarlosPatientBindingDao bindings, PortalMyCarlosDeliveryClient client,
            PortalMyCarlosDeliveryCipher cipher, Supplier<Current> configuration, Clock clock, PropertyDao properties,
            SkipAudit audit) {
        this(transactions, events, outbox, sender, devices, bindings, client, cipher, configuration, clock, properties, audit,
                PortalMyCarlosAuditTrail::deviceDecision);
    }

    PortalMyCarlosDeliverySyncService(PortalMyCarlosDeviceApprovalTransactions transactions,
            PortalMyCarlosDeliveryEventDao events, PortalMyCarlosDeliveryOutboxDao outbox,
            PortalMyCarlosDeliveryOutboxService sender, PortalMyCarlosAcceptedDeviceDao devices,
            PortalMyCarlosPatientBindingDao bindings, PortalMyCarlosDeliveryClient client,
            PortalMyCarlosDeliveryCipher cipher, Supplier<Current> configuration, Clock clock, PropertyDao properties,
            SkipAudit audit, java.util.function.Consumer<PortalMyCarlosDeviceApprovalService.Audit> removalAudit) {
        this.removalAudit = Objects.requireNonNull(removalAudit);
        this.transactions = Objects.requireNonNull(transactions);
        this.events = Objects.requireNonNull(events);
        this.outbox = Objects.requireNonNull(outbox);
        this.sender = Objects.requireNonNull(sender);
        this.devices = Objects.requireNonNull(devices);
        this.bindings = Objects.requireNonNull(bindings);
        this.client = Objects.requireNonNull(client);
        this.cipher = Objects.requireNonNull(cipher);
        this.configuration = Objects.requireNonNull(configuration);
        this.clock = Objects.requireNonNull(clock);
        this.properties = Objects.requireNonNull(properties);
        this.audit = Objects.requireNonNull(audit);
    }

    enum Result { BUSY, COLLECTED, RECOVERED_ACK, QUARANTINED }
    private record Writer(String clinic, String token, long through, long acknowledged, String configHash) {}
    private record Collected(long through, boolean quarantined, List<Skip> skipped) {}
    private record Skip(long sequence, String kind) {}
    private record Prepared(Runnable apply, boolean proofVerified, boolean skipped) {
        Prepared(Runnable apply, boolean proofVerified) { this(apply, proofVerified, false); }
    }
    private static final class Untrusted extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;
        final String code;
        Untrusted(String code) { super("myCarlos delivery evidence requires reconciliation");
            this.code = code; }
    }

    Result poll() {
        if (TransactionSynchronizationManager.isActualTransactionActive() || TransactionSynchronizationManager.isSynchronizationActive())
            throw new IllegalStateException("myCarlos sync HTTP requires an independent transaction boundary");
        Current cfg = configuration.get();
        if (cfg == null || !cfg.enabled || !client.configuredFor(cfg.clinic, cfg.internalOrigin)) throw new IllegalStateException("myCarlos delivery sync is disabled");
        Writer writer = transactions.withApprovalState(() -> {
            var checkpoint = events.checkpoint(cfg.clinic);
            requireCollectorBinding(cfg, checkpoint);
            if (checkpoint.writerUntil() != null && checkpoint.writerUntil() > now()) return null;
            String token = UUID.randomUUID().toString();
            if (now() > Long.MAX_VALUE - 60) throw invalid();
            events.writer(cfg.clinic, token, now() + 60);
            return new Writer(cfg.clinic, token, checkpoint.through(), checkpoint.acknowledged(), java.util.HexFormat.of().formatHex(cfg.hash().copy()));
        });
        if (writer == null) return Result.BUSY;
        // A lost ack reply never causes re-verification, duplicate receipt storage, or a cursor reset.
        if (writer.through() > writer.acknowledged()) {
            acknowledge(writer, writer.through());
            return Result.RECOVERED_ACK;
        }
        transactions.withApprovalState(() -> { requireWriter(writer);
            return null; });
        byte[] exact = client.fetchEvents(writer.through()); // No transaction spans this HTTP.
        PortalMyCarlosDeliveryClient.Page page;
        try {
            page = PortalMyCarlosDeliveryClient.page(exact, writer.through());
        } catch (IllegalArgumentException malformed) {
            transactions.withApprovalState(() -> {
                requireWriter(writer);
                keepPage(writer, exact, "invalid_page");
                events.releaseWriter(writer.clinic(), writer.token());
                return null;
            });
            return Result.QUARANTINED;
        }
        Collected collected;
        try {
            collected = collect(writer, exact, page);
        } catch (PortalMyCarlosDeliveryFeedStalledException stalled) {
            // Fixed text and the class name only: the cause may be the log insert, and its message could carry its values.
            LOGGER.warn("myCarlos delivery feed stalled: a device removal reported by the portal could not be written to"
                    + " the audit log, so nothing on this page was applied; the next check collects it again."
                    + " Check that the audit log accepts writes. exceptionClass={}", stalled.getCause().getClass().getName());
            releaseAfterStall(writer);
            throw stalled;
        }
        collected.skipped().forEach(skip -> audit.skipped(writer.clinic(), skip.sequence(), skip.kind()));
        // Only the durable prefix may leave CARLOS as an acknowledgment. A quarantined suffix
        // keeps the feed visibly paused until reconciled and can never become Picked up by status.
        if (collected.through() > writer.through() || !collected.quarantined()) acknowledge(writer, collected.through());
        else transactions.withApprovalState(() -> { events.releaseWriter(writer.clinic(), writer.token());
            return null; });
        return collected.quarantined() ? Result.QUARANTINED : Result.COLLECTED;
    }

    /** Applies one fetched page and moves the cursor, all in one transaction. */
    private Collected collect(Writer writer, byte[] exact, PortalMyCarlosDeliveryClient.Page page) {
        return transactions.withApprovalState(() -> {
            requireWriter(writer);
            long pageId = keepPage(writer, exact, null);
            long through = writer.through();
            String failure = null;
            List<Skip> skipped = new ArrayList<>();
            List<PortalMyCarlosDeviceApprovalService.Audit> removed = new ArrayList<>();
            for (var event : page.events()) {
                if (through == Long.MAX_VALUE || event.sequence() != through + 1) { failure = "event_gap";
                    break; }
                Prepared prepared;
                try { prepared = prepare(writer.clinic(), event, removed); }
                catch (Untrusted invalid) { failure = invalid.code;
                    break; }
                prepared.apply().run();
                // A passed-over event keeps its place in the sequence as an unverified row.
                events.event(writer.clinic(), event, pageId, prepared.proofVerified());
                if (prepared.skipped()) skipped.add(new Skip(event.sequence(), event.kind()));
                through = event.sequence();
            }
            if (failure != null) events.quarantinePage(pageId, failure);
            // A portal removal's audit entry is written in this transaction, before the cursor moves past its event:
            // if the entry cannot be written, the removal and the cursor roll back with it, and the next collection
            // fetches the same events and applies them again. After the commit it could be lost with nothing to retry it.
            for (var removal : removed) {
                try {
                    removalAudit.accept(removal);
                } catch (RuntimeException notWritten) {
                    throw new PortalMyCarlosDeliveryFeedStalledException(notWritten);
                }
            }
            events.commitThrough(writer.clinic(), writer.token(), writer.through(), through);
            return new Collected(through, failure != null, List.copyOf(skipped));
        });
    }

    /**
     * Gives the collector back after a stalled page, so the next check retries at once instead of waiting out the lease.
     * Best effort: if this fails too, the lease expires by itself within a minute.
     */
    private void releaseAfterStall(Writer writer) {
        try {
            transactions.withApprovalState(() -> { events.releaseWriter(writer.clinic(), writer.token());
                return null; });
        } catch (RuntimeException leaseLeft) {
            LOGGER.debug("myCarlos delivery collector lease left to expire; exceptionClass={}", leaseLeft.getClass().getName());
        }
    }

    private void acknowledge(Writer writer, long through) {
        transactions.withApprovalState(() -> { requireWriter(writer, through);
            return null; });
        client.acknowledge(through); // A collection acknowledgment is never a patient receipt.
        transactions.withApprovalState(() -> {
            requireWriter(writer, through);
            events.acknowledged(writer.clinic(), writer.token(), through);
            return null;
        });
    }

    private Prepared prepare(String clinic, PortalMyCarlosDeliveryClient.Event event,
            List<PortalMyCarlosDeviceApprovalService.Audit> removed) {
        // Nothing to verify, and holding it would hold every later event of the clinic. Nothing is
        // applied either, a removal included: a device CARLOS never accepted has no copies to stop,
        // and an acceptance always goes through CARLOS with the device's own signed request, so this
        // unproven event writes no block on its key.
        if (unknownToCarlos(clinic, event) && event.occurredAt() <= now() - UNKNOWN_SETTLED_SECONDS)
            return new Prepared(() -> {}, false, true);
        if (event.deliveryId() == null) {
            var device = devices.findByKidForUpdate(event.deviceKid()).orElseThrow(() -> new Untrusted("unknown_binding"));
            var binding = bindings.findByClinicRecipientForUpdate(clinic, event.recipientId()).orElseThrow(() -> new Untrusted("unknown_binding"));
            if (device.bindingId() != binding.id()) throw new Untrusted("unknown_binding");
            var keys = new DeviceKeys(device.kid(), device.x25519(), device.ed25519());
            if ("anchor".equals(event.kind())) {
                try {
                    var proof = PortalMyCarlosDeviceEvidenceVerifier.verify(event.requestAssertion(), keys, event.recipientId());
                    if (!event.vaultHeadLink().equals(proof.anchor())) throw invalid();
                } catch (IllegalArgumentException failure) { throw new Untrusted("invalid_proof"); }
                return new Prepared(() -> {}, true);
            }
            return new Prepared(() -> {
                outbox.fenceDevice(clinic, event.deviceKid());
                removedInPortal(clinic, event, device, binding).ifPresent(removed::add);
            }, false);
        }
        var row = outbox.find(clinic, event.deliveryId(), event.deviceKid()).orElseThrow(() -> new Untrusted("unknown_binding"));
        PortalMyCarlosDeliverySnapshot s;
        try {
            s = sender.load(row);
            if (!s.recipientId().equals(event.recipientId()) || !s.ciphertextSha256().equals(event.ciphertextSha256())
                    || s.createdAt() != event.createdAt() || s.expiresAt() != event.expiresAt()
                    || s.sealedSize() != event.size()) throw invalid();
            if ("picked_up".equals(event.kind())) {
                sender.checkReceipt(row, event.receipt());
                PortalMyCarlosDeviceEvidenceVerifier.verify(event.requestAssertion(), s.device(), s.recipientId());
                // A retained receipt anchors its filing head. A fresh retry request may anchor a
                // later current head; both independently signed original proofs are retained.
            }
        } catch (IllegalArgumentException | IllegalStateException failure) { throw new Untrusted("invalid_proof"); }
        if ("picked_up".equals(event.kind())) return new Prepared(() -> sender.keepReceipt(row, event.receipt()), true);
        return new Prepared(() -> outbox.terminal(row, event.kind()), false);
    }

    /**
     * Records on the accepted device that the portal removed it (the patient, or staff working in the portal), so staff
     * can approve the patient's next phone as a first device. A device CARLOS already removed is left as it is: the
     * portal reports CARLOS's own staff removals back on this feed too.
     *
     * <p>The event carries no proof, and needs none for this: a removal only takes trust away. It stops what the fence
     * already stops, and the next device still needs staff to check the patient and the full fingerprint. The removal
     * id is derived from the clinic and the event's place in the feed, so a replayed page can never add a second one.
     */
    private java.util.Optional<PortalMyCarlosDeviceApprovalService.Audit> removedInPortal(String clinic,
            PortalMyCarlosDeliveryClient.Event event, PortalMyCarlosAcceptedDevice device, PortalMyCarlosPatientBinding binding) {
        if (!device.current()) return java.util.Optional.empty();
        // occurred_at is the portal's clock: never before the acceptance CARLOS recorded, never after now.
        long at = Math.max(device.acceptedAt().getEpochSecond(), Math.min(event.occurredAt(), now()));
        UUID removal = UUID.nameUUIDFromBytes(("mycarlos-portal-removal\0" + clinic + "\0" + event.sequence())
                .getBytes(StandardCharsets.UTF_8));
        devices.markRemoved(device, device.removed(removal, null, java.time.Instant.ofEpochSecond(at)));
        return java.util.Optional.of(new PortalMyCarlosDeviceApprovalService.Audit(clinic, binding.id(), device.id(),
                binding.demographicNo(), "removed", null, "source=portal"));
    }

    /**
     * Whether CARLOS holds nothing the event could be about. A device event is about its device
     * alone: one with no accepted row is unknown even when the recipient has a binding, because a
     * patient's second phone shares the recipient and Portal reports its approval request's anchor,
     * and its removal, whether or not the clinic ever accepts it. A delivery event is unknown when
     * its recipient has no binding and no outbox copy of that delivery exists under any key, as
     * after a link's records were removed. Anything CARLOS does know keeps every check below, so a
     * delivery held under another key, or an accepted device bound elsewhere, is still refused.
     */
    private boolean unknownToCarlos(String clinic, PortalMyCarlosDeliveryClient.Event event) {
        // An event that names no device is not "an unknown device": it is left to the binding check below.
        if (event.deliveryId() == null && event.deviceKid() != null)
            return devices.findByKidForUpdate(event.deviceKid()).isEmpty();
        if (bindings.findByClinicRecipientForUpdate(clinic, event.recipientId()).isPresent()) return false;
        return outbox.findForDelivery(clinic, event.deliveryId()).isEmpty();
    }

    private long keepPage(Writer writer, byte[] exact, String failure) {
        String hash = PortalMyCarlosDeviceApprovalCrypto.sha256(exact);
        var context = new PortalMyCarlosDeliveryCipher.Context(writer.clinic(), hash, "", "event_page");
        return events.keepPage(writer.clinic(), writer.through(), hash, cipher.seal(context, exact), now(), failure);
    }
    private void requireWriter(Writer writer) { requireWriter(writer, writer.through()); }
    private void requireWriter(Writer writer, long through) {
        requireConfiguration(writer);
        var checkpoint = events.checkpoint(writer.clinic());
        requireCollectorBinding(configuration.get(), checkpoint);
        if (!writer.token().equals(checkpoint.writerId()) || checkpoint.writerUntil() == null
                || checkpoint.writerUntil() <= now() || checkpoint.through() != through) throw new IllegalStateException("myCarlos delivery writer lease changed");
    }
    /** A restored/repointed clinic cursor may never be adopted by another portal feed. */
    private void requireCollectorBinding(Current cfg, PortalMyCarlosDeliveryEventDao.Checkpoint checkpoint) {
        var rows = properties.findByNameForUpdate(COLLECTOR_BINDING).stream()
                .filter(row -> row.getProviderNo() == null || row.getProviderNo().isBlank()).toList();
        if (rows.size() > 1) throw new IllegalStateException("myCarlos collector binding is ambiguous");
        String hash = java.util.HexFormat.of().formatHex(cfg.hash().copy());
        if (rows.isEmpty()) {
            if (checkpoint.through() != 0 || checkpoint.acknowledged() != 0 || events.hasCollectedData(cfg.clinic))
                throw new IllegalStateException("myCarlos collector binding requires reconciliation");
            var row = new Property(COLLECTOR_BINDING);
            row.setValue(new String(PortalMyCarlosDeliveryCodec.canonical(Map.of("v", 1L,
                    "clinic_id", cfg.clinic, "config_sha256", hash)), StandardCharsets.UTF_8));
            properties.persist(row);
            return;
        }
        var stored = PortalMyCarlosDeliveryCodec.object(PortalMyCarlosDeviceApprovalCodec.utf8(rows.getFirst().getValue()), 4096);
        PortalMyCarlosDeliveryCodec.fields(stored, Set.of("v", "clinic_id", "config_sha256"));
        if (PortalMyCarlosDeliveryCodec.epoch(stored, "v") != 1
                || !cfg.clinic.equals(PortalMyCarlosDeliveryCodec.text(stored, "clinic_id"))
                || !hash.equals(PortalMyCarlosDeliveryCodec.text(stored, "config_sha256")))
            throw new IllegalStateException("myCarlos collector target changed; reconciliation is required");
    }

    private void requireConfiguration(Writer writer) {
        Current cfg = configuration.get();
        if (cfg == null || !cfg.enabled || !writer.clinic().equals(cfg.clinic)
                || !writer.configHash().equals(java.util.HexFormat.of().formatHex(cfg.hash().copy()))
                || !client.configuredFor(cfg.clinic, cfg.internalOrigin)) throw new IllegalStateException("myCarlos delivery sync configuration changed");
    }
    private long now() { long value = clock.instant().getEpochSecond(); if (value < 0) throw
        invalid();
        return value; }
}

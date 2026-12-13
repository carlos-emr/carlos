/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Operational counters and lightweight Micrometer observation hooks for CARLOS Mobile.
 * Never records patient identifiers, tokens, keys or request content.
 */
@Component
public class MobileMetrics {
    private final ObservationRegistry registry;
    private final AtomicLong authRequests = new AtomicLong();
    private final AtomicLong refreshRequests = new AtomicLong();
    private final AtomicLong refreshReplays = new AtomicLong();
    private final AtomicLong apiRequests = new AtomicLong();
    private final AtomicLong dpopFailures = new AtomicLong();
    private final AtomicLong auditFailures = new AtomicLong();
    private final AtomicLong storageFailures = new AtomicLong();
    private final AtomicLong revocationDeliveries = new AtomicLong();
    private final AtomicLong revocationQuarantined = new AtomicLong();

    /** Creates metrics without an external observation registry. */
    public MobileMetrics() {
        this(ObservationRegistry.NOOP);
    }

    /** Connects mobile telemetry to the application's Micrometer observation registry when present. */
    @Autowired(required = false)
    public MobileMetrics(ObservationRegistry registry) {
        this.registry = registry == null ? ObservationRegistry.NOOP : registry;
    }

    /** Immutable point-in-time counter snapshot for health diagnostics and tests. */
    public record Snapshot(
            long authRequests,
            long refreshRequests,
            long refreshReplays,
            long apiRequests,
            long dpopFailures,
            long auditFailures,
            long storageFailures,
            long revocationDeliveries,
            long revocationQuarantined,
            boolean clinicalCircuitOpen) {}

    void recordAuth() {
        authRequests.incrementAndGet();
        event("carlos.mobile.auth");
    }

    void recordRefresh() {
        refreshRequests.incrementAndGet();
        event("carlos.mobile.refresh");
    }

    void recordRefreshReplay() {
        refreshReplays.incrementAndGet();
        event("carlos.mobile.refresh.replay");
    }

    void recordApi() {
        apiRequests.incrementAndGet();
        event("carlos.mobile.api");
    }

    void recordDpopFailure() {
        dpopFailures.incrementAndGet();
        event("carlos.mobile.dpop.failure");
    }

    void recordAuditFailure() {
        auditFailures.incrementAndGet();
        event("carlos.mobile.audit.failure");
    }

    void recordStorageFailure() {
        storageFailures.incrementAndGet();
        event("carlos.mobile.storage.failure");
    }

    void recordRevocationDelivery() {
        revocationDeliveries.incrementAndGet();
        event("carlos.mobile.revocation.delivered");
    }

    void recordRevocationQuarantined() {
        revocationQuarantined.incrementAndGet();
        event("carlos.mobile.revocation.quarantined");
    }

    /** Returns an immutable snapshot of all counters and the current clinical circuit state. */
    public Snapshot snapshot(boolean clinicalCircuitOpen) {
        return new Snapshot(
                authRequests.get(),
                refreshRequests.get(),
                refreshReplays.get(),
                apiRequests.get(),
                dpopFailures.get(),
                auditFailures.get(),
                storageFailures.get(),
                revocationDeliveries.get(),
                revocationQuarantined.get(),
                clinicalCircuitOpen);
    }

    private void event(String name) {
        Observation.createNotStarted(name, registry).start().stop();
    }
}

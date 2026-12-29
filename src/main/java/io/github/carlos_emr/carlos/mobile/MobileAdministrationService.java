/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.logging.log4j.LogManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;

/**
 * Administrative enrolment, withdrawal, DB-backed startup lifecycle reconciliation,
 * and isolated outbox/expiry maintenance.
 */
@Service("mobileAdministration")
public class MobileAdministrationService {
    static final int MAX_DELIVERY_ATTEMPTS = 5;
    private static final int MAX_DRAIN_BATCHES = 10;

    private final MobileDao dao;
    private final MobileIdentity identity;
    private final MobileSettings settings;
    private final MobileMetrics metrics;
    private final TransactionTemplate transactions;
    private final TransactionTemplate maintenance;

    /** Uses the application transaction manager for startup reconciliation and isolated maintenance. */
    @Autowired
    public MobileAdministrationService(MobileDao dao, MobileIdentity identity, MobileSettings settings,
                                       PlatformTransactionManager tm, MobileMetrics metrics) {
        this.dao = dao;
        this.identity = identity;
        this.settings = settings;
        this.metrics = metrics == null ? new MobileMetrics() : metrics;
        this.transactions = new TransactionTemplate(tm);
        this.transactions.setTimeout(5);
        this.transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.maintenance = new TransactionTemplate(tm, transactions);
        this.maintenance.setIsolationLevel(Isolation.READ_COMMITTED.value());
    }

    enum Registration { Unregistered, Disabled, Registered, Mismatch, Unavailable }

    record Dashboard(String clientId, Registration registration, boolean issuance, boolean canWrite, List<MobileDao.Listing> rows) {
        boolean enrolmentAllowed() {
            return canWrite && issuance && registration != Registration.Mismatch && registration != Registration.Unavailable;
        }
    }

    /** Read the registration, write capability, and assignment list together. */
    @Transactional(readOnly = true)
    public Dashboard dashboard(LoggedInInfo actor, String contextPath) {
        identity.admin(actor, "r");
        boolean canWrite = identity.canAdminWrite(actor);
        String clientId;
        try {
            clientId = settings.clientId();
        } catch (MobileError invalid) {
            return new Dashboard(null, Registration.Unavailable, false, canWrite, List.of());
        }
        var client = dao.client(clientId);
        var rows = dao.list(clientId, now());
        MobileSettings.Config config;
        try {
            config = settings.read();
            config.requireContext(contextPath);
        } catch (MobileError invalid) {
            return new Dashboard(clientId, Registration.Unavailable, false, canWrite, rows);
        }
        Registration state;
        if (client == null) state = Registration.Unregistered;
        else if (!client.active()) state = Registration.Disabled;
        else if (!client.matches(config)) state = Registration.Mismatch;
        else state = Registration.Registered;
        return new Dashboard(clientId, state, config.issuance(), canWrite, rows);
    }

    /**
     * Enrols one verified ES256 key thumbprint for a live MFA login, provider and facility.
     * Provisions or reactivates the client registration automatically on first enrolment.
     *
     * <p>The registration is read under its row lock, so the assignment always joins the
     * generation that is live when this transaction commits: a concurrent disable either
     * finishes first, and the enrolment starts the next generation, or waits and removes the new
     * assignment with the rest. The account rows are held as well, so a credential change or
     * deactivation for the same login or provider cannot slip between the identity check and
     * the insert and leave an assignment its withdrawal never saw.</p>
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void enrol(LoggedInInfo actor, String key, int login, String provider, int facility) {
        identity.admin(actor, "w");
        var config = settings.read();
        if (!config.issuance()) throw new MobileError(503, "temporarily_unavailable");
        if (!key.matches("[A-Za-z0-9_-]{43}") || !provider.matches("[A-Za-z0-9]{1,6}")) {
            throw new MobileError(400, "invalid_request");
        }
        var client = dao.lockClient(config.clientId());
        long epoch;
        if (client != null && client.active()) {
            if (!client.matches(config)) throw new MobileError(503, "registration_mismatch");
            epoch = client.epoch();
        } else {
            epoch = dao.register(config, String.join(" ", MobileSettings.SCOPES),
                    actor.getLoggedInSecurity().getId().toString());
        }
        dao.lockAccount(login, provider);
        var assignment = new MobileDao.Device(key, login, provider, facility,
                now() + 90 * 86400L, false, config.clientId(), epoch);
        try {
            var resolved = identity.resolve(assignment, actor.getIp());
            if (MobileIdentity.displayName(resolved.actor()) == null || resolved.facilityLabel() == null) {
                throw new MobileError(400, "invalid_assignment");
            }
        } catch (MobileError error) {
            if (error.status == 401 && "invalid_token".equals(error.code)) throw new MobileError(400, "invalid_assignment");
            throw error;
        }
        String assignmentId = dao.enrol(assignment, actor.getLoggedInSecurity().getId(), now());
        LogAction.addLogStrict(actor, "Mobile.enrol", "device", MobileProof.digest(assignmentId), null,
                "approved login=" + login + " facility=" + facility);
    }

    /**
     * Withdraws a grant, assignment or client with administrative write permission.
     * The transaction includes the pending audit event so a failure to enqueue rolls back withdrawal.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void revoke(LoggedInInfo actor, String kind, String ref) {
        identity.admin(actor, "w");
        String clientId = settings.clientId();
        Integer facility = null;
        switch (kind) {
            case "grant" -> {
                var flow = dao.flow(clientId, ref);
                if (flow == null || !dao.remove(ref)) throw new MobileError(404, "not_found");
                facility = flow.device().facility();
            }
            case "device" -> {
                var device = dao.assignment(ref);
                if (device == null || !dao.withdraw(ref)) throw new MobileError(404, "not_found");
                facility = device.facility();
            }
            case "client" -> {
                if (dao.disable(clientId, actor.getLoggedInSecurity().getId().toString()) == 0) return;
                ref = clientId;
            }
            default -> throw new MobileError(400, "invalid_request");
        }
        queue(actor.getLoggedInProviderNo(), kind, ref, facility, actor.getLoggedInSecurity().getId());
    }

    void queue(String actor, String operation, String ref, Integer facility, Integer login) {
        dao.enqueue(new MobileDao.Event(MobileProof.random(), actor, operation,
                MobileProof.digest(ref), facility, now(), login));
    }

    /**
     * Revokes a compromised refresh-token family and enqueues its audit event in an independent
     * transaction so security revocation commits even when the caller returns an OAuth 400 error.
     */
    void revokeRefreshFamily(String familyId, String actor, String flowId, Integer facility, Integer login) {
        transactions.executeWithoutResult(status -> {
            if (dao.revokeFamily(familyId) > 0) {
                queue(actor, "refresh_replay", flowId, facility, login);
            }
        });
    }

    /**
     * Withdraws all devices for this login when mobile is enabled. The account service must call this
     * inside its account-change transaction and propagate storage failures so both changes roll back.
     */
    public void withdrawLogin(int login) {
        if (settings.withdrawalRequired() && dao.withdrawLogin(login) > 0) {
            queue(Provider.SYSTEM_PROVIDER_NO, "login", Integer.toString(login), null, null);
        }
    }

    /**
     * Withdraws every linked login when mobile is enabled. Call inside the provider-change transaction.
     * Deletion and audit storage failures propagate to roll back the provider change.
     */
    public void withdrawProvider(String provider) {
        if (settings.withdrawalRequired() && dao.withdrawProvider(provider) > 0) {
            queue(Provider.SYSTEM_PROVIDER_NO, "provider", provider, null, null);
        }
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    /**
     * Drains pending revocation audit events in bounded {@code SKIP LOCKED} batches with per-event
     * retry and poison-row quarantine, then cleans up expired authorizations, devices, and proofs.
     */
    public void maintain() {
        if (Thread.currentThread().isInterrupted()) return;
        drainRevocations();
        try {
            if (Thread.currentThread().isInterrupted()) return;
            String clientId = settings.clientId();
            if (settings.enabled()) {
                maintenance.executeWithoutResult(status -> dao.clean(clientId, now()));
            } else {
                maintenance.executeWithoutResult(status -> dao.resumeInvalidation(clientId));
            }
        } catch (RuntimeException failure) {
            LogManager.getLogger(getClass()).error("Mobile cleanup failed, inspect mobile tables and expiry indexes");
        }
    }

    private void drainRevocations() {
        MobileDao.Event cursor = null;
        for (int batch = 0; batch < MAX_DRAIN_BATCHES; batch++) {
            if (Thread.currentThread().isInterrupted()) return;
            List<MobileDao.Event> claimed;
            try {
                var after = cursor;
                claimed = maintenance.execute(status -> after == null ? dao.deliveries() : dao.deliveriesAfter(after));
            } catch (RuntimeException failure) {
                LogManager.getLogger(getClass()).error("Mobile revocation audit poll failed, retry pending");
                return;
            }
            if (claimed == null || claimed.isEmpty()) return;
            for (var e : claimed) {
                if (Thread.currentThread().isInterrupted()) return;
                deliverOne(e);
            }
            if (claimed.size() < MobileDao.DELIVERY_BATCH_SIZE) return;
            // Move past failures too. They remain eligible on the next scheduled pass.
            cursor = claimed.getLast();
        }
    }

    private void deliverOne(MobileDao.Event e) {
        try {
            Boolean delivered = maintenance.execute(status -> {
                var current = dao.lockEvent(e.id());
                if (current == null) return Boolean.FALSE;
                String category = "login".equals(current.operation()) ? "mobile.login_withdrawal" : current.operation();
                LogAction.addLogStrict(current.actor(), "Mobile.revoke", category, current.id(), null, null,
                        "revoked=" + current.subject() + " facility=" + current.facility() + " at=" + current.time(),
                        Instant.ofEpochSecond(current.time()), current.login());
                dao.delivered(current.id());
                return Boolean.TRUE;
            });
            if (Boolean.TRUE.equals(delivered)) {
                metrics.recordRevocationDelivery();
            }
        } catch (RuntimeException failure) {
            try {
                Boolean quarantined = transactions.execute(
                        status -> dao.recordDeliveryFailure(e.id(), now(), MAX_DELIVERY_ATTEMPTS));
                if (Boolean.TRUE.equals(quarantined)) {
                    metrics.recordRevocationQuarantined();
                    LogManager.getLogger(getClass()).error(
                            "Mobile revocation audit event quarantined after {} failures", MAX_DELIVERY_ATTEMPTS);
                } else {
                    LogManager.getLogger(getClass()).error("Mobile revocation audit delivery failed, retry pending");
                }
            } catch (RuntimeException trackingFailure) {
                LogManager.getLogger(getClass()).error("Mobile revocation retry tracking failed, retry pending");
            }
        }
    }

    /**
     * Reconciles durable DB client lifecycle state on startup without relying on local Tomcat work
     * directories or filesystem sentinels.
     */
    @EventListener
    public void onStart(ContextRefreshedEvent event) {
        if (event.getApplicationContext().getParent() != null) return;
        try {
            reconcile();
        } catch (RuntimeException problem) {
            LogManager.getLogger(getClass()).error(
                    "Mobile unavailable. Verify configuration and database reconciliation ({})",
                    problem.getClass().getName());
        }
    }

    /**
     * Database-backed startup reconciliation:
     * <ul>
     *   <li>When {@code mobile.enabled=false}, bumps client epoch and drains all devices in DB.</li>
     *   <li>When {@code mobile.enabled=true}, finishes any interrupted {@code INVALIDATING} state,
     *       verifies configuration, and admits traffic without depending on ephemeral work files.</li>
     * </ul>
     */
    void reconcile() {
        settings.suspend();
        String clientId = settings.clientId();
        if (!settings.enabled()) {
            invalidate(clientId);
            return;
        }
        settings.configuration();
        transactions.executeWithoutResult(status -> {
            var client = dao.client(clientId);
            if (client != null && MobileDao.STATE_INVALIDATING.equals(client.lifecycleState())) {
                dao.invalidateRegistration(clientId);
            }
        });
        settings.initialized();
    }

    private void invalidate(String clientId) {
        transactions.executeWithoutResult(status -> {
            if (dao.invalidateRegistration(clientId) > 0) {
                queue(Provider.SYSTEM_PROVIDER_NO, "disable", clientId, null, null);
            }
        });
    }
}

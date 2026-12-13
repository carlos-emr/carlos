/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.commn.model.Provider;
import java.nio.file.Path;
import org.springframework.transaction.annotation.Isolation;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.logging.log4j.LogManager;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.time.Instant;
import java.util.List;

/** Controls device enrolment, durable withdrawal and audit delivery for the public mobile client. */
@Service("mobileAdministration")
public class MobileAdministrationService {
    private final MobileDao dao;
    private final MobileClients clients;
    private final MobileIdentity identity;
    private final MobileSettings settings;
    private final TransactionTemplate transactions;

    /** Uses the application transaction manager for both startup reconciliation and scheduled maintenance. */
    public MobileAdministrationService(MobileDao dao, MobileClients clients, MobileIdentity identity,
                                MobileSettings settings, org.springframework.transaction.PlatformTransactionManager tm) {
        this.dao = dao;
        this.clients = clients;
        this.identity = identity;
        this.settings = settings;
        this.transactions = new TransactionTemplate(tm);
        this.transactions.setTimeout(5);
        this.transactions.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);
    }

    enum Registration { Unregistered, Disabled, Registered, Mismatch, Unavailable }

    record Dashboard(Registration registration, boolean issuance, List<MobileDao.Listing> rows) {
        boolean enrolmentAllowed() {
            return issuance && registration != Registration.Mismatch && registration != Registration.Unavailable;
        }
    }

    /** Read the registration and the list together, even when withdrawal is the only available action. */
    @Transactional(readOnly = true)
    public Dashboard dashboard(LoggedInInfo actor, String contextPath) {
        identity.admin(actor, "r");
        var client = dao.client();
        var rows = dao.list(now());
        MobileSettings.Config config;
        try {
            config = settings.read();
            config.requireContext(contextPath);
        } catch (MobileError invalid) {
            // Preserve administrative access for withdrawal during a configuration or activation incident.
            return new Dashboard(Registration.Unavailable, false, rows);
        }
        Registration state;
        if (client == null) state = Registration.Unregistered;
        else if (!client.enabled()) state = Registration.Disabled;
        else if (!MobileClients.matches(client, config)) state = Registration.Mismatch;
        else state = Registration.Registered;
        return new Dashboard(state, config.issuance(), rows);
    }

    /**
     * Binds a staff-verified key to an eligible login at one facility. The first exchange activates it.
     * The assignment and approval audit commit together. A duplicate key requires explicit withdrawal.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void enrol(LoggedInInfo actor, String key, int login, String provider, int facility) {
        identity.admin(actor, "w");
        if (!key.matches("[A-Za-z0-9_-]{43}") || !provider.matches("[a-zA-Z0-9]{1,6}") || facility <= 0 || login <= 0) {
            throw new MobileError(400, "invalid_assignment");
        }
        var config = settings.read();
        if (!config.issuance()) throw new MobileError(503, "issuance_suspended");
        dao.lockClient();
        if (clients.findById(MobileSettings.CLIENT) == null) {
            clients.save(MobileClients.registration(config), actor.getLoggedInSecurity().getId().toString());
        }
        var assignment = new MobileDao.Device(key, login, provider, facility, now() + 90 * 86400L, false);
        try {
            identity.resolve(assignment, actor.getIp());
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
        Integer facility = null;
        switch (kind) {
            case "grant" -> {
                var flow = dao.flow(ref);
                if (flow == null || !dao.remove(ref)) throw new MobileError(404, "not_found");
                facility = flow.device().facility();
            }
            case "device" -> {
                var device = dao.assignment(ref);
                if (device == null || !dao.withdraw(ref)) throw new MobileError(404, "not_found");
                facility = device.facility();
            }
            case "client" -> {
                if (dao.disable(actor.getLoggedInSecurity().getId().toString()) == 0) return;
                ref = MobileSettings.CLIENT;
            }
            default -> throw new MobileError(400, "invalid_request");
        }
        queue(actor.getLoggedInProviderNo(), kind, ref, facility, actor.getLoggedInSecurity().getId());
    }

    void queue(String actor, String operation, String ref, Integer facility, Integer login) {
        dao.enqueue(new MobileDao.Event(MobileProof.random(), actor, operation, MobileProof.digest(ref), facility, now(), login));
    }

    /**
     * Withdraws all devices for this login when mobile is enabled. The account service must call this
     * inside its account-change transaction and propagate storage failures so both changes roll back.
     * Other logins for the same provider keep their independent assignments.
     */
    public void withdrawLogin(int login) {
        if (settings.withdrawalRequired() && dao.withdrawLogin(login) > 0) queue(Provider.SYSTEM_PROVIDER_NO, "login", Integer.toString(login), null, null);
    }

    /**
     * Withdraws every linked login when mobile is enabled. Call inside the provider-change transaction.
     * Deletion and audit storage failures propagate to roll back the provider change.
     */
    public void withdrawProvider(String provider) {
        if (settings.withdrawalRequired() && dao.withdrawProvider(provider) > 0) queue(Provider.SYSTEM_PROVIDER_NO, "provider", provider, null, null);
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    /** The event stays queued on rollback. SELECT FOR UPDATE serializes concurrent delivery attempts. */
    public void maintain() {
        if (Thread.currentThread().isInterrupted()) return;
        // Keep the row locks through insert and dequeue without locking gaps where
        // unrelated account changes need to append their own withdrawal events.
        var maintenance = new TransactionTemplate(transactions.getTransactionManager());
        // Spring propagates the transaction deadline to JDBC statements, including
        // the initial queue scan, which can wait on a schema lock during shutdown.
        maintenance.setTimeout(5);
        maintenance.setIsolationLevel(Isolation.READ_COMMITTED.value());
        maintenance.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);
        try {
            maintenance.executeWithoutResult(status -> {
                for (var e : dao.deliveries()) {
                    if (Thread.currentThread().isInterrupted()) {
                        status.setRollbackOnly();
                        return;
                    }
                    String category = "login".equals(e.operation()) ? "mobile.login_withdrawal" : e.operation();
                    LogAction.addLogStrict(e.actor(), "Mobile.revoke", category, e.id(), null, null,
                            "revoked=" + e.subject() + " facility=" + e.facility() + " at=" + e.time(),
                            Instant.ofEpochSecond(e.time()), e.login());
                    dao.delivered(e.id());
                }
                if (Thread.currentThread().isInterrupted()) status.setRollbackOnly();
            });
        } catch (RuntimeException failure) {
            LogManager.getLogger(getClass()).error("Mobile revocation audit delivery failed, retry pending");
        }
        try {
            if (Thread.currentThread().isInterrupted() || !settings.enabled()) return;
            // A concurrent approval can renew a selected expiry before the conditional delete.
            // Let InnoDB re-evaluate that row without aborting unrelated cleanup (error 1020).
            maintenance.executeWithoutResult(status -> dao.clean(now()));
        } catch (RuntimeException failure) {
            LogManager.getLogger(getClass()).error("Mobile cleanup failed, inspect mobile tables and expiry indexes");
        }
    }

    /**
     * The local activation marker is removed BEFORE database invalidation. If the database
     * is offline the next enable must finish invalidation before admitting any protocol call.
     * An ordinary restart retains active assignments and the durable proof replay ledger.
     */
    @EventListener
    public void onStart(ContextRefreshedEvent event) {
        if (event.getApplicationContext().getParent() != null) return;
        try {
            reconcile();
        } catch (IOException | RuntimeException problem) {
            LogManager.getLogger(getClass()).error(
                    "Mobile unavailable. Verify configuration, BASE_DOCUMENT_DIR and database invalidation ({})",
                    problem.getClass().getName());
        }
    }

    void reconcile() throws IOException {
        settings.suspend();
        if (!settings.enabled()) {
            try {
                // Either absent file is a durable instruction to finish invalidation on re-enable.
                // Try both independently, even if the document mount has become read-only.
                try {
                    deactivate(settings.witness());
                } finally {
                    deactivate(settings.marker());
                }
            } finally {
                invalidate();
            }
            return;
        }
        settings.configuration();
        var marker = settings.marker();
        var witness = settings.witness();
        // Inspect both files before mutating state. An inaccessible store cannot confirm a disable.
        boolean activeMarker = active(marker);
        boolean activeWitness = active(witness);
        if (!activeMarker || !activeWitness) {
            invalidate();
            for (Path file : List.of(marker, witness)) {
                Files.writeString(file, "active", LinkOption.NOFOLLOW_LINKS,
                        java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.TRUNCATE_EXISTING);
            }
        }
        settings.initialized();
    }

    private static void deactivate(Path file) throws IOException {
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) return;
        // Attempt the unlink even if the file could not be opened for writing.
        try {
            Files.writeString(file, "disabled", LinkOption.NOFOLLOW_LINKS,
                    java.nio.file.StandardOpenOption.TRUNCATE_EXISTING);
        } finally {
            if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) Files.deleteIfExists(file);
        }
    }

    private static boolean active(Path marker) throws IOException {
        try {
            var attributes = Files.readAttributes(marker, java.nio.file.attribute.BasicFileAttributes.class,
                    LinkOption.NOFOLLOW_LINKS);
            if (!attributes.isRegularFile()) return false;
        } catch (java.nio.file.NoSuchFileException missing) {
            // A missing mount, unsearchable parent or non-directory component is not a disable instruction.
            var parent = Files.readAttributes(marker.getParent(), java.nio.file.attribute.BasicFileAttributes.class,
                    LinkOption.NOFOLLOW_LINKS);
            if (!parent.isDirectory() || !Files.isExecutable(marker.getParent())) throw missing;
            return false;
        }
        try (var stream = Files.newInputStream(marker, LinkOption.NOFOLLOW_LINKS)) {
            return java.util.Arrays.equals(stream.readNBytes(7), "active".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        }
    }

    private void invalidate() {
        transactions.executeWithoutResult(status -> {
            if (dao.invalidateRegistration() > 0) queue(Provider.SYSTEM_PROVIDER_NO, "disable", MobileSettings.CLIENT, null, null);
        });
    }
}

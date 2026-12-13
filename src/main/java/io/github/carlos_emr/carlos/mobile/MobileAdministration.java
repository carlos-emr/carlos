/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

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
@Service
public class MobileAdministration {
    private final MobileDao dao;
    private final MobileClients clients;
    private final MobileIdentity identity;
    private final MobileSettings settings;
    private final TransactionTemplate transactions;

    /** Uses the application transaction manager for both startup reconciliation and scheduled maintenance. */
    public MobileAdministration(MobileDao dao, MobileClients clients, MobileIdentity identity,
                                MobileSettings settings, org.springframework.transaction.PlatformTransactionManager tm) {
        this.dao = dao;
        this.clients = clients;
        this.identity = identity;
        this.settings = settings;
        this.transactions = new TransactionTemplate(tm);
    }

    /** Lists assignments and unexpired grants for a staff member with administrative read access. */
    @Transactional
    public List<MobileDao.Listing> list(LoggedInInfo actor) {
        identity.admin(actor, "r");
        return dao.list(now());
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
        identity.resolve(assignment, actor.getIp());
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
                dao.disable(actor.getLoggedInSecurity().getId().toString());
                ref = MobileSettings.CLIENT;
            }
            default -> throw new MobileError(400, "invalid_request");
        }
        queue(actor.getLoggedInProviderNo(), kind, ref, facility);
    }

    void queue(String actor, String operation, String ref, Integer facility) {
        dao.enqueue(new MobileDao.Event(MobileProof.random(), actor, operation, MobileProof.digest(ref), facility, now()));
    }

    /**
     * Withdraws all devices for this login when mobile is enabled. The account service must call this
     * inside its account-change transaction and propagate storage failures so both changes roll back.
     * Other logins for the same provider keep their independent assignments.
     */
    public void withdrawLogin(int login) {
        if (settings.withdrawalRequired() && dao.withdrawLogin(login) > 0) queue("system", "login", Integer.toString(login), null);
    }

    /**
     * Withdraws every linked login when mobile is enabled. Call inside the provider-change transaction.
     * Deletion and audit storage failures propagate to roll back the provider change.
     */
    public void withdrawProvider(String provider) {
        if (settings.withdrawalRequired() && dao.withdrawProvider(provider) > 0) queue("system", "provider", provider, null);
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    /** The event stays queued on rollback. SELECT FOR UPDATE serializes concurrent delivery attempts. */
    public void maintain() {
        try {
            transactions.executeWithoutResult(status -> {
                for (var e : dao.deliveries()) {
                    LogAction.addLogStrict(e.actor(), "Mobile.revoke", e.operation(), e.id(), null, null,
                            "revoked=" + e.subject() + " facility=" + e.facility() + " at=" + e.time());
                    dao.delivered(e.id());
                }
            });
        } catch (RuntimeException failure) {
            LogManager.getLogger(getClass()).error("Mobile revocation audit delivery failed, retry pending");
        }
        try {
            if (!settings.enabled()) return;
            // A concurrent approval can renew a selected expiry before the conditional delete.
            // Let InnoDB re-evaluate that row without aborting unrelated cleanup (error 1020).
            var cleanup = new TransactionTemplate(transactions.getTransactionManager());
            cleanup.setIsolationLevel(Isolation.READ_COMMITTED.value());
            cleanup.executeWithoutResult(status -> dao.clean(now()));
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
        if (!active(marker) || !active(witness)) {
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
        if (!Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS)) return false;
        try (var stream = Files.newInputStream(marker, LinkOption.NOFOLLOW_LINKS)) {
            return java.util.Arrays.equals(stream.readNBytes(7), "active".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        }
    }

    private void invalidate() {
        transactions.executeWithoutResult(status -> {
            if (dao.disable("system") > 0) queue("system", "disable", MobileSettings.CLIENT, null);
        });
    }
}

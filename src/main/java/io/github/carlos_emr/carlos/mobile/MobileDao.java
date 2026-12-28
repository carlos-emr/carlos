/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ParameterizedPreparedStatementSetter;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * Operational JDBC repository for CARLOS Mobile.
 * Uses per-device row locking combined with a monotonic {@code mobile_client.epoch} so normal
 * authorization, refresh, and per-account withdrawal operations never serialize behind a global
 * client lock, while disabling bumps {@code epoch} to invalidate all prior assignments immediately.
 *
 * <p>Only the rare registration changes take the {@code mobile_client} row lock: enrolment
 * ({@link #lockClient}), activation ({@link #register}) and disabling. They therefore run one after
 * the other, and an enrolment can never land in a generation that a concurrent disable has retired.
 * An enrolment and an account change that withdraws mobile access meet on the account's own
 * {@code provider} and {@code security} rows ({@link #lockAccount}, {@link #withdrawLogin},
 * {@link #withdrawProvider}), never on the client row.</p>
 *
 * @since 2026-12-12
 */
@Repository
public class MobileDao {
    static final int DELIVERY_BATCH_SIZE = 50;
    static final String STATE_DISABLED = "DISABLED";
    static final String STATE_ACTIVE = "ACTIVE";
    static final String STATE_INVALIDATING = "INVALIDATING";

    private static final String JOIN = """
            SELECT a.flow_id, a.family_id, a.jkt, a.state_value, a.challenge, a.scopes,
                   a.issued_at, a.expires_at, a.refresh_expires_at, a.session_expires_at,
                   a.consent_at, a.code_hash, a.token_hash, a.refresh_token_hash, a.prior_refresh_hash,
                   d.client_id, d.client_epoch, d.security_no, d.provider_no, d.facility_id,
                   d.expires_at device_expiry, d.activated_at
            FROM mobile_authorization a
            JOIN mobile_device d ON d.jkt = a.jkt
            JOIN mobile_client c ON c.client_id = d.client_id
            WHERE c.enabled = 1 AND c.lifecycle_state = 'ACTIVE' AND d.client_epoch = c.epoch AND
            """;

    private final JdbcTemplate db;
    private final NamedParameterJdbcTemplate namedDb;

    /**
     * Creates the mobile operational JDBC repository over the shared CARLOS data source.
     *
     * @param dataSource DataSource the application data source, so every statement joins the
     *                   caller's transaction
     */
    public MobileDao(DataSource dataSource) {
        this.db = new JdbcTemplate(dataSource);
        this.namedDb = new NamedParameterJdbcTemplate(this.db);
    }

    record Client(String clientId, String issuer, String redirect, String audience, String scopes,
                  boolean enabled, long epoch, String lifecycleState, String configSha256) {
        boolean matches(MobileSettings.Config config) {
            return clientId.equals(config.clientId())
                    && issuer.equals(config.issuer())
                    && redirect.equals(config.redirect())
                    && audience.equals(config.audience())
                    && scopes.equals(String.join(" ", MobileSettings.SCOPES))
                    && (configSha256 == null || configSha256.equals(config.configDigest()));
        }

        boolean active() {
            return enabled && STATE_ACTIVE.equals(lifecycleState);
        }
    }

    record Device(String key, int login, String provider, int facility, long expiry, boolean activated,
                  String clientId, long clientEpoch) {
        Device(String key, int login, String provider, int facility, long expiry, boolean activated) {
            this(key, login, provider, facility, expiry, activated, MobileSettings.DEFAULT_CLIENT, 1L);
        }
    }

    record Flow(String id, String familyId, Device device, String state, String challenge, Set<String> scopes,
                long issued, long expiry, Long refreshExpiry, Long sessionExpiry,
                boolean approved, boolean active, String codeHash, String tokenHash,
                String refreshHash, String priorRefreshHash) {
        @Override
        public String toString() {
            return "Flow[protected]";
        }
    }

    record Listing(String key, String assignment, int login, String provider, int facility, long expires,
                   boolean activated, boolean expired, String grant, Long grantExpiry, Long issued, String scopes) {
        String status() {
            if (expired) return "Expired";
            return activated ? "Active" : "Pending";
        }
    }

    record Event(String id, String actor, String operation, String subject, Integer facility, long time,
                 Integer login, int attempts) {
        Event(String id, String actor, String operation, String subject, Integer facility, long time, Integer login) {
            this(id, actor, operation, subject, facility, time, login, 0);
        }

        // lastUpdateUser may hold an untagged numeric provider number for automatic events.
        // Never attribute an automatic event to a security account solely because its provider is numeric.
        String updatedBy() {
            return login == null ? actor : "security:" + login;
        }

        static Integer initiatingLogin(String value) {
            return value != null && value.startsWith("security:")
                    ? Integer.valueOf(value.substring("security:".length())) : null;
        }
    }

    private static final RowMapper<Flow> FLOW = (r, i) -> new Flow(
            r.getString("flow_id"),
            r.getString("family_id"),
            device(r),
            r.getString("state_value"),
            r.getString("challenge"),
            Set.of(r.getString("scopes").split(" ")),
            r.getLong("issued_at"),
            r.getLong("expires_at"),
            r.getObject("refresh_expires_at", Long.class),
            r.getObject("session_expires_at", Long.class),
            r.getObject("consent_at") != null,
            r.getString("token_hash") != null,
            r.getString("code_hash"),
            r.getString("token_hash"),
            r.getString("refresh_token_hash"),
            r.getString("prior_refresh_hash"));

    private static Device device(ResultSet row) throws SQLException {
        return new Device(
                row.getString("jkt"),
                row.getInt("security_no"),
                row.getString("provider_no"),
                row.getInt("facility_id"),
                row.getLong("device_expiry"),
                row.getObject("activated_at") != null,
                row.getString("client_id"),
                row.getLong("client_epoch"));
    }

    private static final RowMapper<Client> CLIENT = (r, i) -> new Client(
            r.getString("client_id"),
            r.getString("issuer"),
            r.getString("redirect_uri"),
            r.getString("audience"),
            r.getString("scopes"),
            r.getBoolean("enabled"),
            r.getLong("epoch"),
            r.getString("lifecycle_state"),
            r.getString("config_sha256"));

    // Every caller passes a constant statement of this class and binds request values as
    // parameters; no caller builds the text from input. SpotBugs cannot see that through the
    // shared helper, so the false positive is suppressed here, at the single call it reports.
    @SuppressFBWarnings(value = "SQL_INJECTION_SPRING_JDBC",
            justification = "The statement text is always a compile-time constant of this class; values are bound parameters.")
    private <T> T one(String sql, RowMapper<T> mapper, Object... args) {
        var rows = db.query(sql, mapper, args);
        if (rows.size() > 1) throw new IllegalStateException("Ambiguous mobile assignment");
        return rows.isEmpty() ? null : rows.getFirst();
    }

    /**
     * The mobile approval names one specific booking facility. The website no longer selects
     * a facility at login. Read only the existing assignment and never create a default here.
     * A blank name is a configuration error, distinct from a missing or disabled membership.
     */
    String assignedFacility(String provider, int facility) {
        if (facility <= 0) return null;
        return one("""
                SELECT COALESCE(f.name, '') FROM Facility f
                WHERE f.id = ? AND f.disabled = 0
                  AND EXISTS (SELECT 1 FROM provider_facility pf
                              WHERE pf.facility_id = f.id AND pf.provider_no = ?)
                """, (row, i) -> row.getString(1).strip(), facility, provider);
    }

    Client client(String clientId) {
        return one("SELECT * FROM mobile_client WHERE client_id=?", CLIENT, clientId);
    }

    /**
     * Reads the registration under its row lock, held until the caller's transaction ends.
     * Enrolment decides its generation from this read, so a disable either finishes first and is
     * seen here, or waits and then removes the new assignment with the rest of its generation.
     * Token traffic never calls this.
     */
    Client lockClient(String clientId) {
        return one("SELECT * FROM mobile_client WHERE client_id=? FOR UPDATE", CLIENT, clientId);
    }

    Client client() {
        return client(MobileSettings.DEFAULT_CLIENT);
    }

    /**
     * Registers or activates the configured client without locking active devices and returns
     * the generation it now runs at. An active registration keeps its generation; one that is
     * disabled or still being invalidated restarts one generation later.
     *
     * <p>The generation is worked out from the stored row inside the statement that writes it.
     * A value read beforehand could be one that a concurrent disable has just retired, and
     * writing it back would revive every assignment that disable had not yet removed.</p>
     */
    long register(MobileSettings.Config config, String scopes, String actor) {
        // The epoch is assigned first so it is decided from the row as stored, whether the
        // database applies the assignments in order (MariaDB) or all from the old row (H2).
        db.update("""
                INSERT INTO mobile_client
                    (client_id, issuer, redirect_uri, audience, scopes, enabled, epoch, lifecycle_state, config_sha256, lastUpdateUser)
                VALUES (?, ?, ?, ?, ?, 1, 1, 'ACTIVE', ?, ?)
                ON DUPLICATE KEY UPDATE
                    epoch = CASE WHEN enabled = 1 AND lifecycle_state = 'ACTIVE' THEN epoch ELSE epoch + 1 END,
                    issuer = VALUES(issuer),
                    redirect_uri = VALUES(redirect_uri),
                    audience = VALUES(audience),
                    scopes = VALUES(scopes),
                    enabled = 1,
                    lifecycle_state = 'ACTIVE',
                    config_sha256 = VALUES(config_sha256),
                    lastUpdateUser = VALUES(lastUpdateUser),
                    lastUpdateDate = CURRENT_TIMESTAMP
                """, config.clientId(), config.issuer(), config.redirect(), config.audience(),
                scopes, config.configDigest(), actor);
        // The statement above holds the row lock, so this is the generation it wrote.
        return Objects.requireNonNull(db.queryForObject(
                "SELECT epoch FROM mobile_client WHERE client_id=?", Long.class, config.clientId()));
    }

    /** Returns the active client epoch if enabled and matching config, or {@code null} otherwise. */
    Long activeEpoch(String clientId) {
        return one("SELECT epoch FROM mobile_client WHERE client_id=? AND enabled=1 AND lifecycle_state='ACTIVE'",
                (r, i) -> r.getLong(1), clientId);
    }

    /**
     * Holds the provider and login rows of an assignment for the rest of the enrolment.
     * An account change that withdraws mobile access takes the same row lock before it deletes
     * ({@link #withdrawLogin}, {@link #withdrawProvider}), so the two never interleave: either the
     * enrolment commits first and the withdrawal removes it, or the account change commits first
     * and the enrolment's identity check reads the account as it now is.
     */
    void lockAccount(int login, String provider) {
        // Provider before login, the order a provider-wide withdrawal reaches its logins in.
        db.queryForList("SELECT provider_no FROM provider WHERE provider_no=? FOR UPDATE", String.class, provider);
        db.queryForList("SELECT security_no FROM security WHERE security_no=? FOR UPDATE", Integer.class, login);
    }

    String enrol(Device d, int admin, long now) {
        String assignment = MobileProof.random();
        db.update("""
                INSERT INTO mobile_device
                    (jkt, assignment_id, client_id, client_epoch, security_no, provider_no, facility_id,
                     approved_by, approved_at, expires_at, lastUpdateUser)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, d.key(), assignment, d.clientId(), d.clientEpoch(), d.login(), d.provider(), d.facility(),
                admin, now, d.expiry(), Integer.toString(admin));
        return assignment;
    }

    /**
     * Acquires a per-device row lock only when the owning client is active at the device's epoch.
     * Never takes a write lock on {@code mobile_client}, avoiding cross-clinician serialization.
     */
    Device lockDevice(String clientId, String key) {
        Long epoch = activeEpoch(clientId);
        if (epoch == null) return null;
        return one("""
                SELECT d.*, d.expires_at device_expiry
                FROM mobile_device d
                WHERE d.jkt = ? AND d.client_id = ? AND d.client_epoch = ?
                FOR UPDATE
                """, (r, i) -> device(r), key, clientId, epoch);
    }

    Device lockDevice(String key) {
        return lockDevice(MobileSettings.DEFAULT_CLIENT, key);
    }

    /** Reserve one slot for a new attempt and return the still-live handles evicted from this device. */
    Set<String> trimPending(String key, long now, int maxPending) {
        db.update("""
                DELETE FROM mobile_authorization
                WHERE jkt = ? AND consent_at IS NULL AND code_hash IS NULL AND token_hash IS NULL AND expires_at <= ?
                """, key, now);
        List<String> open = db.queryForList("""
                SELECT flow_id FROM mobile_authorization
                WHERE jkt = ? AND consent_at IS NULL AND code_hash IS NULL AND token_hash IS NULL
                ORDER BY issued_at ASC, flow_id ASC
                """, String.class, key);
        var evicted = open.subList(0, Math.max(0, open.size() - (maxPending - 1)));
        for (String id : evicted) {
            db.update("DELETE FROM mobile_authorization WHERE flow_id = ?", id);
        }
        return Set.copyOf(evicted);
    }

    long begin(String id, String key, String state, String challenge, String scopes, long now) {
        long expiresAt = now + MobileGrantsService.PENDING_TTL_SECONDS;
        db.update("""
                INSERT INTO mobile_authorization
                    (flow_id, jkt, state_value, challenge, scopes, issued_at, expires_at, lastUpdateUser)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, id, key, state, challenge, scopes, now, expiresAt, MobileSettings.DEFAULT_CLIENT);
        return expiresAt;
    }

    /** Locks parent device then authorization row (parent-to-child order prevents cascade deadlocks). */
    Flow flow(String clientId, String id) {
        String key = one("SELECT jkt FROM mobile_authorization WHERE flow_id=?", (r, i) -> r.getString(1), id);
        if (key == null || lockDevice(clientId, key) == null) return null;
        // A locking join would also lock mobile_client, reversing the order used by disable().
        // Lock only the child, then recheck the active client and epoch in the ordinary read.
        String locked = one("SELECT flow_id FROM mobile_authorization WHERE flow_id=? AND jkt=? FOR UPDATE",
                (r, i) -> r.getString(1), id, key);
        return locked == null ? null : one(JOIN + " a.flow_id=? AND a.jkt=?", FLOW, id, key);
    }

    Flow flow(String id) {
        return flow(MobileSettings.DEFAULT_CLIENT, id);
    }

    Flow code(String clientId, String hash, String key) {
        // Locate via secondary index scoped to the caller's device key, then lock parent device -> primary authorization row.
        String id = one("SELECT flow_id FROM mobile_authorization WHERE code_hash=? AND jkt=?",
                (r, i) -> r.getString(1), hash, key);
        Flow current = id == null ? null : flow(clientId, id);
        return current != null && MobileProof.matches(hash, current.codeHash()) ? current : null;
    }

    Flow token(String hash) {
        return one(JOIN + " a.token_hash=?", FLOW, hash);
    }

    /**
     * Locates and locks the grant that holds this live refresh token and is bound to {@code key}
     * (returns {@code null} if there is none). The lookup itself names the key, so a token that
     * belongs to another device's grant is not found at all: that grant is neither read nor locked
     * on behalf of a key it is not bound to.
     */
    Flow lockRefresh(String clientId, String refreshHash, String key) {
        String id = one("SELECT flow_id FROM mobile_authorization WHERE refresh_token_hash=? AND jkt=?",
                (r, i) -> r.getString(1), refreshHash, key);
        Flow current = id == null ? null : flow(clientId, id);
        return current != null && MobileProof.matches(refreshHash, current.refreshHash()) ? current : null;
    }

    /** Checks whether a presented refresh token matches an already-rotated prior refresh token bound to {@code key} without locking. */
    Flow peekReplayedRefresh(String clientId, String refreshHash, String key) {
        return one(JOIN + " d.client_id=? AND a.prior_refresh_hash=? AND a.jkt=?", FLOW, clientId, refreshHash, key);
    }

    /** Checks whether a presented refresh token matches an already-rotated prior refresh token bound to {@code key} (replay). */
    Flow findReplayedRefresh(String clientId, String refreshHash, String key) {
        String id = one("SELECT flow_id FROM mobile_authorization WHERE prior_refresh_hash=? AND jkt=?",
                (r, i) -> r.getString(1), refreshHash, key);
        return id == null ? null : flow(clientId, id);
    }

    void approve(String id, String scopes, String codeHash, long now, int login) {
        changed(db.update("""
                UPDATE mobile_authorization
                SET scopes = ?, consent_at = ?, code_hash = ?, state_value = NULL,
                    issued_at = ?, expires_at = ?, lastUpdateUser = ?, lastUpdateDate = CURRENT_TIMESTAMP
                WHERE flow_id = ? AND consent_at IS NULL AND code_hash IS NULL AND token_hash IS NULL AND expires_at > ?
                """, scopes, now, codeHash, now, now + 60, Integer.toString(login), id, now));
    }

    void exchange(String id, String familyId, String tokenHash, String refreshHash,
                  long now, long accessExpiry, long refreshExpiry, long sessionExpiry, int login) {
        changed(db.update("""
                UPDATE mobile_authorization
                SET family_id = ?, code_hash = NULL, challenge = NULL,
                    token_hash = ?, refresh_token_hash = ?, prior_refresh_hash = NULL,
                    issued_at = ?, expires_at = ?, refresh_expires_at = ?, session_expires_at = ?,
                    lastUpdateUser = ?, lastUpdateDate = CURRENT_TIMESTAMP
                WHERE flow_id = ? AND code_hash IS NOT NULL AND expires_at > ?
                """, familyId, tokenHash, refreshHash, now, accessExpiry, refreshExpiry, sessionExpiry,
                Integer.toString(login), id, now));
        db.update("""
                UPDATE mobile_device
                SET activated_at = ?, lastUpdateUser = ?, lastUpdateDate = CURRENT_TIMESTAMP
                WHERE jkt = (SELECT jkt FROM mobile_authorization WHERE flow_id = ?) AND activated_at IS NULL
                """, now, Integer.toString(login), id);
    }

    /** Rotates the grant's access + refresh tokens in place and saves the prior refresh hash for replay detection. */
    void rotateRefresh(String id, String scopes, String newTokenHash, String newRefreshHash, String priorRefreshHash,
                       long now, long accessExpiry, long refreshExpiry, int login) {
        changed(db.update("""
                UPDATE mobile_authorization
                SET scopes = ?, token_hash = ?, refresh_token_hash = ?, prior_refresh_hash = ?,
                    expires_at = ?, refresh_expires_at = ?,
                    lastUpdateUser = ?, lastUpdateDate = CURRENT_TIMESTAMP
                WHERE flow_id = ? AND refresh_token_hash = ? AND refresh_expires_at > ? AND session_expires_at > ?
                """, scopes, newTokenHash, newRefreshHash, priorRefreshHash, accessExpiry, refreshExpiry,
                Integer.toString(login), id, priorRefreshHash, now, now));
    }

    /** Revokes every grant in the compromised refresh-token family. */
    int revokeFamily(String familyId) {
        if (familyId == null || familyId.isBlank()) return 0;
        return db.update("DELETE FROM mobile_authorization WHERE family_id=?", familyId);
    }

    void reserve(MobileProof proof, long now, int failure, int login) {
        try {
            db.update("INSERT INTO mobile_proof (proof_hash, expires_at, lastUpdateUser) VALUES (?, ?, ?)",
                    proof.replayKey(), now + 90, Integer.toString(login));
        } catch (DuplicateKeyException duplicate) {
            throw new MobileError(failure, "invalid_dpop_proof");
        }
    }

    private static void changed(int count) {
        if (count != 1) throw new MobileError(400, "invalid_grant");
    }

    List<Listing> list(String clientId, long now) {
        return db.query("""
                SELECT d.jkt, d.security_no, d.provider_no, d.facility_id, d.expires_at, d.activated_at,
                       a.flow_id, COALESCE(a.refresh_expires_at, a.expires_at) grant_expiry,
                       d.assignment_id, a.issued_at, a.scopes
                FROM mobile_device d
                JOIN mobile_client c ON c.client_id = d.client_id
                LEFT JOIN mobile_authorization a
                  ON d.jkt = a.jkt AND a.token_hash IS NOT NULL
                 AND COALESCE(a.refresh_expires_at, a.expires_at) > ?
                WHERE d.client_id = ? AND d.client_epoch = c.epoch
                ORDER BY d.approved_at DESC, d.jkt, a.flow_id
                """, (r, i) -> new Listing(r.getString(1), r.getString(9), r.getInt(2), r.getString(3), r.getInt(4),
                r.getLong(5), r.getObject(6) != null, r.getLong(5) <= now, r.getString(7),
                r.getObject(8, Long.class), r.getObject(10, Long.class), r.getString(11)), now, clientId);
    }

    List<Listing> list(long now) {
        return list(MobileSettings.DEFAULT_CLIENT, now);
    }

    boolean remove(String id) {
        return db.update("DELETE FROM mobile_authorization WHERE flow_id=?", id) == 1;
    }

    Device assignment(String id) {
        return one("SELECT d.*, d.expires_at device_expiry FROM mobile_device d WHERE assignment_id=? FOR UPDATE",
                (r, i) -> device(r), id);
    }

    boolean withdraw(String id) {
        return db.update("DELETE FROM mobile_device WHERE assignment_id=?", id) == 1;
    }

    /**
     * Deletes assignments for one login inside the account transaction without locking
     * {@code mobile_client}. The login row is locked first, so an enrolment for this login that is
     * still in flight finishes before the delete and is removed by it; see {@link #lockAccount}.
     *
     * @param login int the {@code security.security_no} whose mobile access ends
     * @return int the number of device assignments removed; their grants go with them
     */
    public int withdrawLogin(int login) {
        db.queryForList("SELECT security_no FROM security WHERE security_no=? FOR UPDATE", Integer.class, login);
        return db.update("DELETE FROM mobile_device WHERE security_no=?", login);
    }

    /**
     * Deletes assignments across all logins of the provider inside the account transaction.
     * The provider row is locked first for the same reason as in {@link #withdrawLogin}.
     *
     * @param provider String the {@code provider.provider_no} whose mobile access ends
     * @return int the number of device assignments removed; their grants go with them
     */
    public int withdrawProvider(String provider) {
        db.queryForList("SELECT provider_no FROM provider WHERE provider_no=? FOR UPDATE", String.class, provider);
        return db.update("DELETE FROM mobile_device WHERE provider_no=?", provider);
    }

    /**
     * Atomically bumps {@code epoch} and marks the client {@code INVALIDATING} (so every prior token
     * is immediately invalid), then deletes devices in bounded {@code SKIP LOCKED} batches and marks
     * the client {@code DISABLED} once all stale devices are drained.
     */
    int disable(String clientId, String actor) {
        return disable(clientId, actor, false);
    }

    int invalidateRegistration(String clientId) {
        return disable(clientId, "system", true);
    }

    int invalidateRegistration() {
        return invalidateRegistration(MobileSettings.DEFAULT_CLIENT);
    }

    private int disable(String clientId, String actor, boolean reconcile) {
        int toggled = db.update("""
                UPDATE mobile_client
                SET enabled = 0,
                    epoch = epoch + 1,
                    lifecycle_state = 'INVALIDATING',
                    lastUpdateUser = ?,
                    lastUpdateDate = CURRENT_TIMESTAMP
                WHERE client_id = ? AND enabled = 1
                """, actor, clientId);
        if (toggled == 0 && !reconcile) return 0;
        int removed = drainClientDevices(clientId, false);
        finishInvalidation(clientId, actor);
        return toggled + removed;
    }

    /** Finish an interrupted disable without invalidating a client reactivated by another node. */
    void resumeInvalidation(String clientId) {
        var client = client(clientId);
        if (client == null || !STATE_INVALIDATING.equals(client.lifecycleState())) return;
        drainClientDevices(clientId, true);
        finishInvalidation(clientId, "system");
    }

    private void finishInvalidation(String clientId, String actor) {
        db.update("""
                UPDATE mobile_client
                SET lifecycle_state = 'DISABLED', lastUpdateUser = ?, lastUpdateDate = CURRENT_TIMESTAMP
                WHERE client_id = ? AND enabled = 0 AND lifecycle_state = 'INVALIDATING'
                  AND NOT EXISTS (SELECT 1 FROM mobile_device WHERE client_id = ?)
                """, actor, clientId, clientId);
    }

    /** Drains devices belonging to a disabled/stale client epoch in bounded batches. */
    int drainClientDevices(String clientId, boolean skipLocked) {
        int total = 0;
        String lockSql = skipLocked
                ? "SELECT assignment_id FROM mobile_device WHERE assignment_id IN (:ids) FOR UPDATE SKIP LOCKED"
                : "SELECT assignment_id FROM mobile_device WHERE assignment_id IN (:ids) FOR UPDATE";
        for (int pass = 0; pass < 20; pass++) {
            var assignments = db.queryForList("""
                    SELECT d.assignment_id
                    FROM mobile_device d
                    JOIN mobile_client c ON c.client_id = d.client_id
                    WHERE d.client_id = ? AND (c.enabled = 0 OR d.client_epoch <> c.epoch)
                    ORDER BY d.jkt
                    LIMIT 250
                    """, String.class, clientId);
            if (assignments.isEmpty()) break;
            var locked = namedDb.queryForList(lockSql, Map.of("ids", assignments), String.class);
            if (locked.isEmpty()) break;
            // A key can be re-enrolled between selection and locking. Recheck ownership
            // and epoch under the device locks before removing any assignments.
            total += namedDb.update("""
                    DELETE FROM mobile_device WHERE assignment_id IN (:ids) AND client_id = :client
                      AND EXISTS (SELECT 1 FROM mobile_client c WHERE c.client_id = :client
                                  AND (c.enabled = 0 OR c.epoch <> mobile_device.client_epoch))
                    """, Map.of("ids", locked, "client", clientId));
        }
        return total;
    }

    void enqueue(Event event) {
        db.update("""
                INSERT INTO mobile_revocation
                    (event_id, actor, operation, subject_ref, facility_id, occurred_at, attempt_count, quarantined, lastUpdateUser)
                VALUES (?, ?, ?, ?, ?, ?, 0, 0, ?)
                """, event.id(), event.actor(), event.operation(), event.subject(),
                event.facility(), event.time(), event.updatedBy());
    }

    /** Claims up to 50 non-quarantined outbox events without blocking concurrent maintenance nodes. */
    List<Event> deliveries() {
        return deliveriesAfter(null);
    }

    /** Continue in mobile_delivery index order, independent of whether preceding rows were deleted. */
    List<Event> deliveriesAfter(Event after) {
        Long time = after == null ? null : after.time();
        String id = after == null ? null : after.id();
        return db.query("""
                SELECT event_id, actor, operation, subject_ref, facility_id, occurred_at, lastUpdateUser, attempt_count
                FROM mobile_revocation
                WHERE quarantined = 0
                  AND (? IS NULL OR occurred_at > ? OR (occurred_at = ? AND event_id > ?))
                ORDER BY occurred_at, event_id
                LIMIT ? FOR UPDATE SKIP LOCKED
                """, (r, i) -> new Event(
                r.getString(1), r.getString(2), r.getString(3), r.getString(4),
                r.getObject(5, Integer.class), r.getLong(6),
                Event.initiatingLogin(r.getString(7)), r.getInt(8)), time, time, time, id, DELIVERY_BATCH_SIZE);
    }

    /** Re-acquires an exclusive non-blocking lock on one event inside its atomic delivery transaction. */
    Event lockEvent(String id) {
        return one("""
                SELECT event_id, actor, operation, subject_ref, facility_id, occurred_at, lastUpdateUser, attempt_count
                FROM mobile_revocation
                WHERE event_id = ? AND quarantined = 0
                FOR UPDATE SKIP LOCKED
                """, (r, i) -> new Event(
                r.getString(1), r.getString(2), r.getString(3), r.getString(4),
                r.getObject(5, Integer.class), r.getLong(6),
                Event.initiatingLogin(r.getString(7)), r.getInt(8)), id);
    }

    void delivered(String id) {
        changed(db.update("DELETE FROM mobile_revocation WHERE event_id=?", id));
    }

    /** Increments retry count and quarantines a poison event after reaching {@code maxAttempts}. */
    boolean recordDeliveryFailure(String id, long now, int maxAttempts) {
        db.update("""
                UPDATE mobile_revocation
                SET quarantined = CASE WHEN attempt_count + 1 >= ? THEN 1 ELSE 0 END,
                    attempt_count = attempt_count + 1,
                    last_error_at = ?,
                    lastUpdateDate = CURRENT_TIMESTAMP
                WHERE event_id = ?
                """, maxAttempts, now, id);
        Boolean quarantined = one("SELECT quarantined FROM mobile_revocation WHERE event_id=?",
                (r, i) -> r.getBoolean(1), id);
        return Boolean.TRUE.equals(quarantined);
    }

    long pendingRevocationCount() {
        Long count = one("SELECT COUNT(*) FROM mobile_revocation WHERE quarantined = 0", (r, i) -> r.getLong(1));
        return count == null ? 0L : count;
    }

    long quarantinedRevocationCount() {
        Long count = one("SELECT COUNT(*) FROM mobile_revocation WHERE quarantined = 1", (r, i) -> r.getLong(1));
        return count == null ? 0L : count;
    }

    void clean(long now) {
        clean(MobileSettings.DEFAULT_CLIENT, now);
    }

    void clean(String clientId, long now) {
        ParameterizedPreparedStatementSetter<String> expiryKey = (statement, key) -> {
            statement.setString(1, key);
            statement.setLong(2, now);
        };
        // Sweep any stale-epoch devices left behind by an interrupted disable first.
        drainClientDevices(clientId, true);
        finishInvalidation(clientId, "system");

        // Expire pending/code/access/refresh rows only once their full grant window has elapsed.
        // Together the two selects find the rows COALESCE(refresh_expires_at, expires_at) <= now
        // does, but each compares one indexed column directly and reads that expiry index in
        // order, so a sweep costs what has expired rather than a scan of every live grant.
        UnaryOperator<List<String>> lockFlows = ids -> namedDb.queryForList(
                "SELECT flow_id FROM mobile_authorization WHERE flow_id IN (:ids) FOR UPDATE SKIP LOCKED",
                Map.of("ids", ids), String.class);
        Consumer<List<String>> deleteFlows = locked -> db.batchUpdate(
                "DELETE FROM mobile_authorization WHERE flow_id=? AND COALESCE(refresh_expires_at, expires_at)<=?",
                locked, 250, expiryKey);
        deleteExpired(
                db.queryForList("""
                        SELECT flow_id FROM mobile_authorization
                        WHERE refresh_expires_at <= ?
                        ORDER BY refresh_expires_at, flow_id
                        LIMIT 5000
                        """, String.class, now),
                lockFlows, deleteFlows);
        deleteExpired(
                db.queryForList("""
                        SELECT flow_id FROM mobile_authorization
                        WHERE refresh_expires_at IS NULL AND expires_at <= ?
                        ORDER BY expires_at, flow_id
                        LIMIT 5000
                        """, String.class, now),
                lockFlows, deleteFlows);

        deleteExpired(
                db.queryForList("""
                        SELECT jkt FROM mobile_device
                        WHERE expires_at <= ?
                          AND NOT EXISTS (SELECT 1 FROM mobile_authorization a WHERE a.jkt = mobile_device.jkt)
                        ORDER BY expires_at, jkt
                        LIMIT 500
                        """, String.class, now),
                ids -> namedDb.queryForList(
                        "SELECT jkt FROM mobile_device WHERE jkt IN (:ids) FOR UPDATE SKIP LOCKED",
                        Map.of("ids", ids), String.class),
                locked -> db.batchUpdate("""
                        DELETE FROM mobile_device
                        WHERE jkt = ? AND expires_at <= ?
                          AND NOT EXISTS (SELECT 1 FROM mobile_authorization a WHERE a.jkt = mobile_device.jkt)
                        """, locked, 250, expiryKey));

        deleteExpired(
                db.queryForList("SELECT proof_hash FROM mobile_proof WHERE expires_at<=? ORDER BY expires_at, proof_hash LIMIT 5000",
                        String.class, now),
                ids -> namedDb.queryForList(
                        "SELECT proof_hash FROM mobile_proof WHERE proof_hash IN (:ids) FOR UPDATE SKIP LOCKED",
                        Map.of("ids", ids), String.class),
                locked -> db.batchUpdate("DELETE FROM mobile_proof WHERE proof_hash=? AND expires_at<=?",
                        locked, 250, expiryKey));
    }

    static void deleteExpired(List<String> keys, UnaryOperator<List<String>> lockBatch,
                              Consumer<List<String>> deleteBatch) {
        for (int start = 0; start < keys.size(); start += 250) {
            var candidates = keys.subList(start, Math.min(start + 250, keys.size()));
            var locked = lockBatch.apply(candidates);
            if (!locked.isEmpty()) deleteBatch.accept(locked);
        }
    }
}

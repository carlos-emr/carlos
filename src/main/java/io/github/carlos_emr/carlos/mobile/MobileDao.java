/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import org.springframework.beans.factory.annotation.Qualifier;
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
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/** JdbcTemplate participates in the existing JpaTransactionManager via the same dataSource. */
@Repository
public class MobileDao {
    private final JdbcTemplate db;
    private final NamedParameterJdbcTemplate namedDb;

    /** Uses the same clinic data source as the application transaction manager. */
    public MobileDao(@Qualifier("dataSource") DataSource source) {
        db = new JdbcTemplate(source);
        namedDb = new NamedParameterJdbcTemplate(db);
    }

    record Client(String issuer, String redirect, String audience, String scopes, boolean enabled) {}
    record Device(String key, int login, String provider, int facility, long expiry, boolean active) {}
    record Flow(String id, Device device, String state, String challenge, Set<String> scopes, long issued,
                long expiry, boolean approved, boolean exchanged, String codeHash) {}
    record Event(String id, String actor, String operation, String subject, Integer facility, long time, Integer login) {
        // lastUpdateUser previously held an untagged provider number. Never attribute an old
        // or automatic event to a security account solely because its provider was numeric.
        String updatedBy() {
            return login == null ? actor : "security:" + login;
        }

        static Integer initiatingLogin(String value) {
            return value.startsWith("security:") ? Integer.valueOf(value.substring("security:".length())) : null;
        }
    }
    record Listing(String key, String assignment, int login, String provider, int facility, long expires, boolean active,
                   boolean expired, String grant, Long grantExpiry, Long issued, String scopes) {
        String status() {
            if (expired) return "Expired";
            return active ? "Active" : "Pending";
        }
    }

    private static final String JOIN = """
            SELECT a.*, d.security_no, d.provider_no, d.facility_id, d.expires_at device_expiry, d.activated_at
            FROM mobile_authorization a JOIN mobile_device d ON a.jkt=d.jkt
            JOIN mobile_client c ON c.client_id=d.client_id
            WHERE c.enabled=1 AND c.client_id='carlos-mobileapp' AND """;
    private static final RowMapper<Flow> FLOW = (r, i) -> new Flow(r.getString("flow_id"), device(r),
            r.getString("state_value"), r.getString("challenge"), Set.of(r.getString("scopes").split(" ")),
            r.getLong("issued_at"), r.getLong("expires_at"), r.getObject("consent_at") != null,
            r.getString("token_hash") != null, r.getString("code_hash"));

    private static Device device(ResultSet row) throws SQLException {
        return new Device(row.getString("jkt"), row.getInt("security_no"), row.getString("provider_no"),
                row.getInt("facility_id"), row.getLong("device_expiry"), row.getObject("activated_at") != null);
    }

    private <T> T one(String sql, RowMapper<T> mapper, Object... args) {
        var rows = db.query(sql, mapper, args);
        if (rows.size() > 1) throw new IllegalStateException("Ambiguous mobile assignment");
        return rows.isEmpty() ? null : rows.getFirst();
    }

    Client client() {
        return one("SELECT * FROM mobile_client WHERE client_id=?", (r, i) ->
                new Client(r.getString("issuer"), r.getString("redirect_uri"), r.getString("audience"),
                        r.getString("scopes"), r.getBoolean("enabled")), MobileSettings.CLIENT);
    }

    void register(MobileSettings.Config config, String scopes, String actor) {
        db.update("""
                INSERT INTO mobile_client (client_id,issuer,redirect_uri,audience,scopes,enabled,lastUpdateUser)
                VALUES (?,?,?,?,?,1,?)
                ON DUPLICATE KEY UPDATE issuer=VALUES(issuer), redirect_uri=VALUES(redirect_uri),
                  audience=VALUES(audience), scopes=VALUES(scopes), enabled=1,
                  lastUpdateUser=VALUES(lastUpdateUser), lastUpdateDate=CURRENT_TIMESTAMP
                """, MobileSettings.CLIENT, config.issuer(), config.redirect(), config.audience(), scopes, actor);
    }

    String enrol(Device d, int admin, long now) {
        String assignment = MobileProof.random();
        db.update("""
                INSERT INTO mobile_device (jkt,assignment_id,client_id,security_no,provider_no,facility_id,approved_by,
                    approved_at,expires_at,lastUpdateUser)
                VALUES (?,?,?,?,?,?,?,?,?,?)
                """, d.key(), assignment, MobileSettings.CLIENT, d.login(), d.provider(), d.facility(), admin, now,
                d.expiry(), Integer.toString(admin));
        return assignment;
    }

    // Issuance and withdrawal follow the foreign keys from parent to child. The optimizer
    // may start a locking join at the authorization, inverting a cascading device delete.
    // Ordinary token reads never acquire this lock.
    boolean lockClient() {
        return Boolean.TRUE.equals(one("SELECT enabled FROM mobile_client WHERE client_id=? FOR UPDATE",
                (r, i) -> r.getBoolean(1), MobileSettings.CLIENT));
    }

    Device lockDevice(String key) {
        return lockClient() ? lockAssignment(key) : null;
    }

    private Device lockAssignment(String key) {
        return one("SELECT d.*, expires_at device_expiry FROM mobile_device d WHERE jkt=? AND client_id=? FOR UPDATE",
                (r, i) -> device(r), key, MobileSettings.CLIENT);
    }

    void begin(String id, String key, String state, String challenge, String scopes, long now) {
        db.update("""
                INSERT INTO mobile_authorization (flow_id,jkt,state_value,challenge,scopes,issued_at,expires_at,lastUpdateUser)
                VALUES (?,?,?,?,?,?,?,'carlos-mobileapp')
                """, id, key, state, challenge, scopes, now, now + 300);
    }

    Flow flow(String id) {
        if (!lockClient()) return null;
        String key = one("SELECT jkt FROM mobile_authorization WHERE flow_id=?", (r, i) -> r.getString(1), id);
        if (key == null || lockAssignment(key) == null) return null;
        return one(JOIN + " a.flow_id=? AND a.jkt=? FOR UPDATE", FLOW, id, key);
    }

    Flow code(String hash) {
        // A locking read of the nullable unique index can deadlock with the winner
        // clearing that same value. Locate without locking, then lock the primary row
        // and recheck the hash using InnoDB's current read, even at REPEATABLE READ.
        String id = one("SELECT flow_id FROM mobile_authorization WHERE code_hash=?",
                (r, i) -> r.getString(1), hash);
        Flow current = id == null ? null : flow(id);
        return current != null && MobileProof.matches(hash, current.codeHash()) ? current : null;
    }

    Flow token(String hash) {
        return one(JOIN + " a.token_hash=?", FLOW, hash);
    }

    void consent(String id, String scopes, long now, int login) {
        changed(db.update("""
                UPDATE mobile_authorization SET scopes=?,consent_at=?,lastUpdateUser=?,lastUpdateDate=CURRENT_TIMESTAMP
                WHERE flow_id=? AND consent_at IS NULL AND expires_at>?
                """, scopes, now, Integer.toString(login), id, now));
    }

    void approve(String id, String hash, long now, int login) {
        changed(db.update("""
                UPDATE mobile_authorization SET code_hash=?,state_value=NULL,issued_at=?,expires_at=?,
                    lastUpdateUser=?,lastUpdateDate=CURRENT_TIMESTAMP
                WHERE flow_id=? AND consent_at IS NOT NULL AND code_hash IS NULL AND token_hash IS NULL AND expires_at>?
                """, hash, now, now + 60, Integer.toString(login), id, now));
    }

    void exchange(String id, String hash, long now, long expiry, int login) {
        changed(db.update("""
                UPDATE mobile_authorization SET code_hash=NULL,challenge=NULL,token_hash=?,issued_at=?,expires_at=?,
                    lastUpdateUser=?,lastUpdateDate=CURRENT_TIMESTAMP
                WHERE flow_id=? AND code_hash IS NOT NULL AND expires_at>?
                """, hash, now, expiry, Integer.toString(login), id, now));
        db.update("""
                UPDATE mobile_device SET activated_at=?,lastUpdateUser=?,lastUpdateDate=CURRENT_TIMESTAMP
                WHERE jkt=(SELECT jkt FROM mobile_authorization WHERE flow_id=?) AND activated_at IS NULL
                """, now, Integer.toString(login), id);
    }

    void reserve(MobileProof proof, long now, int failure, int login) {
        try {
            db.update("INSERT INTO mobile_proof (proof_hash,expires_at,lastUpdateUser) VALUES (?,?,?)",
                    proof.replayKey(), now + 90, Integer.toString(login));
        } catch (DuplicateKeyException duplicate) {
            throw new MobileError(failure, "invalid_dpop_proof");
        }
    }

    private static void changed(int count) {
        if (count != 1) throw new MobileError(400, "invalid_grant");
    }

    List<Listing> list(long now) {
        return db.query("""
                SELECT d.jkt,d.security_no,d.provider_no,d.facility_id,d.expires_at,d.activated_at,
                       a.flow_id,a.expires_at grant_expiry,d.assignment_id,a.issued_at,a.scopes
                FROM mobile_device d LEFT JOIN mobile_authorization a
                  ON d.jkt=a.jkt AND a.token_hash IS NOT NULL AND a.expires_at>?
                ORDER BY d.approved_at DESC,d.jkt,a.flow_id
                """, (r, i) -> new Listing(r.getString(1), r.getString(9), r.getInt(2), r.getString(3), r.getInt(4),
                r.getLong(5), r.getObject(6) != null, r.getLong(5) <= now, r.getString(7), r.getObject(8, Long.class),
                r.getObject(10, Long.class), r.getString(11)), now);
    }

    boolean remove(String id) {
        return db.update("DELETE FROM mobile_authorization WHERE flow_id=?", id) == 1;
    }

    Device assignment(String id) {
        // Serializes secondary-index withdrawal with a consent lookup before it opens
        // a snapshot to locate the device. This also works inside an inherited repeatable read.
        lockClient();
        return one("SELECT d.*, expires_at device_expiry FROM mobile_device d WHERE assignment_id=? FOR UPDATE",
                (r, i) -> device(r), id);
    }

    boolean withdraw(String id) {
        lockClient();
        return db.update("DELETE FROM mobile_device WHERE assignment_id=?", id) == 1;
    }

    /** Deletes assignments for one login inside the account transaction and returns the number withdrawn. */
    public int withdrawLogin(int login) {
        lockClient();
        return db.update("DELETE FROM mobile_device WHERE security_no=?", login);
    }

    /** Deletes assignments across all logins of the provider and returns the number withdrawn. */
    public int withdrawProvider(String provider) {
        lockClient();
        return db.update("DELETE FROM mobile_device WHERE provider_no=?", provider);
    }

    int disable(String actor) {
        return disable(actor, false);
    }

    // Only startup reconciliation may purge stale assignments on an already inactive client.
    int invalidateRegistration() {
        // A busy client at startup must leave mobile suspended without holding
        // the rest of the root context open for the database lock timeout.
        one("SELECT client_id FROM mobile_client WHERE client_id=? FOR UPDATE NOWAIT",
                (row, index) -> row.getString(1), MobileSettings.CLIENT);
        return disable("system", true);
    }

    private int disable(String actor, boolean reconcile) {
        int count = db.update("UPDATE mobile_client SET enabled=0,lastUpdateUser=?,lastUpdateDate=CURRENT_TIMESTAMP"
                + " WHERE client_id=? AND enabled=1", actor, MobileSettings.CLIENT);
        if (count == 0 && !reconcile) return 0;
        return count + db.update("DELETE FROM mobile_device WHERE client_id=?", MobileSettings.CLIENT);
    }

    void enqueue(Event event) {
        db.update("""
                INSERT INTO mobile_revocation (event_id,actor,operation,subject_ref,facility_id,occurred_at,lastUpdateUser)
                VALUES (?,?,?,?,?,?,?)
                """, event.id(), event.actor(), event.operation(), event.subject(), event.facility(), event.time(), event.updatedBy());
    }

    List<Event> deliveries() {
        return db.query("SELECT * FROM mobile_revocation ORDER BY occurred_at,event_id LIMIT 50 FOR UPDATE",
                (r, i) -> new Event(r.getString(1), r.getString(2), r.getString(3), r.getString(4),
                        r.getObject(5, Integer.class), r.getLong(6), Event.initiatingLogin(r.getString("lastUpdateUser"))));
    }

    void delivered(String id) {
        changed(db.update("DELETE FROM mobile_revocation WHERE event_id=?", id));
    }

    void clean(long now) {
        ParameterizedPreparedStatementSetter<String> expiryKey = (statement, key) -> {
            statement.setString(1, key);
            statement.setLong(2, now);
        };
        // Serialize both cascades with account withdrawal. Defer a busy registration
        // until the next tick without delaying consent or the independent proof sweep.
        if (one("SELECT client_id FROM mobile_client WHERE client_id=? FOR UPDATE SKIP LOCKED",
                (row, index) -> row.getString(1), MobileSettings.CLIENT) != null) {
            // InnoDB range deletes lock the expiry index before the primary row, including
            // the next live grant. Consent updates take those locks in the opposite order.
            // Discover candidates without locks and follow issuance order for the deletes.
            deleteExpired(
                    db.queryForList("SELECT flow_id FROM mobile_authorization WHERE expires_at<=? ORDER BY expires_at,flow_id LIMIT 5000",
                            String.class, now),
                    ids -> namedDb.queryForList("SELECT flow_id FROM mobile_authorization WHERE flow_id IN (:ids) FOR UPDATE SKIP LOCKED",
                            Map.of("ids", ids), String.class),
                    locked -> db.batchUpdate("DELETE FROM mobile_authorization WHERE flow_id=? AND expires_at<=?",
                            locked, 250, expiryKey));
            // Drain children first. A cascading device delete must never bypass the
            // per-tick authorization budget. Recheck both predicates on deletion.
            deleteExpired(
                    db.queryForList("SELECT jkt FROM mobile_device WHERE expires_at<=?"
                            + " AND NOT EXISTS (SELECT 1 FROM mobile_authorization a WHERE a.jkt=mobile_device.jkt)"
                            + " ORDER BY expires_at,jkt LIMIT 500", String.class, now),
                    ids -> namedDb.queryForList("SELECT jkt FROM mobile_device WHERE jkt IN (:ids) FOR UPDATE SKIP LOCKED",
                            Map.of("ids", ids), String.class),
                    locked -> db.batchUpdate("DELETE FROM mobile_device WHERE jkt=? AND expires_at<=?"
                            + " AND NOT EXISTS (SELECT 1 FROM mobile_authorization a WHERE a.jkt=mobile_device.jkt)",
                            locked, 250, expiryKey));
        }
        deleteExpired(
                db.queryForList("SELECT proof_hash FROM mobile_proof WHERE expires_at<=? ORDER BY expires_at,proof_hash LIMIT 5000",
                        String.class, now),
                ids -> namedDb.queryForList("SELECT proof_hash FROM mobile_proof WHERE proof_hash IN (:ids) FOR UPDATE SKIP LOCKED",
                        Map.of("ids", ids), String.class),
                locked -> db.batchUpdate("DELETE FROM mobile_proof WHERE proof_hash=? AND expires_at<=?",
                        locked, 250, expiryKey));
    }

    static void deleteExpired(List<String> keys, UnaryOperator<List<String>> lockBatch,
                              Consumer<List<String>> deleteBatch) {
        // Lock only the primary keys in this batch. Keep a busy item for the next
        // sweep without waiting for its transaction or rolling back other expiries.
        for (int start = 0; start < keys.size(); start += 250) {
            var candidates = keys.subList(start, Math.min(start + 250, keys.size()));
            var locked = lockBatch.apply(candidates);
            if (!locked.isEmpty()) deleteBatch.accept(locked);
        }
    }
}

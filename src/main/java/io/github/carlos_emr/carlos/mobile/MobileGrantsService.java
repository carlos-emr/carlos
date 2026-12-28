/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Authorization, code exchange, DPoP-bound rotating refresh, and live token authentication.
 * Uses pure domain records with per-device locking and live CARLOS identity verification.
 */
@Service("mobileGrants")
@Transactional(isolation = Isolation.READ_COMMITTED)
public class MobileGrantsService {
    static final int MAX_PENDING_ATTEMPTS = 8;
    static final int PENDING_TTL_SECONDS = 300;
    static final long ACCESS_TTL_SECONDS = 900L;       // 15 minutes
    static final long REFRESH_IDLE_SECONDS = 7200L;    // 2 hours idle
    static final long SESSION_CEILING_SECONDS = 43200L; // 12 hours absolute shift ceiling

    private final MobileDao dao;
    private final MobileIdentity identity;
    private final MobileAdministrationService administration;
    private final MobileMetrics metrics;

    /** Connects operational grant persistence with live identity, revocation, and telemetry. */
    @Autowired
    public MobileGrantsService(MobileDao dao, MobileIdentity identity,
                               MobileAdministrationService administration, MobileMetrics metrics) {
        this.dao = dao;
        this.identity = identity;
        this.administration = administration;
        this.metrics = metrics == null ? new MobileMetrics() : metrics;
    }

    /** Evicted handles are used only to reconcile the initiating browser after the transaction commits. */
    record Started(String id, long expiresAt, Set<String> evictedIds) {
        Started {
            evictedIds = Set.copyOf(evictedIds);
        }

        @Override
        public String toString() {
            return "Started[protected]";
        }
    }

    record Decision(String state, Set<String> scopes, String code) {}

    record Grant(String id, String token, String issuer, String audience, String jkt,
                 Set<String> scopes, Instant expiresAt, MobileDao.Device device) {
        @Override
        public String toString() {
            return "Grant[protected]";
        }
    }

    record Access(LoggedInInfo actor, Grant grant, Set<String> scopes, String facilityLabel) {
        @Override
        public String toString() {
            return "Access[protected]";
        }
    }

    /** Allow first provisioning and recovery, but report an enabled registration that no longer matches. */
    @Transactional(readOnly = true)
    public void verifyRegistration(MobileSettings.Config config) {
        var client = dao.client(config.clientId());
        if (client != null && client.active() && !client.matches(config)) {
            throw new MobileError(503, "registration_mismatch");
        }
    }

    static void checkClient(MobileSettings.Config config, Map<String, String> params) {
        if (!config.clientId().equals(params.get("client_id")) || !config.redirect().equals(params.get("redirect_uri"))) {
            throw new MobileError(400, "invalid_request");
        }
    }

    private MobileDao.Client requireMatchingActiveClient(MobileSettings.Config config) {
        var client = dao.client(config.clientId());
        if (client == null || !client.active()) return null;
        if (!client.matches(config)) throw new MobileError(503, "registration_mismatch");
        return client;
    }

    /**
     * Starts one short-lived authorization for an enrolled key. Pass unique parameters from a
     * validated HTTPS request. Keep the returned handle in the initiating staff browser session.
     */
    public String start(MobileSettings.Config config, Map<String, String> params, String ip) {
        return startForBrowser(config, params, ip).id();
    }

    /** Return the deadline established under the device lock and the handles evicted at commit. */
    public Started startForBrowser(MobileSettings.Config config, Map<String, String> params, String ip) {
        metrics.recordAuth();
        checkClient(config, params);
        if (requireMatchingActiveClient(config) == null) throw new MobileError(400, "invalid_client");
        if (!config.issuance()) throw new MobileError(503, "temporarily_unavailable");
        if (!"code".equals(params.get("response_type"))) throw new MobileError(400, "unsupported_response_type");
        String responseMode = params.get("response_mode");
        if (responseMode != null && !"query".equals(responseMode)) {
            throw new MobileError(400, "invalid_request");
        }
        String key = params.getOrDefault("dpop_jkt", "");
        String challenge = params.getOrDefault("code_challenge", "");
        if (!"S256".equals(params.get("code_challenge_method")) || !challenge.matches("[A-Za-z0-9_-]{43}")
                || !key.matches("[A-Za-z0-9_-]{43}") || !MobileRedirect.validState(params.get("state"))) {
            throw new MobileError(400, "invalid_request");
        }
        var scopes = Arrays.asList(params.getOrDefault("scope", "").split(" ", -1));
        if (!MobileSettings.SCOPES.containsAll(scopes) || scopes.size() != Set.copyOf(scopes).size()) {
            throw new MobileError(400, "invalid_scope");
        }
        var device = dao.lockDevice(config.clientId(), key);
        long now = Instant.now().getEpochSecond();
        if (device == null || device.expiry() <= now) throw new MobileError(400, "access_denied");
        var actor = identity.resolve(device, ip).actor();
        var allowed = identity.allowed(actor, Set.copyOf(scopes));
        if (allowed.isEmpty()) throw new MobileError(400, "access_denied");
        String id = MobileProof.random();
        var evicted = dao.trimPending(key, now, MAX_PENDING_ATTEMPTS);
        long expiresAt = dao.begin(id, key, params.get("state"), challenge, String.join(" ", allowed), now);
        return new Started(id, expiresAt, evicted);
    }

    /**
     * Loads the open attempt for a handle already bound to the current staff session.
     * Expired attempts, completed approvals and unavailable registrations are rejected.
     */
    public MobileDao.Flow pending(String id, MobileSettings.Config config) {
        if (!config.issuance()) throw new MobileError(503, "temporarily_unavailable");
        if (requireMatchingActiveClient(config) == null) throw new MobileError(400, "invalid_request");
        var flow = dao.flow(config.clientId(), id);
        long now = Instant.now().getEpochSecond();
        if (flow == null || flow.approved() || flow.expiry() <= now || flow.device().expiry() <= now) {
            throw new MobileError(400, "invalid_request");
        }
        return flow;
    }

    /**
     * Withdraws an open attempt that cannot be completed while issuance is paused and returns
     * its state, so the app is told through its own callback (RFC 6749 section 4.1.2.1) rather
     * than left waiting on a staff page. Returns {@code null}, removing nothing, when the handle
     * names no open attempt of the live registration.
     */
    public String abandon(String id, MobileSettings.Config config) {
        if (requireMatchingActiveClient(config) == null) return null;
        var flow = dao.flow(config.clientId(), id);
        if (flow == null || flow.approved() || flow.expiry() <= Instant.now().getEpochSecond()) return null;
        dao.remove(id);
        return flow.state();
    }

    /**
     * Whether the configured callback belongs to the registration that is live now. An error is
     * sent to the callback only after this holds, as for every other authorization error.
     */
    @Transactional(readOnly = true)
    public boolean callbackConfirmed(MobileSettings.Config config) {
        try {
            return requireMatchingActiveClient(config) != null;
        } catch (MobileError mismatch) {
            return false;
        }
    }

    /** Display only the clinic bound to this attempt. A removed membership denies consent. */
    @Transactional(readOnly = true)
    public String consentFacility(MobileDao.Device device) {
        return dao.assignedFacility(device.provider(), device.facility());
    }

    /**
     * Completes a session-bound attempt. Approval requires a CSRF-checked staff POST. A denial,
     * identity mismatch, definitive loss of eligibility (e.g., removed facility membership), or
     * changed rights removes the attempt, audits it, and returns a decision without a code so
     * the app receives {@code access_denied} with its original state and issuer.
     */
    public Decision decide(String id, MobileSettings.Config config, LoggedInInfo staff, boolean approve) {
        var flow = pending(id, config);
        if (!approve || !MobileIdentity.matches(flow.device(), staff) || !MobileBrowser.verified(staff)) {
            dao.remove(id);
            audit(staff, "denied", flow);
            return new Decision(flow.state(), Set.of(), null);
        }
        MobileIdentity.Resolved resolved;
        try {
            resolved = identity.resolve(flow.device(), staff.getIp());
        } catch (MobileError ineligible) {
            if (ineligible.status == 401 && "invalid_token".equals(ineligible.code)) {
                dao.remove(id);
                audit(staff, "rights_changed", flow);
                return new Decision(flow.state(), Set.of(), null);
            }
            throw ineligible;
        }
        var actor = resolved.actor();
        var granted = identity.allowed(actor, flow.scopes());
        if (MobileIdentity.displayName(actor) == null || resolved.facilityLabel() == null
                || !granted.equals(flow.scopes())) {
            dao.remove(id);
            audit(actor, "rights_changed", flow);
            return new Decision(flow.state(), Set.of(), null);
        }
        long now = Instant.now().getEpochSecond();
        String code = MobileProof.random();
        dao.approve(id, String.join(" ", granted), MobileProof.digest(code), now, flow.device().login());
        audit(actor, "approved", flow);
        return new Decision(flow.state(), granted, code);
    }

    /**
     * Consumes the single-use code and issues one opaque DPoP access token plus one DPoP-bound
     * rotating refresh token after PKCE, key and live permission checks.
     */
    public Map<String, Object> exchange(MobileSettings.Config config, Map<String, String> params,
                                        MobileProof proof, String ip) {
        checkClient(config, params);
        if (!config.issuance()) throw new MobileError(503, "temporarily_unavailable");
        if (!"authorization_code".equals(params.get("grant_type"))) {
            throw new MobileError(400, "unsupported_grant_type");
        }
        if (requireMatchingActiveClient(config) == null) throw new MobileError(400, "invalid_grant");
        String verifier = params.getOrDefault("code_verifier", "");
        String code = params.getOrDefault("code", "");
        if (!verifier.matches("[a-zA-Z0-9._~-]{43,128}") || !code.matches("[a-zA-Z0-9_-]{43}")) {
            throw new MobileError(400, "invalid_grant");
        }
        // Acquire the device lock before reading the code so losing concurrent exchanges serialize cleanly.
        if (dao.lockDevice(config.clientId(), proof.thumbprint()) == null) throw new MobileError(400, "invalid_grant");
        var flow = dao.code(config.clientId(), MobileProof.digest(code), proof.thumbprint());
        if (flow == null || !flow.approved() || !MobileProof.matches(flow.challenge(), MobileProof.digest(verifier))
                || !MobileProof.matches(flow.device().key(), proof.thumbprint())) {
            throw new MobileError(400, "invalid_grant");
        }
        var resolved = identity.resolve(flow.device(), ip);
        var actor = resolved.actor();
        if (MobileIdentity.displayName(actor) == null || resolved.facilityLabel() == null
                || !flow.scopes().equals(identity.allowed(actor, flow.scopes()))) {
            throw new MobileError(400, "invalid_grant");
        }
        long now = Instant.now().getEpochSecond();
        long sessionExpiry = Math.min(flow.device().expiry(), now + SESSION_CEILING_SECONDS);
        long accessExpiry = Math.min(sessionExpiry, now + ACCESS_TTL_SECONDS);
        long refreshExpiry = Math.min(sessionExpiry, now + REFRESH_IDLE_SECONDS);
        if (accessExpiry <= now || flow.expiry() <= now) {
            throw new MobileError(400, "invalid_grant");
        }
        dao.reserve(proof, now, 400, flow.device().login());
        String familyId = MobileProof.random();
        String accessToken = MobileProof.random();
        String refreshToken = MobileProof.random();
        dao.exchange(flow.id(), familyId, MobileProof.digest(accessToken), MobileProof.digest(refreshToken),
                now, accessExpiry, refreshExpiry, sessionExpiry, flow.device().login());
        audit(actor, "exchanged", flow);
        return tokenBody(accessToken, refreshToken, flow.scopes(), accessExpiry - now);
    }

    /**
     * Rotates a DPoP-bound single-use refresh token after rechecking device lock, live identity,
     * scopes, and shift ceiling. Only the token replaced by the latest rotation is remembered:
     * presenting it again with the enrolled key is treated as replay and revokes the whole token
     * family, while an older or unknown token is refused without revoking anything. A token that
     * belongs to another device's grant counts as unknown: only the key a grant is bound to can
     * rotate it or end it, so holding someone else's token is never enough to sign them out.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, noRollbackFor = MobileError.class)
    public Map<String, Object> refresh(MobileSettings.Config config, Map<String, String> params,
                                       MobileProof proof, String ip) {
        metrics.recordRefresh();
        if (!config.clientId().equals(params.get("client_id"))) {
            throw new MobileError(400, "invalid_request");
        }
        if (!config.issuance()) throw new MobileError(503, "temporarily_unavailable");
        if (requireMatchingActiveClient(config) == null) throw new MobileError(400, "invalid_grant");
        String presented = params.getOrDefault("refresh_token", "");
        if (!presented.matches("[a-zA-Z0-9_-]{43}")) {
            throw new MobileError(400, "invalid_grant");
        }
        String presentedHash = MobileProof.digest(presented);
        // Fast-path replay detection before taking device locks so REQUIRES_NEW commits deadlock-free.
        var replayed = dao.peekReplayedRefresh(config.clientId(), presentedHash, proof.thumbprint());
        if (replayed != null && MobileProof.matches(replayed.device().key(), proof.thumbprint())) {
            metrics.recordRefreshReplay();
            administration.revokeRefreshFamily(replayed.familyId(), replayed.device().provider(), replayed.id(),
                    replayed.device().facility(), replayed.device().login());
            throw new MobileError(400, "invalid_grant");
        }
        if (dao.lockDevice(config.clientId(), proof.thumbprint()) == null) {
            throw new MobileError(400, "invalid_grant");
        }
        long now = Instant.now().getEpochSecond();
        var flow = dao.lockRefresh(config.clientId(), presentedHash, proof.thumbprint());
        if (flow == null) {
            var racedReplay = dao.findReplayedRefresh(config.clientId(), presentedHash, proof.thumbprint());
            if (racedReplay != null && MobileProof.matches(racedReplay.device().key(), proof.thumbprint())) {
                metrics.recordRefreshReplay();
                dao.revokeFamily(racedReplay.familyId());
                administration.queue(racedReplay.device().provider(), "refresh_replay", racedReplay.id(),
                        racedReplay.device().facility(), racedReplay.device().login());
            }
            throw new MobileError(400, "invalid_grant");
        }
        if (lapsed(flow, now)) {
            dao.remove(flow.id());
            throw new MobileError(400, "invalid_grant");
        }
        var resolved = identity.resolve(flow.device(), ip);
        var actor = resolved.actor();
        var allowed = identity.allowed(actor, flow.scopes());
        if (allowed.isEmpty() || MobileIdentity.displayName(actor) == null
                || resolved.facilityLabel() == null) {
            dao.revokeFamily(flow.familyId());
            administration.queue(actor.getLoggedInProviderNo(), "rights_changed", flow.id(),
                    flow.device().facility(), actor.getLoggedInSecurity().getId());
            throw new MobileError(400, "invalid_grant");
        }
        long ceiling = Math.min(flow.device().expiry(), flow.sessionExpiry());
        long accessExpiry = Math.min(ceiling, now + ACCESS_TTL_SECONDS);
        long refreshExpiry = Math.min(ceiling, now + REFRESH_IDLE_SECONDS);
        if (accessExpiry <= now) {
            dao.remove(flow.id());
            throw new MobileError(400, "invalid_grant");
        }
        dao.reserve(proof, now, 400, flow.device().login());
        String newAccessToken = MobileProof.random();
        String newRefreshToken = MobileProof.random();
        dao.rotateRefresh(flow.id(), String.join(" ", allowed), MobileProof.digest(newAccessToken),
                MobileProof.digest(newRefreshToken), presentedHash, now, accessExpiry, refreshExpiry,
                flow.device().login());
        audit(actor, "refreshed", flow);
        return tokenBody(newAccessToken, newRefreshToken, allowed, accessExpiry - now);
    }

    /** The enrolment, the idle window or the shift ceiling of this grant has run out. */
    private static boolean lapsed(MobileDao.Flow flow, long now) {
        return flow.device().expiry() <= now
                || flow.refreshExpiry() == null || flow.refreshExpiry() <= now
                || flow.sessionExpiry() == null || flow.sessionExpiry() <= now;
    }

    private static Map<String, Object> tokenBody(String accessToken, String refreshToken,
                                                 Set<String> scopes, long expiresIn) {
        var body = new LinkedHashMap<String, Object>();
        body.put("token_type", "DPoP");
        body.put("access_token", accessToken);
        body.put("refresh_token", refreshToken);
        body.put("scope", String.join(" ", scopes));
        body.put("expires_in", expiresIn);
        return body;
    }

    /**
     * Resolves the presented grant and reloads the exact staff account and facility. The caller must
     * verify DPoP for the request method, external URL and token hash first. Logout deletes only
     * this grant and queues its audit event, returning {@code null} on success.
     */
    public Access authenticate(MobileSettings.Config config, String token, MobileProof proof, String ip, boolean logout) {
        var flow = dao.token(MobileProof.digest(token));
        long now = Instant.now().getEpochSecond();
        if (flow == null || !flow.active() || flow.expiry() <= now || flow.device().expiry() <= now
                || !config.clientId().equals(flow.device().clientId())
                || !MobileProof.matches(flow.device().key(), proof.thumbprint())) {
            throw new MobileError(401, "invalid_token");
        }
        if (requireMatchingActiveClient(config) == null) {
            throw new MobileError(401, "invalid_token");
        }
        var resolved = identity.resolve(flow.device(), ip);
        var actor = resolved.actor();
        dao.reserve(proof, now, 401, actor.getLoggedInSecurity().getId());
        if (logout) {
            if (!dao.remove(flow.id())) throw new MobileError(401, "invalid_token");
            administration.queue(actor.getLoggedInProviderNo(), "logout", flow.id(),
                    flow.device().facility(), actor.getLoggedInSecurity().getId());
            return null;
        }
        var grant = new Grant(flow.id(), token, config.issuer(), config.audience(), flow.device().key(),
                flow.scopes(), Instant.ofEpochSecond(flow.expiry()), flow.device());
        return new Access(actor, grant, identity.allowed(actor, flow.scopes()), resolved.facilityLabel());
    }

    /**
     * Final authorization boundary after the read and its independent audit.
     * Recheck the grant, device, client epoch and live staff eligibility without holding
     * a lock across the read, audit delivery or response I/O.
     */
    public void confirmRead(Access access) {
        var grant = access.grant();
        var current = dao.token(MobileProof.digest(grant.token()));
        long now = Instant.now().getEpochSecond();
        if (current == null || !current.active() || current.expiry() <= now
                || current.device().expiry() <= now || !grant.id().equals(current.id())) {
            throw new MobileError(401, "invalid_token");
        }
        identity.resolve(current.device(), access.actor().getIp());
    }

    private static void audit(LoggedInInfo actor, String action, MobileDao.Flow flow) {
        LogAction.addLogStrict(actor, "Mobile." + action, "authorization", MobileProof.digest(flow.id()), null,
                "login=" + actor.getLoggedInSecurity().getId() + " facility=" + flow.device().facility());
    }
}

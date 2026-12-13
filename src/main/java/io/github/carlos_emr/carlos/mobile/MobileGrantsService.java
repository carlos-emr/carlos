/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import org.springframework.transaction.annotation.Isolation;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationCode;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsent;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static io.github.carlos_emr.carlos.mobile.MobileSettings.CLIENT;

/** Write transactions return only after code, token or invalidation and required audit have committed. */
@Service("mobileGrants")
@Transactional(isolation = Isolation.READ_COMMITTED)
public class MobileGrantsService {
    private final MobileDao dao;
    private final MobileClients clients;
    private final MobileConsents consents;
    private final MobileAuthorizations authorizations;
    private final MobileIdentity identity;
    private final MobileAdministrationService administration;

    /** Combines the persistent Spring adapters with live CARLOS identity and withdrawal checks. */
    public MobileGrantsService(MobileDao dao, MobileClients clients, MobileConsents consents,
                         MobileAuthorizations authorizations, MobileIdentity identity, MobileAdministrationService administration) {
        this.dao = dao;
        this.clients = clients;
        this.consents = consents;
        this.authorizations = authorizations;
        this.identity = identity;
        this.administration = administration;
    }

    record Decision(String state, Set<String> scopes, OAuth2AuthorizationCode code) {}
    record Access(LoggedInInfo actor, OAuth2Authorization grant, Set<String> scopes) {}

    /** Allow first provisioning and recovery, but report an enabled registration that no longer matches. */
    @Transactional(readOnly = true)
    public void verifyRegistration() {
        clients.findById(CLIENT);
    }

    static void checkClient(MobileSettings.Config config, Map<String, String> params) {
        if (!CLIENT.equals(params.get("client_id")) || !config.redirect().equals(params.get("redirect_uri"))) {
            throw new MobileError(400, "invalid_request");
        }
    }

    /**
     * Starts one short-lived authorization for an enrolled key. Pass unique parameters from a
     * validated HTTPS request. Keep the returned handle in the initiating staff browser session.
     */
    public String start(MobileSettings.Config config, Map<String, String> params, String ip) {
        checkClient(config, params);
        if (!dao.lockClient() || clients.findByClientId(CLIENT) == null) throw new MobileError(400, "invalid_client");
        if (!config.issuance()) throw new MobileError(503, "temporarily_unavailable");
        if (!"code".equals(params.get("response_type"))) throw new MobileError(400, "unsupported_response_type");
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
        var device = dao.lockDevice(key);
        long now = Instant.now().getEpochSecond();
        if (device == null || device.expiry() <= now) throw new MobileError(400, "access_denied");
        var actor = identity.resolve(device, ip);
        var allowed = identity.allowed(actor, Set.copyOf(scopes));
        if (allowed.isEmpty()) throw new MobileError(400, "access_denied");
        String id = MobileProof.random();
        dao.begin(id, key, params.get("state"), challenge, String.join(" ", allowed), now);
        return id;
    }

    /**
     * Loads the open attempt for a handle already bound to the current staff session.
     * Expired attempts, completed approvals and unavailable registrations are rejected.
     */
    public MobileDao.Flow pending(String id, MobileSettings.Config config) {
        if (!config.issuance()) throw new MobileError(503, "temporarily_unavailable");
        var flow = dao.flow(id);
        long now = Instant.now().getEpochSecond();
        if (flow == null || flow.approved() || flow.expiry() <= now || flow.device().expiry() <= now
                || clients.findById(CLIENT) == null) throw new MobileError(400, "invalid_request");
        return flow;
    }

    /**
     * Completes a session-bound attempt. Approval requires a CSRF-checked staff POST. A denial,
     * identity mismatch or changed rights removes the attempt and returns a decision without a code.
     */
    public Decision decide(String id, MobileSettings.Config config, LoggedInInfo staff, boolean approve) {
        var flow = pending(id, config);
        if (!approve || !MobileIdentity.matches(flow.device(), staff) || !MobileBrowser.verified(staff)) {
            dao.remove(id);
            audit(staff, "denied", id);
            return new Decision(flow.state(), Set.of(), null);
        }
        var actor = identity.resolve(flow.device(), staff.getIp());
        var granted = identity.allowed(actor, flow.scopes());
        if (MobileIdentity.displayName(actor) == null || !granted.equals(flow.scopes())) {
            dao.remove(id);
            audit(actor, "rights_changed", id);
            return new Decision(flow.state(), Set.of(), null);
        }
        var consent = OAuth2AuthorizationConsent.withId(CLIENT, id);
        granted.forEach(consent::scope);
        consents.save(consent.build());
        Instant now = Instant.now();
        var code = new OAuth2AuthorizationCode(MobileProof.random(), now, now.plusSeconds(60));
        authorizations.save(authorizations.authorization(clients.findById(CLIENT), flow).token(code).build());
        audit(actor, "approved", id);
        return new Decision(flow.state(), granted, code);
    }

    /**
     * Consumes the code and issues one opaque grant after PKCE, key and live permission checks.
     * The caller must verify the DPoP signature, time, method and external token URL first.
     */
    public Map<String, Object> exchange(MobileSettings.Config config, Map<String, String> params,
                                         MobileProof proof, String ip) {
        checkClient(config, params);
        if (!config.issuance()) throw new MobileError(503, "temporarily_unavailable");
        if (!"authorization_code".equals(params.get("grant_type"))) {
            throw new MobileError(400, "unsupported_grant_type");
        }
        String verifier = params.getOrDefault("code_verifier", "");
        String code = params.getOrDefault("code", "");
        if (!verifier.matches("[a-zA-Z0-9._~-]{43,128}") || !code.matches("[a-zA-Z0-9_-]{43}")) {
            throw new MobileError(400, "invalid_grant");
        }
        // Acquire the device lock before the first snapshot read. MariaDB with
        // innodb_snapshot_isolation otherwise rejects the losing exchange with
        // ER_CHECKREAD after the winner clears the code. Withdrawal uses the same row.
        if (dao.lockDevice(proof.thumbprint()) == null) throw new MobileError(400, "invalid_grant");
        var authorization = authorizations.findByToken(code, new OAuth2TokenType("code"));
        if (authorization == null) throw new MobileError(400, "invalid_grant");
        var flow = dao.flow(authorization.getId());
        if (flow == null || !MobileProof.matches(flow.challenge(), MobileProof.digest(verifier))
                || !MobileProof.matches(flow.device().key(), proof.thumbprint())) {
            throw new MobileError(400, "invalid_grant");
        }
        var actor = identity.resolve(flow.device(), ip);
        var consent = consents.findById(CLIENT, flow.id());
        if (consent == null || !flow.scopes().equals(consent.getScopes())
                || !flow.scopes().equals(identity.allowed(actor, flow.scopes()))) throw new MobileError(400, "invalid_grant");
        Instant now = Instant.now();
        long expiry = Math.min(flow.device().expiry(), now.getEpochSecond() + 900);
        if (expiry <= now.getEpochSecond() || flow.expiry() <= now.getEpochSecond()) {
            throw new MobileError(400, "invalid_grant");
        }
        dao.reserve(proof, now.getEpochSecond(), 400, flow.device().login());
        var token = new OAuth2AccessToken(OAuth2AccessToken.TokenType.DPOP, MobileProof.random(), now,
                Instant.ofEpochSecond(expiry), flow.scopes());
        authorizations.save(OAuth2Authorization.from(authorization).accessToken(token).build());
        audit(actor, "exchanged", flow.id());
        return Map.of("token_type", "DPoP", "access_token", token.getTokenValue(), "scope",
                String.join(" ", flow.scopes()), "expires_in", expiry - now.getEpochSecond());
    }

    /**
     * Resolves the presented grant and reloads the exact staff account and facility. The caller must
     * verify DPoP for the request method, external URL and token hash first. Logout deletes only
     * this grant and queues its audit event, returning {@code null} on success.
     */
    public Access authenticate(MobileSettings.Config config, String token, MobileProof proof, String ip, boolean logout) {
        var grant = authorizations.findByToken(token, OAuth2TokenType.ACCESS_TOKEN);
        if (grant == null || !config.issuer().equals(grant.getAttribute("iss"))
                || !List.of(config.audience()).equals(grant.getAttribute("aud"))
                || !Map.of("jkt", proof.thumbprint()).equals(grant.getAttribute("cnf"))) {
            throw new MobileError(401, "invalid_token");
        }
        var actor = identity.resolve(grant.getAttribute("device"), ip);
        dao.reserve(proof, Instant.now().getEpochSecond(), 401, actor.getLoggedInSecurity().getId());
        if (logout) {
            authorizations.remove(grant);
            administration.queue(actor.getLoggedInProviderNo(), "logout", grant.getId(),
                    actor.getCurrentFacility().getId(), actor.getLoggedInSecurity().getId());
            return null;
        }
        return new Access(actor, grant, identity.allowed(actor, grant.getAuthorizedScopes()));
    }

    /**
     * Final authorization boundary after the clinical snapshot and its independent audit.
     * A fresh committed read checks the same grant and assignment without holding a lock
     * across clinical work, audit delivery or response I/O.
     */
    public void confirmRead(Access access) {
        var grant = access.grant();
        var current = authorizations.findByToken(grant.getAccessToken().getToken().getTokenValue(), OAuth2TokenType.ACCESS_TOKEN);
        if (current == null || !grant.getId().equals(current.getId())) throw new MobileError(401, "invalid_token");
    }

    private static void audit(LoggedInInfo actor, String action, String id) {
        String facility = actor.getCurrentFacility() == null ? "none" : actor.getCurrentFacility().getId().toString();
        LogAction.addLogStrict(actor, "Mobile." + action, "authorization", MobileProof.digest(id), null,
                "login=" + actor.getLoggedInSecurity().getId() + " facility=" + facility);
    }
}

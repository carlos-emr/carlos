/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resource endpoint handler for the {@code /mobile/v1/*} routes: the public capabilities
 * document, the token-protected profile ({@code /me}) and logout. No route here reads a chart.
 */
@Component
class MobileResourceEndpoint {
    private static final String PREFIX = "/mobile/v1/";
    private static final String CAPABILITIES = "/mobile/v1/capabilities";
    private static final String LOGOUT = "/mobile/v1/logout";
    private static final String ME = "/mobile/v1/me";

    private final MobileGrantsService grants;
    private final MobileMetrics metrics;

    MobileResourceEndpoint(MobileGrantsService grants, MobileMetrics metrics) {
        this.grants = grants;
        this.metrics = metrics == null ? new MobileMetrics() : metrics;
    }

    boolean handles(String path) {
        return path != null && path.startsWith(PREFIX);
    }

    Object handle(HttpServletRequest req, HttpServletResponse res, String path, MobileSettings.Config config) {
        String method = req.getMethod();
        if (CAPABILITIES.equals(path)) {
            if (!"GET".equals(method)) return methodNotAllowed(res, "GET");
            MobileProtocol.params(req, Set.of());
            grants.verifyRegistration(config);
            var body = new LinkedHashMap<String, Object>();
            body.put("issuer", config.issuer());
            body.put("protocol", "OAuth 2.0");
            body.put("minimumBuild", 1);
            body.put("features", features(Set.copyOf(MobileSettings.SCOPES)));
            return body;
        }
        boolean logout = LOGOUT.equals(path);
        if (logout) {
            if (!"POST".equals(method)) return methodNotAllowed(res, "POST");
        } else if (!"GET".equals(method)) {
            return methodNotAllowed(res, "GET");
        }

        metrics.recordApi();
        String auth = MobileProtocol.header(req, "Authorization");
        if (auth == null || !auth.matches("(?i:DPoP) [a-zA-Z0-9_-]{43}")) {
            throw new MobileError(401, "invalid_token");
        }
        String token = auth.substring(5);
        MobileProof proof;
        try {
            proof = MobileProof.verify(MobileProtocol.header(req, "DPoP"), method,
                    config.issuer() + path, token, Instant.now());
        } catch (MobileError invalid) {
            metrics.recordDpopFailure();
            throw invalid;
        }
        if (logout) MobileProtocol.params(req, Set.of());
        var access = grants.authenticate(config, token, proof, req.getRemoteAddr(), logout);
        if (logout) {
            res.setStatus(204);
            return null;
        }
        // An unknown route is refused only after the token is verified, so it reveals nothing
        // to a caller without one.
        if (!ME.equals(path)) throw new MobileError(404, "not_found");
        LoggedInInfo.setLoggedInInfoIntoRequest(req, access.actor());
        Object result = profile(req, access);
        grants.confirmRead(access);
        return result;
    }

    private Map<String, Object> profile(HttpServletRequest req, MobileGrantsService.Access access) {
        MobileProtocol.params(req, Set.of());
        if (!access.scopes().contains("profile.read")) {
            audit(access, "insufficient_scope");
            throw new MobileError(403, "insufficient_scope");
        }
        var displayName = MobileIdentity.displayName(access.actor());
        if (displayName == null) {
            audit(access, "provider_name_unavailable");
            throw new MobileError(503, "provider_name_unavailable");
        }
        var facilityName = access.facilityLabel();
        if (facilityName == null) {
            audit(access, "facility_name_unavailable");
            throw new MobileError(503, "facility_name_unavailable");
        }
        var result = new LinkedHashMap<String, Object>();
        result.put("displayName", displayName);
        result.put("facility", facilityName);
        result.put("expiresAt", access.grant().expiresAt().toString());
        result.put("features", features(access.scopes()));
        audit(access, "authorized");
        return result;
    }

    private static List<String> features(Set<String> scopes) {
        return MobileSettings.SCOPES.stream().filter(scopes::contains).toList();
    }

    /**
     * Records the profile read in its own transaction. The profile is withheld when the audit
     * cannot be written.
     */
    private void audit(MobileGrantsService.Access access, String result) {
        var actor = access.actor();
        try {
            LogAction.addLogStrictInNewTransaction(actor, "Mobile.profile", result,
                    MobileProof.digest(access.grant().id() + ":profile"), null,
                    "login=" + actor.getLoggedInSecurity().getId() + " facility=" + access.grant().device().facility());
        } catch (RuntimeException failure) {
            metrics.recordAuditFailure();
            throw new MobileError(503, "audit_unavailable");
        }
    }

    private static Object methodNotAllowed(HttpServletResponse res, String allow) {
        res.setHeader("Allow", allow);
        throw new MobileError(405, "method_not_allowed");
    }
}

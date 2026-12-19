/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsImportMaintenanceFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Typed OAuth 2.0 protocol endpoint handler for RFC 8414 discovery, {@code /oauth2/authorize},
 * and {@code /oauth2/token} (supporting {@code authorization_code} and rotating {@code refresh_token}).
 */
@Component
class MobileOAuthEndpoint {
    static final String DISCOVERY_PATH = "/.well-known/oauth-authorization-server";
    static final String AUTHORIZE_PATH = "/oauth2/authorize";
    static final String TOKEN_PATH = "/oauth2/token";

    private static final Set<String> AUTH_PARAMS = Set.of(
            "response_type", "response_mode", "client_id", "redirect_uri",
            "scope", "state", "code_challenge", "code_challenge_method", "dpop_jkt");
    private static final Set<String> TOKEN_PARAMS = Set.of(
            "grant_type", "client_id", "redirect_uri", "code", "code_verifier", "refresh_token");

    private final MobileGrantsService grants;
    private final MobileMetrics metrics;
    private CdsImportMaintenanceFilter maintenance = new CdsImportMaintenanceFilter();

    MobileOAuthEndpoint(MobileGrantsService grants, MobileMetrics metrics) {
        this.grants = grants;
        this.metrics = metrics == null ? new MobileMetrics() : metrics;
    }

    @Autowired(required = false)
    void setMaintenance(CdsImportMaintenanceFilter maintenance) {
        if (maintenance != null) this.maintenance = maintenance;
    }

    boolean handles(String path) {
        return DISCOVERY_PATH.equals(path) || AUTHORIZE_PATH.equals(path) || TOKEN_PATH.equals(path);
    }

    Object handle(HttpServletRequest req, HttpServletResponse res, String path, MobileSettings.Config config) {
        String method = req.getMethod();
        if (DISCOVERY_PATH.equals(path)) {
            if (!"GET".equals(method)) return methodNotAllowed(res, "GET");
            grants.verifyRegistration(config);
            return metadata(config);
        }
        if (AUTHORIZE_PATH.equals(path)) {
            if (!"GET".equals(method)) return methodNotAllowed(res, "GET");
            return authorize(req, res, config);
        }
        if (TOKEN_PATH.equals(path)) {
            if (!"POST".equals(method)) return methodNotAllowed(res, "POST");
            return token(req, config);
        }
        throw new MobileError(404, "not_found");
    }

    // MobileBrowser.stage selects a fixed staff path and a server-generated handle.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "ContainerRequestPath.localPath enforces a same-origin path under the servlet context.")
    private Object authorize(HttpServletRequest req, HttpServletResponse res, MobileSettings.Config config) {
        Map<String, String> parameters;
        try {
            parameters = MobileProtocol.recognized(req, AUTH_PARAMS);
        } catch (MobileError malformed) {
            // RFC 6749 section 4.1.2.1 reports a parameter sent twice to the client, but only
            // through a callback this request names once and the live registration confirms.
            String returned = confirmedState(req, config);
            if (returned == null) throw malformed;
            new MobileRedirect(config).sendError(req, res, returned, "invalid_request");
            return null;
        }
        MobileGrantsService.checkClient(config, parameters);
        String state = parameters.get("state");
        if (!MobileRedirect.validState(state)) throw new MobileError(400, "invalid_request");
        // The staff consent page is unavailable during import maintenance. Pause via the
        // normal issuance flag so start() still validates the stored redirect first.
        var admission = config.issuance() && maintenance.blocksClinicalAccess(req)
                ? new MobileSettings.Config(config.clientId(), config.issuer(), config.redirect(), false)
                : config;
        try {
            long started = Instant.now().getEpochSecond();
            String id = grants.start(admission, parameters, req.getRemoteAddr());
            String target = stage(req, res, id, started);
            res.setStatus(303);
            res.setHeader("Location", ContainerRequestPath.localPath(req, target));
        } catch (MobileError error) {
            boolean paused = !admission.issuance() && error.status == 503 && "temporarily_unavailable".equals(error.code);
            if ("invalid_client".equals(error.code) || error.status >= 500 && !paused) throw error;
            new MobileRedirect(config).sendError(req, res, state, error.status == 401 ? "access_denied" : error.code);
        }
        return null;
    }

    /** The request's state, when its client, callback and state are each sent once and are confirmed. */
    private String confirmedState(HttpServletRequest req, MobileSettings.Config config) {
        String state = single(req, "state");
        boolean named = config.clientId().equals(single(req, "client_id"))
                && config.redirect().equals(single(req, "redirect_uri"))
                && MobileRedirect.validState(state);
        return named && grants.callbackConfirmed(config) ? state : null;
    }

    private static String single(HttpServletRequest req, String name) {
        String[] values = req.getParameterValues(name);
        return values != null && values.length == 1 ? values[0] : null;
    }

    // These presence checks reject unexpected input before parsing the form or starting an exchange.
    @SuppressFBWarnings(value = {"SERVLET_HEADER", "SERVLET_QUERY_STRING"},
            justification = "An Authorization header or query string only causes a 400 response. Neither value is used.")
    private Object token(HttpServletRequest req, MobileSettings.Config config) {
        if (req.getHeader("Authorization") != null || req.getQueryString() != null
                || !MobileProtocol.formEncoded(MobileProtocol.header(req, "Content-Type"))) {
            throw new MobileError(400, "invalid_request");
        }
        MobileProof proof;
        try {
            proof = MobileProof.verify(MobileProtocol.header(req, "DPoP"), "POST",
                    config.issuer() + TOKEN_PATH, null, Instant.now());
        } catch (MobileError invalid) {
            metrics.recordDpopFailure();
            throw invalid;
        }
        var params = MobileProtocol.params(req, TOKEN_PARAMS);
        String grantType = params.get("grant_type");
        if ("authorization_code".equals(grantType)) {
            return grants.exchange(config, params, proof, req.getRemoteAddr());
        }
        if ("refresh_token".equals(grantType)) {
            return grants.refresh(config, params, proof, req.getRemoteAddr());
        }
        throw new MobileError(400, "unsupported_grant_type");
    }

    private static String stage(HttpServletRequest req, HttpServletResponse res, String id, long started) {
        try {
            return MobileBrowser.stage(req, id, started);
        } catch (MobileError interrupted) {
            res.setHeader("Retry-After", "1");
            throw interrupted;
        }
    }

    private static Object methodNotAllowed(HttpServletResponse res, String allow) {
        res.setHeader("Allow", allow);
        throw new MobileError(405, "method_not_allowed");
    }

    static Map<String, Object> metadata(MobileSettings.Config config) {
        var meta = new LinkedHashMap<String, Object>();
        meta.put("issuer", config.issuer());
        meta.put("authorization_endpoint", config.issuer() + AUTHORIZE_PATH);
        meta.put("token_endpoint", config.issuer() + TOKEN_PATH);
        meta.put("response_types_supported", List.of("code"));
        meta.put("response_modes_supported", List.of("query"));
        meta.put("grant_types_supported", List.of("authorization_code", "refresh_token"));
        meta.put("token_endpoint_auth_methods_supported", List.of("none"));
        meta.put("scopes_supported", MobileSettings.SCOPES);
        meta.put("code_challenge_methods_supported", List.of("S256"));
        meta.put("dpop_signing_alg_values_supported", List.of("ES256"));
        meta.put("authorization_response_iss_parameter_supported", true);
        return meta;
    }
}

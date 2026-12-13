/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsImportMaintenanceFilter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.LogManager;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Terminal protocol endpoints run after canonicalization and JDBC cleanup setup, before website filters. */
@Component("mobileProtocol")
public class MobileProtocol extends OncePerRequestFilter {
    private static final String TOKEN_PATH = "/oauth2/token";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> AUTH = Set.of("client_id", "redirect_uri", "state", "scope", "response_type",
            "code_challenge", "code_challenge_method", "dpop_jkt");
    private static final Set<String> TOKEN = Set.of("client_id", "redirect_uri", "code", "grant_type", "code_verifier");
    private final MobileSettings settings;
    private final MobileGrantsService grants;

    private final MobileClinicalService clinical;
    private final CdsImportMaintenanceFilter maintenance = new CdsImportMaintenanceFilter();

    /** Handles the isolated mobile protocol routes using the clinic configuration and current grant policy. */
    public MobileProtocol(MobileSettings settings, MobileGrantsService grants, MobileClinicalService clinical) {
        this.clinical = clinical;
        this.settings = settings;
        this.grants = grants;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        String id = UUID.randomUUID().toString();
        response.setHeader("X-Correlation-ID", id);
        String path = ContainerRequestPath.of(request);
        var body = new ByteArrayOutputStream();
        try {
            var config = settings.read();
            config.requireContext(request.getContextPath());
            if (!request.isSecure()) throw new MobileError(400, "https_required");
            checkLength(request, path);
            Object result = dispatch(request, response, path, config);
            if (result == null) return;
            JSON.writeValue(body, result);
            if (body.size() > 262144) throw new MobileError(503, "response_limit");
        } catch (MobileError e) {
            protocolError(response, body, id, path, e);
        } catch (Exception e) {
            LogManager.getLogger(MobileProtocol.class).error("Mobile failure {} ({})", id, e.getClass().getName());
            boolean unavailable = e instanceof DataAccessException || e instanceof TransactionException;
            if (unavailable) {
                var vendorCode = databaseErrorCode(e);
                if (vendorCode != null) {
                    LogManager.getLogger(MobileProtocol.class).error("Mobile database failure {} (vendor code {})", id, vendorCode);
                }
            }
            response.setStatus(unavailable ? 503 : 500);
            error(body, id, unavailable ? "temporarily_unavailable" : "server_error");
        }
        response.setContentType("application/json");
        response.setContentLength(body.size());
        body.writeTo(response.getOutputStream());
    }

    private static void checkLength(HttpServletRequest request, String path) {
        // Servlet parameter parsing can otherwise consume an unbounded HTTP/2 form
        // without a Content-Length. Require a declared length before any form lookup.
        if (request.getContentLengthLong() > 4096 || request.getHeader("Transfer-Encoding") != null
                || "POST".equals(request.getMethod()) && request.getContentLengthLong() < 0
                && (TOKEN_PATH.equals(path) || formEncoded(request.getContentType()))
                || request.getQueryString() != null && request.getQueryString().length() > 4096) {
            throw new MobileError(400, "invalid_request");
        }
    }

    private static void protocolError(HttpServletResponse response, ByteArrayOutputStream body, String id,
                                      String path, MobileError e) throws IOException {
        boolean exchange = TOKEN_PATH.equals(path);
        int status = exchange && e.status == 401 ? 400 : e.status;
        String code = exchange && e.status == 401 ? "invalid_grant" : e.code;
        if (status == 401) response.setHeader("WWW-Authenticate", "DPoP error=\"" + code + "\", algs=\"ES256\"");
        if (status >= 500) LogManager.getLogger(MobileProtocol.class).error("Mobile {} ({})", code, id);
        response.setStatus(status);
        error(body, id, code);
    }

    private static String stage(HttpServletRequest req, HttpServletResponse res, String id, long started) {
        try {
            return MobileBrowser.stage(req, id, started);
        } catch (MobileError interrupted) {
            res.setHeader("Retry-After", "1");
            throw interrupted;
        }
    }

    private static void error(ByteArrayOutputStream body, String id, String code) throws IOException {
        body.reset();
        JSON.writeValue(body, Map.of("error", code, "correlationId", id));
    }

    private List<String> features(HttpServletRequest request, MobileSettings.Config config, Set<String> scopes) {
        if (config.clinical() && maintenance.blocksClinicalAccess(request)) {
            return scopes.contains("profile.read") ? List.of("profile.read") : List.of();
        }
        return clinical.features(config, scopes);
    }

    private Object dispatch(HttpServletRequest req, HttpServletResponse res, String path, MobileSettings.Config config) {
        boolean get = "GET".equals(req.getMethod());
        boolean post = "POST".equals(req.getMethod());
        if (get && "/.well-known/oauth-authorization-server".equals(path)) {
            grants.verifyRegistration();
            return metadata(config);
        }
        if (get && "/mobile/v1/capabilities".equals(path)) {
            params(req, Set.of());
            grants.verifyRegistration();
            return Map.of("issuer", config.issuer(), "protocol", "OAuth 2.0", "minimumBuild", 1,
                    "features", features(req, config, Set.copyOf(MobileSettings.SCOPES)));
        }
        if (get && "/oauth2/authorize".equals(path)) {
            var parameters = params(req, AUTH);
            MobileGrantsService.checkClient(config, parameters);
            String state = parameters.get("state");
            if (!MobileRedirect.validState(state)) throw new MobileError(400, "invalid_request");
            // The staff consent page is unavailable during import maintenance. Use
            // the normal pause path so start still verifies the stored redirect first.
            var admission = config.issuance() && maintenance.blocksClinicalAccess(req)
                    ? new MobileSettings.Config(config.issuer(), config.redirect(), config.zone(), false, config.clinical())
                    : config;
            try {
                long started = Instant.now().getEpochSecond();
                String id = grants.start(admission, parameters, req.getRemoteAddr());
                String target = stage(req, res, id, started);
                res.setStatus(303);
                res.setHeader("Location", ContainerRequestPath.localPath(req, target));
            } catch (MobileError error) {
                // Only start() can report a planned pause after confirming the stored callback.
                boolean paused = !admission.issuance() && error.status == 503 && "temporarily_unavailable".equals(error.code);
                if ("invalid_client".equals(error.code) || error.status >= 500 && !paused) throw error;
                MobileStaff.deny(req, res, config, state, error.status == 401 ? "access_denied" : error.code);
            }
            return null;
        }
        if (post && TOKEN_PATH.equals(path)) {
            if (req.getHeader("Authorization") != null || req.getQueryString() != null
                    || !formEncoded(header(req, "Content-Type"))) {
                throw new MobileError(400, "invalid_request");
            }
            var proof = MobileProof.verify(header(req, "DPoP"), "POST", config.issuer() + path, null, Instant.now());
            return grants.exchange(config, params(req, TOKEN), proof, req.getRemoteAddr());
        }
        boolean logout = post && "/mobile/v1/logout".equals(path);
        if (!path.startsWith("/mobile/v1/") || !get && !logout) throw new MobileError(404, "not_found");
        String auth = header(req, "Authorization");
        if (auth == null || !auth.matches("(?i:DPoP) [a-zA-Z0-9_-]{43}")) throw new MobileError(401, "invalid_token");
        String token = auth.substring(5);
        var proof = MobileProof.verify(header(req, "DPoP"), req.getMethod(), config.issuer() + path, token, Instant.now());
        if (logout) params(req, Set.of());
        var access = grants.authenticate(config, token, proof, req.getRemoteAddr(), logout);
        if (logout) {
            res.setStatus(204);
            return null;
        }
        Object result = read(req, res, path, config, access);
        grants.confirmRead(access);
        return result;
    }

    private Object read(HttpServletRequest req, HttpServletResponse res, String path, MobileSettings.Config config,
                        MobileGrantsService.Access access) {
        var actor = access.actor();
        LoggedInInfo.setLoggedInInfoIntoRequest(req, actor);
        if ("/mobile/v1/me".equals(path)) {
            params(req, Set.of());
            if (!access.scopes().contains("profile.read")) {
                clinical.audit(access, "profile", null, "insufficient_scope");
                throw new MobileError(403, "insufficient_scope");
            }
            var expiry = access.grant().getAccessToken().getToken().getExpiresAt();
            var displayName = MobileIdentity.displayName(actor);
            if (displayName == null) {
                clinical.audit(access, "profile", null, "provider_name_unavailable");
                throw new MobileError(503, "provider_name_unavailable");
            }
            var result = Map.of("displayName", displayName,
                    "facility", actor.getCurrentFacility().getName(), "timeZone", config.zone().getId(),
                    "expiresAt", expiry.toString(), "features", features(req, config, access.scopes()));
            clinical.audit(access, "profile", null, "authorized");
            return result;
        }
        if (maintenance.blocksClinicalAccess(req)) {
            res.setHeader("Retry-After", "60");
            clinical.audit(access, "clinical", null, "clinical_maintenance");
            throw new MobileError(503, "clinical_maintenance");
        }
        if ("/mobile/v1/schedule".equals(path)) {
            return clinical.read(access, config, "schedule", null, params(req, Set.of("date", "cursor")), preferredLocale(req));
        }
        if ("/mobile/v1/statuses".equals(path)) {
            return clinical.read(access, config, "statuses", null, params(req, Set.of()), preferredLocale(req));
        }
        String[] parts = path.split("/", -1);
        if (parts.length == 6 && "appointments".equals(parts[3]) && "patient".equals(parts[5])) {
            return clinical.read(access, config, "card", parts[4], params(req, Set.of()), preferredLocale(req));
        }
        if (parts.length == 6 && "patients".equals(parts[3]) && "appointments".equals(parts[5])) {
            return clinical.read(access, config, "history", parts[4], params(req, Set.of("cursor")), preferredLocale(req));
        }
        throw new MobileError(404, "not_found");
    }

    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "SERVLET_HEADER",
            justification = "Accept-Language selects only between the fixed English and French status labels; never reaches authorization or raw output")
    static java.util.Locale preferredLocale(HttpServletRequest request) {
        String acceptLanguage = request.getHeader("Accept-Language");
        if (acceptLanguage == null || acceptLanguage.isBlank()) {
            return java.util.Locale.ENGLISH;
        }
        var locales = request.getLocales();
        while (locales.hasMoreElements()) {
            var locale = locales.nextElement();
            if ("fr".equals(locale.getLanguage()) || "en".equals(locale.getLanguage())) return locale;
        }
        return java.util.Locale.ENGLISH;
    }

    static boolean formEncoded(String type) {
        // Media types are ASCII tokens. Keep an empty type for malformed parameter-only values.
        return type != null && type.split(";", 2)[0].trim().matches("(?i:application/x-www-form-urlencoded)");
    }

    private static String header(HttpServletRequest req, String name) {
        var headers = Collections.list(req.getHeaders(name));
        return headers.size() == 1 ? headers.getFirst() : null;
    }

    static Map<String, String> params(HttpServletRequest req, Set<String> allowed) {
        var result = new LinkedHashMap<String, String>();
        req.getParameterMap().forEach((key, values) -> {
            if (!allowed.contains(key) || values.length != 1 || values[0].length() > 1024) {
                throw new MobileError(400, "invalid_request");
            }
            result.put(key, values[0]);
        });
        return result;
    }

    static Map<String, Object> metadata(MobileSettings.Config config) {
        return Map.of("issuer", config.issuer(),
                "authorization_endpoint", config.issuer() + "/oauth2/authorize",
                "token_endpoint", config.issuer() + TOKEN_PATH,
                "response_types_supported", List.of("code"),
                "grant_types_supported", List.of("authorization_code"),
                "token_endpoint_auth_methods_supported", List.of("none"),
                "scopes_supported", MobileSettings.SCOPES,
                "code_challenge_methods_supported", List.of("S256"),
                "dpop_signing_alg_values_supported", List.of("ES256"),
                "authorization_response_iss_parameter_supported", true);
    }
    static Integer databaseErrorCode(Throwable error) {
        // Inspect wrappers without ever logging SQL, exception messages or connection details.
        var seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Throwable, Boolean>());
        for (Throwable cause = error; cause != null && seen.add(cause); cause = cause.getCause()) {
            if (cause instanceof java.sql.SQLException sql) return sql.getErrorCode();
        }
        return null;
    }

}

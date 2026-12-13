/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsImportMaintenanceFilter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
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
 * Typed resource endpoint handler for {@code /mobile/v1/*} routes, including capabilities,
 * profile ({@code /me}), logout, status legend, schedule, patient card, and appointment history.
 */
@Component
class MobileClinicalEndpoint {
    private static final String PREFIX = "/mobile/v1/";
    private static final String CAPABILITIES = "/mobile/v1/capabilities";
    private static final String LOGOUT = "/mobile/v1/logout";
    private static final String ME = "/mobile/v1/me";
    private static final String SCHEDULE = "/mobile/v1/schedule";
    private static final String STATUSES = "/mobile/v1/statuses";

    private final MobileGrantsService grants;
    private final MobileClinicalService clinical;
    private final MobileMetrics metrics;
    private CdsImportMaintenanceFilter maintenance = new CdsImportMaintenanceFilter();

    MobileClinicalEndpoint(MobileGrantsService grants, MobileClinicalService clinical, MobileMetrics metrics) {
        this.grants = grants;
        this.clinical = clinical;
        this.metrics = metrics == null ? new MobileMetrics() : metrics;
    }

    @Autowired(required = false)
    void setMaintenance(CdsImportMaintenanceFilter maintenance) {
        if (maintenance != null) this.maintenance = maintenance;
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
            body.put("features", features(req, config, Set.copyOf(MobileSettings.SCOPES)));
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
        Object result = read(req, res, path, config, access);
        grants.confirmRead(access);
        return result;
    }

    private Object read(HttpServletRequest req, HttpServletResponse res, String path, MobileSettings.Config config,
                        MobileGrantsService.Access access) {
        var actor = access.actor();
        LoggedInInfo.setLoggedInInfoIntoRequest(req, actor);
        if (ME.equals(path)) {
            return profile(req, config, access);
        }
        if (maintenance.blocksClinicalAccess(req)) {
            res.setHeader("Retry-After", "60");
            clinical.audit(access, "clinical", null, "clinical_maintenance");
            throw new MobileError(503, "clinical_maintenance");
        }
        if (SCHEDULE.equals(path)) {
            return clinical.read(access, config, "schedule", null,
                    MobileProtocol.params(req, Set.of("date", "cursor")), MobileProtocol.preferredLocale(req));
        }
        if (STATUSES.equals(path)) {
            return clinical.read(access, config, "statuses", null,
                    MobileProtocol.params(req, Set.of()), MobileProtocol.preferredLocale(req));
        }
        String[] parts = path.split("/", -1);
        if (parts.length == 6 && "appointments".equals(parts[3]) && "patient".equals(parts[5])) {
            return clinical.read(access, config, "card", parts[4],
                    MobileProtocol.params(req, Set.of()), MobileProtocol.preferredLocale(req));
        }
        if (parts.length == 6 && "patients".equals(parts[3]) && "appointments".equals(parts[5])) {
            return clinical.read(access, config, "history", parts[4],
                    MobileProtocol.params(req, Set.of("cursor")), MobileProtocol.preferredLocale(req));
        }
        throw new MobileError(404, "not_found");
    }

    private Map<String, Object> profile(HttpServletRequest req, MobileSettings.Config config,
                                        MobileGrantsService.Access access) {
        MobileProtocol.params(req, Set.of());
        if (!access.scopes().contains("profile.read")) {
            clinical.audit(access, "profile", null, "insufficient_scope");
            throw new MobileError(403, "insufficient_scope");
        }
        var actor = access.actor();
        var displayName = MobileIdentity.displayName(actor);
        if (displayName == null) {
            clinical.audit(access, "profile", null, "provider_name_unavailable");
            throw new MobileError(503, "provider_name_unavailable");
        }
        var facilityName = MobileIdentity.facilityLabel(actor);
        if (facilityName == null) {
            clinical.audit(access, "profile", null, "facility_name_unavailable");
            throw new MobileError(503, "facility_name_unavailable");
        }
        var result = new LinkedHashMap<String, Object>();
        result.put("displayName", displayName);
        result.put("facility", facilityName);
        result.put("timeZone", config.zone().getId());
        result.put("expiresAt", access.grant().expiresAt().toString());
        result.put("features", features(req, config, access.scopes()));
        clinical.audit(access, "profile", null, "authorized");
        return result;
    }

    private List<String> features(HttpServletRequest request, MobileSettings.Config config, Set<String> scopes) {
        if (config.clinical() && maintenance.blocksClinicalAccess(request)) {
            return scopes.contains("profile.read") ? List.of("profile.read") : List.of();
        }
        return clinical.features(config, scopes);
    }

    private static Object methodNotAllowed(HttpServletResponse res, String allow) {
        res.setHeader("Allow", allow);
        throw new MobileError(405, "method_not_allowed");
    }
}

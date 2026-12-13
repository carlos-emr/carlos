/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.utility.AsciiStrings;
import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.ResponseDefaultsFilter;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.LogManager;
import org.owasp.csrfguard.CsrfGuard;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationException;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Staff-only forms, after CSRFGuard, LoginFilter, facility selection and LoggedInUserFilter. */
@Component("mobileStaff")
public class MobileStaff extends OncePerRequestFilter {
    private final MobileSettings settings;
    private final MobileGrantsService grants;
    private final MobileAdministrationService admin;

    /** Connects the staff-only consent and administration pages to their transactional services. */
    public MobileStaff(MobileSettings settings, MobileGrantsService grants, MobileAdministrationService admin) {
        this.settings = settings;
        this.grants = grants;
        this.admin = admin;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws IOException, ServletException {
        res.setHeader("Cache-Control", "no-store");
        res.setHeader("Referrer-Policy", "no-referrer");
        res.setHeader("X-Frame-Options", "DENY");
        res.setContentType("text/html;charset=UTF-8");
        try {
            if (!settings.enabled()) throw new MobileError(404, "not_found");
            var staff = LoggedInInfo.getLoggedInInfoFromSession(req);
            if (staff == null || staff.getLoggedInSecurity() == null || staff.getCurrentFacility() == null) {
                throw new MobileError(403, "forbidden");
            }
            if (!Set.of("GET", "POST").contains(req.getMethod())) throw new MobileError(405, "method_not_allowed");
            csrf(req);
            boolean consent = MobileBrowser.CONSENT.equals(ContainerRequestPath.of(req));
            if (consent) {
                if (consent(req, res, staff)) {
                    req.getRequestDispatcher("/WEB-INF/jsp/mobile/consent.jsp").forward(req, res);
                } else if (req.getAttribute("mobileDeniedReturn") != null) {
                    req.getRequestDispatcher("/WEB-INF/jsp/mobile/denied.jsp").forward(req, res);
                }
            } else if (manage(req, res, staff)) {
                req.getRequestDispatcher("/WEB-INF/jsp/mobile/admin.jsp").forward(req, res);
            }
        } catch (MobileError failure) {
            res.setStatus(failure.status);
            String message = "invalid_assignment".equals(failure.code)
                    ? message(req, "mobile.admin.msgInvalid")
                    : failure.code;
            res.getWriter().write(SafeEncode.forHtmlContent(message));
        } catch (DuplicateKeyException duplicate) {
            res.setStatus(409);
            res.getWriter().write(SafeEncode.forHtmlContent(message(req, "mobile.admin.msgDuplicate")));
        } catch (RuntimeException failure) {
            LogManager.getLogger(MobileStaff.class).error("Mobile staff operation failed ({})", failure.getClass().getName());
            res.setStatus(503);
            res.getWriter().write(SafeEncode.forHtmlContent(message(req, "mobile.admin.msgUnavailable")));
        }
    }

    private static String message(HttpServletRequest request, String key) {
        try {
            return java.util.ResourceBundle.getBundle("oscarResources", request.getLocale()).getString(key);
        } catch (java.util.MissingResourceException missing) {
            return java.util.ResourceBundle.getBundle("oscarResources", java.util.Locale.ENGLISH).getString(key);
        }
    }

    /** Complete only the initiating attempt before the unusable staff session is discarded. */
    public void denyMissingFacility(HttpServletRequest request, HttpServletResponse response, LoggedInInfo staff)
            throws IOException {
        String id = MobileBrowser.current(request);
        if (id == null) throw new MobileError(400, "invalid_request");
        var config = settings.read();
        var decision = grants.decide(id, config, staff, false);
        MobileBrowser.consume(request.getSession(false), id);
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("X-Frame-Options", "DENY");
        request.setAttribute("mobileDeniedReturn", new MobileRedirect(config).denial(decision.state()));
        try {
            request.getRequestDispatcher("/WEB-INF/jsp/mobile/denied.jsp").forward(request, response);
        } catch (ServletException failure) {
            throw new IOException("Mobile denial page unavailable", failure);
        }
    }

    private static void csrf(HttpServletRequest req) {
        var guard = CsrfGuard.getInstance();
        if (!guard.isEnabled()) throw new MobileError(503, "csrf_unavailable");
        var session = guard.getLogicalSessionExtractor().extract(req);
        String token = session == null ? null : guard.getTokenService().getMasterToken(session.getKey());
        if (token == null || token.isBlank()) throw new MobileError(503, "csrf_unavailable");
        if ("POST".equals(req.getMethod()) && !MobileProof.matches(token, req.getParameter(guard.getTokenName()))) {
            throw new MobileError(403, "invalid_csrf");
        }
    }

    private boolean consent(HttpServletRequest req, HttpServletResponse res, LoggedInInfo staff) {
        var config = settings.read();
        boolean post = "POST".equals(req.getMethod());
        String id = MobileBrowser.handle(req, "request");
        if (id == null) throw new MobileError(400, "invalid_request");
        var flow = grants.pending(id, config);
        boolean same = MobileIdentity.matches(flow.device(), staff) && MobileBrowser.verified(staff);
        String displayName = same ? MobileIdentity.displayName(staff) : null;
        if (!post && displayName != null) {
            // Chromium applies this form's policy to the POST's 303 destination as well.
            var callback = URI.create(config.redirect());
            res.setHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER,
                    ResponseDefaultsFilter.BASELINE_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION
                            + "; form-action 'self' https://" + callback.getRawAuthority());
            req.setAttribute("mobileClient", MobileSettings.CLIENT);
            req.setAttribute("mobileProvider", displayName);
            req.setAttribute("mobileFacility", staff.getCurrentFacility().getName());
            req.setAttribute("mobileScopes", flow.scopes().stream().sorted().toList());
            req.setAttribute("mobileRequest", id);
            return true;
        }
        var result = grants.decide(id, config, staff, displayName != null && post && "approve".equals(req.getParameter("decision")));
        MobileBrowser.consume(req.getSession(false), id);
        var handler = new MobileRedirect(config);
        var principal = UsernamePasswordAuthenticationToken.authenticated(staff.getLoggedInSecurity().getId(), null, List.of());
        if (result.code() == null) {
            deny(req, res, config, result.state(), "access_denied");
        } else {
            var success = new OAuth2AuthorizationCodeRequestAuthenticationToken(config.issuer() + "/oauth2/authorize",
                    MobileSettings.CLIENT, principal, result.code(), config.redirect(), result.state(), result.scopes());
            handler.onAuthenticationSuccess(req, res, success);
        }
        return false;
    }

    static void deny(HttpServletRequest req, HttpServletResponse res, MobileSettings.Config config, String state, String error) {
        var request = new OAuth2AuthorizationCodeRequestAuthenticationToken(config.issuer() + "/oauth2/authorize",
                MobileSettings.CLIENT, UsernamePasswordAuthenticationToken.unauthenticated("request", null),
                config.redirect(), state, Set.of(), Map.of());
        new MobileRedirect(config).onAuthenticationFailure(req, res,
                new OAuth2AuthorizationCodeRequestAuthenticationException(new OAuth2Error(error), request));
    }

    private boolean manage(HttpServletRequest req, HttpServletResponse res, LoggedInInfo staff) {
        if ("POST".equals(req.getMethod())) {
            String operation = required(req, "operation");
            if ("enrol".equals(operation)) {
                if (!"verified".equals(req.getParameter("verified"))) throw new MobileError(400, "verify_key");
                settings.read().requireContext(req.getContextPath());
                admin.enrol(staff, required(req, "key"), number(req, "login"), required(req, "provider"), number(req, "facility"));
            } else {
                admin.revoke(staff, operation, "client".equals(operation) ? MobileSettings.CLIENT : required(req, "ref"));
            }
            res.setStatus(303);
            res.setHeader("Location", ContainerRequestPath.localPath(req, "/admin/mobile"));
            return false;
        }
        var dashboard = admin.dashboard(staff, req.getContextPath());
        req.setAttribute("mobileRegistration", dashboard.registration().name());
        req.setAttribute("mobileIssuance", dashboard.issuance());
        req.setAttribute("mobileEnrolment", dashboard.enrolmentAllowed());
        var rows = dashboard.rows().stream().map(row -> {
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("login", row.login());
            fields.put("provider", row.provider());
            fields.put("facility", row.facility());
            fields.put("status", row.status());
            fields.put("expires", Instant.ofEpochSecond(row.expires()).toString());
            fields.put("key", row.key());
            fields.put("assignment", row.assignment());
            fields.put("deviceReference", row.key().substring(0, 12));
            if (row.grant() != null) {
                fields.put("grant", row.grant());
                fields.put("reference", MobileProof.digest(row.grant()).substring(0, 12));
                fields.put("issued", Instant.ofEpochSecond(row.issued()).toString());
                fields.put("scopes", row.scopes());
                fields.put("grantExpiry", Instant.ofEpochSecond(row.grantExpiry()).toString());
            }
            return fields;
        }).toList();
        req.setAttribute("mobileRows", rows);
        return true;
    }

    private static String required(HttpServletRequest req, String name) {
        String value = req.getParameter(name);
        if (value == null || value.isBlank() || value.length() > 64 || req.getParameterValues(name).length != 1) {
            throw new MobileError(400, "invalid_request");
        }
        return value;
    }

    static int number(HttpServletRequest req, String name) {
        Integer id = AsciiStrings.positiveId(required(req, name));
        if (id == null) throw new MobileError(400, "invalid_request");
        return id;
    }
}

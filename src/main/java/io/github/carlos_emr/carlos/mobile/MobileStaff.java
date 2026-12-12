/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.FilterChain;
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
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Staff-only forms, after CSRFGuard, LoginFilter, facility selection and LoggedInUserFilter. */
@Component("mobileStaff")
public class MobileStaff extends OncePerRequestFilter {
    private final MobileSettings settings;
    private final MobileGrants grants;
    private final MobileAdministration admin;

    public MobileStaff(MobileSettings settings, MobileGrants grants, MobileAdministration admin) {
        this.settings = settings;
        this.grants = grants;
        this.admin = admin;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws IOException {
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
            String csrf = csrf(req);
            String page = MobileBrowser.CONSENT.equals(ContainerRequestPath.of(req))
                    ? consent(req, res, staff, csrf) : manage(req, res, staff, csrf);
            if (page != null) res.getWriter().write("<!doctype html><html lang=\"en\"><meta charset=\"utf-8\">"
                    + "<title>CARLOS Mobile</title><body><main><h1>CARLOS Mobile</h1>" + page + "</main></body></html>");
        } catch (MobileError failure) {
            res.setStatus(failure.status);
            res.getWriter().write(html(failure.code));
        } catch (DuplicateKeyException duplicate) {
            res.setStatus(409);
            res.getWriter().write("Device already enrolled. Revoke the old assignment first.");
        } catch (RuntimeException failure) {
            LogManager.getLogger(MobileStaff.class).error("Mobile staff operation failed ({})", failure.getClass().getName());
            res.setStatus(503);
            res.getWriter().write("Mobile service unavailable. Check configuration, storage and audit.");
        }
    }

    private static String csrf(HttpServletRequest req) {
        var guard = CsrfGuard.getInstance();
        if (!guard.isEnabled()) throw new MobileError(503, "csrf_unavailable");
        var session = guard.getLogicalSessionExtractor().extract(req);
        String token = session == null ? null : guard.getTokenService().getMasterToken(session.getKey());
        if (token == null || token.isBlank()) throw new MobileError(503, "csrf_unavailable");
        if ("POST".equals(req.getMethod()) && !MobileProof.matches(token, req.getParameter(guard.getTokenName()))) {
            throw new MobileError(403, "invalid_csrf");
        }
        return hidden(guard.getTokenName(), token);
    }

    private String consent(HttpServletRequest req, HttpServletResponse res, LoggedInInfo staff, String csrf) {
        var config = settings.read();
        var ids = MobileBrowser.pending(req.getSession(false));
        boolean post = "POST".equals(req.getMethod());
        String id = req.getParameter("request");
        if (!post && id == null && !ids.isEmpty()) id = ids.getLast();
        if (id == null || !ids.contains(id)) throw new MobileError(400, "invalid_request");
        var flow = grants.pending(id, config);
        boolean same = MobileIdentity.matches(flow.device(), staff);
        if (!post && same) {
            return "<p>Allow <strong>" + MobileSettings.CLIENT + "</strong> to access CARLOS as "
                    + html(staff.getLoggedInProvider().getFormattedName()) + " at " + html(staff.getCurrentFacility().getName())
                    + "?</p><p>Read permissions for up to 15 minutes</p><ul>"
                    + flow.scopes().stream().sorted().map(s -> "<li>" + html(s) + "</li>").reduce("", String::concat)
                    + "</ul><form method=\"post\" action=\"" + html(req.getContextPath() + MobileBrowser.CONSENT) + "\">"
                    + csrf + hidden("request", id) + "<button name=\"decision\" value=\"deny\">Deny</button> "
                    + "<button name=\"decision\" value=\"approve\">Approve</button></form>";
        }
        var result = grants.decide(id, config, staff, post && "approve".equals(req.getParameter("decision")));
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
        return null;
    }

    static void deny(HttpServletRequest req, HttpServletResponse res, MobileSettings.Config config, String state, String error) {
        var request = new OAuth2AuthorizationCodeRequestAuthenticationToken(config.issuer() + "/oauth2/authorize",
                MobileSettings.CLIENT, UsernamePasswordAuthenticationToken.unauthenticated("request", null),
                config.redirect(), state, Set.of(), Map.of());
        new MobileRedirect(config).onAuthenticationFailure(req, res,
                new OAuth2AuthorizationCodeRequestAuthenticationException(new OAuth2Error(error), request));
    }

    private String manage(HttpServletRequest req, HttpServletResponse res, LoggedInInfo staff, String csrf) {
        if ("POST".equals(req.getMethod())) {
            String operation = req.getParameter("operation");
            if ("enrol".equals(operation)) {
                if (!"verified".equals(req.getParameter("verified"))) throw new MobileError(400, "verify_key");
                admin.enrol(staff, required(req, "key"), number(req, "login"), required(req, "provider"), number(req, "facility"));
            } else {
                admin.revoke(staff, required(req, "operation"), required(req, "ref"));
            }
            res.setStatus(303);
            res.setHeader("Location", ContainerRequestPath.localPath(req, "/admin/mobile"));
            return null;
        }
        var rows = admin.list(staff);
        StringBuilder out = new StringBuilder("""
                <h2>Enrol a device</h2><p>Verify the clinician and compare the device thumbprint in person.
                The assignment expires after 90 days. Enrolling enables the registered public client.</p>
                <form method="post">
                <label>Login ID <input name="login" required></label>
                <label>Provider number <input name="provider" required></label>
                <label>Facility ID <input name="facility" required></label>
                <label>SHA-256 public key thumbprint <input name="key" required maxlength="43"></label>
                <label><input type="checkbox" name="verified" value="verified" required> I verified this key</label>
                <button name="operation" value="enrol">Enrol</button>
                """).append(csrf).append("</form><h2>Device assignments and grants</h2>");
        for (var row : rows) {
            out.append("<section><p>Login ").append(row.login()).append(" / provider ").append(html(row.provider()))
                    .append(" / facility ").append(row.facility()).append(" / ").append(row.active() ? "Active" : "Pending")
                    .append(" until ").append(Instant.ofEpochSecond(row.expires())).append("</p><code>")
                    .append(html(row.key())).append("</code>").append(revoke(csrf, "device", row.key()));
            if (row.grant() != null) out.append("Grant expires ").append(Instant.ofEpochSecond(row.grantExpiry()))
                    .append(revoke(csrf, "grant", row.grant()));
            out.append("</section>");
        }
        return out.append("<h2>Disable carlos-mobileapp and remove all assignments</h2>")
                .append(revoke(csrf, "client", MobileSettings.CLIENT)).toString();
    }

    private static String required(HttpServletRequest req, String name) {
        String value = req.getParameter(name);
        if (value == null || value.isBlank() || value.length() > 64 || req.getParameterValues(name).length != 1) {
            throw new MobileError(400, "invalid_request");
        }
        return value;
    }

    private static int number(HttpServletRequest req, String name) {
        String value = required(req, name);
        if (!value.matches("[0-9]{1,9}")) throw new MobileError(400, "invalid_request");
        return Integer.parseInt(value);
    }

    private static String revoke(String csrf, String kind, String ref) {
        return "<form method=\"post\">" + csrf + hidden("ref", ref)
                + "<button name=\"operation\" value=\"" + kind + "\">Revoke " + kind + "</button></form>";
    }

    private static String hidden(String name, String value) {
        return "<input type=\"hidden\" name=\"" + html(name) + "\" value=\"" + html(value) + "\">";
    }

    private static String html(String value) {
        return SafeEncode.forHtmlAttribute(value);
    }
}

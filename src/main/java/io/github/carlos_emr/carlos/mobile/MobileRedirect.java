/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Validated OAuth 2.0 authorization callback builder (RFC 6749 + RFC 9207 {@code iss}).
 * Emits only query parameters against the clinic's single configured HTTPS redirect URI.
 */
final class MobileRedirect {
    private static final Set<String> CALLBACK_ERRORS = Set.of(
            "access_denied", "invalid_scope", "unsupported_response_type", "temporarily_unavailable");

    private final MobileSettings.Config config;

    MobileRedirect(MobileSettings.Config config) {
        this.config = config;
    }

    /** Sends a 303 redirect carrying an authorization code, state and issuer. */
    void sendCode(HttpServletResponse response, String state, String code) {
        if (code == null || code.isBlank() || !validState(state)) {
            throw new MobileError(400, "invalid_request");
        }
        send(response, callback("code", code, state));
    }

    /**
     * Emits an allowlisted OAuth error to the registered callback. When reached on a GET to
     * {@code /oauth2/consent} (e.g., redirected from a login POST), sets
     * {@code mobileDeniedReturn} so {@link MobileStaff} finishes the denial in a fresh document
     * before returning to the external callback origin.
     */
    void sendError(HttpServletRequest request, HttpServletResponse response, String state, String error) {
        if (!validState(state)) {
            throw new MobileError(400, "invalid_request");
        }
        String code = error != null && CALLBACK_ERRORS.contains(error) ? error : "invalid_request";
        String target = callback("error", code, state);
        if (request != null && "GET".equals(request.getMethod())
                && MobileBrowser.CONSENT.equals(ContainerRequestPath.of(request))) {
            request.setAttribute("mobileDeniedReturn", target);
            return;
        }
        send(response, target);
    }

    // Both callers use callback(), which encodes each value against the configured destination.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "MobileSettings validates the clinic's fixed HTTPS callback. No request URI selects the target.")
    private static void send(HttpServletResponse response, String target) {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", target);
    }

    private String callback(String name, String value, String state) {
        return config.redirect() + "?" + name + "=" + encode(value)
                + "&state=" + encode(state) + "&iss=" + encode(config.issuer());
    }

    /** RFC 6749 Appendix A.5 permits 0x20-0x7E (VSCHAR including ASCII space) in state. */
    static boolean validState(String state) {
        return state != null && state.matches("[ -~]{1,512}");
    }

    private static String encode(String value) {
        // RFC 3986 query percent-encoding preserves internal spaces cleanly across clients.
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}

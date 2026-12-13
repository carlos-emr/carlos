/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationException;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationToken;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/** RFC 9207, including protocol errors. Only a configured callback can receive a response. */
final class MobileRedirect implements AuthenticationSuccessHandler, AuthenticationFailureHandler {
    private final MobileSettings.Config config;

    MobileRedirect(MobileSettings.Config config) {
        this.config = config;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
            Authentication authentication) {
        var success = (OAuth2AuthorizationCodeRequestAuthenticationToken) authentication;
        redirect(response, location(success, "code", success.getAuthorizationCode().getTokenValue()));
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException exception) {
        var failure = (OAuth2AuthorizationCodeRequestAuthenticationException) exception;
        OAuth2Error error = failure.getError();
        String code = Set.of("access_denied", "invalid_scope", "unsupported_response_type",
                "temporarily_unavailable").contains(error.getErrorCode()) ? error.getErrorCode() : "invalid_request";
        String target = location(failure.getAuthorizationCodeRequestAuthentication(), "error", code);
        // A login or facility POST can reach this GET by redirection. Chromium applies the
        // submitting page's same-origin form policy until a new document has loaded.
        if ("GET".equals(request.getMethod()) && MobileBrowser.CONSENT.equals(ContainerRequestPath.of(request))) {
            request.setAttribute("mobileDeniedReturn", target);
            return;
        }
        redirect(response, target);
    }

    private static void redirect(HttpServletResponse response, String target) {
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", target);
    }

    private String location(OAuth2AuthorizationCodeRequestAuthenticationToken token, String name, String value) {
        if (token == null || !MobileSettings.CLIENT.equals(token.getClientId())
                || !config.redirect().equals(token.getRedirectUri()) || !validState(token.getState())) {
            throw new MobileError(400, "invalid_request");
        }
        return callback(name, value, token.getState());
    }

    String denial(String state) {
        if (!validState(state)) throw new MobileError(400, "invalid_request");
        return callback("error", "access_denied", state);
    }

    private String callback(String name, String value, String state) {
        return config.redirect() + "?" + name + "=" + encode(value)
                + "&state=" + encode(state) + "&iss=" + encode(config.issuer());
    }

    static boolean validState(String state) {
        return state != null && state.matches("[!-~]{1,512}");
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}

/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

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
        redirect(response, success, "code", success.getAuthorizationCode().getTokenValue());
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException exception) {
        var failure = (OAuth2AuthorizationCodeRequestAuthenticationException) exception;
        OAuth2Error error = failure.getError();
        String code = Set.of("access_denied", "invalid_scope", "unsupported_response_type",
                "temporarily_unavailable").contains(error.getErrorCode()) ? error.getErrorCode() : "invalid_request";
        redirect(response, failure.getAuthorizationCodeRequestAuthentication(), "error", code);
    }

    private void redirect(HttpServletResponse response, OAuth2AuthorizationCodeRequestAuthenticationToken token,
                          String name, String value) {
        if (token == null || !MobileSettings.CLIENT.equals(token.getClientId())
                || !config.redirect().equals(token.getRedirectUri()) || !validState(token.getState())) {
            throw new MobileError(400, "invalid_request");
        }
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", config.redirect() + "?" + name + "=" + encode(value)
                + "&state=" + encode(token.getState()) + "&iss=" + encode(config.issuer()));
    }

    static boolean validState(String state) {
        return state != null && state.matches("[!-~]{1,512}");
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}

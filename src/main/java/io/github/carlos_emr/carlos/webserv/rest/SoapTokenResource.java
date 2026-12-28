/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.carlos.webserv.SoapTokenService;
import io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Session-authenticated revocation; the OAuth policy explicitly blocks this account-security operation. */
@Component
@RequestMapping("/soapTokens")
public class SoapTokenResource extends AbstractServiceImpl {
    private final SoapTokenService tokens;
    private final String configuredRevocationOrigin;

    @Autowired
    public SoapTokenResource(SoapTokenService tokens,
            @org.springframework.beans.factory.annotation.Value("${soap.token.revoke.origin:}") String configuredRevocationOrigin) {
        this.tokens = tokens;
        this.configuredRevocationOrigin = configuredRevocationOrigin;
    }
    private java.net.URI allowedOrigin;

    @jakarta.annotation.PostConstruct
    public void configureRevocationOrigin() {
        allowedOrigin = null;
        if (configuredRevocationOrigin == null || configuredRevocationOrigin.isEmpty()) return;
        try { allowedOrigin = parseOrigin(configuredRevocationOrigin); }
        catch (IllegalArgumentException _) {
            throw new IllegalStateException("soap.token.revoke.origin must be one absolute HTTP(S) origin without a path");
        }
    }

    @DeleteMapping
    public ResponseEntity<Void> revoke(
            @RequestParam(value = "securityId", required = false) Integer securityId,
            @RequestHeader(value = "X-Carlos-Token-Action", required = false) String intent,
            @RequestHeader(value = "Origin", required = false) String origin) {
        // The existing /ws/* CSRF exemption also covers session REST. Require explicit non-form intent
        // and reject cross-origin browser requests even if a deployment adds permissive CORS headers.
        if (!"revoke".equals(intent)) throw new RestBadRequestException("Explicit token revocation intent is required");
        if (origin != null && !sameOrigin(origin)) throw new RestForbiddenException();
        var actor = getLoggedInInfo();
        if (actor == null || actor.getLoggedInSecurity() == null) {
            throw new SecurityException("SOAP token revocation is not authorized");
        }
        Integer target = securityId == null ? actor.getLoggedInSecurity().getId() : securityId;
        tokens.revokeAll(actor, target);
        return ResponseEntity.noContent().build();
    }
    private boolean sameOrigin(String origin) {
        if (allowedOrigin == null) return false;
        try {
            java.net.URI uri = parseOrigin(origin);
            return io.github.carlos_emr.carlos.utility.AsciiStrings.equalsIgnoreCase(uri.getHost(), allowedOrigin.getHost())
                    && io.github.carlos_emr.carlos.utility.AsciiStrings.equalsIgnoreCase(uri.getScheme(), allowedOrigin.getScheme())
                    && effectivePort(uri) == effectivePort(allowedOrigin);
        } catch (IllegalArgumentException _) { return false; }
    }

    private static java.net.URI parseOrigin(String value) {
        java.net.URI uri = java.net.URI.create(value);
        if (uri.getHost() == null || !(io.github.carlos_emr.carlos.utility.AsciiStrings.equalsIgnoreCase("https", uri.getScheme())
                || io.github.carlos_emr.carlos.utility.AsciiStrings.equalsIgnoreCase("http", uri.getScheme()))
                || uri.getPort() == 0 || uri.getPort() > 65535 || uri.getPort() < -1
                || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                || (uri.getRawPath() != null && !uri.getRawPath().isEmpty())) {
            throw new IllegalArgumentException("Invalid origin");
        }
        return uri;
    }
    private static int effectivePort(java.net.URI uri) {
        if (uri.getPort() != -1) return uri.getPort();
        return io.github.carlos_emr.carlos.utility.AsciiStrings.equalsIgnoreCase("https", uri.getScheme()) ? 443 : 80;
    }
}

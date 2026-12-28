/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * 
 * Migrated from Apache CXF to ScribeJava OAuth1 implementation.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

/**
 * File: OscarRequestTokenService.java
 *
 * Purpose:
 *   OAuth 1.0a Request Token endpoint (CXF JAX-RS) served at /ws/oauth/initiate.
 *   Issues temporary request tokens after validating the client and signature.
 *
 * Responsibilities:
 *   • Parse OAuth params from Authorization/query/form via OAuth1ParamParser.
 *   • Verify signature (HMAC-SHA1/HMAC-SHA256) with OAuth1SignatureVerifier on the INITIATE leg.
 *   • Create and persist a RequestToken; return form-encoded response per RFC 5849.
 *
 * Context / Why Changed:
 *   Migrated from CXF OAuth/SOAP wiring to explicit JAX-RS + ScribeJava-style
 *   verification to match /ws/oauth/* without refactoring existing REST.
 *
 * Dependencies:
 *   • OscarOAuthDataProvider (client & token storage)
 *   • OAuth1ParamParser (normalized params)
 *   • OAuth1SignatureVerifier (crypto & checks)
 *
 * Notes:
 *   • Keep host/port/scheme consistent across the flow to avoid base-string mismatches.
 *   • Response body fields: oauth_token, oauth_token_secret, oauth_callback_confirmed=true.
 *   • Do not log secrets; log high-level failures only.
 */

package io.github.carlos_emr.carlos.login;

import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Leg;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Request;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1SignatureVerifier;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Exception;
import io.github.carlos_emr.carlos.webserv.oauth.OAuthScopeEnforcement;
import io.github.carlos_emr.carlos.webserv.oauth.OAuthScopes;
import io.github.carlos_emr.carlos.webserv.oauth.Client;
import io.github.carlos_emr.carlos.webserv.oauth.RequestTokenRegistration;
import io.github.carlos_emr.carlos.webserv.oauth.RequestToken;
import io.github.carlos_emr.carlos.webserv.oauth.util.OAuth1ParamParser;

import io.github.carlos_emr.carlos.webserv.rest.RestRequestContext;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;

public class OscarRequestTokenService {

    private final OscarOAuthDataProvider dataProvider;
    private final OAuth1ParamParser parser;

    @Resource
    private OAuth1SignatureVerifier verifier;

    public OscarRequestTokenService(OscarOAuthDataProvider dataProvider,
                                    OAuth1ParamParser parser) {
        this.dataProvider = dataProvider;
        this.parser = parser;
    }

    // Support POST
    @PostMapping(value = "/initiate", produces = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<String> initiatePost(HttpServletRequest req) {
        HttpServletRequest active = RestRequestContext.current();
        return doInitiate(active != null ? active : req);
    }

    private ResponseEntity<String> doInitiate(HttpServletRequest req) {
        OAuth1Request oreq = parser.parseFromRequest(req);
        java.util.Map<String, String> decoded = io.github.carlos_emr.carlos.webserv.oauth.util.OAuthRequestParser
                .isOAuth1Request(req)
                ? io.github.carlos_emr.carlos.webserv.oauth.util.OAuthRequestParser.extractOAuthParameters(req)
                : java.util.Map.of();
        String consumerKey = decoded.getOrDefault("oauth_consumer_key", oreq.consumerKey);

        Client client = dataProvider.getClient(consumerKey);
        if (client == null) {
            throw new OAuth1Exception(401, "invalid_signature");
        }

        AppOAuth1Config cfg = new AppOAuth1Config();
        cfg.setConsumerKey(client.getConsumerKey());
        cfg.setConsumerSecret(client.getSecret());
        cfg.setApplicationURI(req.getRequestURL().toString());
        try {
            verifier.verifySignature(req, cfg, OAuth1Leg.INITIATE);
        } catch (IllegalArgumentException _) {
            throw new OAuth1Exception(401, "invalid_signature");
        }

        RequestTokenRegistration reg = new RequestTokenRegistration(client);
        reg.setCallback(resolveCallbackToStore(client, decoded.getOrDefault("oauth_callback", oreq.callback)));

        // OAuth1ParamParser leaves a query-string scope percent-encoded (it only maps '+' to a space;
        // a header scope arrives decoded), so "demographic.read%20provider.read" would read as one unknown scope and,
        // under enforcement (#4419), refuse every multi-scope request. Scopes are plain ASCII
        // tokens, so one percent-decode is safe whichever source the value came from.
        // OAuthScopes.parseScopeString decodes once and drops empty tokens, so stray whitespace is not
        // rejected as an unknown scope; the interceptor reads stored scopes with the same helper.
        String[] requestedScopes = OAuthScopes.parseScopeString(oreq.scopesCsv).toArray(new String[0]);
        validateRequestedScopes(requestedScopes);
        if (requestedScopes.length > 0) {
            reg.setScopes(requestedScopes);
        }
        RequestToken rt = dataProvider.createRequestToken(reg);

        String body = "oauth_token=" + enc(rt.getTokenKey())
                    + "&oauth_token_secret=" + enc(rt.getTokenSecret())
                    + "&oauth_callback_confirmed=true";

        return ResponseEntity.ok().contentType(MediaType.APPLICATION_FORM_URLENCODED).body(body);
    }
    
    /**
     * Validates the scopes requested at {@code /initiate} against the recognised vocabulary (issue #3083).
     *
     * <p>When scope enforcement is enabled, a request token may only be issued for known
     * {@code <domain>.read}/{@code <domain>.write} scopes, and at least one scope must be requested; this
     * stops arbitrary/meaningless scope strings (and empty grants that later read as "full access") from
     * being persisted onto a token. Enforcement is off unless an operator turns it on
     * ({@link OAuthScopeEnforcement}, #4419); while it is off this is a no-op.
     *
     * @throws OAuth1Exception 400 {@code invalid_scope} if no scopes are requested or any requested scope
     *                         is outside the vocabulary
     */
    private static void validateRequestedScopes(String[] scopes) {
        if (!OAuthScopeEnforcement.isEnabled()) {
            return;
        }
        if (scopes == null || scopes.length == 0) {
            throw new OAuth1Exception(400, "invalid_scope");
        }
        for (String scope : scopes) {
            if (!OAuthScopes.isKnownScope(scope)) {
                throw new OAuth1Exception(400, "invalid_scope");
            }
        }
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static String resolveCallbackToStore(Client client, String cbRaw) {
        if (isOutOfBandCallback(cbRaw)) {
            return "oob";
        }
        if (cbRaw != null && !cbRaw.isEmpty()) {
            return normalizeUrl(cbRaw);
        }
        String registeredCallback = client.getCallbackUri();
        return isOutOfBandCallback(registeredCallback) ? "oob" : normalizeUrl(registeredCallback);
    }

    private static String normalizeUrl(String url) {
        if (url == null || url.isEmpty()) {
            return url;
        }
        return OscarOAuthDataProvider.normalizeCallbackUri(url);
    }

    private static boolean isOutOfBandCallback(String callback) {
        return callback != null && toAsciiLowerCase(callback).equals("oob");
    }

    private static String toAsciiLowerCase(String value) {
        StringBuilder lowered = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            lowered.append(c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c);
        }
        return lowered.toString();
    }

}

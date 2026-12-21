/**
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 */
/**
 * Purpose: Extract and normalize OAuth 1.0a parameters from HttpServletRequest.
 * Responsibilities:
 *   • Read the protocol fields through OAuthRequestParser, the parser the signature
 *     verifier uses, so both always agree on consumer, token and verifier.
 *   • Build an OAuth1Request.
 * Why changed/added: Separate parsing from business logic to make signature verification
 * deterministic and unit-testable during the CXF→ScribeJava migration.
 * Notes:
 *   • Do not mutate the request; no logging of secrets.
 *   • Validate required fields (consumer key, signature method, nonce, timestamp).
 */

/**
 * File: OAuth1ParamParser.java
 *
 * Purpose:
 *   Centralized parser for OAuth 1.0a HTTP request parameters. Ensures that
 *   parsing, normalization, and validation of OAuth inputs are consistent
 *   across all endpoints.
 *
 * Responsibilities:
 *   • Extract OAuth parameters from Authorization header, query string, and
 *     application/x-www-form-urlencoded request bodies.
 *   • Normalize values (trim quotes, decode where applicable) and preserve
 *     them in an immutable OAuth1Request object.
 *   • Validate presence of required fields (consumer key, signature,
 *     signature method, timestamp, nonce).
 *   • Provide a clean separation of concerns so signature verification logic
 *     is deterministic and unit-testable.
 *
 * Context / Why Added:
 *   Introduced during the CXF → ScribeJava migration to decouple low-level
 *   request parsing from signature verification and controller logic. This
 *   makes OAuth request handling more predictable and easier to test.
 *
 * Notes:
 *   • oauth_* fields (consumer key, token, verifier, signature, method,
 *     timestamp, nonce, callback) come only from
 *     OAuthRequestParser.extractOAuthParameters: first OAuth Authorization
 *     header, case-insensitive scheme, values percent-decoded once, first
 *     occurrence wins, then query/form values for names the header lacks.
 *     Two parsers with different precedence once let an endpoint read a value
 *     the signature did not cover.
 *   • Non-oauth query and form parameters (for example the non-standard
 *     "scope") keep their earlier handling: raw query values with only '+'
 *     mapped to a space, then form-body values. A "scope" sent in the
 *     Authorization header arrives already decoded; scopes are plain ASCII
 *     tokens, so OAuthScopes.parseScopeString's own decode leaves it intact.
 *   • Does not mutate the underlying HttpServletRequest.
 *   • Does not log secrets or sensitive parameters.
 *   • Endpoint-specific validations (e.g., token presence, callback rules)
 *     are handled downstream.
 */


package io.github.carlos_emr.carlos.webserv.oauth.util;

import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Exception;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Request;
import org.springframework.stereotype.Component;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.*;

@Component
public class OAuth1ParamParser {

    public OAuth1Request parseFromRequest(HttpServletRequest req) {
        OAuth1Request r = new OAuth1Request();
        r.method = req.getMethod();

        // base URL without query
        URI u = URI.create(req.getRequestURL().toString());
        int port = u.getPort();
        boolean defaultPort = (u.getScheme().equals("http") && port == 80) || (u.getScheme().equals("https") && port == 443);
        String hostPort = defaultPort || port == -1 ? u.getHost() : (u.getHost() + ":" + port);
        r.urlBase = u.getScheme() + "://" + hostPort + u.getPath();

        // 1) Protocol parameters, exactly as the signature verifier reads them (header first, then
        //    query/form oauth_* values for names the header lacks; decoded once; first value wins).
        Map<String, String> oauth = OAuthRequestParser.extractOAuthParameters(req);
        oauth.forEach(r::addParam);

        // 2) Non-oauth query params
        if (req.getQueryString() != null) {
            for (String qp : req.getQueryString().split("&")) {
                if (qp.isEmpty()) continue;
                String[] kv = qp.split("=", 2);
                String k = decode(kv[0]);
                if (k.startsWith("oauth_")) continue;
                r.addParam(k, kv.length > 1 ? decode(kv[1]) : "");
            }
        }

        // 3) Non-oauth body params for x-www-form-urlencoded
        if (OAuthRequestParser.isFormUrlEncoded(req.getContentType())) {
            req.getParameterMap().forEach((k, arr) -> {
                if (k.startsWith("oauth_")) return;
                for (String v : arr) r.addParam(k, v);
            });
        }

        // lift common oauth_* fields from the shared parser only
        r.signature       = oauth.get("oauth_signature");
        r.signatureMethod = oauth.get("oauth_signature_method");
        r.consumerKey     = oauth.get("oauth_consumer_key");
        r.token           = oauth.get("oauth_token");
        r.timestamp       = oauth.get("oauth_timestamp");
        r.nonce           = oauth.get("oauth_nonce");
        r.callback        = oauth.get("oauth_callback");
        r.verifier        = oauth.get("oauth_verifier");
        r.scopesCsv       = first(r.params.get("scope")); // if your clients send it

        // minimal required checks (endpoint-specific checks are done in controllers)
        if (r.consumerKey == null || r.signature == null || r.signatureMethod == null
                || r.timestamp == null || r.nonce == null) {
            throw new OAuth1Exception(400, "invalid_oauth_parameters");
        }
        return r;
    }

    private static String first(List<String> v) { return (v == null || v.isEmpty()) ? null : v.get(0); }
    private static String decode(String s) { return s.replace("+", " "); } // let container handle full decode
}

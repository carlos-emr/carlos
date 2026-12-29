/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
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
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 */
/**
 * File: AccessTokenResource.java
 *
 * Purpose:
 *   JAX-RS resource handling the OAuth 1.0a "access token" exchange step
 *   (request token → access token). Implements the server-side logic
 *   required by RFC 5849 Section 2.3.
 *
 * Responsibilities:
 *   • Parse the incoming OAuth1 request using OAuth1ParamParser.
 *   • Verify the request signature first (ACCESS_TOKEN leg: signed with the
 *     secret of a request token issued to this consumer), then check the
 *     request token and, in constant time, its verifier.
 *   • Delegate token issuance to the OscarOAuthDataProvider.
 *   • Return a form-encoded access token response containing
 *     oauth_token and oauth_token_secret.
 *
 * Context / Why Added:
 *   Part of the CXF → ScribeJava migration. This explicit resource class
 *   replaces CXF’s built-in OAuth handlers with a more transparent,
 *   testable implementation.
 *
 * Notes:
 *   • Every refused exchange answers the same 401 body, token_request_rejected:
 *     an unknown consumer, a bad signature, another consumer's or an unknown
 *     request token and a wrong verifier are indistinguishable to the caller. The specific reason goes to the server log at WARN, sanitized,
 *     without credential material.
 *   • Nothing about the request token is read before the signature verifies, so
 *     an unsigned caller cannot probe request tokens or verifiers.
 *   • Request tokens are invalidated/consumed once exchanged by the provider.
 *   • Optional timestamp/nonce replay checks may be added in the provider.
 *   • Always responds with "application/x-www-form-urlencoded" as required
 *     by the OAuth 1.0a spec.
 */

package io.github.carlos_emr.carlos.webserv.oauth;

import io.github.carlos_emr.carlos.login.AppOAuth1Config;
import io.github.carlos_emr.carlos.login.OscarOAuthDataProvider;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.webserv.oauth.util.*;
import io.github.carlos_emr.carlos.webserv.rest.RestRequestContext;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;

public class AccessTokenResource {

    private static final org.apache.logging.log4j.Logger logger =
            org.apache.logging.log4j.LogManager.getLogger(AccessTokenResource.class);

    /** The one body every refused exchange answers with; the reason is logged, never returned. */
    static final String REFUSED = "token_request_rejected";

    private final OscarOAuthDataProvider provider;
    private final OAuth1ParamParser parser;
    private final OAuth1SignatureVerifier verifier;

    private HttpServletRequest req;

    public AccessTokenResource(OscarOAuthDataProvider provider,
                               OAuth1ParamParser parser,
                               OAuth1SignatureVerifier verifier) {
        this.provider = provider;
        this.parser = parser;
        this.verifier = verifier;
    }

    private HttpServletRequest activeRequest() {
        HttpServletRequest current = RestRequestContext.current();
        return current != null ? current : this.req;
    }

    @PostMapping(value = "/token", produces = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<String> exchange() {
        HttpServletRequest currentReq = activeRequest();
        OAuth1Request oreq = parser.parseFromRequest(currentReq);

        // 1) The client supplies the consumer secret the signature is checked with.
        Client client = provider.getClient(oreq.consumerKey);
        if (client == null) {
            return refuse("unrecognized consumer key");
        }

        // 2) Signature first: on the ACCESS_TOKEN leg the signing key needs the secret of a request token
        //    issued to this consumer, so nothing below runs for a caller that does not hold it.
        String signedToken;
        try {
            AppOAuth1Config cfg = new AppOAuth1Config();
            cfg.setConsumerKey(client.getConsumerKey());
            cfg.setConsumerSecret(client.getSecret());
            signedToken = verifier.verifySignature(currentReq, cfg, OAuth1Leg.ACCESS_TOKEN);
        } catch (IllegalArgumentException | OAuth1Exception e) {
            return refuse("signature verification failed: " + e.getMessage());
        } catch (RuntimeException e) {
            logger.error("Access token request failed: unexpected signature verification error{}",
                    LogSafe.exceptionTrace(e));
            return ResponseEntity.status(401).body(REFUSED);
        }
        if (signedToken == null || !signedToken.equals(oreq.token)) {
            return refuse("request token did not match the signature");
        }

        // 3) The request token must still be live and issued to this consumer.
        RequestToken rt = provider.getRequestToken(signedToken);
        if (rt == null || rt.getClient() == null
                || !client.getConsumerKey().equals(rt.getClient().getConsumerKey())
                || (client.getId() != null && rt.getClient().getId() != null
                        && !client.getId().equals(rt.getClient().getId()))) {
            return refuse("unrecognized request token");
        }

        // 4) The verifier the provider was shown on approval, compared in constant time.
        if (!sameSecret(oreq.verifier, rt.getVerifier())) {
            return refuse("verifier did not match the request token");
        }

        // 5) Create access token (provider will handle marking request token as used). A request token
        //    already exchanged by a concurrent or repeated request is refused the same way.
        AccessToken at;
        try {
            at = provider.createAccessToken(rt);
        } catch (OAuth1Exception e) {
            if (e.getHttpCode() != 401) {
                throw e;
            }
            return refuse("access token not issued: " + e.getMessage());
        }
        logger.debug("Access token issued");

        // 6) Respond form-encoded
        String body = "oauth_token=" + enc(at.getTokenKey())
                    + "&oauth_token_secret=" + enc(at.getTokenSecret());
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_FORM_URLENCODED).body(body);
    }

    /**
     * Refuses the exchange with the uniform 401 body and logs the specific reason. Reasons are fixed text
     * or verifier messages, which name the failed check and never carry consumer keys, tokens, verifiers
     * or signatures; they are sanitized all the same.
     */
    private static ResponseEntity<String> refuse(String reason) {
        logger.warn("Access token request refused: {}", LogSafe.sanitize(reason));
        return ResponseEntity.status(401).body(REFUSED);
    }

    /** Constant-time comparison of two secrets; {@code false} if either is missing. */
    private static boolean sameSecret(String presented, String expected) {
        if (presented == null || expected == null) {
            return false;
        }
        return MessageDigest.isEqual(presented.getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8));
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}

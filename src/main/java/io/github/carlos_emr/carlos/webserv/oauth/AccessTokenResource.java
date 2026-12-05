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
 *   • Validate the client’s consumer key, request token, and verifier.
 *   • Verify the request signature using OAuth1SignatureVerifier.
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
 *   • Logs invalid attempts at WARN level but never logs secrets.
 *   • Request tokens are invalidated/consumed once exchanged by the provider.
 *   • Optional timestamp/nonce replay checks may be added in the provider.
 *   • Always responds with "application/x-www-form-urlencoded" as required
 *     by the OAuth 1.0a spec.
 */

package io.github.carlos_emr.carlos.webserv.oauth;

import io.github.carlos_emr.carlos.login.OscarOAuthDataProvider;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.*;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import io.github.carlos_emr.carlos.webserv.oauth.util.*;
import io.github.carlos_emr.carlos.login.AppOAuth1Config;

public class AccessTokenResource {

    private static final org.apache.logging.log4j.Logger logger =
            org.apache.logging.log4j.LogManager.getLogger(AccessTokenResource.class);

    private final OscarOAuthDataProvider provider;
    private final OAuth1ParamParser parser;
    private final OAuth1SignatureVerifier verifier;

    @Context
    private HttpServletRequest req;

    public AccessTokenResource(OscarOAuthDataProvider provider,
                               OAuth1ParamParser parser,
                               OAuth1SignatureVerifier verifier) {
        this.provider = provider;
        this.parser = parser;
        this.verifier = verifier;
    }

    @POST
    @Path("/token")
    @Produces("application/x-www-form-urlencoded")
    public Response exchange() {
        OAuth1Request oreq = parser.parseFromRequest(req);
        java.util.Map<String, String> decoded = OAuthRequestParser.isOAuth1Request(req)
                ? OAuthRequestParser.extractOAuthParameters(req)
                : java.util.Map.of();
        String consumerKey = decoded.getOrDefault("oauth_consumer_key", oreq.consumerKey);
        String tokenKey = decoded.getOrDefault("oauth_token", oreq.token);
        String verifierValue = decoded.getOrDefault("oauth_verifier", oreq.verifier);

        // 1) Load client + request token
        Client client = provider.getClient(consumerKey);
        if (client == null) {
            // Do not log OAuth credential material (consumer keys, request tokens, verifiers,
            // issued token keys) — they are secrets / capability tokens.
            logger.warn("Access token request failed: unrecognized consumer key");
            return Response.status(401).entity("invalid_consumer").build();
        }

        RequestToken rt = provider.getRequestToken(tokenKey);
        if (rt == null || rt.getClient() == null
                || !client.getConsumerKey().equals(rt.getClient().getConsumerKey())
                || (client.getId() != null && rt.getClient().getId() != null
                        && !client.getId().equals(rt.getClient().getId()))) {
            logger.warn("Access token request failed: unrecognized request token");
            return Response.status(401).entity("invalid_request_token").build();
        }

        // 2) Verify oauth_verifier
        if (verifierValue == null || !verifierValue.equals(rt.getVerifier())) {
            logger.warn("Access token request failed: verifier did not match the request token");
            return Response.status(401).entity("invalid_verifier").build();
        }

        // 3) Verify signature using existing verifier API
        try {
            AppOAuth1Config cfg = new AppOAuth1Config();
            cfg.setConsumerKey(client.getConsumerKey());
            cfg.setConsumerSecret(client.getSecret());

            // Verifies HMAC-SHA1, timestamp freshness, and single-use nonce
            String tokenFromSig = verifier.verifySignature(req, cfg);

            if (!tokenKey.equals(tokenFromSig)) {
                logger.warn("Access token request failed: request token did not match the signature");
                return Response.status(401).entity("invalid_signature").build();
            }
        } catch (OAuth1Exception e) {
            logger.warn("Access token request rejected: status={} reason={}",
                    e::getHttpCode, () -> io.github.carlos_emr.carlos.utility.LogSafe.sanitize(e.getMessage()));
            return Response.status(e.getHttpCode()).entity(e.getMessage()).build();
        } catch (IllegalArgumentException _) {
            logger.warn("Access token request failed: invalid signature or OAuth parameter");
            return Response.status(401).entity("invalid_signature").build();
        } catch (RuntimeException e) {
            logger.error("Unexpected error during OAuth1 access token verification", e);
            return Response.status(500).entity("server_error").build();
        }

        // 4) Create access token (provider will handle marking request token as used)
        AccessToken at = provider.createAccessToken(rt);
        logger.debug("Access token issued");

        // 5) Respond form-encoded
        String body = "oauth_token=" + enc(at.getTokenKey())
                    + "&oauth_token_secret=" + enc(at.getTokenSecret());
        return Response.ok(body, "application/x-www-form-urlencoded").build();
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}

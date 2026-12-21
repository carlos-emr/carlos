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
 * File: OAuth1SignatureVerifierImplementation.java
 *
 * Purpose:
 *   Provides the server-side verification of OAuth 1.0a request signatures
 *   (HMAC-SHA1 and HMAC-SHA256 only). Ensures only requests with valid
 *   signatures are accepted by the API endpoints.
 *
 * Responsibilities:
 *   • Extract OAuth parameters and signature from HttpServletRequest.
 *   • Construct the normalized parameter string and base signature string.
 *   • Compute signatures using consumer secret and token secret, then
 *     perform constant-time comparison against the incoming signature.
 *   • Resolve the token secret for the leg the caller names (OAuth1Leg):
 *     none for INITIATE, the signing consumer's own request token for
 *     ACCESS_TOKEN, the signing consumer's own access token for RESOURCE.
 *     The leg is never inferred from the URI or from oauth_verifier.
 *   • Validate replay-prevention fields (timestamp, nonce) if configured.
 *   • Expose utility to map an access token back to its provider.
 *
 * Context / Why Added:
 *   Introduced during the CXF → ScribeJava migration to replace the legacy
 *   CXF OAuth filter with an explicit, unit-testable verifier class. This
 *   ensures predictable and deterministic signature validation across token
 *   and resource endpoints.
 *
 * Notes:
 *   • No secrets or raw signatures are logged.
 *   • oauth_signature_method must be exactly HMAC-SHA1 or HMAC-SHA256; anything
 *     else, including a missing value, is refused before any token lookup.
 *   • Query parameters are counted once on form-encoded requests: the servlet
 *     parameter map also holds them, so they are skipped there (RFC 5849
 *     s3.4.1.3.1).
 *   • Uses RFC 5849-compliant percent-encoding/decoding rules.
 *   • Nonce/timestamp anti-replay handling is delegated to the configured
 *     store/provider.
 *   • Designed to fail fast with IllegalArgumentException on invalid or
 *     missing signature material.
 */


package io.github.carlos_emr.carlos.webserv.oauth.util;

import java.util.Map;
import java.util.Objects;
import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.login.AppOAuth1Config;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.login.OscarOAuthDataProvider;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Leg;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1SignatureVerifier;

import java.util.Locale;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@Service
public class OAuth1SignatureVerifierImplementation implements OAuth1SignatureVerifier {
    private final OscarOAuthDataProvider dataProvider;

    @Autowired
    public OAuth1SignatureVerifierImplementation(OscarOAuthDataProvider dataProvider) {
        this.dataProvider = Objects.requireNonNull(dataProvider, "dataProvider");
    }

    // ★ NEW: configurable clock skew (seconds)
    private static final long ALLOWED_SKEW_SECONDS = 300L;
    private static final String STALE_TIMESTAMP_MESSAGE = "Stale oauth_timestamp";

    // FindSecBugs IMPROPER_UNICODE: case-fold in a trust path; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-fold in a trust path; locale-safe hardening tracked in #2496")
    @Override
    public String verifySignature(HttpServletRequest req, AppOAuth1Config cfg, OAuth1Leg leg) {
        Objects.requireNonNull(leg, "leg");
        // --- 1) OAuth params from Authorization header ---
        Map<String, String> oauth = OAuthRequestParser.extractOAuthParameters(req);
        // INITIATE is signed without a token secret, so an oauth_token it carries authenticates nothing:
        // it is ignored rather than returned to the caller or used to key the nonce.
        final String token = leg == OAuth1Leg.INITIATE ? null : oauth.get("oauth_token");
        String incomingSig = oauth.get("oauth_signature");
        if (incomingSig == null) {
            throw new IllegalArgumentException("Missing OAuth signature");
        }
        final String macAlgorithm = macAlgorithmFor(oauth.get("oauth_signature_method"));
        String oauthVersion = oauth.get("oauth_version");
        if (oauthVersion != null && !"1.0".equals(oauthVersion)) {
            throw new IllegalArgumentException("Unsupported oauth_version");
        }

        // ★ NEW: timestamp freshness (± ALLOWED_SKEW_SECONDS, positive integer per RFC 5849 s3.3)
        String tsStr = oauth.get("oauth_timestamp");
        if (tsStr == null || tsStr.isEmpty()) {
            throw new IllegalArgumentException("Missing oauth_timestamp");
        }
        long now = System.currentTimeMillis() / 1000L;
        long ts;
        try { ts = Long.parseLong(tsStr); }
        catch (NumberFormatException nfe) { throw new IllegalArgumentException("Invalid oauth_timestamp"); }
        if (ts <= 0L) {
            throw new IllegalArgumentException("Invalid oauth_timestamp");
        }
        // Compare ts with the window's ends rather than computing now - ts: the ends are seconds from the epoch
        // plus or minus 300, so they cannot overflow, while a timestamp near Long.MAX_VALUE could overflow a
        // difference into a skew that looks fresh.
        if (ts < now - ALLOWED_SKEW_SECONDS || ts > now + ALLOWED_SKEW_SECONDS) {
            throw new IllegalArgumentException(STALE_TIMESTAMP_MESSAGE);
        }

        // --- 2) Token secret for the leg the caller serves (never inferred from the request).
        final String tokenSecret = tokenSecretFor(leg, token, cfg.getConsumerKey());

        // --- 3) Base URL
        final String scheme = req.getScheme().toLowerCase(Locale.ROOT);
        final String host   = req.getServerName().toLowerCase(Locale.ROOT);
        final int    port   = req.getServerPort();
        final boolean defaultPort =
                ("http".equals(scheme) && port == 80) || ("https".equals(scheme) && port == 443);
        final String path = (req.getRequestURI() == null || req.getRequestURI().isEmpty())
                ? "/" : req.getRequestURI();
        final String baseUrl = scheme + "://" + host + (defaultPort ? "" : ":" + port) + path;

        // --- 4) Collect ALL signature params ---
        final java.util.List<NameValue> all = new java.util.ArrayList<>();

        // The parser has already decoded header values; servlet parameters are decoded too.
        // Internal URI escapes (for example a callback's %26) are part of the signed value.
        for (Map.Entry<String, String> e : oauth.entrySet()) {
            String k = e.getKey();
            if ("oauth_signature".equals(k) || "realm".equalsIgnoreCase(k)) continue;
            all.add(new NameValue(k, e.getValue()));
        }

        // b) Query string
        String qs = req.getQueryString();
        if (qs != null && !qs.isEmpty()) {
            for (String qp : qs.split("&")) {
                if (qp.isEmpty()) continue;
                String[] kv = qp.split("=", 2);
                String k = pctDecode(kv[0]);
                String v = kv.length > 1 ? pctDecode(kv[1]) : "";
                if (!k.startsWith("oauth_")) all.add(new NameValue(k, v));
            }
        }

        // c) Body params (x-www-form-urlencoded). The servlet parameter map merges the query string and
        // the body, query values first (Servlet spec s3.1), so the values the query already contributed
        // are skipped here; otherwise every query parameter would be counted twice and a compliant
        // client's signature would never verify (RFC 5849 s3.4.1.3.1).
        if (OAuthRequestParser.isFormUrlEncoded(req.getContentType())) {
            Map<String, Integer> fromQuery = servletQueryParameterCounts(qs);
            req.getParameterMap().forEach((k, vals) -> {
                if (k.startsWith("oauth_")) return;
                for (int i = Math.min(fromQuery.getOrDefault(k, 0), vals.length); i < vals.length; i++) {
                    all.add(new NameValue(k, vals[i]));
                }
            });
        }

        // --- 5) Normalize parameters (encode → sort → join) ---
        all.sort((a, b) -> {
            int c = pct(a.name).compareTo(pct(b.name));
            return (c != 0) ? c : pct(a.value).compareTo(pct(b.value));
        });
        final StringBuilder norm = new StringBuilder();
        for (int i = 0; i < all.size(); i++) {
            if (i > 0) norm.append('&');
            norm.append(pct(all.get(i).name)).append('=').append(pct(all.get(i).value));
        }

        // --- 6) Base string & HMAC ---
        final String baseString =
                req.getMethod().toUpperCase(Locale.ROOT) + '&' + pct(baseUrl) + '&' + pct(norm.toString());
        final String signingKey = pct(cfg.getConsumerSecret()) + '&' + pct(tokenSecret);
        final String computed = base64(hmac(macAlgorithm, baseString, signingKey));

        // --- 7) Compare the already decoded signature.
        if (!constantTimeEquals(incomingSig, computed)) {
            throw new IllegalArgumentException("Invalid OAuth1 signature");
        }

        // --- 8) Anti-replay: reject a re-used nonce within the freshness window.
        // Done only after the signature is verified so an unauthenticated caller
        // cannot pre-seed nonces and lock out a legitimate client. The nonce key
        // is built from the same percent-decoded values that feed the signature
        // base string, so a replay cannot evade detection by re-encoding a
        // parameter (e.g. "abc" vs "%61bc") into the same valid signature.
        final String nonce = oauth.get("oauth_nonce");
        if (nonce == null || nonce.isEmpty()) {
            throw new IllegalArgumentException("Missing oauth_nonce");
        }
        final String consumerKey = oauth.get("oauth_consumer_key");
        if (consumerKey == null || consumerKey.isEmpty()) {
            throw new IllegalArgumentException("Missing oauth_consumer_key");
        }
        // The nonce is recorded under the consumer whose secret verified the signature, so a second
        // oauth_consumer_key value cannot spend another consumer's nonces.
        if (cfg.getConsumerKey() != null && !cfg.getConsumerKey().equals(consumerKey)) {
            throw new IllegalArgumentException("Mismatched oauth_consumer_key");
        }
        // Always enforced (no null-guard) so replay protection cannot silently
        // fail open if the dependency is ever unset.
        dataProvider.consumeNonce(consumerKey, token, nonce,
                ts, 2L * ALLOWED_SKEW_SECONDS);

        return token;
    }

    /**
     * The JCA algorithm for a declared {@code oauth_signature_method}. Method names are case-sensitive
     * (RFC 5849 s3.4); PLAINTEXT, RSA-SHA1 and anything else are refused with one message.
     */
    private static String macAlgorithmFor(String signatureMethod) {
        if ("HMAC-SHA1".equals(signatureMethod)) {
            return "HmacSHA1";
        }
        if ("HMAC-SHA256".equals(signatureMethod)) {
            return "HmacSHA256";
        }
        throw new IllegalArgumentException("Unsupported oauth_signature_method");
    }

    /**
     * The token secret that signs a request on {@code leg}. ACCESS_TOKEN and RESOURCE require a token
     * issued to {@code consumerKey}; another consumer's token resolves to no secret and is refused.
     */
    private String tokenSecretFor(OAuth1Leg leg, String token, String consumerKey) {
        if (leg == OAuth1Leg.INITIATE) {
            return "";
        }
        if (token == null || token.isEmpty()) {
            throw new IllegalArgumentException("Missing oauth_token");
        }
        String secret = leg == OAuth1Leg.ACCESS_TOKEN
                ? dataProvider.getRequestTokenSecret(token, consumerKey)
                : dataProvider.getAccessTokenSecret(token, consumerKey);
        if (secret == null) {
            throw new IllegalArgumentException("Unknown or expired token");
        }
        return secret;
    }

    /**
     * How many values each parameter name has in the query string, keyed the way the servlet container
     * decodes names into the parameter map ({@code +} as space, UTF-8 percent escapes). A name the
     * container could not decode is not counted, which can only make the signature fail, never pass.
     */
    private static Map<String, Integer> servletQueryParameterCounts(String queryString) {
        Map<String, Integer> counts = new java.util.HashMap<>();
        if (queryString == null || queryString.isEmpty()) {
            return counts;
        }
        for (String qp : queryString.split("&")) {
            if (qp.isEmpty()) continue;
            String rawName = qp.split("=", 2)[0];
            try {
                counts.merge(java.net.URLDecoder.decode(rawName, UTF8), 1, Integer::sum);
            } catch (IllegalArgumentException undecodable) {
                // Not in the servlet map under any name we can predict; leave it uncounted.
            }
        }
        return counts;
    }

    public String getProviderNo(String token) {
        return dataProvider.getProviderNoByAccessToken(token);
    }

    // ---- utils (unchanged) ----
    private static final java.nio.charset.Charset UTF8 = java.nio.charset.StandardCharsets.UTF_8;

    private static String pct(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder();
        for (byte b : s.getBytes(UTF8)) {
            int c = b & 0xFF;
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') ||
                (c >= '0' && c <= '9') || c == '-' || c == '.' || c == '_' || c == '~') {
                out.append((char) c);
            } else {
                out.append('%');
                String hex = Integer.toHexString(c).toUpperCase(Locale.ROOT);
                if (hex.length() == 1) out.append('0');
                out.append(hex);
            }
        }
        return out.toString();
    }

    private static byte[] hmac(String algorithm, String data, String key) {
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance(algorithm);
            mac.init(new javax.crypto.spec.SecretKeySpec(key.getBytes(UTF8), algorithm));
            return mac.doFinal(data.getBytes(UTF8));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
    
    private static String base64(byte[] bytes) { 
        return java.util.Base64.getEncoder().encodeToString(bytes); 
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) return false;
        return java.security.MessageDigest.isEqual(a.getBytes(UTF8), b.getBytes(UTF8));
    }

    // RFC 5849 section 3.4.1.3.1 uses form decoding for query names and values.
    // Parsed OAuth protocol fields bypass this helper because they are already decoded.
    private static String pctDecode(String s) {
        if (s == null || s.isEmpty()) return s;
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length();) {
            if (s.charAt(i) != '%' || i + 2 >= s.length()
                    || Character.digit(s.charAt(i + 1), 16) < 0
                    || Character.digit(s.charAt(i + 2), 16) < 0) {
                char raw = s.charAt(i++);
                out.append(raw == '+' ? ' ' : raw);
                continue;
            }
            // Decode the full escaped byte sequence together; a UTF-8 character may span
            // several percent escapes. Do not replace malformed bytes and sign altered text.
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            while (i + 2 < s.length() && s.charAt(i) == '%') {
                int hi = Character.digit(s.charAt(i + 1), 16);
                int lo = Character.digit(s.charAt(i + 2), 16);
                if (hi < 0 || lo < 0) break;
                bytes.write((hi << 4) + lo);
                i += 3;
            }
            try {
                out.append(UTF8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes.toByteArray())));
            } catch (java.nio.charset.CharacterCodingException invalid) {
                throw new IllegalArgumentException("Invalid percent-encoded UTF-8");
            }
        }
        return out.toString();
    }

    private static final class NameValue {
        final String name, value;
        NameValue(String n, String v) { this.name = n; this.value = v; }
    }
}

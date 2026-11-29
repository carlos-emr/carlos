 /**
 * File: OAuth1SignatureVerifierImplementation.java
 *
 * Purpose:
 *   Provides the server-side verification of OAuth 1.0a request signatures
 *   using HMAC-SHA1. Ensures only requests
 *   with valid signatures are accepted by the API endpoints.
 *
 * Responsibilities:
 *   • Extract OAuth parameters and signature from HttpServletRequest.
 *   • Construct the normalized parameter string and base signature string.
 *   • Compute signatures using consumer secret and token secret, then
 *     perform constant-time comparison against the incoming signature.
 *   • Resolve appropriate token secrets (request vs. access tokens) via the
 *     OscarOAuthDataProvider.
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

    /** Media type whose body params join the OAuth1 signature base string (RFC 5849 s3.4.1.3.1). */
    private static final String FORM_URLENCODED = "application/x-www-form-urlencoded";
    private static final String STALE_TIMESTAMP_MESSAGE = "Stale oauth_timestamp";
    private static final String OAUTH_SEGMENT = "oauth";

    @Override
    public String verifySignature(HttpServletRequest req, AppOAuth1Config cfg) {
        Map<String, String> oauth = OAuthRequestParser.extractOAuthParameters(req);
        String token = oauth.get("oauth_token");
        String incomingSig = requireSupportedSignatureEnvelope(oauth);
        long ts = parseFreshTimestamp(oauth.get("oauth_timestamp"));
        String tokenSecret = resolveTokenSecret(req, cfg, token);
        String baseUrl = buildBaseUrl(
                req.getScheme(), req.getServerName(), req.getServerPort(), req.getRequestURI());
        java.util.List<NameValue> params = collectSignatureParameters(
                req.getQueryString(), req.getContentType(), req, oauth);
        String normalizedParams = normalizeParameters(params);
        String baseString = req.getMethod().toUpperCase(Locale.ROOT)
                + '&' + pct(baseUrl) + '&' + pct(normalizedParams);
        String signingKey = pct(cfg.getConsumerSecret()) + '&' + pct(tokenSecret);
        String computed = base64(hmacSha1(baseString, signingKey));
        if (!constantTimeEquals(incomingSig, computed)) {
            throw new IllegalArgumentException("Invalid OAuth1 signature");
        }
        consumeVerifiedNonce(oauth, cfg, token, ts);
        return token;
    }

    private static String requireSupportedSignatureEnvelope(Map<String, String> oauth) {
        String incomingSig = oauth.get("oauth_signature");
        if (incomingSig == null) {
            throw new IllegalArgumentException("Missing OAuth signature");
        }
        if (!"HMAC-SHA1".equals(oauth.get("oauth_signature_method"))) {
            throw new IllegalArgumentException("Unsupported oauth_signature_method");
        }
        String oauthVersion = oauth.get("oauth_version");
        if (oauthVersion != null && !"1.0".equals(oauthVersion)) {
            throw new IllegalArgumentException("Unsupported oauth_version");
        }
        return incomingSig;
    }

    private static long parseFreshTimestamp(String tsStr) {
        if (tsStr == null || tsStr.isEmpty()) {
            throw new IllegalArgumentException("Missing oauth_timestamp");
        }
        long ts;
        try {
            ts = Long.parseLong(tsStr);
        } catch (NumberFormatException _) {
            throw new IllegalArgumentException("Invalid oauth_timestamp");
        }
        if (ts <= 0L) {
            throw new IllegalArgumentException("Invalid oauth_timestamp");
        }
        long now = System.currentTimeMillis() / 1000L;
        long skew;
        try {
            skew = Math.abs(Math.subtractExact(now, ts));
        } catch (ArithmeticException _) {
            throw new IllegalArgumentException(STALE_TIMESTAMP_MESSAGE);
        }
        if (skew < 0L || skew > ALLOWED_SKEW_SECONDS) {
            throw new IllegalArgumentException(STALE_TIMESTAMP_MESSAGE);
        }
        return ts;
    }

    private String resolveTokenSecret(HttpServletRequest req, AppOAuth1Config cfg, String token) {
        java.util.List<String> segments = oauthEndpointSegments(req);
        boolean isInitiate = segments.equals(java.util.List.of("ws", OAUTH_SEGMENT, "initiate"))
                || segments.equals(java.util.List.of(OAUTH_SEGMENT, "initiate"));
        if (isInitiate) {
            if (token != null && !token.isEmpty()) {
                throw new IllegalArgumentException("Unexpected oauth_token on initiate endpoint");
            }
            return "";
        }
        if (token == null || token.isEmpty()) {
            throw new IllegalArgumentException("Missing oauth_token");
        }
        boolean isAccessEndpoint = segments.equals(java.util.List.of("ws", OAUTH_SEGMENT, "token"))
                || segments.equals(java.util.List.of("ws", OAUTH_SEGMENT, "access_token"))
                || segments.equals(java.util.List.of(OAUTH_SEGMENT, "token"))
                || segments.equals(java.util.List.of(OAUTH_SEGMENT, "access_token"));
        String tokenSecret = isAccessEndpoint
                ? dataProvider.getRequestTokenSecret(token, cfg.getConsumerKey())
                : dataProvider.getAccessTokenSecret(token, cfg.getConsumerKey());
        if (tokenSecret == null) {
            throw new IllegalArgumentException("Unknown or expired token");
        }
        return tokenSecret;
    }

    // FindSecBugs IMPROPER_UNICODE: case-fold in a trust path; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-fold in a trust path; locale-safe hardening tracked in #2496")
    private static String buildBaseUrl(String rawScheme, String rawServerName, int port, String requestUri) {
        String scheme = rawScheme.toLowerCase(Locale.ROOT);
        String host = rawServerName.toLowerCase(Locale.ROOT);
        boolean defaultPort = ("http".equals(scheme) && port == 80)
                || ("https".equals(scheme) && port == 443);
        String path = (requestUri == null || requestUri.isEmpty()) ? "/" : requestUri;
        return scheme + "://" + host + (defaultPort ? "" : ":" + port) + path;
    }

    // FindSecBugs IMPROPER_UNICODE: case-fold in a trust path; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-fold in a trust path; locale-safe hardening tracked in #2496")
    private static java.util.List<NameValue> collectSignatureParameters(
            String queryString, String contentType, HttpServletRequest req, Map<String, String> oauth) {
        java.util.List<NameValue> all = new java.util.ArrayList<>();
        // The parser has already decoded header values; servlet parameters are decoded too.
        // Internal URI escapes (for example a callback's %26) are part of the signed value.
        for (Map.Entry<String, String> entry : oauth.entrySet()) {
            String key = entry.getKey();
            if (!"oauth_signature".equals(key) && !"realm".equalsIgnoreCase(key)) {
                all.add(new NameValue(key, entry.getValue()));
            }
        }
        java.util.Map<String, Integer> queryParameterCounts = collectQueryParameters(queryString, all);
        collectFormBodyParameters(contentType, req, queryParameterCounts, all);
        return all;
    }

    private static java.util.Map<String, Integer> collectQueryParameters(
            String qs, java.util.List<NameValue> all) {
        java.util.Map<String, Integer> queryParameterCounts = new java.util.HashMap<>();
        if (qs == null || qs.isEmpty()) {
            return queryParameterCounts;
        }
        // Count per-key entries under Servlet query decoding so getParameterMap() (which merges
        // query + form-urlencoded body parameters) does not double-count query parameters.
        for (String qp : qs.split("&")) {
            if (!qp.isEmpty()) {
                String[] kv = qp.split("=", 2);
                String key = pctDecode(kv[0]);
                String value = kv.length > 1 ? pctDecode(kv[1]) : "";
                String servletKey = pctDecode(kv[0].replace('+', ' '));
                queryParameterCounts.merge(servletKey, 1, Integer::sum);
                if (!key.startsWith("oauth_")) {
                    all.add(new NameValue(key, value));
                }
            }
        }
        return queryParameterCounts;
    }

    private static void collectFormBodyParameters(
            String ctype,
            HttpServletRequest req,
            java.util.Map<String, Integer> queryParameterCounts,
            java.util.List<NameValue> all) {
        if (ctype == null || !ctype.regionMatches(true, 0, FORM_URLENCODED, 0, FORM_URLENCODED.length())) {
            return;
        }
        req.getParameterMap().forEach((key, vals) -> {
            if (!key.startsWith("oauth_") && vals != null) {
                int skip = queryParameterCounts.getOrDefault(key, 0);
                for (int i = skip; i < vals.length; i++) {
                    all.add(new NameValue(key, vals[i]));
                }
            }
        });
    }

    private static String normalizeParameters(java.util.List<NameValue> all) {
        all.sort((a, b) -> {
            int cmp = pct(a.name).compareTo(pct(b.name));
            return (cmp == 0) ? pct(a.value).compareTo(pct(b.value)) : cmp;
        });
        StringBuilder norm = new StringBuilder();
        for (int i = 0; i < all.size(); i++) {
            if (i > 0) {
                norm.append('&');
            }
            norm.append(pct(all.get(i).name)).append('=').append(pct(all.get(i).value));
        }
        return norm.toString();
    }

    private void consumeVerifiedNonce(
            Map<String, String> oauth, AppOAuth1Config cfg, String token, long ts) {
        // Done only after signature verification so an unauthenticated caller cannot pre-seed nonces,
        // and bound to cfg.getConsumerKey() so a duplicate oauth_consumer_key parameter cannot poison
        // another consumer's nonce namespace.
        String nonce = oauth.get("oauth_nonce");
        if (nonce == null || nonce.isEmpty()) {
            throw new IllegalArgumentException("Missing oauth_nonce");
        }
        String consumerKey = oauth.get("oauth_consumer_key");
        if (consumerKey == null || consumerKey.isEmpty()) {
            throw new IllegalArgumentException("Missing oauth_consumer_key");
        }
        if (cfg.getConsumerKey() != null && !cfg.getConsumerKey().equals(consumerKey)) {
            throw new IllegalArgumentException("Mismatched oauth_consumer_key");
        }
        dataProvider.consumeNonce(consumerKey, token, nonce, ts, 2L * ALLOWED_SKEW_SECONDS);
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

    private static byte[] hmacSha1(String data, String key) {
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA1");
            javax.crypto.spec.SecretKeySpec ks = new javax.crypto.spec.SecretKeySpec(key.getBytes(UTF8), "HmacSHA1");
            mac.init(ks);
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
        int len = Math.max(a.length(), b.length());
        int r = 0;
        for (int i = 0; i < len; i++) {
            char ca = i < a.length() ? a.charAt(i) : 0;
            char cb = i < b.length() ? b.charAt(i) : 0;
            r |= (ca ^ cb);
        }
        return r == 0 && a.length() == b.length();
    }

    // Raw non-OAuth query parameters require strict UTF-8 decoding and retain literal +.
    // Parsed OAuth protocol fields bypass this helper because they are already decoded.
    private static String pctDecode(String s) {
        if (s == null || s.isEmpty()) return s;
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length();) {
            if (s.charAt(i) != '%' || i + 2 >= s.length()
                    || Character.digit(s.charAt(i + 1), 16) < 0
                    || Character.digit(s.charAt(i + 2), 16) < 0) {
                out.append(s.charAt(i++));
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

    private static java.util.List<String> oauthEndpointSegments(HttpServletRequest req) {
        String rawUri = req.getRequestURI();
        if (rawUri == null || rawUri.isEmpty()) {
            return java.util.List.of();
        }
        String contextPath = req.getContextPath();
        java.util.List<String> segments = decodeNormalizedSegments(stripContextPathPrefix(rawUri, contextPath));
        if ((contextPath == null || contextPath.isEmpty())
                && segments.size() >= 3
                && "ws".equals(segments.get(1))
                && !"services".equals(segments.get(0))
                && !OAUTH_SEGMENT.equals(segments.get(0))) {
            segments = segments.subList(1, segments.size());
        }
        stripFormatExtension(segments);
        return java.util.List.copyOf(segments);
    }

    private static String stripContextPathPrefix(String rawUri, String contextPath) {
        if (contextPath != null && !contextPath.isEmpty()
                && rawUri.startsWith(contextPath)
                && (rawUri.length() == contextPath.length() || rawUri.charAt(contextPath.length()) == '/')) {
            return rawUri.substring(contextPath.length());
        }
        return rawUri;
    }

    private static java.util.List<String> decodeNormalizedSegments(String path) {
        java.util.List<String> segments = new java.util.ArrayList<>();
        for (String rawSegment : path.split("/")) {
            int semicolon = rawSegment.indexOf(';');
            String withoutMatrix = semicolon >= 0 ? rawSegment.substring(0, semicolon) : rawSegment;
            if (withoutMatrix.isEmpty()) {
                continue;
            }
            String decoded = pctDecode(withoutMatrix);
            if (".".equals(decoded) || "..".equals(decoded)
                    || decoded.indexOf('/') >= 0 || decoded.indexOf('\\') >= 0) {
                throw new IllegalArgumentException("Invalid OAuth request path");
            }
            segments.add(asciiLower(decoded));
        }
        return segments;
    }

    private static void stripFormatExtension(java.util.List<String> segments) {
        if (segments.isEmpty()) {
            return;
        }
        int lastIndex = segments.size() - 1;
        String last = segments.get(lastIndex);
        if (last.endsWith(".json") && last.length() > 5) {
            segments.set(lastIndex, last.substring(0, last.length() - 5));
        } else if (last.endsWith(".xml") && last.length() > 4) {
            segments.set(lastIndex, last.substring(0, last.length() - 4));
        }
    }

    private static String asciiLower(String value) {
        StringBuilder out = null;
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch >= 'A' && ch <= 'Z') {
                if (out == null) {
                    out = new StringBuilder(value.length()).append(value, 0, i);
                }
                out.append((char) (ch + ('a' - 'A')));
            } else if (out != null) {
                out.append(ch);
            }
        }
        return out == null ? value : out.toString();
    }

    private static final class NameValue {
        final String name, value;
        NameValue(String n, String v) { this.name = n; this.value = v; }
    }
}

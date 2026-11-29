/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.login;


import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import io.github.carlos_emr.carlos.commn.dao.ServiceAccessTokenDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceClientDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceOAuthNonceDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceRequestTokenDao;
import io.github.carlos_emr.carlos.commn.model.ServiceAccessToken;
import io.github.carlos_emr.carlos.commn.model.ServiceClient;
import io.github.carlos_emr.carlos.commn.model.ServiceOAuthNonce;
import io.github.carlos_emr.carlos.commn.model.ServiceRequestToken;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.webserv.oauth.AccessToken;
import io.github.carlos_emr.carlos.webserv.oauth.Client;
// OAuth 1.0a - replaced cxf OAuthServiceException. 
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Exception;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Permission;
import io.github.carlos_emr.carlos.webserv.oauth.OAuthAccessTokenLifetime;
import io.github.carlos_emr.carlos.webserv.oauth.RequestToken;
import io.github.carlos_emr.carlos.webserv.oauth.RequestTokenRegistration;
import io.github.carlos_emr.carlos.webserv.oauth.UserSubject;

@Component
@Transactional
public class OscarOAuthDataProvider {

    private static final String OOB_CALLBACK = "oob";

    private final org.apache.logging.log4j.Logger logger = MiscUtils.getLogger();

    @Autowired private ServiceRequestTokenDao serviceRequestTokenDao;
    @Autowired private ServiceAccessTokenDao serviceAccessTokenDao;
    @Autowired private ServiceClientDao serviceClientDao;
    @Autowired private ServiceOAuthNonceDao serviceOAuthNonceDao;

    // Throttle stale-nonce pruning so a DELETE does not run on every signed
    // request; once per interval is enough to keep the table bounded.
    private static final long NONCE_PRUNE_INTERVAL_SECONDS = 10L;
    private volatile long lastNoncePruneEpochSeconds = 0L;

    // Matches the varchar(255) columns of ServiceOAuthNonce; a legitimate
    // consumer key cannot exceed the ServiceClient key length either.
    private static final int MAX_NONCE_FIELD_LENGTH = 255;

    public Client getClient(String consumerKey) {
        logger.debug("getClient() called");
        ServiceClient sc = serviceClientDao.findByKey(consumerKey);
        if (sc != null) {
            Client client = new Client(sc.getKey(), sc.getSecret(), sc.getName(), sc.getUri());
            client.setId(sc.getId());
            client.setCallbackUri(sc.getUri());
            return client;
        }
        return null;
    }

    public RequestToken createRequestToken(RequestTokenRegistration reg) {
        logger.debug("createRequestToken() called");
        if (reg == null || reg.getClient() == null) {
            throw new OAuth1Exception(401, "invalid_consumer");
        }
        Client client = reg.getClient();
        String canonicalCallback = validateCallbackAllowed(client, reg.getCallback());
        ServiceClient sc = client.getId() != null
                ? serviceClientDao.find(client.getId())
                : serviceClientDao.findByKey(client.getConsumerKey());
        if (sc == null) {
            throw new OAuth1Exception(401, "invalid_consumer");
        }
        String tokenId = UUID.randomUUID().toString();
        String tokenSecret = UUID.randomUUID().toString();

        RequestToken rt = new RequestToken(client, tokenId, tokenSecret);
        List<OAuth1Permission> perms = new ArrayList<>();
        StringBuilder scopeStr = new StringBuilder();

        if (reg.getScopes() != null) {
            for (String scope : reg.getScopes()) {
                perms.add(new OAuth1Permission(scope, scope));
                scopeStr.append(scope).append(" ");
            }
        }
        rt.setScopes(perms);
        rt.setCallback(canonicalCallback);

        ServiceRequestToken srt = new ServiceRequestToken();
        srt.setCallback(rt.getCallback());
        srt.setClientId(sc.getId());
        srt.setDateCreated(new Date());
        srt.setTokenId(rt.getTokenKey());
        srt.setTokenSecret(rt.getTokenSecret());
        srt.setScopes(scopeStr.toString().trim());
        serviceRequestTokenDao.persist(srt);

        return rt;
    }

    public RequestToken getRequestToken(String tokenId) {
        ServiceRequestToken srt = serviceRequestTokenDao.findByTokenId(tokenId);
        if (srt == null) return null;

        // expire after 1 hour
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.HOUR, -1);
        if (srt.getDateCreated() == null || srt.getDateCreated().before(cal.getTime())) {
            serviceRequestTokenDao.remove(srt);
            return null;
        }
        if (srt.getClientId() == null) {
            serviceRequestTokenDao.remove(srt);
            return null;
        }
        ServiceClient sc = serviceClientDao.find(srt.getClientId());
        if (sc == null) {
            serviceRequestTokenDao.remove(srt);
            return null;
        }
        Client client = new Client(sc.getKey(), sc.getSecret(), sc.getName(), sc.getUri());
        client.setId(sc.getId());
        client.setCallbackUri(sc.getUri());

        RequestToken rt = new RequestToken(client, srt.getTokenId(), srt.getTokenSecret());
        List<OAuth1Permission> perms = new ArrayList<>();
        if (srt.getScopes() != null && !srt.getScopes().isBlank()) {
            for (String scope : srt.getScopes().trim().split("\\s+")) {
                perms.add(new OAuth1Permission(scope, scope));
            }
        }
        rt.setScopes(perms);
        rt.setCallback(srt.getCallback());
        rt.setVerifier(srt.getVerifier());

        return rt;
    }

    private static final String INVALID_REQUEST_TOKEN = "Invalid request token";

    public AccessToken createAccessToken(RequestToken requestToken) {
        if (requestToken == null || requestToken.getClient() == null) {
            throw new OAuth1Exception(401, INVALID_REQUEST_TOKEN);
        }
        ServiceRequestToken srt = serviceRequestTokenDao.findByTokenId(requestToken.getTokenKey());
        if (srt == null) throw new OAuth1Exception(401, INVALID_REQUEST_TOKEN);

        // Consume the request token atomically BEFORE minting: the bulk DELETE takes a DB row lock, so
        // two concurrent /token exchanges serialize on it — the winner removes exactly one row
        // (rowcount 1) and proceeds; the loser sees rowcount 0 and is rejected. OAuth1 request tokens
        // are single-use, and this is race-free across the cluster (single DB), regardless of
        // transaction commit timing. A JVM-only synchronized/striped lock could NOT guarantee this:
        // this class is @Transactional, so a subsequent remove(srt) would not commit until after the
        // lock's scope had ended, leaving a window where a second caller reads the row as still live
        // and mints a second access token from the same request token.
        int consumed = serviceRequestTokenDao.deleteByTokenId(requestToken.getTokenKey());
        if (consumed == 0) {
            throw new OAuth1Exception(401, INVALID_REQUEST_TOKEN);
        }

        String accessTokenId = UUID.randomUUID().toString();
        String tokenSecret = UUID.randomUUID().toString();
        long issuedAt = System.currentTimeMillis() / 1000;

        // The client is looked up only AFTER the atomic consume above, so a lost race never reads the client.
        // Prefer the persisted clientId primary key when present; fall back to consumerKey for unit fixtures.
        ServiceClient sc = srt.getClientId() != null
                ? serviceClientDao.find(srt.getClientId())
                : serviceClientDao.findByKey(requestToken.getClient().getConsumerKey());
        if (sc == null
                || (sc.getKey() != null && !sc.getKey().equals(requestToken.getClient().getConsumerKey()))
                || (requestToken.getClient().getId() != null && !requestToken.getClient().getId().equals(sc.getId()))) {
            throw new OAuth1Exception(401, INVALID_REQUEST_TOKEN);
        }
        long lifetime = OAuthAccessTokenLifetime.forClient(sc);

        List<OAuth1Permission> grantedScopes = requestToken.getScopes() == null ? List.of() : requestToken.getScopes();
        AccessToken at = new AccessToken(requestToken.getClient(), accessTokenId, tokenSecret, lifetime, issuedAt);
        at.setSubject(new UserSubject(srt.getProviderNo(), new ArrayList<>()));
        at.setScopes(grantedScopes);

        ServiceAccessToken sat = new ServiceAccessToken();
        sat.setClientId(sc.getId());
        sat.setDateCreated(new Date());
        sat.setIssued(issuedAt);
        sat.setLifetime(lifetime);
        sat.setTokenId(accessTokenId);
        sat.setTokenSecret(tokenSecret);
        sat.setProviderNo(srt.getProviderNo());
        sat.setScopes(String.join(" ", grantedScopes.stream()
            .map(OAuth1Permission::getPermission).toArray(String[]::new)));

        serviceAccessTokenDao.persist(sat);

        return at;
    }

    public void removeToken(String tokenId) {
        ServiceRequestToken srt = serviceRequestTokenDao.findByTokenId(tokenId);
        if (srt != null) serviceRequestTokenDao.remove(srt);

        ServiceAccessToken sat = serviceAccessTokenDao.findByTokenId(tokenId);
        if (sat != null) serviceAccessTokenDao.remove(sat);
    }

    public String finalizeAuthorization(RequestToken requestToken) throws OAuth1Exception {
        return finalizeAuthorization(requestToken, null);
    }

    public String finalizeAuthorization(RequestToken requestToken, String providerNo) throws OAuth1Exception {
        logger.debug("finalizeAuthorization() called");
        // RequestToken requestToken = data.getToken(); - now passing the token directly. 
        requestToken.setVerifier(UUID.randomUUID().toString());
        ServiceRequestToken srt = serviceRequestTokenDao.findByTokenId(requestToken.getTokenKey());
        if (srt != null) {
            srt.setVerifier(requestToken.getVerifier());
            if (providerNo != null && !providerNo.isBlank()) {
                srt.setProviderNo(providerNo);
            }
            serviceRequestTokenDao.merge(srt);
        }
        return requestToken.getVerifier();
    }
 

    public String getAccessTokenSecret(String accessTokenId) {
        ServiceAccessToken sat = findUnexpiredAccessToken(accessTokenId);
        return sat != null ? sat.getTokenSecret() : null;
    }

    /**
     * Retrieves a signing secret only for an unexpired grant owned by the supplied consumer.
     *
     * @param accessTokenId the persisted access-token key
     * @param consumerKey the registered consumer key that must own the grant
     * @return the original token secret, or {@code null} if the token is missing, expired,
     *         malformed, or does not belong to an existing client with this consumer key
     */
    public String getAccessTokenSecret(String accessTokenId, String consumerKey) {
        ServiceAccessToken token = findUnexpiredAccessToken(accessTokenId);
        if (token == null || token.getClientId() == null || consumerKey == null) {
            return null;
        }
        ServiceClient client = serviceClientDao.find(token.getClientId());
        return client != null && consumerKey.equals(client.getKey()) ? token.getTokenSecret() : null;
    }

    public String getProviderNoByAccessToken(String accessTokenId) {
        ServiceAccessToken sat = findUnexpiredAccessToken(accessTokenId);
        return sat != null ? sat.getProviderNo() : null;
    }

    public String getRequestTokenSecret(String requestTokenId) {
        ServiceRequestToken srt = serviceRequestTokenDao.findByTokenId(requestTokenId);
        return srt != null ? srt.getTokenSecret() : null;
    }

    /**
     * Retrieves a request-token signing secret only when the request token is unexpired and owned by
     * an existing client matching the supplied consumer key.
     *
     * @param requestTokenId String the persisted request-token identifier
     * @param consumerKey String the registered OAuth consumer key that must own the request token
     * @return String the request-token signing secret, or {@code null} when missing, expired, orphaned, or mismatched
     * @since 2026-11-28
     */
    public String getRequestTokenSecret(String requestTokenId, String consumerKey) {
        if (consumerKey == null) {
            return null;
        }
        RequestToken rt = getRequestToken(requestTokenId);
        if (rt == null || rt.getClient() == null || !consumerKey.equals(rt.getClient().getConsumerKey())) {
            return null;
        }
        return rt.getTokenSecret();
    }

    /**
     * Records an OAuth 1.0a request nonce as consumed, rejecting it as a replay
     * if the same (consumerKey, tokenId, nonce) combination has already been
     * seen. Callers must only invoke this after the request signature has been
     * verified, so an attacker cannot poison the store for a legitimate client.
     *
     * @param consumerKey     the request's oauth_consumer_key (required).
     * @param tokenId         the request's oauth_token, or null for the token
     *                        initiate step; stored as an empty string when absent.
     * @param nonce           the request's oauth_nonce (required).
     * @param oauthTimestamp  the request's oauth_timestamp, retained for pruning.
     * @param retentionSeconds how long a consumed nonce must be remembered; older
     *                        entries are pruned because their timestamp can no
     *                        longer pass the freshness check and cannot be replayed.
     * @throws OAuth1Exception 401 when the nonce has already been consumed.
     */
    public void consumeNonce(String consumerKey, String tokenId, String nonce,
            long oauthTimestamp, long retentionSeconds) throws OAuth1Exception {
        // A non-positive retention would set the prune cutoff at/after "now" and
        // delete still-replayable nonces, silently disabling replay protection.
        if (retentionSeconds <= 0) {
            throw new IllegalArgumentException("retentionSeconds must be positive");
        }
        // consumerKey and nonce are mandatory; only tokenId may be absent (the
        // token-initiate step carries no oauth_token). Reject blank (including
        // whitespace-only) values explicitly rather than silently coalescing, so
        // a replay key is never built from empty values.
        if (consumerKey == null || consumerKey.isBlank() || nonce == null || nonce.isBlank()) {
            throw new OAuth1Exception(400, "invalid_oauth_parameters");
        }
        String key = consumerKey;
        String token = tokenId == null ? "" : tokenId;
        String nonceValue = nonce;

        // Reject oversized values up front so they fail with a clean OAuth error
        // instead of a DB-level fault, and so the only integrity violation the
        // insert below can raise is the unique-key duplicate (a replay).
        if (key.length() > MAX_NONCE_FIELD_LENGTH
                || token.length() > MAX_NONCE_FIELD_LENGTH
                || nonceValue.length() > MAX_NONCE_FIELD_LENGTH) {
            throw new OAuth1Exception(400, "oauth_parameter_too_long");
        }

        // Drop nonces that can no longer pass the timestamp freshness window so
        // the table stays bounded. Throttled so this DELETE does not run on
        // every signed request.
        long now = System.currentTimeMillis() / 1000;
        if (now - lastNoncePruneEpochSeconds >= NONCE_PRUNE_INTERVAL_SECONDS) {
            lastNoncePruneEpochSeconds = now;
            serviceOAuthNonceDao.deleteOlderThan(now - retentionSeconds);
        }

        ServiceOAuthNonce consumed = new ServiceOAuthNonce();
        consumed.setNonceKeyHash(nonceKeyHash(key, token, nonceValue));
        consumed.setConsumerKey(key);
        consumed.setTokenId(token);
        consumed.setNonce(nonceValue);
        consumed.setOauthTimestamp(oauthTimestamp);
        consumed.setDateCreated(new Date());
        try {
            serviceOAuthNonceDao.persist(consumed);
            // Force the INSERT now: the unique key on nonceKeyHash is the single
            // source of truth for replay detection, so a duplicate (sequential or
            // concurrent) is rejected here as a replay rather than surfacing as a
            // 500 at commit time. Only a constraint violation is treated as a
            // replay; other failures propagate so a real DB fault is not masked.
            serviceOAuthNonceDao.flush();
        } catch (DataIntegrityViolationException | ConstraintViolationException duplicate) {
            throw new OAuth1Exception(401, "nonce_replayed");
        }
    }

    /**
     * Derives the unique-key hash for a consumed nonce. Hashing a
     * length-prefixed encoding of the canonical tuple keeps the unique index
     * fixed-size and avoids both index key-length limits and ambiguity between
     * field boundaries (e.g. ("ab","c") vs ("a","bc")).
     */
    private static String nonceKeyHash(String consumerKey, String tokenId, String nonce) {
        String encoded = consumerKey.length() + ":" + consumerKey
                + "|" + tokenId.length() + ":" + tokenId
                + "|" + nonce.length() + ":" + nonce;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(encoded.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is mandated by the Java platform, so this cannot happen.
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    /**
     * The persisted access token for {@code accessTokenId} if it exists and is unexpired, otherwise
     * {@code null} (an expired token is removed as a side effect). Callers can read both the provider
     * ({@link ServiceAccessToken#getProviderNo()}) and the granted scopes ({@link ServiceAccessToken#getScopes()})
     * off the returned entity in a single lookup, rather than loading the token twice.
     */
    public ServiceAccessToken findUnexpiredAccessToken(String accessTokenId) {
        ServiceAccessToken sat = serviceAccessTokenDao.findByTokenId(accessTokenId);
        if (sat == null) {
            return null;
        }
        if (isAccessTokenExpired(sat)) {
            logger.debug("Rejecting expired OAuth access token id={}", sat.getId());
            serviceAccessTokenDao.remove(sat);
            return null;
        }
        return sat;
    }

    private boolean isAccessTokenExpired(ServiceAccessToken token) {
        return OAuthAccessTokenLifetime.isExpired(token.getIssued(), token.getLifetime(),
                System.currentTimeMillis() / 1000);
    }

    private static final String CALLBACK_NOT_ALLOWED = "callback_uri not allowed";

    private static String validateCallbackAllowed(Client client, String requestedCallback) {
        String registeredCallback = client.getCallbackUri();
        if (requestedCallback == null || requestedCallback.isBlank()) {
            return null;
        }
        if (registeredCallback == null || registeredCallback.isBlank()) {
            throw new OAuth1Exception(400, CALLBACK_NOT_ALLOWED);
        }

        if (isOutOfBandCallback(registeredCallback)) {
            if (!isOutOfBandCallback(requestedCallback)) {
                throw new OAuth1Exception(400, CALLBACK_NOT_ALLOWED);
            }
            return OOB_CALLBACK;
        }
        if (isOutOfBandCallback(requestedCallback)) {
            throw new OAuth1Exception(400, CALLBACK_NOT_ALLOWED);
        }

        String registered = normalizeCallbackForComparison(registeredCallback);
        String requested = normalizeCallbackForComparison(requestedCallback);
        if (!isCallbackPrefixAllowed(requested, registered)) {
            throw new OAuth1Exception(400, CALLBACK_NOT_ALLOWED);
        }
        return requested;
    }

    private static boolean isCallbackPrefixAllowed(String requested, String registered) {
        if (!requested.startsWith(registered)) {
            return false;
        }
        if (requested.length() == registered.length()) {
            return true;
        }
        char next = requested.charAt(registered.length());
        if (registered.contains("#")) {
            return false;
        }
        if (registered.contains("?")) {
            return next == '&' || next == '#';
        }
        return registered.endsWith("/") || next == '/' || next == '?' || next == '#';
    }

    private static final String INVALID_CALLBACK = "invalid_callback";
    private static final String UPPER_HEX = "0123456789ABCDEF";

    private static String normalizeCallbackForComparison(String callback) {
        return normalizeCallbackUri(callback);
    }

    static String normalizeCallbackUri(String callback) {
        try {
            URI initial = URI.create(callback);
            String scheme = normalizeScheme(initial);
            if (!isHttpScheme(scheme)) {
                throw new OAuth1Exception(400, "invalid_callback_scheme");
            }
            String host = initial.getHost();
            if (host == null || host.isBlank()) {
                throw new OAuth1Exception(400, INVALID_CALLBACK);
            }
            int port = canonicalPort(scheme, initial.getPort());
            String authority = buildCanonicalAuthority(
                    scheme, initial.getRawUserInfo(), toAsciiLowerCase(host), port);
            String path = canonicalizeCallbackPath(initial.getRawPath());
            String query = initial.getRawQuery() == null
                    ? "" : "?" + canonicalizeRfc3986PercentEncoding(initial.getRawQuery());
            String fragment = initial.getRawFragment() == null
                    ? "" : "#" + canonicalizeRfc3986PercentEncoding(initial.getRawFragment());
            return authority + path + query + fragment;
        } catch (OAuth1Exception e) {
            throw e;
        } catch (IllegalArgumentException | URISyntaxException _) {
            throw new OAuth1Exception(400, INVALID_CALLBACK);
        }
    }

    private static int canonicalPort(String scheme, int port) {
        if ((port == 80 && "http".equals(scheme)) || (port == 443 && "https".equals(scheme))) {
            return -1;
        }
        return port;
    }

    private static String buildCanonicalAuthority(
            String scheme, String rawUserInfo, String lowerHost, int port) throws URISyntaxException {
        String hostPort = new URI(null, null, lowerHost, port, null, null, null).getRawAuthority();
        if (rawUserInfo == null) {
            return scheme + "://" + hostPort;
        }
        return scheme + "://" + canonicalizeRfc3986PercentEncoding(rawUserInfo) + "@" + hostPort;
    }

    private static String canonicalizeCallbackPath(String rawPath) {
        if (rawPath == null || rawPath.isEmpty()) {
            return "/";
        }
        String canonical = canonicalizeRfc3986PercentEncoding(rawPath);
        if (canonical.contains("%2F") || canonical.contains("%5C") || canonical.contains("%00")) {
            throw new OAuth1Exception(400, INVALID_CALLBACK);
        }
        for (String segment : canonical.split("/", -1)) {
            if (".".equals(segment) || "..".equals(segment)) {
                throw new OAuth1Exception(400, INVALID_CALLBACK);
            }
        }
        return canonical;
    }

    static String canonicalizeRfc3986PercentEncoding(String raw) {
        StringBuilder out = new StringBuilder(raw.length());
        int index = 0;
        while (index < raw.length()) {
            char ch = raw.charAt(index);
            if (ch != '%') {
                out.append(ch);
                index += 1;
            } else {
                appendCanonicalPercentEscape(raw, index, out);
                index += 3;
            }
        }
        return out.toString();
    }

    private static void appendCanonicalPercentEscape(String raw, int index, StringBuilder out) {
        if (index + 2 >= raw.length()) {
            throw new IllegalArgumentException("Incomplete percent escape");
        }
        int hi = asciiHexValue(raw.charAt(index + 1));
        int lo = asciiHexValue(raw.charAt(index + 2));
        if (hi < 0 || lo < 0) {
            throw new IllegalArgumentException("Invalid percent escape");
        }
        int octet = (hi << 4) | lo;
        if (isRfc3986Unreserved(octet)) {
            out.append((char) octet);
        } else {
            out.append('%').append(UPPER_HEX.charAt(hi)).append(UPPER_HEX.charAt(lo));
        }
    }

    private static int asciiHexValue(char ch) {
        if (ch >= '0' && ch <= '9') {
            return ch - '0';
        }
        if (ch >= 'A' && ch <= 'F') {
            return ch - 'A' + 10;
        }
        if (ch >= 'a' && ch <= 'f') {
            return ch - 'a' + 10;
        }
        return -1;
    }

    private static boolean isRfc3986Unreserved(int octet) {
        boolean alphaNum = (octet >= 'A' && octet <= 'Z')
                || (octet >= 'a' && octet <= 'z')
                || (octet >= '0' && octet <= '9');
        return alphaNum || octet == '-' || octet == '.' || octet == '_' || octet == '~';
    }

    private static boolean isOutOfBandCallback(String callback) {
        return asciiEqualsIgnoreCase(callback, OOB_CALLBACK);
    }

    private static String normalizeScheme(URI uri) {
        String scheme = uri.getScheme();
        return scheme == null ? null : toAsciiLowerCase(scheme);
    }

    private static boolean isHttpScheme(String scheme) {
        return "http".equals(scheme) || "https".equals(scheme);
    }

    private static boolean asciiEqualsIgnoreCase(String actual, String expected) {
        return actual != null && toAsciiLowerCase(actual).equals(expected);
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

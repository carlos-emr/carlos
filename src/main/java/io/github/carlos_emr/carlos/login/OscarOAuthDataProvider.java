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
        // The consumer key is not authenticated yet: do not log it.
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
        validateCallbackAllowed(reg);
        String tokenId = UUID.randomUUID().toString();
        String tokenSecret = UUID.randomUUID().toString();

        RequestToken rt = new RequestToken(reg.getClient(), tokenId, tokenSecret);
        List<OAuth1Permission> perms = new ArrayList<>();
        StringBuilder scopeStr = new StringBuilder();

        if (reg.getScopes() != null) {
            for (String scope : reg.getScopes()) {
                perms.add(new OAuth1Permission(scope, scope));
                scopeStr.append(scope).append(" ");
            }
        }
        rt.setScopes(perms);
        rt.setCallback(reg.getCallback());

        Client client = rt.getClient();
        ServiceClient sc = client != null ? serviceClientDao.findByKey(client.getConsumerKey()) : null;
        if (sc == null) {
            throw new OAuth1Exception(401, "Invalid client");
        }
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
        if (isRequestTokenExpired(srt)) {
            serviceRequestTokenDao.remove(srt);
            return null;
        }

        ServiceClient sc = srt.getClientId() == null ? null : serviceClientDao.find(srt.getClientId());
        if (sc == null) {
            logger.warn("Removing orphaned OAuth request token id={} with missing clientId={}",
                    srt.getId(), srt.getClientId());
            serviceRequestTokenDao.remove(srt);
            return null;
        }
        Client client = new Client(sc.getKey(), sc.getSecret(), sc.getName(), sc.getUri());
        client.setId(sc.getId());
        client.setCallbackUri(sc.getUri());

        RequestToken rt = new RequestToken(client, srt.getTokenId(), srt.getTokenSecret());
        List<OAuth1Permission> perms = new ArrayList<>();
        if (srt.getScopes() != null && !srt.getScopes().isBlank()) {
            for (String scope : srt.getScopes().split(" ")) {
                if (!scope.isEmpty()) {
                    perms.add(new OAuth1Permission(scope, scope));
                }
            }
        }
        rt.setScopes(perms);
        rt.setCallback(srt.getCallback());
        rt.setVerifier(srt.getVerifier());

        return rt;
    }

    // public String finalizeAuthorization(Token data) throws OAuthServiceException {
    //     logger.debug("finalizeAuthorization() called");
    //     RequestToken requestToken = data.getToken();
    //     requestToken.setVerifier(UUID.randomUUID().toString());
    //     ServiceRequestToken srt = serviceRequestTokenDao.findByTokenId(requestToken.getTokenKey());
    //     if (srt != null) {
    //         srt.setVerifier(requestToken.getVerifier());
    //         serviceRequestTokenDao.merge(srt);
    //     }
    //     return requestToken.getVerifier();
    // }

    private static final String INVALID_REQUEST_TOKEN = "Invalid request token";

    public AccessToken createAccessToken(RequestToken requestToken) {
        if (requestToken == null || requestToken.getClient() == null) {
            throw new OAuth1Exception(401, INVALID_REQUEST_TOKEN);
        }
        // Locking read first: a plain (snapshot) read here would let a concurrent exchange that
        // consumed the token make the DELETE below fail with MariaDB error 1020 (HTTP 500) instead
        // of the loser's 401. Locked, the loser waits for the winner and then finds no row.
        ServiceRequestToken srt = serviceRequestTokenDao.findByTokenIdForUpdate(requestToken.getTokenKey());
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
        // The persisted clientId binds the request token to the client that obtained it; the consumer key
        // is the fallback for fixtures without one. The client presenting the token must be that client.
        // The lifetime is computed once so the in-memory and the persisted token always agree.
        ServiceClient sc = srt.getClientId() != null
                ? serviceClientDao.find(srt.getClientId())
                : serviceClientDao.findByKey(requestToken.getClient().getConsumerKey());
        if (sc == null) {
            throw new OAuth1Exception(401, "Invalid client");
        }
        if ((sc.getKey() != null && !sc.getKey().equals(requestToken.getClient().getConsumerKey()))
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
        // Locking read as the first statement of this transaction. With a plain snapshot read, a
        // concurrent consent, exchange or expiry cleanup that changed the row before the
        // conditional UPDATE below would raise MariaDB error 1020 (innodb_snapshot_isolation) and
        // surface as HTTP 500. Locked, a concurrent writer is waited for and its outcome observed:
        // a consumed or expired token is 400, an already approved one is 409.
        ServiceRequestToken srt = serviceRequestTokenDao.findByTokenIdForUpdate(requestToken.getTokenKey());
        if (srt == null) {
            throw new OAuth1Exception(400, "invalid_request_token");
        }
        if (srt.getVerifier() != null && !srt.getVerifier().isBlank()) {
            throw new OAuth1Exception(409, "request_token_already_authorized");
        }
        String verifier = UUID.randomUUID().toString();
        String normalizedProviderNo = (providerNo != null && !providerNo.isBlank()) ? providerNo : null;
        int updated = serviceRequestTokenDao.setVerifierIfUnset(
                requestToken.getTokenKey(), verifier, normalizedProviderNo);
        if (updated == 0) {
            // Unreachable while the row lock is held; kept so a missed lock still fails closed.
            if (serviceRequestTokenDao.findByTokenId(requestToken.getTokenKey()) == null) {
                throw new OAuth1Exception(400, "invalid_request_token");
            }
            throw new OAuth1Exception(409, "request_token_already_authorized");
        }
        requestToken.setVerifier(verifier);
        return verifier;
    }
 

    /**
     * Retrieves a signing secret only for an unexpired grant owned by the supplied consumer. There is
     * deliberately no lookup by token alone: a token secret is only ever needed to verify a request
     * signed by the consumer the token was issued to.
     *
     * @param accessTokenId the persisted access-token key
     * @param consumerKey the registered consumer key that must own the grant
     * @return the original token secret, or {@code null} if the token is missing, expired,
     *         malformed, or does not belong to an existing client with this consumer key
     */
    public String getAccessTokenSecret(String accessTokenId, String consumerKey) {
        ServiceAccessToken token = findUnexpiredAccessToken(accessTokenId, consumerKey);
        return token != null ? token.getTokenSecret() : null;
    }

    /**
     * The unexpired access token {@code accessTokenId}, only if it was issued to the client registered
     * under {@code consumerKey}. The {@code /ws/services} interceptor resolves the acting provider through
     * this lookup, so a consumer can never act with a grant issued to another consumer.
     *
     * @param accessTokenId the persisted access-token key
     * @param consumerKey the registered consumer key that must own the grant
     * @return the token, or {@code null} if it is missing, expired (and then removed), has no client,
     *         or belongs to a different or deleted client
     */
    public ServiceAccessToken findUnexpiredAccessToken(String accessTokenId, String consumerKey) {
        ServiceAccessToken token = findUnexpiredAccessToken(accessTokenId);
        if (token == null || !isIssuedTo(token.getClientId(), consumerKey)) {
            return null;
        }
        return token;
    }

    /** Whether {@code clientId} names an existing client whose consumer key is exactly {@code consumerKey}. */
    private boolean isIssuedTo(Integer clientId, String consumerKey) {
        if (clientId == null || consumerKey == null) {
            return false;
        }
        ServiceClient client = serviceClientDao.find(clientId);
        return client != null && consumerKey.equals(client.getKey());
    }

    public String getProviderNoByAccessToken(String accessTokenId) {
        ServiceAccessToken sat = findUnexpiredAccessToken(accessTokenId);
        return sat != null ? sat.getProviderNo() : null;
    }

    /**
     * The secret of an unexpired request token, only if it was issued to the client registered under
     * {@code consumerKey}; it signs the token-exchange request (RFC 5849 s2.3). Like
     * {@link #getRequestToken(String)}, a token older than one hour is removed and treated as unknown.
     *
     * @param requestTokenId the persisted request-token key
     * @param consumerKey the registered consumer key that must own the request token
     * @return the token secret, or {@code null} if the token is missing, expired or another client's
     */
    public String getRequestTokenSecret(String requestTokenId, String consumerKey) {
        ServiceRequestToken srt = serviceRequestTokenDao.findByTokenId(requestTokenId);
        if (srt == null) {
            return null;
        }
        if (isRequestTokenExpired(srt)) {
            serviceRequestTokenDao.remove(srt);
            return null;
        }
        return isIssuedTo(srt.getClientId(), consumerKey) ? srt.getTokenSecret() : null;
    }

    /** Request tokens live for one hour from creation. */
    private static boolean isRequestTokenExpired(ServiceRequestToken srt) {
        if (srt.getDateCreated() == null) {
            return true;
        }
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.HOUR, -1);
        return srt.getDateCreated().before(cal.getTime());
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

    private static void validateCallbackAllowed(RequestTokenRegistration reg) {
        Client client = reg.getClient();
        String registeredCallback = client == null ? null : client.getCallbackUri();
        String requestedCallback = reg.getCallback();
        if (requestedCallback == null || requestedCallback.isBlank()) {
            return;
        }
        if (registeredCallback == null || registeredCallback.isBlank()) {
            throw new OAuth1Exception(400, "callback_uri not allowed");
        }

        if (isOutOfBandCallback(registeredCallback)) {
            if (!isOutOfBandCallback(requestedCallback)) {
                throw new OAuth1Exception(400, "callback_uri not allowed");
            }
            return;
        }
        if (isOutOfBandCallback(requestedCallback)) {
            throw new OAuth1Exception(400, "callback_uri not allowed");
        }

        String registered = normalizeCallbackForComparison(registeredCallback);
        String requested = normalizeCallbackForComparison(requestedCallback);
        if (!isCallbackPrefixAllowed(requested, registered)) {
            throw new OAuth1Exception(400, "callback_uri not allowed");
        }
    }

    private static boolean isCallbackPrefixAllowed(String requested, String registered) {
        if (!requested.startsWith(registered)) {
            return false;
        }
        if (requested.length() == registered.length()) {
            return true;
        }
        char next = requested.charAt(registered.length());
        if (registered.contains("?")) {
            return next == '&' || next == '#';
        }
        if (registered.contains("#")) {
            return false;
        }
        return registered.endsWith("/") || next == '/' || next == '?' || next == '#';
    }

    private static String normalizeCallbackForComparison(String callback) {
        try {
            URI uri = URI.create(callback).normalize();
            String scheme = normalizeScheme(uri);
            if (!isHttpScheme(scheme)) {
                throw new OAuth1Exception(400, "invalid_callback_scheme");
            }
            String host = uri.getHost();
            if (host == null || host.isBlank()) {
                throw new OAuth1Exception(400, "invalid_callback");
            }
            host = toAsciiLowerCase(host);
            int port = uri.getPort();
            if ((port == 80 && "http".equals(scheme))
                    || (port == 443 && "https".equals(scheme))) {
                port = -1;
            }
            String path = (uri.getPath() == null || uri.getPath().isEmpty()) ? "/" : uri.getPath();
            return new URI(scheme, uri.getUserInfo(), host, port, path, uri.getQuery(), uri.getFragment()).toString();
        } catch (OAuth1Exception e) {
            throw e;
        } catch (IllegalArgumentException | URISyntaxException e) {
            throw new OAuth1Exception(400, "invalid_callback");
        }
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

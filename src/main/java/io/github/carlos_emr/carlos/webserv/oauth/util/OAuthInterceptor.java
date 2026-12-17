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

/*
 * Written by Brandon Aubie <brandon@aubie.ca>
 */

/**
 * OAuthInterceptor
 *
 * Purpose:
 *   CXF phase interceptor that wires OAuth1 requests into OSCAR’s provider model.
 *
 * Responsibilities:
 *   • Detect OAuth 1.0a requests on incoming HTTP messages.
 *   • Verify the request signature on the RESOURCE leg: the signing key needs the
 *     secret of an access token issued to the signing consumer.
 *   • Resolve the access token only if it belongs to the signing consumer, and its
 *     provider only if that provider exists and is not inactive (status "0"), the
 *     same rule interactive login applies.
 *   • Attach a LoggedInInfo object to the HttpServletRequest for downstream use.
 *
 * Design notes:
 *   • Runs in Phase.READ, before JAXRSInInterceptor (UNMARSHAL) selects the resource
 *     method and reads the entity body, so an unauthenticated caller never gets a
 *     body parsed, a provider or filter run, or a 404/OPTIONS answer that maps the
 *     API. A form-encoded body is still covered by the signature: the
 *     verifier reads it through getParameterMap(), and CXF's form reader falls back
 *     to those servlet parameters once the container has consumed the stream.
 *   • Every refusal after the consumer is known is a 401 or 403 whose reason is
 *     fixed; nothing about whose token was presented is returned.
 *
 * Error handling:
 *   • Throws OAuth1Exception for missing/invalid consumer keys or providers.
 *   • Wraps errors in CXF Faults for consistent exception handling.
 *
 * Why simplified:
 *   • Replaces older CXF OAuth filter with a minimal interceptor that fits the
 *     current request format and avoids unused AppDefinition / verifier logic.
 */

package io.github.carlos_emr.carlos.webserv.oauth.util;

import java.time.Duration;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.message.Message;
import org.apache.cxf.phase.Phase;
import org.apache.cxf.phase.PhaseInterceptor;
import org.apache.cxf.transport.http.AbstractHTTPDestination;
import org.apache.logging.log4j.Logger;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.oauth.Client;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Exception;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Leg;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.login.OscarOAuthDataProvider;
import io.github.carlos_emr.carlos.login.AppOAuth1Config;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ServiceAccessToken;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1SignatureVerifier;
import io.github.carlos_emr.carlos.webserv.oauth.OAuthScopeEnforcement;
import io.github.carlos_emr.carlos.webserv.oauth.OAuthScopes;

@Component
public class OAuthInterceptor implements PhaseInterceptor<Message> {

    private static final Logger logger = MiscUtils.getLogger();

    /** OscarLog action recorded on a successful REST OAuth authentication (parity with SOAP WS_LOGIN_SUCCESS). */
    private static final String OAUTH_LOGIN_SUCCESS = "OAUTH_LOGIN_SUCCESS";
    /** OscarLog action recorded on a rejected REST OAuth authentication (parity with SOAP WS_LOGIN_FAILURE). */
    private static final String OAUTH_LOGIN_FAILURE = "OAUTH_LOGIN_FAILURE";
    /** OscarLog action recorded once when {@link FailureAuditBudget} starts dropping failure rows (#4429). */
    private static final String OAUTH_LOGIN_FAILURES_SUPPRESSED = "OAUTH_LOGIN_FAILURES_SUPPRESSED";
    private static final String ERROR_INVALID_SIGNATURE = "invalid_signature";
    /**
     * {@code provider.status} of an inactive provider account. Only this value refuses the provider's grants:
     * Login2Action refuses the same value at sign-in, so a provider who can still sign in (including a row
     * imported without a status) keeps their OAuth grants.
     */
    private static final String INACTIVE_PROVIDER_STATUS = "0";

    @Autowired
    private OscarOAuthDataProvider oauthDataProvider;

    @Autowired
    private ProviderDao providerDao;

    private AccountLivenessResolver accountLivenessResolver;

    @Autowired
    void setAccountLivenessResolver(AccountLivenessResolver accountLivenessResolver) {
        this.accountLivenessResolver = accountLivenessResolver;
    }

    @Resource
    private OAuth1SignatureVerifier verifier;

    private FailureAuditBudget failureAuditBudget = new FailureAuditBudget();

    /**
     * Consumer keys already warned about holding a token with no granted scopes, so the operator WARN is
     * written once per client rather than once per call. Size-bounded; an evicted key may warn again.
     */
    private final Cache<String, Boolean> scopelessTokenWarned = Caffeine.newBuilder()
            .maximumSize(1_000)
            .build();

    /**
     * A separate budget, keyed by consumer key, for failures that name a registered client but fail its
     * signature or timestamp check. Kept apart from {@link #failureAuditBudget} so an anonymous flood that
     * exhausts the server-wide budget cannot also hide attempts against a real client's credentials.
     */
    private final FailureAuditBudget knownClientFailureAuditBudget = new FailureAuditBudget();

    @Override
    public String getPhase() { return Phase.READ; }

    @Override
    public void handleMessage(Message message) throws Fault {
        HttpServletRequest req =
            (HttpServletRequest) message.get(AbstractHTTPDestination.HTTP_REQUEST);
        if (req != null) {
            req = OAuthRequestGuardInInterceptor.bindBoundedFormParameters(
                    message,
                    req,
                    OAuthRequestGuardInInterceptor.MAX_REST_FORM_BODY_BYTES,
                    OAuthRequestGuardInInterceptor.MAX_REST_FORM_PARAMETERS);
        }

        // 1) Fail closed: this interceptor guards the OAuth-only REST surface
        // (/ws/services). A request that carries no OAuth credentials cannot be
        // authenticated here, so reject it (401) instead of silently passing it
        // through. Passing it through left every handler that omits its own
        // privilege check reachable by an anonymous caller (unauthenticated PHI
        // reads / IDOR / mutations) — see #2798. Session/browser clients use the
        // separate session REST surface at /ws/rs (AuthenticationInInterceptor),
        // so this does not affect them. A null request (non-HTTP transport) also
        // cannot be authenticated, so it fails closed the same way.
        if (req == null || !OAuthRequestParser.isOAuth1Request(req)) {
            String remoteAddr = (req != null) ? req.getRemoteAddr() : null;
            auditAuthFailure(remoteAddr, null, false, false);
            throw toFault(message, new OAuth1Exception(401, "authentication_required"));
        }

        // Hoisted so the audit on both success and the auth-failure paths can record them.
        String ip = req.getRemoteAddr();
        String consumerKey = null;
        // Set once the request is proven to come from a registered client holding the access token's
        // secret. Refusals after that point (unknown_provider, insufficient_scope) are never budgeted.
        boolean signed = false;
        // Set once the consumer key resolves to a registered client; failures after that point are
        // budgeted per consumer key, apart from anonymous traffic.
        boolean knownClient = false;

        try {
            // 2) Pull oauth params
            Map<String, String> oauth = OAuthRequestParser.extractOAuthParameters(req);
            consumerKey        = oauth.get("oauth_consumer_key");
            String token       = oauth.get("oauth_token");

            if (consumerKey == null || consumerKey.isEmpty()) {
                throw new OAuth1Exception(400, "missing_consumer_key");
            }
            if (token == null || token.isEmpty()) {
                throw new OAuth1Exception(400, "missing_access_token");
            }

            // 3) Load client to get consumer secret
            Client client = oauthDataProvider.getClient(consumerKey);
            if (client == null) {
                throw new OAuth1Exception(401, "invalid_consumer");
            }
            knownClient = true;

            // 4) Verify signature + timestamp freshness
            AppOAuth1Config cfg = new AppOAuth1Config();
            cfg.setConsumerKey(client.getConsumerKey());
            cfg.setConsumerSecret(client.getSecret());

            // verifier will:
            //  - collect auth/query/form params
            //  - enforce oauth_timestamp skew (±5m)
            //  - sign with the secret of an access token issued to this consumer (RESOURCE leg; the leg
            //    is fixed here, never inferred from the request path)
            //  - recompute the HMAC and compare safely
            String tokenFromSig = verifier.verifySignature(req, cfg, OAuth1Leg.RESOURCE);

            // defensively ensure the same token was signed
            if (!token.equals(tokenFromSig)) {
                throw new OAuth1Exception(401, ERROR_INVALID_SIGNATURE);
            }
            signed = true;

            // 5) Resolve provider AND scopes from a single access-token load (the token's provider and its
            //    granted scopes both come off the same ServiceAccessToken, so we avoid a second lookup that
            //    could race token expiry/revocation between the two reads).
            //    The lookup is bound to the signing consumer: a grant issued to another client resolves to
            //    nothing even if a verifier change ever stopped binding the token secret.
            ServiceAccessToken accessToken = oauthDataProvider.findUnexpiredAccessToken(token, client.getConsumerKey());
            if (accessToken == null) {
                logger.warn("OAuth access token refused for consumer {}: unknown, expired or issued to another "
                        + "consumer", safeConsumerKey(consumerKey));
                throw new OAuth1Exception(401, "unknown_provider");
            }
            // Consumer keys are not unique in the schema: when the signing client has an id, the token must
            // also have been issued to that exact registration, not merely to one sharing its consumer key.
            if (client.getId() != null && !client.getId().equals(accessToken.getClientId())) {
                throw new OAuth1Exception(401, ERROR_INVALID_SIGNATURE);
            }
            String providerNo = accessToken.getProviderNo();
            Provider provider = providerDao.getProvider(providerNo);
            // An inactive provider's grants stop working with their account; deactivating a provider must
            // not leave a long-lived OAuth token acting as them.
            if (provider == null || INACTIVE_PROVIDER_STATUS.equals(provider.getStatus())) {
                logger.warn("OAuth access token refused for consumer {}: authorizing provider is missing or "
                        + "inactive", safeConsumerKey(consumerKey));
                throw new OAuth1Exception(401, "unknown_provider");
            }
            if (accountLivenessResolver == null || !accountLivenessResolver.isProviderLive(providerNo)) {
                logger.warn("OAuth access token refused for consumer {}: authorizing provider is not live",
                        safeConsumerKey(consumerKey));
                throw new OAuth1Exception(401, "unknown_provider");
            }

            // 5a) Gate the call by the OAuth access mode (issues #3083, #4419): the always-blocked list,
            //     then the legacy allowlist or the granted scopes. Opens fully only when an operator
            //     turned enforcement off or the endpoint is explicitly scope-exempt. Done before attaching
            //     LoggedInInfo so an out-of-scope call never reaches the resource with a security context.
            enforceScope(req, accessToken, consumerKey);

            LoggedInInfo info = new LoggedInInfo();
            info.setLoggedInProvider(provider);
            info.setIp(ip);
            req.setAttribute(info.getLoggedInInfoKey(), info);

            // 6) Audit the successful authentication (parity with SOAP WS_LOGIN_SUCCESS).
            auditAuthSuccess(providerNo, ip, consumerKey);

        } catch (OAuth1Exception e) {
            // Explicit auth outcome (e.g. 400 missing param, 401 invalid consumer/token):
            // carries its own intended status code. Record the rejection in the audit trail.
            auditAuthFailure(ip, consumerKey, signed, knownClient);
            throw toFault(message, e);
        } catch (IllegalArgumentException badSigOrTime) {
            // from verifier: missing/stale timestamp, bad signature, unknown token, etc.
            // These are client-side authentication failures -> 401.
            auditAuthFailure(ip, consumerKey, false, knownClient);
            throw toFault(message, new OAuth1Exception(401, ERROR_INVALID_SIGNATURE));
        } catch (Exception e) {
            // Anything else is an unexpected server-side failure (e.g. a data-access error),
            // NOT an authentication problem. Log the cause for diagnosis but return a generic
            // 500 so genuine outages are not masked as "bad credentials", and so the client
            // body reveals nothing about the internal failure. Deliberately NOT recorded as an
            // OAUTH_LOGIN_FAILURE so the audit trail stays distinct from genuine auth rejections.
            logger.error("Unexpected error during OAuth1 authentication", e);
            throw toFault(message, new OAuth1Exception(500, "oauth_processing_error"));
        }
    }

    /**
     * Records a successful REST OAuth authentication in the sanctioned OscarLog audit trail,
     * mirroring {@code AuthenticationInWSS4JInterceptor}'s WS_LOGIN_SUCCESS entry.
     *
     * <p>Only safe identifiers are persisted: the resolved providerNo, the remote IP, and the
     * consumer key. The oauth_token (bearer credential), consumer secret, and signature are
     * never logged.
     */
    private void auditAuthSuccess(String providerNo, String ip, String consumerKey) {
        // An audit-write hiccup must never deny an already-authenticated request, so guard the
        // call locally instead of relying on LogAction's internal exception handling.
        try {
            OscarLog oscarLog = new OscarLog();
            oscarLog.setProviderNo(providerNo);
            oscarLog.setAction(OAUTH_LOGIN_SUCCESS);
            oscarLog.setIp(ip);
            oscarLog.setContent(safeConsumerKey(consumerKey));
            LogAction.addLogSynchronous(oscarLog);
        } catch (Exception e) {
            logger.error("Failed to write OAUTH_LOGIN_SUCCESS audit entry", e);
        }
    }

    /**
     * Records a rejected REST OAuth authentication in the sanctioned OscarLog audit trail,
     * mirroring {@code AuthenticationInWSS4JInterceptor}'s WS_LOGIN_FAILURE entry. No providerNo
     * is recorded because the request never resolved to an authenticated provider.
     */
    private void auditAuthFailure(String ip, String consumerKey, boolean signed, boolean knownClient) {
        // #4429: an anonymous client can call /ws/services as fast as it likes, and each rejection used
        // to be one synchronous log-table insert. The budget bounds the rows; when it closes for an
        // address (or for everyone), one OAUTH_LOGIN_FAILURES_SUPPRESSED row says so, so the audit trail
        // still shows the flood without recording each request of it. Only unauthenticated refusals are
        // budgeted: a correctly signed call refused for its scope or provider comes from a registered
        // client holding a live token, and must always reach the audit trail. Otherwise an anonymous
        // flood could use up the budget and hide a compromised token probing beyond its grant. A failure
        // naming a registered client (bad signature or stale timestamp) draws on its own budget, keyed by
        // consumer key, for the same reason: anonymous traffic must not be able to crowd it out.
        FailureAuditBudget.Decision decision;
        if (signed) {
            decision = FailureAuditBudget.Decision.AUDIT;
        } else if (knownClient) {
            decision = knownClientFailureAuditBudget.admit(consumerKey);
        } else {
            decision = failureAuditBudget.admit(ip);
        }
        if (decision == FailureAuditBudget.Decision.SUPPRESS) {
            return;
        }
        // Guard the audit write so a logging failure cannot replace the intended 400/401 Fault
        // with an unexpected error surfaced to the caller.
        try {
            OscarLog oscarLog = new OscarLog();
            oscarLog.setIp(ip);
            if (decision == FailureAuditBudget.Decision.AUDIT) {
                oscarLog.setAction(OAUTH_LOGIN_FAILURE);
                oscarLog.setContent(safeConsumerKey(consumerKey));
            } else {
                boolean perKey = decision == FailureAuditBudget.Decision.SUPPRESS_ADDRESS_FROM_NOW;
                String scope;
                if (knownClient) {
                    scope = perKey ? "per-consumer limit reached for " + safeConsumerKey(consumerKey)
                            : "server-wide registered-client limit reached";
                } else {
                    scope = perKey ? "per-address limit reached" : "server-wide limit reached";
                }
                oscarLog.setAction(OAUTH_LOGIN_FAILURES_SUPPRESSED);
                oscarLog.setContent(scope);
                logger.warn("OAuth authentication failures exceeded the audit budget ({}); further "
                        + "OAUTH_LOGIN_FAILURE rows are suppressed for up to {}s",
                        scope, FailureAuditBudget.WINDOW_MILLIS / 1000);
            }
            LogAction.addLogSynchronous(oscarLog);
        } catch (Exception e) {
            logger.error("Failed to write OAUTH_LOGIN_FAILURE audit entry", e);
        }
    }

    /**
     * Bounds how many {@code OAUTH_LOGIN_FAILURE} rows rejected {@code /ws/services} calls can write
     * (#4429), per client address and server-wide, in fixed one-minute windows.
     *
     * <p>Within a window an address gets {@link #PER_ADDRESS_LIMIT} ordinary rows and then one
     * {@link Decision#SUPPRESS_ADDRESS_FROM_NOW} notice; everything after that is dropped until the window
     * ends. The server-wide limit does the same across all addresses, so a client rotating addresses (an
     * IPv6 prefix, say) cannot get around the per-address limit. The front door's {@code limit_req} is the
     * first line; this is the second, for direct-to-Tomcat traffic and for whatever the rate limit admits.
     *
     * <p>Address windows live in a size-bounded cache, so a flood of distinct addresses cannot grow memory
     * without limit; an address evicted early merely starts a fresh window. Thread-safe.
     *
     * <p>Public so the session REST surface's {@code AuthenticationInInterceptor} ({@code /ws/rs}) can bound its
     * {@code REST WS: NOT AUTHORIZED} rows the same way; each interceptor keeps its own instance.
     */
    public static final class FailureAuditBudget {

        public enum Decision {
            /** Write the ordinary failure row. */
            AUDIT,
            /** Write one notice that this address's rows are suppressed for the rest of the window. */
            SUPPRESS_ADDRESS_FROM_NOW,
            /** Write one notice that all rows are suppressed for the rest of the window. */
            SUPPRESS_ALL_FROM_NOW,
            /** Write nothing. */
            SUPPRESS
        }

        public static final long WINDOW_MILLIS = 60_000L;
        public static final int PER_ADDRESS_LIMIT = 10;
        public static final int SERVER_WIDE_LIMIT = 300;
        private static final int MAX_TRACKED_ADDRESSES = 10_000;
        private static final String UNKNOWN_ADDRESS = "unknown";

        private final LongSupplier clock;
        private final Cache<String, Window> addressWindows = Caffeine.newBuilder()
                .maximumSize(MAX_TRACKED_ADDRESSES)
                .expireAfterAccess(Duration.ofMillis(2 * WINDOW_MILLIS))
                .build();
        private final Window serverWindow = new Window();

        /** A budget on {@link #monotonicMillis()}, the clock every production interceptor uses. */
        public FailureAuditBudget() {
            this(FailureAuditBudget::monotonicMillis);
        }

        /**
         * @param clock milliseconds from an arbitrary origin, which should never run backwards: a reading
         *              before the open window's start counts in that window rather than reopening it
         */
        public FailureAuditBudget(LongSupplier clock) {
            this.clock = clock;
        }

        /**
         * Milliseconds from {@link System#nanoTime()}, which never runs backwards, whatever happens to the
         * wall clock.
         *
         * @return a reading in milliseconds, meaningful only as a difference from another reading
         */
        public static long monotonicMillis() {
            return TimeUnit.NANOSECONDS.toMillis(System.nanoTime());
        }

        public Decision admit(String address) {
            String key = (address == null || address.isBlank()) ? UNKNOWN_ADDRESS : address;
            int addressCount = addressWindows.get(key, k -> new Window()).increment(clock);
            if (addressCount > PER_ADDRESS_LIMIT + 1) {
                return Decision.SUPPRESS;
            }
            // Only rows that would be written count against the server-wide budget.
            int serverCount = serverWindow.increment(clock);
            if (serverCount > SERVER_WIDE_LIMIT + 1) {
                return Decision.SUPPRESS;
            }
            if (serverCount == SERVER_WIDE_LIMIT + 1) {
                return Decision.SUPPRESS_ALL_FROM_NOW;
            }
            return addressCount == PER_ADDRESS_LIMIT + 1 ? Decision.SUPPRESS_ADDRESS_FROM_NOW : Decision.AUDIT;
        }

        /**
         * A fixed window: the count resets once {@link #WINDOW_MILLIS} has passed since it opened.
         *
         * <p>The clock is read inside this lock, so readings reach a window in the order they were taken and a
         * call paused before counting cannot bring an old time to a window another call has since opened. A
         * reading before the window's start (only possible with a clock that runs backwards, which the
         * production clock never does) counts in the open window and never reopens it: reopening would hand
         * out a second full allowance in the same minute.
         */
        private static final class Window {
            private boolean opened;
            private long start;
            private int count;

            synchronized int increment(LongSupplier clock) {
                long now = clock.getAsLong();
                if (!opened || now - start >= WINDOW_MILLIS) {
                    opened = true;
                    start = now;
                    count = 0;
                }
                if (count < Integer.MAX_VALUE) {
                    count++;
                }
                return count;
            }
        }
    }

    /**
     * Enforces the granted OAuth 1.0a scopes for the current request (issue #3083).
     *
     * <p>First refuses the endpoints closed to every OAuth client ({@link OAuthScopes#isAlwaysBlocked}, 403
     * {@code blocked_endpoint}), in every mode. Then, by {@link OAuthScopeEnforcement#mode()}: legacy full
     * access admits the call; legacy restricted access admits only the legacy integration endpoints
     * ({@link OAuthScopes#isLegacyRestrictedAllowed}, else 403 {@code restricted_endpoint}); scoped access
     * admits a scope-exempt endpoint ({@link OAuthScopes#requiredScope} returns
     * {@link OAuthScopes#NO_SCOPE_REQUIRED}) or one the token's scopes cover. An endpoint the scope map does not know requires
     * {@link OAuthScopes#UNMAPPED_ENDPOINT}, which no token satisfies. When a scope is required and the token's
     * granted scopes do not satisfy it, throws {@link OAuth1Exception} with HTTP 403 {@code insufficient_scope};
     * the caller's catch block records the rejection in the audit trail.
     */
    private void enforceScope(HttpServletRequest req, ServiceAccessToken accessToken, String consumerKey) {
        // Resolve the scope from getPathInfo(): the container-decoded, canonicalized path (dot-segments
        // collapsed, matrix params stripped) that JAX-RS/CXF actually routes on. Using the raw request URI
        // here would force us to re-implement that normalization and risk diverging from the real routing.
        // The raw URI is consulted only for ';': CXF does not strip a .json/.xml extension mapping from a
        // path with matrix parameters, and getPathInfo() no longer shows them (see OAuthScopes).
        String rawUri = req.getRequestURI();
        boolean matrixParameters = rawUri == null || rawUri.indexOf(';') >= 0;
        String method = req.getMethod();
        String path = req.getPathInfo();
        // Some endpoints are closed to every OAuth client in every mode: server administration, account
        // reconnaissance and record merges. Checked before the mode, so turning scopes off cannot open them.
        if (OAuthScopes.isAlwaysBlocked(method, path, matrixParameters)) {
            throw new OAuth1Exception(403, "blocked_endpoint");
        }
        OAuthScopeEnforcement.Mode mode = OAuthScopeEnforcement.mode();
        if (mode == OAuthScopeEnforcement.Mode.LEGACY_FULL) {
            return;
        }
        if (mode == OAuthScopeEnforcement.Mode.LEGACY_RESTRICTED) {
            // Scopes are off for a legacy integration that never requested any; it gets its own few
            // endpoints and nothing else.
            if (!OAuthScopes.isLegacyRestrictedAllowed(method, path, matrixParameters)) {
                throw new OAuth1Exception(403, "restricted_endpoint");
            }
            if ("demographic.read".equals(OAuthScopes.requiredScope(method, path, matrixParameters))) {
                checkDemographicIncludes(req, new OAuthScopes.DemographicAccess(true, List.of()));
            }
            return;
        }
        String requiredScope = OAuthScopes.requiredScope(method, path, matrixParameters);
        if (requiredScope == null) {  // OAuthScopes.NO_SCOPE_REQUIRED: an explicitly exempt endpoint
            return;
        }
        List<String> granted = grantedScopes(accessToken);
        if (!OAuthScopes.isSatisfiedBy(requiredScope, granted)) {
            if (granted.isEmpty()) {
                warnScopelessTokenOnce(consumerKey);
            }
            throw new OAuth1Exception(403, "insufficient_scope");
        }
        if ("demographic.read".equals(requiredScope)) {
            checkDemographicIncludes(req, new OAuthScopes.DemographicAccess(false, granted));
        }
        if ("consultation.write".equals(requiredScope)) {
            req.setAttribute(OAuthScopes.DOCUMENT_WRITE_GRANTED, OAuthScopes.isSatisfiedBy("document.write", granted));
        }
        if ("eform.write".equals(requiredScope)) {
            // Only the transaction can tell whether the saved instance has active consultation links
            // or template chart-write directives.
            req.setAttribute(OAuthScopes.CONSULTATION_WRITE_GRANTED,
                    OAuthScopes.isSatisfiedBy("consultation.write", granted));
            Set<String> grantedChartWrites = new java.util.HashSet<>();
            for (String chartScope : OAuthScopes.EFORM_CHART_WRITE_SCOPES) {
                if (OAuthScopes.isSatisfiedBy(chartScope, granted)) {
                    grantedChartWrites.add(chartScope);
                }
            }
            req.setAttribute(OAuthScopes.GRANTED_CHART_WRITE_SCOPES, Set.copyOf(grantedChartWrites));
        }
    }

    private static void checkDemographicIncludes(HttpServletRequest request, OAuthScopes.DemographicAccess access)
            throws OAuth1Exception {
        String[] includes = request.getParameterValues("includes[]");
        if (includes != null) {
            String denial = access.denialReason(List.of(includes));
            if (denial != null) {
                throw new OAuth1Exception(403, denial);
            }
        }
        request.setAttribute(OAuthScopes.DEMOGRAPHIC_ACCESS, access);
    }

    /**
     * A token approved while enforcement was off may carry no scopes at all, and under enforcement every
     * call it makes is refused. Tell the operator once per client, since the integrator only sees a 403.
     */
    private void warnScopelessTokenOnce(String consumerKey) {
        String key = safeConsumerKey(consumerKey);
        if (key == null || scopelessTokenWarned.asMap().putIfAbsent(key, Boolean.TRUE) != null) {
            return;
        }
        logger.warn("OAuth client {} presented an access token with no granted scopes; every /ws/services call "
                + "it makes is refused with 403 insufficient_scope while scope enforcement is on. Have the "
                + "integrator re-authorize with the scopes it needs, or set {}=false to return to the legacy "
                + "access modes.", key, OAuthScopeEnforcement.PROPERTY);
    }

    /**
     * The scope strings granted on the access token, or an empty list when none are present. Persisted
     * scopes are a space-delimited string that may be null/blank (e.g. tokens minted before scopes carried
     * meaning); that is treated as no granted scopes so enforcement fails closed (403) rather than NPE-ing.
     */
    private static List<String> grantedScopes(ServiceAccessToken accessToken) {
        // OAuthScopes.parseScopeString percent-decodes first: before #4419's decoding fix, /initiate stored
        // a multi-scope request still encoded ("demographic.read%20provider.read" as ONE scope), and those
        // tokens keep the grants their provider approved.
        return OAuthScopes.parseScopeString(accessToken == null ? null : accessToken.getScopes());
    }

    /**
     * The consumer key is a client-supplied identifier; sanitize it before it enters the audit
     * trail. Returns {@code null} when no consumer key was supplied so no content is recorded.
     */
    private static String safeConsumerKey(String consumerKey) {
        if (consumerKey == null || consumerKey.isEmpty()) {
            return null;
        }
        return LogSafe.sanitize(consumerKey);
    }

    /**
     * Wraps an {@link OAuth1Exception} in a CXF {@link Fault} that carries the intended
     * HTTP status code. Without {@link Fault#setStatusCode(int)} CXF discards the OAuth
     * status and defaults an in-interceptor fault to HTTP 500, so a 400/401 authentication
     * failure would surface to API callers as a server error.
     */
    private static Fault toFault(Message message, OAuth1Exception e) {
        OAuthRequestGuardInInterceptor.prepareEarlyRejection(message);
        Fault fault = new Fault(e);
        fault.setStatusCode(e.getHttpCode());
        return fault;
    }

    @Override public void handleFault(Message message) { /* no-op */ }
    @Override public Set<String> getBefore() { return Collections.emptySet(); }
    @Override public Set<String> getAfter()  { return Collections.emptySet(); }
    @Override public Collection<PhaseInterceptor<? extends Message>> getAdditionalInterceptors() { return null; }
    @Override public String getId() { return getClass().getSimpleName(); }
}

/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.gateway;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneAccessGatewayTransactionLogService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdCryptoContext;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdGatewayTransactionLog;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdPinnedHttpsTransport;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdFederatedDenyLatch;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.ClinicalStartupCoordinator;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.classic.methods.HttpDelete;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.classic.methods.HttpPatch;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.classic.methods.HttpPut;
import org.apache.hc.client5.http.classic.methods.HttpUriRequestBase;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.ssl.ClientTlsStrategyBuilder;
import org.apache.hc.client5.http.ssl.HostnameVerificationPolicy;
import org.apache.hc.client5.http.ssl.HttpsSupport;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.Header;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.io.entity.ByteArrayEntity;
import org.apache.hc.core5.http.ssl.TLS;
import org.apache.hc.core5.io.CloseMode;
import org.apache.hc.core5.util.Timeout;
import org.apache.logging.log4j.Logger;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLException;
import javax.net.ssl.TrustManager;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Shared Ontario ONE Access Provider Gateway client for downstream clinical integrations
 * (DHIR, DHDR, CMS, etc.) implementing ONE Access Gateway Transport Specification v1.0 (§3.0–§8.0)
 * and CARLOS EMR security/privacy invariants (§9.1–§9.3).
 *
 * <p>Key guarantees:</p>
 * <ul>
 *   <li><strong>Pre-flight barrier before opening any socket</strong>: verifies Ontario billing
 *       region, {@link ClinicalStartupCoordinator#isReady()} (fail-closed when ServletContext lacks
 *       a ready coordinator), absence of CDS maintenance/hold
 *       ({@link CdsImportMaintenanceService#isClinicalAccessBlocked()}), caller-supplied clinical
 *       privilege (rejecting {@code _oneid.use}) + {@code _oneid.use r}, active validated profile
 *       with {@code gatewayEnabled == true}, subscribed product allowlist, and live dual-proof
 *       {@link OneIdGrantEnforcementService#resolveGatewayGrant(HttpServletRequest)}, which also
 *       decides which of the session's grants is used. A request bound to one grant
 *       ({@link OneAccessGatewayRequest#getRequiredGrantId()}) is refused when the session's grant
 *       is another.</li>
 *   <li><strong>Strict bearer-token custody &amp; per-grant dispatch coordination</strong>: re-verifies
 *       live grant status and node-local 401/disconnect latches under a per-grant lock immediately
 *       before decrypting, and refuses the call when the grant verified there is not the grant
 *       verified at pre-flight; {@code oneid_browser_grant.encrypted_access_token} ({@code {ONEID1}} AAD-bound
 *       to {@code grant_handle_sha256}) solely inside the outbound HTTP request builder.</li>
 *   <li><strong>Server-pinned origin, deadline-bounded DNS &amp; dedicated mTLS</strong>: enforces
 *       {@code oneid.gateway.allowedOrigins}, deadline-bounded DNS resolution and public-IP pinning
 *       (zero production loopback bypasses), TLS 1.2/1.3, dual hostname verification, dedicated
 *       {@code PathValidationUtils}-validated mTLS keystore, disabled redirects/retries/cookies,
 *       bounded per-service concurrency semaphores, {@code 5s} connect timeout, {@code <= 65s} read
 *       timeout, and a {@code 1 MiB} response body limit that one request may change, never past
 *       the {@code 4 MiB} ceiling. A request may name another origin than the profile's
 *       ({@link OneAccessGatewayRequest#getTargetOrigin()}); it passes the same allowlist check.</li>
 *   <li><strong>Wire headers, immediate {@code 401} header invalidation &amp; {@code REQUIRES_NEW} audit</strong>:
 *       sends {@code Authorization: Bearer}, {@code X-Gtwy-Client-Id}, {@code X-Gtwy-Client-Secret}
 *       (when configured), and caller-supplied or fresh UUID v4 {@code X-Request-Id}; invalidates
 *       rejected tokens immediately upon receiving HTTP {@code 401} response headers (before reading
 *       the body) with fail-closed deny-latch fallback; persists start/completion audit rows in
 *       independent {@code REQUIRES_NEW} transactions and retries/surfaces audit persistence failures.</li>
 * </ul>
 *
 * @since 2026-12-05
 */
public class OneAccessGatewayClient implements Closeable {

    /**
     * Pre-flight reason: the session's step-up grant is waiting at the authority picker. Nothing
     * was sent, and re-authentication is not signalled; the user finishes the picker.
     */
    public static final String REASON_AUTHORITY_SELECTION_PENDING =
            OneIdGrantEnforcementService.GATEWAY_REFUSAL_AUTHORITY_SELECTION_PENDING;

    /**
     * Pre-flight reason: the session's grant is usable in every other way, but its token does not
     * name the organisation selected on it. Nothing was sent. Re-authentication is signalled: a
     * new ONE ID sign-in for the selected organisation is the remedy.
     */
    public static final String REASON_ORGANISATION_UNCONFIRMED =
            OneIdGrantEnforcementService.GATEWAY_REFUSAL_ORGANISATION_UNCONFIRMED;

    /**
     * Pre-flight reason: the request was bound to one grant
     * ({@link OneAccessGatewayRequest#getRequiredGrantId()}) and the session's gateway grant is now
     * another. Nothing was sent.
     */
    public static final String REASON_GATEWAY_GRANT_CHANGED = "GATEWAY_GRANT_CHANGED";

    /**
     * Pre-flight reason: the session's gateway grant changed between the pre-flight check and the
     * check under the dispatch lock. Nothing was sent.
     */
    public static final String REASON_GRANT_CHANGED_BEFORE_DISPATCH = "GRANT_CHANGED_BEFORE_DISPATCH";

    /**
     * Reason on a {@link OneAccessGatewayResponse.OutcomeCategory#TRANSPORT_ERROR}: the gateway
     * answered, and the body was longer than the limit in force for the request (the configured
     * limit, or the request's own within the ceiling). The body is discarded. Trying the same
     * request again gives the same result; a caller should ask for less.
     */
    public static final String REASON_RESPONSE_TOO_LARGE = "RESPONSE_TOO_LARGE";

    private static final Logger logger = MiscUtils.getLogger();
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final ObjectMapper FHIR_OUTCOME_MAPPER;

    static {
        StreamReadConstraints constraints = StreamReadConstraints.builder()
                .maxNestingDepth(32)
                .maxStringLength(OneAccessGatewayConfig.HARD_MAX_RESPONSE_BYTES)
                .maxDocumentLength(OneAccessGatewayConfig.HARD_MAX_RESPONSE_BYTES)
                .build();
        FHIR_OUTCOME_MAPPER = new ObjectMapper(JsonFactory.builder().streamReadConstraints(constraints).build());
    }

    private final OneIdFeatureAvailability availability;
    private final OneIdProfileRuntimeLoader profileLoader;
    private final OneIdGrantEnforcementService grantEnforcementService;
    private final OneIdEnvelopeCipher cipher;
    private final OneIdKeystoreAccess keystoreAccess;
    private final OneAccessGatewayTransactionLogService transactionLogService;
    private final SecurityInfoManager securityInfoManager;
    private final CdsImportMaintenanceService cdsMaintenanceService;
    private final OneIdFederatedDenyLatch denyLatch;
    private final Clock clock;

    // Injectable test-only transport hooks (production constructors always enforce public IPs and default CAs).
    private final OneIdPinnedHttpsTransport.HostAddressResolver addressResolver;
    private final boolean enforcePublicIpAddresses;
    private final TrustManager[] customTrustManagers;

    private final ConcurrentHashMap<String, Semaphore> serviceSemaphores = new ConcurrentHashMap<>();
    private final Cache<Long, ReentrantLock> grantDispatchLocks = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterAccess(Duration.ofHours(2))
            .build();
    private final Cache<Long, Boolean> invalidatedGrantIds = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(Duration.ofHours(12))
            .build();
    private final ExecutorService executor;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    /**
     * Production Spring constructor enforcing globally routable public IPs and platform CAs with
     * zero loopback or TLS-verification bypasses.
     */
    public OneAccessGatewayClient(
            OneIdFeatureAvailability availability,
            OneIdProfileRuntimeLoader profileLoader,
            OneIdGrantEnforcementService grantEnforcementService,
            OneIdEnvelopeCipher cipher,
            OneIdKeystoreAccess keystoreAccess,
            OneAccessGatewayTransactionLogService transactionLogService,
            SecurityInfoManager securityInfoManager,
            CdsImportMaintenanceService cdsMaintenanceService,
            Clock clock) {
        this(availability, profileLoader, grantEnforcementService, cipher, keystoreAccess,
                transactionLogService, securityInfoManager, cdsMaintenanceService, null, clock,
                InetAddress::getAllByName, true, null);
    }

    /**
     * Production Spring constructor with node-local {@link OneIdFederatedDenyLatch} failover support
     * on HTTP {@code 401} invalidation store failures.
     */
    public OneAccessGatewayClient(
            OneIdFeatureAvailability availability,
            OneIdProfileRuntimeLoader profileLoader,
            OneIdGrantEnforcementService grantEnforcementService,
            OneIdEnvelopeCipher cipher,
            OneIdKeystoreAccess keystoreAccess,
            OneAccessGatewayTransactionLogService transactionLogService,
            SecurityInfoManager securityInfoManager,
            CdsImportMaintenanceService cdsMaintenanceService,
            OneIdFederatedDenyLatch denyLatch,
            Clock clock) {
        this(availability, profileLoader, grantEnforcementService, cipher, keystoreAccess,
                transactionLogService, securityInfoManager, cdsMaintenanceService, denyLatch, clock,
                InetAddress::getAllByName, true, null);
    }

    /**
     * Package-private test constructor allowing an independent local loopback mTLS HTTPS gateway
     * test server with a harness-only CA without exposing any public bypass to production callers.
     */
    OneAccessGatewayClient(
            OneIdFeatureAvailability availability,
            OneIdProfileRuntimeLoader profileLoader,
            OneIdGrantEnforcementService grantEnforcementService,
            OneIdEnvelopeCipher cipher,
            OneIdKeystoreAccess keystoreAccess,
            OneAccessGatewayTransactionLogService transactionLogService,
            SecurityInfoManager securityInfoManager,
            CdsImportMaintenanceService cdsMaintenanceService,
            Clock clock,
            OneIdPinnedHttpsTransport.HostAddressResolver addressResolver,
            boolean enforcePublicIpAddresses,
            TrustManager[] customTrustManagers) {
        this(availability, profileLoader, grantEnforcementService, cipher, keystoreAccess,
                transactionLogService, securityInfoManager, cdsMaintenanceService, null, clock,
                addressResolver, enforcePublicIpAddresses, customTrustManagers);
    }

    /**
     * Package-private test constructor with injectable {@link OneIdFederatedDenyLatch} and
     * loopback mTLS test hooks.
     */
    OneAccessGatewayClient(
            OneIdFeatureAvailability availability,
            OneIdProfileRuntimeLoader profileLoader,
            OneIdGrantEnforcementService grantEnforcementService,
            OneIdEnvelopeCipher cipher,
            OneIdKeystoreAccess keystoreAccess,
            OneAccessGatewayTransactionLogService transactionLogService,
            SecurityInfoManager securityInfoManager,
            CdsImportMaintenanceService cdsMaintenanceService,
            OneIdFederatedDenyLatch denyLatch,
            Clock clock,
            OneIdPinnedHttpsTransport.HostAddressResolver addressResolver,
            boolean enforcePublicIpAddresses,
            TrustManager[] customTrustManagers) {
        this.availability = Objects.requireNonNull(availability, "availability");
        this.profileLoader = Objects.requireNonNull(profileLoader, "profileLoader");
        this.grantEnforcementService = Objects.requireNonNull(grantEnforcementService, "grantEnforcementService");
        this.cipher = Objects.requireNonNull(cipher, "cipher");
        this.keystoreAccess = Objects.requireNonNull(keystoreAccess, "keystoreAccess");
        this.transactionLogService = Objects.requireNonNull(transactionLogService, "transactionLogService");
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.cdsMaintenanceService = cdsMaintenanceService;
        this.denyLatch = denyLatch;
        this.clock = Objects.requireNonNull(clock, "clock");
        this.addressResolver = Objects.requireNonNull(addressResolver, "addressResolver");
        this.enforcePublicIpAddresses = enforcePublicIpAddresses;
        this.customTrustManagers = customTrustManagers != null ? customTrustManagers.clone() : null;
        this.executor = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "oneid-gateway-http");
            t.setDaemon(true);
            return t;
        });
    }

    /**
     * Executes an authenticated, mTLS-protected call to the Ontario ONE Access Provider Gateway
     * on behalf of the clinician associated with {@code httpRequest}.
     *
     * @param httpRequest    HttpServletRequest current authenticated clinician servlet request
     * @param gatewayRequest OneAccessGatewayRequest typed gateway call specification
     * @return OneAccessGatewayResponse typed outcome with gateway correlation headers and supportRef
     */
    public OneAccessGatewayResponse execute(HttpServletRequest httpRequest, OneAccessGatewayRequest gatewayRequest) {
        Objects.requireNonNull(gatewayRequest, "gatewayRequest");
        String supportRef = newSupportRef();

        // 1. Pre-flight: Ontario billing region, startup readiness (fail-closed), CDS maintenance hold.
        if (!availability.isOntarioBillingRegion()) {
            return preflightDenied(supportRef, "NON_ONTARIO_REGION", false);
        }
        if (httpRequest == null) {
            return preflightDenied(supportRef, "MISSING_HTTP_REQUEST", false);
        }
        ServletContext sc = httpRequest.getServletContext();
        if (sc != null) {
            Object coordObj = sc.getAttribute(ClinicalStartupCoordinator.ATTRIBUTE);
            if (!(coordObj instanceof ClinicalStartupCoordinator coordinator) || !coordinator.isReady()) {
                return preflightDenied(supportRef, "STARTUP_NOT_READY", false);
            }
        }
        if (cdsMaintenanceService != null && cdsMaintenanceService.isClinicalAccessBlocked()) {
            return preflightDenied(supportRef, "CDS_MAINTENANCE_ACTIVE", false);
        }

        // 2. Pre-flight: LoggedInInfo + caller clinical privilege (never _oneid.use) + _oneid.use r.
        if (OneIdPrivileges.USE.equalsIgnoreCase(gatewayRequest.getRequiredClinicalObject())) {
            return preflightDenied(supportRef, "INVALID_CLINICAL_PRIVILEGE", false);
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(httpRequest);
        if (loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null
                || loggedInInfo.getLoggedInSecurity() == null) {
            return preflightDenied(supportRef, "UNAUTHENTICATED_SESSION", false);
        }
        String demographicNoStr = gatewayRequest.getDemographicNo() != null
                ? gatewayRequest.getDemographicNo().toString()
                : null;
        if (!securityInfoManager.hasPrivilege(
                loggedInInfo,
                gatewayRequest.getRequiredClinicalObject(),
                gatewayRequest.getRequiredClinicalRights(),
                demographicNoStr)) {
            return preflightDenied(supportRef, "CLINICAL_PRIVILEGE_DENIED", false);
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, OneIdPrivileges.USE, "r", null)) {
            return preflightDenied(supportRef, "ONEID_USE_PRIVILEGE_DENIED", false);
        }

        // 3. Pre-flight: live dual-proof grant verification (Direct ONE ID OR Step-Up + assurance cookie).
        //    The enforcement service chooses which of the session's grants is used; this client
        //    never tries a second one.
        OneIdGrantEnforcementService.GatewayGrantDecision decision =
                grantEnforcementService.resolveGatewayGrant(httpRequest);
        if (decision == null || !decision.isVerified()) {
            if (decision != null && decision.isAuthoritySelectionPending()) {
                // The grant is waiting at the authority picker: the remedy is the picker, so no
                // re-authentication is signalled.
                return preflightDenied(supportRef, REASON_AUTHORITY_SELECTION_PENDING, false);
            }
            if (decision != null && decision.isOrganisationUnconfirmed()) {
                // Signing in again for the selected organisation is the remedy, so
                // re-authentication is signalled, under a reason of its own.
                return preflightDenied(supportRef, REASON_ORGANISATION_UNCONFIRMED, true);
            }
            return preflightDenied(supportRef, "NO_ACTIVE_GATEWAY_GRANT", true);
        }
        OneIdGrantEnforcementService.VerifiedGatewayGrant verified = decision.verified();
        OneIdProfileConfig profileConfig = verified.config();
        OneIdRegistrationProfile profile = verified.profile();
        OneIdBrowserGrant grant = verified.grant();

        if (isGrantLocallyInvalidated(grant)) {
            return preflightDenied(supportRef, "NO_ACTIVE_GATEWAY_GRANT", true);
        }
        // A call bound to one grant is never sent under another: the session's grant can change
        // between a caller's reading of the launch context and this call (a reconnect or an
        // organisation switch in another window).
        if (gatewayRequest.getRequiredGrantId() != null
                && !gatewayRequest.getRequiredGrantId().equals(grant.getId())) {
            return preflightDenied(supportRef, REASON_GATEWAY_GRANT_CHANGED, false);
        }

        // 4. Resolve server-pinned gateway configuration & verify subscribed service allowlist.
        OneIdDeploymentTrustRoots trustRoots = profileLoader.getTrustRoots();
        OneAccessGatewayConfig gwConfig;
        try {
            OneIdProfileRuntimeLoader.ProfileSecrets secrets = profileLoader.decryptSecrets(profileConfig);
            gwConfig = OneAccessGatewayConfig.fromActiveProfile(profile, secrets, trustRoots);
        } catch (RuntimeException ex) {
            logger.warn("ONE Access Gateway pre-flight config failure [supportRef={}]: {}",
                    supportRef, ex.getClass().getSimpleName());
            return preflightDenied(supportRef, "GATEWAY_CONFIG_INVALID", false);
        }

        if (!gwConfig.getSubscribedProductVersions().containsKey(gatewayRequest.getServiceCode())) {
            return preflightDenied(supportRef, "UNSUBSCRIBED_GATEWAY_SERVICE", false);
        }

        // 5. Build and validate target HTTPS URI strictly against server-allowed gateway origins.
        //    (DNS resolution & public-IP checks execute inside the deadline-enforced HTTP task below.)
        //    The origin is the active profile's unless the request names another; either way it
        //    must be in the server-owned allowlist, which the browser-editable database cannot widen.
        URI targetUri;
        String normalizedHost;
        final String dispatchOrigin = gatewayRequest.getTargetOrigin() != null
                ? gatewayRequest.getTargetOrigin()
                : gwConfig.getGatewayBaseOrigin();
        try {
            String fullUrl = dispatchOrigin + gatewayRequest.getWirePathWithOptionalQuery();
            targetUri = URI.create(fullUrl);
            if (!"https".equalsIgnoreCase(targetUri.getScheme())
                    || targetUri.getRawUserInfo() != null
                    || !trustRoots.isAllowedGatewayUrl(dispatchOrigin)
                    || !dispatchOrigin.equals(
                            OneIdDeploymentTrustRoots.extractCanonicalHttpsOrigin(
                                    "https://" + targetUri.getHost()
                                            + (targetUri.getPort() > 0 ? ":" + targetUri.getPort() : "")))) {
                return preflightDenied(supportRef, "GATEWAY_ORIGIN_REJECTED", false);
            }
            normalizedHost = targetUri.getHost().toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException ex) {
            return preflightDenied(supportRef, "GATEWAY_ENDPOINT_INVALID", false);
        }

        // 6. Acquire per-service concurrency permit (bounded strictly to subscribed services).
        Semaphore semaphore = serviceSemaphores.computeIfAbsent(
                gatewayRequest.getServiceCode(),
                k -> new Semaphore(gwConfig.getMaxConcurrentPerService(), true));
        boolean acquired;
        try {
            acquired = semaphore.tryAcquire(gwConfig.getConnectTimeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return preflightDenied(supportRef, "INTERRUPTED_WAITING_FOR_PERMIT", false);
        }
        if (!acquired) {
            return OneAccessGatewayResponse.builder(OneAccessGatewayResponse.OutcomeCategory.CONCURRENCY_LIMITED)
                    .supportRef(supportRef)
                    .preflightReasonCode("SERVICE_CONCURRENCY_EXHAUSTED")
                    .build();
        }

        String clientRequestId = gatewayRequest.getIdempotencyRequestId() != null
                ? gatewayRequest.getIdempotencyRequestId()
                : UUID.randomUUID().toString();
        Instant startedAt = clock.instant();
        Long tokenSecondsRemaining = grant.getAccessTokenExpiresAt() != null
                ? Math.max(0L, Duration.between(startedAt, grant.getAccessTokenExpiresAt()).getSeconds())
                : null;
        String deploymentId = profileConfig.getDeploymentIdAsString();

        OneIdGatewayTransactionLog auditRow = null;
        Integer httpStatus = null;
        OneAccessGatewayResponse.OutcomeCategory outcomeCategory =
                OneAccessGatewayResponse.OutcomeCategory.TRANSPORT_ERROR;
        String preflightReasonCode = null;
        String gatewayXRequestId = null;
        String xCorrelationId = null;
        String xGtwyTxId = null;
        String xLobTxId = null;
        String fhirIssueCode = null;
        String contentType = null;
        byte[] responseBody = new byte[0];
        boolean reauthRequired = false;
        AtomicBoolean saw401Headers = new AtomicBoolean(false);
        boolean auditCompletionFailed = false;

        try {
            // 7. Record IN_FLIGHT start inside the permit-protecting try/finally so audit failures
            //    never leak semaphore permits and never open an outbound socket.
            auditRow = transactionLogService.recordStart(
                    deploymentId,
                    profileConfig.getProfileGeneration(),
                    grant.getSecurityNo(),
                    loggedInInfo.getLoggedInProviderNo(),
                    grant.getId(),
                    grant.getSelectedUaoUpi(),
                    gatewayRequest.getDemographicNo(),
                    gatewayRequest.getServiceCode(),
                    gatewayRequest.getOperationName(),
                    gatewayRequest.getHttpMethod(),
                    dispatchOrigin,
                    gatewayRequest.getAuditEndpointPath(),
                    tokenSecondsRemaining,
                    clientRequestId,
                    supportRef,
                    startedAt);

            // 8. Build dedicated mTLS SSLContext (validates PathValidationUtils, RSA >= 2048, X.509 expiry).
            char[] ksPw = gwConfig.getMtlsKeystorePassword() != null
                    ? gwConfig.getMtlsKeystorePassword().toCharArray()
                    : new char[0];
            SSLContext mtlsSsl = keystoreAccess.buildMtlsSslContext(
                    gwConfig.getMtlsKeystorePath(), ksPw, gwConfig.getMtlsKeyAlias(), customTrustManagers);

            // 9. Strict token custody & per-grant dispatch coordination: acquire the per-grant lock,
            //    re-check live grant status + disconnect/401 latches immediately before decrypting
            //    the bearer token so concurrent disconnect or 401 prevents sending a revoked token.
            HttpUriRequestBase wireReq = buildOutboundRequestUnderGrantLock(
                    httpRequest, targetUri, gatewayRequest, gwConfig, deploymentId, grant, clientRequestId);
            if (wireReq == null) {
                outcomeCategory = OneAccessGatewayResponse.OutcomeCategory.PREFLIGHT_DENIED;
                preflightReasonCode = "GRANT_REVOKED_BEFORE_DISPATCH";
                reauthRequired = true;
            } else {
                Duration effectiveRead = resolveReadTimeout(gwConfig, gatewayRequest);
                Duration wallClockDeadline = gwConfig.getConnectTimeout().plus(effectiveRead)
                        .plus(OneAccessGatewayConfig.WALL_CLOCK_MARGIN);

                // Invalidate rejected tokens immediately when HTTP 401 headers arrive (before reading body).
                Runnable on401Headers = () -> {
                    if (saw401Headers.compareAndSet(false, true)) {
                        invalidateGrantOn401FailClosed(grant);
                    }
                };

                RawGatewayHttpResponse wireResp = executePinnedMtls(
                        normalizedHost, wireReq, mtlsSsl,
                        gwConfig.getConnectTimeout(), effectiveRead, wallClockDeadline,
                        resolveMaxResponseBytes(gwConfig, gatewayRequest), on401Headers);

                httpStatus = wireResp.statusCode();
                contentType = wireResp.contentType();
                responseBody = wireResp.bodyBytes();
                gatewayXRequestId = wireResp.headers().get("x-request-id");
                xCorrelationId = wireResp.headers().get("x-correlation-id");
                xGtwyTxId = wireResp.headers().get("x-gtwytxid");
                xLobTxId = wireResp.headers().get("x-lobtxid");
                fhirIssueCode = extractStructuralFhirOperationOutcomeCode(responseBody, contentType);
                outcomeCategory = mapStatusToOutcome(httpStatus);

                if (httpStatus == 401) {
                    reauthRequired = true;
                    on401Headers.run();
                }
            }
        } catch (GatewayPreflightTransportException pex) {
            outcomeCategory = OneAccessGatewayResponse.OutcomeCategory.PREFLIGHT_DENIED;
            preflightReasonCode = pex.reasonCode;
            reauthRequired = pex.reauthRequired;
        } catch (GatewayResponseTooLargeException tooLarge) {
            // The request was sent and answered; only the body was refused. A 401 seen in the
            // headers still wins, because the token is already invalidated.
            if (saw401Headers.get()) {
                httpStatus = 401;
                reauthRequired = true;
                outcomeCategory = OneAccessGatewayResponse.OutcomeCategory.UNAUTHORIZED_REAUTH_REQUIRED;
            } else {
                outcomeCategory = OneAccessGatewayResponse.OutcomeCategory.TRANSPORT_ERROR;
                preflightReasonCode = REASON_RESPONSE_TOO_LARGE;
            }
            logger.warn("ONE Access Gateway response too large [supportRef={}, service={}]",
                    supportRef, gatewayRequest.getServiceCode());
        } catch (GatewayTimeoutException tex) {
            if (saw401Headers.get()) {
                httpStatus = 401;
                reauthRequired = true;
                outcomeCategory = OneAccessGatewayResponse.OutcomeCategory.UNAUTHORIZED_REAUTH_REQUIRED;
            } else {
                outcomeCategory = OneAccessGatewayResponse.OutcomeCategory.TIMEOUT;
            }
            logger.warn("ONE Access Gateway timeout [supportRef={}, service={}]: {}",
                    supportRef, gatewayRequest.getServiceCode(), tex.getMessage());
        } catch (RuntimeException | IOException ex) {
            if (saw401Headers.get()) {
                httpStatus = 401;
                reauthRequired = true;
                outcomeCategory = OneAccessGatewayResponse.OutcomeCategory.UNAUTHORIZED_REAUTH_REQUIRED;
            } else {
                outcomeCategory = OneAccessGatewayResponse.OutcomeCategory.TRANSPORT_ERROR;
            }
            logger.warn("ONE Access Gateway transport failure [supportRef={}, service={}]: {}",
                    supportRef, gatewayRequest.getServiceCode(), ex.getClass().getSimpleName());
        } finally {
            semaphore.release();
            if (auditRow != null) {
                Instant completedAt = clock.instant();
                long durationMs = Math.max(0L, Duration.between(startedAt, completedAt).toMillis());
                auditCompletionFailed = !recordCompletionWithRetry(
                        auditRow, completedAt, durationMs, httpStatus, outcomeCategory.name(),
                        gatewayXRequestId, xCorrelationId, xGtwyTxId, xLobTxId, fhirIssueCode, supportRef);
            }
        }

        if (auditCompletionFailed && outcomeCategory == OneAccessGatewayResponse.OutcomeCategory.SUCCESS) {
            outcomeCategory = OneAccessGatewayResponse.OutcomeCategory.TRANSPORT_ERROR;
            preflightReasonCode = "AUDIT_COMPLETION_FAILED";
            responseBody = new byte[0];
        }

        // An error body is handed on only when the request asked for it, the gateway actually
        // answered, and the audit row was completed: nothing received is delivered unaudited.
        boolean keepErrorBody = gatewayRequest.isRetainErrorBody()
                && httpStatus != null
                && outcomeCategory != OneAccessGatewayResponse.OutcomeCategory.SUCCESS
                && !auditCompletionFailed;

        long totalDurationMs = Math.max(0L, Duration.between(startedAt, clock.instant()).toMillis());
        return OneAccessGatewayResponse.builder(outcomeCategory)
                .httpStatus(httpStatus)
                .contentType(contentType)
                .bodyBytes(outcomeCategory == OneAccessGatewayResponse.OutcomeCategory.SUCCESS ? responseBody : null)
                .errorBodyBytes(keepErrorBody ? responseBody : null)
                .xRequestIdSent(clientRequestId)
                .xRequestIdGateway(gatewayXRequestId)
                .xCorrelationId(xCorrelationId)
                .xGtwyTxId(xGtwyTxId)
                .xLobTxId(xLobTxId)
                .fhirIssueCode(fhirIssueCode)
                .supportRef(supportRef)
                .preflightReasonCode(preflightReasonCode)
                .reauthRequired(reauthRequired)
                .durationMs(totalDurationMs)
                .build();
    }

    private boolean isGrantLocallyInvalidated(OneIdBrowserGrant grant) {
        if (grant == null) {
            return true;
        }
        if (grant.getId() != null && Boolean.TRUE.equals(invalidatedGrantIds.getIfPresent(grant.getId()))) {
            return true;
        }
        return denyLatch != null
                && grant.getGrantHandleSha256() != null
                && denyLatch.isGrantHandleDenied(grant.getGrantHandleSha256());
    }

    private ReentrantLock lockForGrant(Long grantId) {
        long key = grantId != null ? grantId : -1L;
        return grantDispatchLocks.get(key, k -> new ReentrantLock());
    }

    private void invalidateGrantOn401FailClosed(OneIdBrowserGrant grant) {
        ReentrantLock lock = lockForGrant(grant.getId());
        lock.lock();
        try {
            if (grant.getId() != null) {
                invalidatedGrantIds.put(grant.getId(), Boolean.TRUE);
            }
            try {
                transactionLogService.invalidateGrantAccessTokenOn401(grant.getId(), clock.instant());
            } catch (RuntimeException storeFailure) {
                logger.error("Failed to persist HTTP 401 grant token invalidation; latching node-local deny-latch: {}",
                        storeFailure.getClass().getSimpleName());
                if (denyLatch != null && grant.getGrantHandleSha256() != null) {
                    denyLatch.denyGrantHandle(grant.getGrantHandleSha256(), true);
                }
            }
        } finally {
            lock.unlock();
        }
    }

    private boolean recordCompletionWithRetry(
            OneIdGatewayTransactionLog auditRow,
            Instant completedAt,
            long durationMs,
            Integer httpStatus,
            String outcomeCategory,
            String gatewayXRequestId,
            String xCorrelationId,
            String xGtwyTxId,
            String xLobTxId,
            String fhirIssueCode,
            String supportRef) {
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                transactionLogService.recordCompletion(
                        auditRow,
                        completedAt,
                        durationMs,
                        httpStatus,
                        outcomeCategory,
                        gatewayXRequestId,
                        xCorrelationId,
                        xGtwyTxId,
                        xLobTxId,
                        fhirIssueCode);
                return true;
            } catch (RuntimeException auditEx) {
                logger.error("Failed to record ONE Access Gateway completion audit (attempt {}/2) [supportRef={}]: {}",
                        attempt, supportRef, auditEx.getClass().getSimpleName());
            }
        }
        return false;
    }

    private HttpUriRequestBase buildOutboundRequestUnderGrantLock(
            HttpServletRequest httpRequest,
            URI targetUri,
            OneAccessGatewayRequest req,
            OneAccessGatewayConfig config,
            String deploymentId,
            OneIdBrowserGrant initialGrant,
            String clientRequestId) throws GatewayPreflightTransportException {
        ReentrantLock lock = lockForGrant(initialGrant.getId());
        lock.lock();
        try {
            if (isGrantLocallyInvalidated(initialGrant)) {
                return null;
            }
            // Ask for the decision, not only the grant: a refusal here carries the same reason
            // and the same re-authentication signal as the pre-flight check gives for that state.
            OneIdGrantEnforcementService.GatewayGrantDecision live =
                    grantEnforcementService.resolveGatewayGrant(httpRequest);
            if (live == null || !live.isVerified()) {
                if (live != null && live.isAuthoritySelectionPending()) {
                    throw new GatewayPreflightTransportException(REASON_AUTHORITY_SELECTION_PENDING, false);
                }
                if (live != null && live.isOrganisationUnconfirmed()) {
                    throw new GatewayPreflightTransportException(REASON_ORGANISATION_UNCONFIRMED, true);
                }
                return null;
            }
            OneIdBrowserGrant liveGrant = live.verified().grant();
            // The grant verified again here must be the grant verified at pre-flight. The audit
            // row, the 401 handler and this lock all name the first one; sending another grant's
            // token would put the call under an organisation the audit row does not record.
            if (!Objects.equals(liveGrant.getId(), initialGrant.getId())) {
                throw new GatewayPreflightTransportException(REASON_GRANT_CHANGED_BEFORE_DISPATCH, false);
            }
            if (isGrantLocallyInvalidated(liveGrant)
                    || liveGrant.getEncryptedAccessToken() == null
                    || liveGrant.getEncryptedAccessToken().isBlank()) {
                return null;
            }
            return buildOutboundRequest(targetUri, req, config, deploymentId, liveGrant, clientRequestId);
        } finally {
            lock.unlock();
        }
    }

    private HttpUriRequestBase buildOutboundRequest(
            URI targetUri,
            OneAccessGatewayRequest req,
            OneAccessGatewayConfig config,
            String deploymentId,
            OneIdBrowserGrant grant,
            String clientRequestId) {
        String rawAccessToken = cipher.open(
                new OneIdCryptoContext(
                        deploymentId,
                        "oneid_browser_grant",
                        "encrypted_access_token",
                        grant.getGrantHandleSha256(),
                        "grant_access_token"),
                grant.getEncryptedAccessToken());

        HttpUriRequestBase wire = switch (req.getHttpMethod()) {
            case "GET" -> new HttpGet(targetUri);
            case "POST" -> new HttpPost(targetUri);
            case "PUT" -> new HttpPut(targetUri);
            case "DELETE" -> new HttpDelete(targetUri);
            case "PATCH" -> new HttpPatch(targetUri);
            default -> throw new IllegalArgumentException("Unsupported HTTP method: " + req.getHttpMethod());
        };

        wire.setHeader("Authorization", "Bearer " + rawAccessToken);
        String effectiveClientId = req.getProductClientIdOverride() != null
                ? req.getProductClientIdOverride() : config.getGatewayClientId();
        String effectiveClientSecret = req.getProductClientSecretOverride() != null
                ? req.getProductClientSecretOverride() : config.getGatewayClientSecret();

        wire.setHeader("X-Gtwy-Client-Id", effectiveClientId);
        if (effectiveClientSecret != null && !effectiveClientSecret.isBlank()) {
            wire.setHeader("X-Gtwy-Client-Secret", effectiveClientSecret);
        }
        wire.setHeader("X-Request-Id", clientRequestId);
        wire.setHeader("Accept", req.getAcceptHeader());

        byte[] payload = req.getBodyBytes();
        if (payload != null && payload.length > 0) {
            ContentType ct = req.getContentType() != null
                    ? ContentType.parse(req.getContentType())
                    : ContentType.create("application/fhir+json", java.nio.charset.StandardCharsets.UTF_8);
            wire.setEntity(new ByteArrayEntity(payload, ct));
        }
        return wire;
    }

    private RawGatewayHttpResponse executePinnedMtls(
            String normalizedHost,
            HttpUriRequestBase request,
            SSLContext sslContext,
            Duration connectTimeout,
            Duration readTimeout,
            Duration wallClockDeadline,
            int maxResponseBytes,
            Runnable on401Headers) throws IOException {
        Future<RawGatewayHttpResponse> future = executor.submit(() -> {
            // Perform DNS resolution & public-IP check inside the wall-clock deadline task.
            InetAddress[] resolvedAddrs = addressResolver.resolve(normalizedHost);
            if (resolvedAddrs == null || resolvedAddrs.length == 0) {
                throw new GatewayPreflightTransportException("GATEWAY_DNS_EMPTY", false);
            }
            if (enforcePublicIpAddresses) {
                for (InetAddress addr : resolvedAddrs) {
                    if (OneIdPinnedHttpsTransport.isDisallowedPrivateOrNonGlobalAddress(addr)) {
                        throw new GatewayPreflightTransportException("GATEWAY_NON_PUBLIC_IP_REJECTED", false);
                    }
                }
            }
            InetAddress[] pinnedCopy = resolvedAddrs.clone();
            DnsResolver pinnedDns = new DnsResolver() {
                @Override
                public InetAddress[] resolve(String host) throws UnknownHostException {
                    if (host == null || !normalizedHost.equalsIgnoreCase(host)) {
                        throw new UnknownHostException("Host does not match pinned gateway origin");
                    }
                    return pinnedCopy.clone();
                }

                @Override
                public String resolveCanonicalHostname(String host) throws UnknownHostException {
                    if (host == null || !normalizedHost.equalsIgnoreCase(host)) {
                        throw new UnknownHostException("Host does not match pinned gateway origin");
                    }
                    return normalizedHost;
                }
            };

            ConnectionConfig connConfig = ConnectionConfig.custom()
                    .setConnectTimeout(Timeout.ofMilliseconds(connectTimeout.toMillis()))
                    .setSocketTimeout(Timeout.ofMilliseconds(readTimeout.toMillis()))
                    .build();

            PoolingHttpClientConnectionManager cm = PoolingHttpClientConnectionManagerBuilder.create()
                    .setMaxConnTotal(2)
                    .setMaxConnPerRoute(2)
                    .setDefaultConnectionConfig(connConfig)
                    .setDnsResolver(pinnedDns)
                    .setTlsSocketStrategy(ClientTlsStrategyBuilder.create()
                            .setTlsVersions(TLS.V_1_2, TLS.V_1_3)
                            .setSslContext(sslContext)
                            .setHostVerificationPolicy(HostnameVerificationPolicy.BOTH)
                            .setHostnameVerifier(HttpsSupport.getDefaultHostnameVerifier())
                            .buildClassic())
                    .build();

            RequestConfig reqConfig = RequestConfig.custom()
                    .setConnectionRequestTimeout(Timeout.ofMilliseconds(connectTimeout.toMillis()))
                    .setResponseTimeout(Timeout.ofMilliseconds(readTimeout.toMillis()))
                    .setRedirectsEnabled(false)
                    .build();

            try (CloseableHttpClient client = HttpClients.custom()
                    .setConnectionManager(cm)
                    .disableRedirectHandling()
                    .disableAutomaticRetries()
                    .disableCookieManagement()
                    .setDefaultRequestConfig(reqConfig)
                    .build()) {
                return client.execute(request, resp -> readCappedResponse(resp, maxResponseBytes, on401Headers));
            } finally {
                cm.close(CloseMode.IMMEDIATE);
            }
        });

        try {
            return future.get(wallClockDeadline.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException te) {
            request.abort();
            future.cancel(true);
            throw new GatewayTimeoutException("Gateway call exceeded wall-clock deadline", te);
        } catch (InterruptedException ie) {
            request.abort();
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new GatewayTimeoutException("Gateway call interrupted", ie);
        } catch (ExecutionException ee) {
            Throwable cause = ee.getCause();
            if (cause instanceof GatewayPreflightTransportException pex) {
                throw pex;
            }
            if (cause instanceof SocketTimeoutException ste) {
                throw new GatewayTimeoutException("Gateway socket read timed out", ste);
            }
            if (cause instanceof SSLException ssle) {
                throw new IOException("Gateway TLS/mTLS failure", ssle);
            }
            if (cause instanceof IOException ioe) {
                throw ioe;
            }
            if (cause instanceof RuntimeException re) {
                throw re;
            }
            throw new IOException("Gateway HTTP call failed", cause);
        }
    }

    private static RawGatewayHttpResponse readCappedResponse(
            ClassicHttpResponse response, int maxBytes, Runnable on401Headers)
            throws IOException {
        int status = response.getCode();
        // Trigger immediate HTTP 401 token invalidation as soon as response headers arrive,
        // before attempting to consume a potentially oversized, stalled, or truncated body.
        if (status == 401 && on401Headers != null) {
            on401Headers.run();
        }
        Map<String, String> headers = new LinkedHashMap<>();
        for (Header h : response.getHeaders()) {
            headers.putIfAbsent(h.getName().toLowerCase(Locale.ROOT), h.getValue());
        }
        String contentType = headers.get("content-type");
        byte[] body = new byte[0];
        HttpEntity entity = response.getEntity();
        if (entity != null) {
            try (InputStream in = entity.getContent()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int total = 0;
                int n;
                while ((n = in.read(buf)) != -1) {
                    total += n;
                    if (total > maxBytes) {
                        throw new GatewayResponseTooLargeException(maxBytes);
                    }
                    out.write(buf, 0, n);
                }
                body = out.toByteArray();
            }
        }
        return new RawGatewayHttpResponse(status, contentType, body, headers);
    }

    /**
     * Extracts ONLY the structural FHIR {@code OperationOutcome.issue[0].code} value when the
     * response body is a JSON {@code OperationOutcome}. Never reads or returns {@code diagnostics}
     * or free-text narrative fields.
     *
     * @param bodyBytes   byte[] response body bytes
     * @param contentType String response Content-Type header
     * @return String validated structural issue code or {@code null}
     */
    public static String extractStructuralFhirOperationOutcomeCode(byte[] bodyBytes, String contentType) {
        if (bodyBytes == null || bodyBytes.length == 0) {
            return null;
        }
        if (contentType != null && !contentType.toLowerCase(Locale.ROOT).contains("json")) {
            return null;
        }
        try {
            JsonNode root = FHIR_OUTCOME_MAPPER.readTree(bodyBytes);
            if (root == null || !root.isObject()) {
                return null;
            }
            if (!"OperationOutcome".equals(root.path("resourceType").asText(""))) {
                return null;
            }
            JsonNode issues = root.path("issue");
            if (issues.isArray() && !issues.isEmpty()) {
                String code = issues.get(0).path("code").asText(null);
                return OneAccessGatewayTransactionLogService.sanitizeFhirIssueCode(code);
            }
            return null;
        } catch (IOException ignored) {
            return null;
        }
    }

    private static OneAccessGatewayResponse.OutcomeCategory mapStatusToOutcome(int status) {
        if (status == 200 || status == 201 || status == 204) {
            return OneAccessGatewayResponse.OutcomeCategory.SUCCESS;
        }
        if (status == 400) {
            return OneAccessGatewayResponse.OutcomeCategory.CLIENT_ERROR;
        }
        if (status == 401) {
            return OneAccessGatewayResponse.OutcomeCategory.UNAUTHORIZED_REAUTH_REQUIRED;
        }
        if (status == 403) {
            return OneAccessGatewayResponse.OutcomeCategory.FORBIDDEN;
        }
        if (status == 404) {
            return OneAccessGatewayResponse.OutcomeCategory.NOT_FOUND;
        }
        if (status == 405) {
            return OneAccessGatewayResponse.OutcomeCategory.METHOD_NOT_ALLOWED;
        }
        if (status >= 500 && status <= 599) {
            return OneAccessGatewayResponse.OutcomeCategory.SERVER_ERROR;
        }
        return OneAccessGatewayResponse.OutcomeCategory.TRANSPORT_ERROR;
    }

    private static Duration resolveReadTimeout(OneAccessGatewayConfig config, OneAccessGatewayRequest req) {
        if (req.getReadTimeoutOverrideSeconds() != null && req.getReadTimeoutOverrideSeconds() > 0) {
            int capped = Math.min(req.getReadTimeoutOverrideSeconds(), OneAccessGatewayConfig.MAX_READ_TIMEOUT_SECONDS);
            return Duration.ofSeconds(capped);
        }
        return config.getReadTimeout();
    }

    /**
     * The response size limit for one call: the request's own when it names one, else the gateway
     * configuration's, and never more than the hard ceiling.
     */
    private static int resolveMaxResponseBytes(OneAccessGatewayConfig config, OneAccessGatewayRequest req) {
        Integer override = req.getMaxResponseBytesOverride();
        if (override != null && override > 0) {
            return Math.min(override, OneAccessGatewayConfig.HARD_MAX_RESPONSE_BYTES);
        }
        return config.getMaxResponseBytes();
    }

    private static OneAccessGatewayResponse preflightDenied(
            String supportRef, String reasonCode, boolean reauthRequired) {
        return OneAccessGatewayResponse.builder(OneAccessGatewayResponse.OutcomeCategory.PREFLIGHT_DENIED)
                .supportRef(supportRef)
                .preflightReasonCode(reasonCode)
                .reauthRequired(reauthRequired)
                .build();
    }

    private static String newSupportRef() {
        byte[] rnd = new byte[9];
        SECURE_RANDOM.nextBytes(rnd);
        return "GW-" + Base64.getUrlEncoder().withoutPadding().encodeToString(rnd);
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            executor.shutdownNow();
        }
    }

    private record RawGatewayHttpResponse(
            int statusCode,
            String contentType,
            byte[] bodyBytes,
            Map<String, String> headers) {
    }

    private static final class GatewayTimeoutException extends IOException {
        private static final long serialVersionUID = 1L;

        private GatewayTimeoutException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private static final class GatewayPreflightTransportException extends IOException {
        private static final long serialVersionUID = 1L;
        private final String reasonCode;
        private final boolean reauthRequired;

        private GatewayPreflightTransportException(String reasonCode, boolean reauthRequired) {
            super(reasonCode);
            this.reasonCode = reasonCode;
            this.reauthRequired = reauthRequired;
        }
    }

    /** The reply's body was longer than the limit in force for the request. */
    private static final class GatewayResponseTooLargeException extends IOException {
        private static final long serialVersionUID = 1L;

        private GatewayResponseTooLargeException(int maxBytes) {
            super("Gateway response exceeded maximum size ceiling of " + maxBytes + " bytes");
        }
    }
}

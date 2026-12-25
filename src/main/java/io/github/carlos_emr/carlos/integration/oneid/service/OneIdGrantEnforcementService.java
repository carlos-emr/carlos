/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdAuthorityMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityEpochDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdUaoAuthorityDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityEpoch;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdUaoAuthority;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdUaoIdentifier;
import io.github.carlos_emr.carlos.integration.oneid.session.CarlosInactivityLimit;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdAssuranceCookie;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdCorrelationCookie;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import io.github.carlos_emr.carlos.login.NativeLocalAuthBridge;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.sec.LoginFilter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.logging.log4j.Logger;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Multi-node grant validation service backing {@code OneIdGrantEnforcementFilter} (§7.1) and
 * {@code OneAccessGatewayClient} (§9.2).
 *
 * <p>Guarantees:</p>
 * <ul>
 *   <li><strong>Zero SQL on ordinary password sessions</strong>: callers check
 *       {@link SessionConstants#ONEID_PRIMARY_GRANT_HANDLE} before calling into this service.</li>
 *   <li><strong>CDS maintenance barrier checked first</strong>: checks
 *       {@link CdsImportMaintenanceService#isClinicalAccessBlocked()} before touching any
 *       {@code oneid_*} table so {@code CdsJdbcAdmissionGuard} stays untouched.</li>
 *   <li><strong>A failed read decides nothing</strong>: when the barrier or the grant cannot be read,
 *       the request is refused but the session stays, so a brief database outage does not sign a
 *       clinician out in the middle of a note. The next request checks again.</li>
 *   <li><strong>Fail-closed cross-node revocation</strong>: validates status, idle/absolute/broker
 *       expiry, profile/mode/account/link generations, active {@link Security} + {@link Provider},
 *       confirmed facility (except {@code /select_facility} during {@code PENDING_FACILITY}), and
 *       {@code _oneid.use r}.</li>
 *   <li><strong>Genuine-activity idle advancement only</strong>: advances {@code idle_expires_at}
 *       atomically and monotonically only when {@code status = 'ACTIVE'} and neither
 *       {@code autoRefresh=true} nor {@link LoginFilter#isExemptFromInactivityTimer(HttpServletRequest, String, String)}
 *       applies.</li>
 * </ul>
 *
 * @since 2026-12-05
 */
public class OneIdGrantEnforcementService {

    private static final Logger logger = MiscUtils.getLogger();

    private static final Pattern MATRIX_PARAM_PATTERN = Pattern.compile(";[^/]*");

    /** Exact canonical public/logout routes exempt from Direct ONE ID grant enforcement. */
    private static final Set<String> NON_ENFORCED_PUBLIC_ROUTES = Set.of(
            "/logout",
            "/logoutpage",
            "/index",
            "/",
            "/login",
            "/oneid/logoutreturn",
            "/oneid/status",
            "/oneid/jwks");

    /** The idle time is written again only when it moves by this much, or by a tenth of a short limit. */
    private static final long MAX_IDLE_STEP_SECONDS = 60;

    /** Enforcement verdict for {@link io.github.carlos_emr.carlos.integration.oneid.filter.OneIdGrantEnforcementFilter}. */
    public enum EnforcementAction {
        /** Request may continue normally down the filter chain. */
        ALLOW,
        /** Direct ONE ID session was invalidated on {@code /status/SessionHeartbeat}; let action return {@code {"valid":false}}. */
        HEARTBEAT_INVALIDATED,
        /** Direct ONE ID session was invalidated; caller must reject via {@code UnauthenticatedRejectionResolver}. */
        REJECT_UNAUTHENTICATED,
        /** The session could not be checked and was kept; caller must answer 503 and serve nothing. */
        TEMPORARILY_UNAVAILABLE
    }

    /** Result of validating an active browser grant for a ONE Access Gateway call. */
    public record VerifiedGatewayGrant(
            OneIdProfileConfig config,
            OneIdRegistrationProfile profile,
            OneIdBrowserGrant grant) {
    }

    /** Refusal reason: the session holds no grant that passes every gateway check. */
    public static final String GATEWAY_REFUSAL_NO_ACTIVE_GRANT = "NO_ACTIVE_GATEWAY_GRANT";

    /**
     * Refusal reason: the session's step-up grant passes every check except that the user has not
     * yet chosen an authority at the picker. The remedy is the picker, not a new sign-in.
     */
    public static final String GATEWAY_REFUSAL_AUTHORITY_SELECTION_PENDING = "ONEID_AUTHORITY_SELECTION_PENDING";

    /**
     * Refusal reason: the grant passes every other check, but its token does not name the
     * organisation selected on it: the token named none when the grant was created, or names
     * another. The gateway acts under the token's organisation, so a call would run under an
     * organisation CARLOS cannot state. The remedy is a new ONE ID sign-in for the selected
     * organisation.
     */
    public static final String GATEWAY_REFUSAL_ORGANISATION_UNCONFIRMED = "ONEID_ORGANISATION_UNCONFIRMED";

    /**
     * Outcome of choosing the session's gateway grant and verifying it: either the verified grant
     * or the reason no gateway call may be made. Exactly one of the two components is set.
     *
     * @param verified      VerifiedGatewayGrant the grant to use, or {@code null} when refused
     * @param refusalReason String one of the {@code GATEWAY_REFUSAL_*} codes, or {@code null} when verified
     */
    public record GatewayGrantDecision(VerifiedGatewayGrant verified, String refusalReason) {

        /** Requires exactly one of the two components. */
        public GatewayGrantDecision {
            if ((verified == null) == (refusalReason == null)) {
                throw new IllegalArgumentException("exactly one of verified and refusalReason is required");
            }
        }

        static GatewayGrantDecision of(VerifiedGatewayGrant verified) {
            return new GatewayGrantDecision(verified, null);
        }

        static GatewayGrantDecision refused(String refusalReason) {
            return new GatewayGrantDecision(null, refusalReason);
        }

        /**
         * @return boolean {@code true} when a grant was verified and a gateway call may be made
         */
        public boolean isVerified() {
            return verified != null;
        }

        /**
         * @return boolean {@code true} when the only thing missing is the user's choice at the authority picker
         */
        public boolean isAuthoritySelectionPending() {
            return GATEWAY_REFUSAL_AUTHORITY_SELECTION_PENDING.equals(refusalReason);
        }

        /**
         * @return boolean {@code true} when the only thing wrong is that the grant's token does not
         *         name the organisation selected on it
         */
        public boolean isOrganisationUnconfirmed() {
            return GATEWAY_REFUSAL_ORGANISATION_UNCONFIRMED.equals(refusalReason);
        }
    }

    private final OneIdProfileRuntimeLoader profileLoader;
    private final OneIdBrowserGrantDao browserGrantDao;
    private final OneIdAccountLinkDao accountLinkDao;
    private final OneIdSecurityEpochDao securityEpochDao;
    private final OneIdFederatedDenyLatch denyLatch;
    private final SecurityDao securityDao;
    private final ProviderDao providerDao;
    private final SecurityInfoManager securityInfoManager;
    private final CdsImportMaintenanceService cdsMaintenanceService;
    private final OneIdUaoAuthorityDao uaoAuthorityDao;
    private final Clock clock;
    private final PlatformTransactionManager transactionManager;

    /**
     * Constructs the multi-node grant enforcement service (compatibility constructor without UAO DAO).
     */
    public OneIdGrantEnforcementService(
            OneIdProfileRuntimeLoader profileLoader,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdAccountLinkDao accountLinkDao,
            OneIdSecurityEpochDao securityEpochDao,
            OneIdFederatedDenyLatch denyLatch,
            SecurityDao securityDao,
            ProviderDao providerDao,
            SecurityInfoManager securityInfoManager,
            CdsImportMaintenanceService cdsMaintenanceService,
            Clock clock) {
        this(profileLoader, browserGrantDao, accountLinkDao, securityEpochDao, denyLatch,
                securityDao, providerDao, securityInfoManager, cdsMaintenanceService, null, clock);
    }

    /**
     * Constructs the multi-node grant enforcement service with live UAO authority revalidation and
     * without a transaction manager: every step then runs in the caller's transaction, if there is one.
     */
    public OneIdGrantEnforcementService(
            OneIdProfileRuntimeLoader profileLoader,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdAccountLinkDao accountLinkDao,
            OneIdSecurityEpochDao securityEpochDao,
            OneIdFederatedDenyLatch denyLatch,
            SecurityDao securityDao,
            ProviderDao providerDao,
            SecurityInfoManager securityInfoManager,
            CdsImportMaintenanceService cdsMaintenanceService,
            OneIdUaoAuthorityDao uaoAuthorityDao,
            Clock clock) {
        this(profileLoader, browserGrantDao, accountLinkDao, securityEpochDao, denyLatch, securityDao,
                providerDao, securityInfoManager, cdsMaintenanceService, uaoAuthorityDao, clock, null);
    }

    /**
     * Constructs the service as the application context does.
     *
     * @param transactionManager PlatformTransactionManager runs the check of a grant and the move of
     *                           its idle end in transactions of their own; {@code null} only in tests
     */
    public OneIdGrantEnforcementService(
            OneIdProfileRuntimeLoader profileLoader,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdAccountLinkDao accountLinkDao,
            OneIdSecurityEpochDao securityEpochDao,
            OneIdFederatedDenyLatch denyLatch,
            SecurityDao securityDao,
            ProviderDao providerDao,
            SecurityInfoManager securityInfoManager,
            CdsImportMaintenanceService cdsMaintenanceService,
            OneIdUaoAuthorityDao uaoAuthorityDao,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.profileLoader = Objects.requireNonNull(profileLoader, "profileLoader");
        this.browserGrantDao = Objects.requireNonNull(browserGrantDao, "browserGrantDao");
        this.accountLinkDao = Objects.requireNonNull(accountLinkDao, "accountLinkDao");
        this.securityEpochDao = Objects.requireNonNull(securityEpochDao, "securityEpochDao");
        this.denyLatch = Objects.requireNonNull(denyLatch, "denyLatch");
        this.securityDao = Objects.requireNonNull(securityDao, "securityDao");
        this.providerDao = Objects.requireNonNull(providerDao, "providerDao");
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.cdsMaintenanceService = cdsMaintenanceService;
        this.uaoAuthorityDao = uaoAuthorityDao;
        this.clock = clock != null ? clock : Clock.systemUTC();
        this.transactionManager = transactionManager;
    }

    /**
     * Evaluates a Direct ONE ID primary session on every request. Its short transactions complete
     * <em>before</em> the filter calls {@code chain.doFilter} so no DB transaction is ever held open
     * across downstream Struts/servlet execution.
     *
     * @param request  HttpServletRequest incoming request
     * @param response HttpServletResponse current response
     * @return EnforcementAction allow, heartbeat-invalidated, reject-unauthenticated, or
     *         temporarily-unavailable when a read failed and nothing was decided about the session
     */
    public EnforcementAction enforceDirectPrimarySession(
            HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return EnforcementAction.ALLOW;
        }
        Object handleObj = session.getAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE);
        if (!(handleObj instanceof String rawHandle) || rawHandle.isBlank()) {
            // Ordinary native CARLOS password session (or disconnected step-up): ZERO SQL!
            return EnforcementAction.ALLOW;
        }

        String relPath = normalizePath(request);
        if (NON_ENFORCED_PUBLIC_ROUTES.contains(relPath)) {
            return EnforcementAction.ALLOW;
        }

        boolean isHeartbeat = "/status/sessionheartbeat".equals(relPath);
        boolean isSelectFacility = "/select_facility".equals(relPath);
        String handleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(rawHandle));

        try {
            // 1. Node-local deny-latch check (no SQL needed).
            if (denyLatch.isGrantHandleDenied(handleSha)) {
                return invalidateAndDecide(request, response, session, isHeartbeat, "DENY_LATCH");
            }

            // 2. Check CDS maintenance / startup barrier BEFORE touching any oneid_* table!
            boolean maintenanceOrStartupPending = isStartupPending(request);
            boolean barrierUnreadable = false;
            if (!maintenanceOrStartupPending && cdsMaintenanceService != null) {
                try {
                    maintenanceOrStartupPending = cdsMaintenanceService.isClinicalAccessBlocked();
                } catch (RuntimeException barrierUnavailable) {
                    logger.warn("Maintenance state unreadable; Direct ONE ID request refused, session kept: {}",
                            barrierUnavailable.getClass().getSimpleName());
                    barrierUnreadable = true;
                }
            }
            if (maintenanceOrStartupPending || barrierUnreadable) {
                if ("/oauth2/consent".equals(relPath) || "/smart/consent".equals(relPath)) {
                    // Let MobileStaff / FhirSmartAuthorizeFilter redirect with temporarily_unavailable without touching oneid_* tables.
                    return EnforcementAction.ALLOW;
                }
                return barrierUnreadable
                        ? EnforcementAction.TEMPORARILY_UNAVAILABLE
                        : invalidateAndDecide(request, response, session, isHeartbeat, "CDS_MAINTENANCE_ACTIVE");
            }

            // 3. Check the grant, then move its idle end, each in a transaction of its own.
            DirectSessionCheck check = runInNewTransaction(true,
                    () -> checkDirectSession(handleSha, isSelectFacility, isHeartbeat));
            if (check.failure() == null && isGenuineUserActivity(request) && !moveIdleEnd(check.grant())) {
                // Another write to this grant came first. A second request of the same page moving the
                // same time is harmless, a revocation ends the session: the grant says which it was.
                check = runInNewTransaction(true,
                        () -> checkDirectSession(handleSha, isSelectFacility, isHeartbeat));
            }
            return check.failure() == null
                    ? EnforcementAction.ALLOW
                    : invalidateAndDecide(request, response, session, isHeartbeat, check.failure());
        } catch (RuntimeException ex) {
            logger.warn("Direct ONE ID grant unreadable; request refused, session kept: {}",
                    ex.getClass().getSimpleName());
            return EnforcementAction.TEMPORARILY_UNAVAILABLE;
        }
    }

    /** What reading the grant says about its session: the reason it must end, or the live grant. */
    private record DirectSessionCheck(String failure, OneIdBrowserGrant grant) {
    }

    private DirectSessionCheck checkDirectSession(String handleSha, boolean isSelectFacility, boolean isHeartbeat) {
        Optional<OneIdProfileRuntimeLoader.LoadedProfile> loadedOpt = profileLoader.loadActiveProfile();
        if (loadedOpt.isEmpty() || !loadedOpt.get().config().isDirectLoginEnabled()) {
            return new DirectSessionCheck("DIRECT_MODE_DISABLED", null);
        }
        Optional<OneIdBrowserGrant> grantOpt = browserGrantDao.findByGrantHandleSha256(handleSha);
        if (grantOpt.isEmpty()) {
            return new DirectSessionCheck("GRANT_NOT_FOUND", null);
        }
        OneIdBrowserGrant grant = grantOpt.get();
        if (denyLatch.isSecurityNoDeniedForGeneration(grant.getSecurityNo(), grant.getAccountGeneration())) {
            return new DirectSessionCheck("ACCOUNT_DENY_LATCH", null);
        }
        String failure = validateDirectGrantCore(
                loadedOpt.get().config(), grant, isSelectFacility, isHeartbeat, clock.instant());
        return new DirectSessionCheck(failure, failure == null ? grant : null);
    }

    /**
     * Moves the end of the idle time, at most about once a minute: a page's scripts, images and
     * panels arrive together, and one write serves them all.
     *
     * <p>The conditional update must be the first statement of its transaction. In a transaction
     * that has read the row before, MariaDB (from 11.6.2, {@code innodb_snapshot_isolation}) answers
     * the later of two overlapping requests with error 1020 and rolls its transaction back.</p>
     *
     * @return boolean {@code false} when a due move was not made, because another write to the grant
     *         came first or the store failed; the caller then has to read the grant again
     */
    private boolean moveIdleEnd(OneIdBrowserGrant grant) {
        if (grant.getId() == null
                || !PrimarySessionCompletionService.GRANT_STATUS_ACTIVE.equals(grant.getStatus())) {
            return true;
        }
        Instant now = clock.instant();
        long limitSeconds = CarlosInactivityLimit.seconds();
        Instant sessionEnd = grant.getAbsoluteExpiresAt();
        if (grant.getBrokerExpiresAt() != null && grant.getBrokerExpiresAt().isBefore(sessionEnd)) {
            sessionEnd = grant.getBrokerExpiresAt();
        }
        Instant nextIdle = now.plusSeconds(limitSeconds);
        Instant idleEnd = nextIdle.isAfter(sessionEnd) ? sessionEnd : nextIdle;
        // With a limit of a few minutes a whole minute would be too much of it to leave out.
        long stepSeconds = Math.min(MAX_IDLE_STEP_SECONDS, limitSeconds / 10);
        if (idleEnd.isBefore(grant.getIdleExpiresAt().plusSeconds(stepSeconds))) {
            return true;
        }
        try {
            // The update itself moves the time only forward, and only while the grant is ACTIVE.
            return runInNewTransaction(false,
                    () -> browserGrantDao.advanceIdleExpiryIfActive(grant.getId(), idleEnd, now)) > 0;
        } catch (RuntimeException notMoved) {
            logger.warn("Idle time of a Direct ONE ID session not moved; checking its grant again: {}",
                    notMoved.getClass().getSimpleName());
            return false;
        }
    }

    /** Commits before it returns, so a failure can be caught by the caller and the next step starts afresh. */
    private <T> T runInNewTransaction(boolean readOnly, Supplier<T> work) {
        if (transactionManager == null) {
            return work.get();
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        template.setReadOnly(readOnly);
        return template.execute(status -> work.get());
    }

    /**
     * Verifies the current browser's ONE ID grant (Direct ONE ID OR dual-proof Step-Up) for a
     * ONE Access Provider Gateway call (§9.2).
     *
     * <p>This is {@link #resolveGatewayGrant(HttpServletRequest)} without the refusal reason; see
     * that method for which of the session's grants is chosen.</p>
     *
     * @param request HttpServletRequest current authenticated request
     * @return Optional&lt;VerifiedGatewayGrant&gt; live verified grant ready for outbound gateway execution
     */
    @Transactional(readOnly = true)
    public Optional<VerifiedGatewayGrant> verifyActiveGrantForGateway(HttpServletRequest request) {
        return Optional.ofNullable(resolveGatewayGrant(request).verified());
    }

    /**
     * Chooses the grant a ONE Access Provider Gateway call would use for this session and verifies
     * it (§9.2), reporting why when no call may be made.
     *
     * <p><strong>Which grant.</strong> The session's step-up grant whenever the session holds a
     * step-up handle, and the Direct ONE ID grant only when it holds none. That is the order
     * {@link OneIdStepUpService#verifyDualProofGrant} uses. The choice depends only on what the
     * session holds, never on which grant happens to pass: a session can hold a direct grant and a
     * later step-up grant for different organisations (a reconnect or an organisation switch), and
     * falling back from one to the other would send a call under the organisation the user has
     * left. A chosen grant that fails any check therefore refuses the call.</p>
     *
     * <p><strong>A picker left unfinished.</strong> Step-up puts the new grant's handle in the
     * session before the authority picker is shown, with status {@code PENDING_UAO}. Such a grant
     * is run through every other check; when it passes them the refusal reason is
     * {@link #GATEWAY_REFUSAL_AUTHORITY_SELECTION_PENDING}, so the caller can send the user back
     * to the picker. The direct grant is not used in its place.</p>
     *
     * <p><strong>The token's organisation.</strong> A verified grant's selected organisation is
     * the one its access token names ({@code token_uao_upi}, recorded when the grant was created).
     * A grant that passes everything else but whose token named no organisation, or another one,
     * is refused with {@link #GATEWAY_REFUSAL_ORGANISATION_UNCONFIRMED}. A caller may therefore
     * state a verified grant's selected organisation in a provincial message or audit row.</p>
     *
     * @param request HttpServletRequest current authenticated request
     * @return GatewayGrantDecision the verified grant, or the reason for refusing; never {@code null}
     */
    @Transactional(readOnly = true)
    public GatewayGrantDecision resolveGatewayGrant(HttpServletRequest request) {
        GatewayGrantDecision noGrant = GatewayGrantDecision.refused(GATEWAY_REFUSAL_NO_ACTIVE_GRANT);
        if (request == null) {
            return noGrant;
        }
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("user") == null) {
            return noGrant;
        }
        if (cdsMaintenanceService != null && cdsMaintenanceService.isClinicalAccessBlocked()) {
            return noGrant;
        }
        Optional<OneIdProfileRuntimeLoader.LoadedProfile> loadedOpt = profileLoader.loadActiveProfile();
        if (loadedOpt.isEmpty() || !loadedOpt.get().config().isGatewayEnabled()) {
            return noGrant;
        }
        OneIdProfileConfig config = loadedOpt.get().config();
        OneIdRegistrationProfile profile = loadedOpt.get().profile();
        String deploymentId = config.getDeploymentIdAsString();

        // The step-up grant when the session holds a step-up handle, else the Direct ONE ID grant.
        // Never "whichever passes": see the method Javadoc.
        String stepUpHandle = nonBlankSessionString(session, OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE);
        boolean isDirect = stepUpHandle == null;
        String rawHandle = isDirect
                ? nonBlankSessionString(session, SessionConstants.ONEID_PRIMARY_GRANT_HANDLE)
                : stepUpHandle;
        if (rawHandle == null) {
            return noGrant;
        }

        String handleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(rawHandle));
        if (denyLatch.isGrantHandleDenied(handleSha)) {
            return noGrant;
        }
        Optional<OneIdBrowserGrant> grantOpt = browserGrantDao.findByGrantHandleSha256(handleSha);
        if (grantOpt.isEmpty()) {
            return noGrant;
        }
        OneIdBrowserGrant grant = grantOpt.get();
        if (denyLatch.isSecurityNoDeniedForGeneration(grant.getSecurityNo(), grant.getAccountGeneration())) {
            return noGrant;
        }

        Instant now = clock.instant();
        // A step-up grant waiting at the authority picker goes through every check below and is
        // then refused with a reason of its own; any other status that is not ACTIVE is refused here.
        boolean authoritySelectionPending = !isDirect
                && OneIdStepUpService.GRANT_STATUS_PENDING_UAO.equals(grant.getStatus());
        if (!authoritySelectionPending
                && !PrimarySessionCompletionService.GRANT_STATUS_ACTIVE.equals(grant.getStatus())) {
            return noGrant;
        }
        // A grant waiting at the picker holds no gateway token: the sign-in that created it asked
        // for identity only, so that the choice is made in CARLOS. The two token checks are
        // therefore for a grant that claims to be usable.
        if (!authoritySelectionPending
                && (grant.getEncryptedAccessToken() == null || grant.getEncryptedAccessToken().isBlank())) {
            return noGrant;
        }
        if (grant.getGatewayGeneration() == null || grant.getGatewayGeneration() != config.getGatewayModeGeneration()) {
            return noGrant;
        }
        if (!authoritySelectionPending
                && (grant.getAccessTokenExpiresAt() == null || !now.isBefore(grant.getAccessTokenExpiresAt()))) {
            return noGrant;
        }
        if (grant.getIdleExpiresAt() == null || !now.isBefore(grant.getIdleExpiresAt())) {
            return noGrant;
        }
        if (grant.getAbsoluteExpiresAt() == null || !now.isBefore(grant.getAbsoluteExpiresAt())) {
            return noGrant;
        }
        if (grant.getBrokerExpiresAt() != null && !now.isBefore(grant.getBrokerExpiresAt())) {
            return noGrant;
        }
        if (grant.getProfileGeneration() != config.getProfileGeneration()) {
            return noGrant;
        }

        if (isDirect) {
            if (!config.isDirectLoginEnabled()
                    || !OneIdDirectLoginService.FLOW_MODE_DIRECT.equals(grant.getFlowMode())
                    || grant.getModeGeneration() != config.getDirectModeGeneration()) {
                return noGrant;
            }
        } else {
            if (!config.isStepUpEnabled()
                    || !OneIdStepUpService.FLOW_MODE_STEP_UP.equals(grant.getFlowMode())
                    || grant.getModeGeneration() != config.getStepUpModeGeneration()) {
                return noGrant;
            }
            // Step-up sessions MUST present the matching ^CARLOS_ONEID_ASSURANCE_[0-9a-f]{16}$ cookie.
            if (OneIdCorrelationCookie.hasDuplicateSecurityCookies(request)) {
                return noGrant;
            }
            Optional<String> cookieVal = OneIdAssuranceCookie.extractSingleValidValue(request, deploymentId);
            if (cookieVal.isEmpty() || grant.getAssuranceCookieSha256() == null) {
                return noGrant;
            }
            String presentedSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(cookieVal.get()));
            if (!java.security.MessageDigest.isEqual(
                    OneIdExactBytes.toUtf8Bytes(presentedSha),
                    OneIdExactBytes.toUtf8Bytes(grant.getAssuranceCookieSha256()))) {
                return noGrant;
            }
        }

        // Verify live account link, epoch, Security, Provider, _oneid.use r, and live active UAO.
        if (validateAccountAndPrivileges(config, grant, now) != null) {
            return noGrant;
        }
        if (authoritySelectionPending) {
            return GatewayGrantDecision.refused(GATEWAY_REFUSAL_AUTHORITY_SELECTION_PENDING);
        }
        if (grant.getSelectedUaoUpi() == null || grant.getSelectedUaoUpi().isBlank()) {
            return noGrant;
        }
        if (profile.getAuthorityMode() == OneIdAuthorityMode.LOCAL_AUTHORIZATION && uaoAuthorityDao != null) {
            if (!isLocalUaoActive(grant.getExpectedProviderNo(), grant.getSelectedUaoUpi())) {
                return noGrant;
            }
        }
        // Last, so that it is reported only for a grant that is otherwise usable: the token must
        // name the organisation selected on the grant.
        if (!OneIdUaoIdentifier.same(grant.getSelectedUaoUpi(), grant.getTokenUaoUpi())) {
            return GatewayGrantDecision.refused(GATEWAY_REFUSAL_ORGANISATION_UNCONFIRMED);
        }

        return GatewayGrantDecision.of(new VerifiedGatewayGrant(config, profile, grant));
    }

    /**
     * Live validation outcome for a Direct ONE ID browser grant bound to a SMART-on-FHIR
     * authorization, carrying the upper-bound token lifetime cap {@code min(absoluteExpiresAt, brokerExpiresAt)}.
     *
     * @param valid         boolean {@code true} only when every Direct ONE ID predicate passes
     * @param lifetimeCap   Instant upper-bound lifetime cap when valid, else {@code null}
     * @param refusalReason String fixed non-PHI refusal code when invalid, else {@code null}
     */
    public record DirectGrantCheckResult(boolean valid, Instant lifetimeCap, String refusalReason) {

        public static DirectGrantCheckResult allowed(Instant lifetimeCap) {
            return new DirectGrantCheckResult(true, lifetimeCap, null);
        }

        public static DirectGrantCheckResult denied(String reason) {
            return new DirectGrantCheckResult(false, null, reason);
        }
    }

    /**
     * Executes the full Direct ONE ID validation predicate by {@code oneid_browser_grant.id} for
     * SMART-on-FHIR token issuance and bearer FHIR resource access.
     *
     * <p>Verifies CDS maintenance barrier, active profile with {@code directLoginEnabled},
     * grant-handle and account-generation deny latches, {@code status == ACTIVE}, profile and
     * direct-mode generations, idle/absolute/broker expiries, link and account generations,
     * live non-expired {@link Security}, active {@link Provider}, and {@code _oneid.use r}.</p>
     *
     * @param browserGrantId Long {@code oneid_browser_grant.id}
     * @return DirectGrantCheckResult live verdict and {@code min(absoluteExpiresAt, brokerExpiresAt)} cap
     */
    @Transactional(readOnly = true)
    public DirectGrantCheckResult validateDirectGrantById(Long browserGrantId) {
        if (browserGrantId == null) {
            return DirectGrantCheckResult.denied("GRANT_ID_MISSING");
        }
        if (cdsMaintenanceService != null) {
            try {
                if (cdsMaintenanceService.isClinicalAccessBlocked()) {
                    return DirectGrantCheckResult.denied("CDS_MAINTENANCE_ACTIVE");
                }
            } catch (RuntimeException barrierUnavailable) {
                return DirectGrantCheckResult.denied("CDS_MAINTENANCE_ACTIVE");
            }
        }
        try {
            Optional<OneIdProfileRuntimeLoader.LoadedProfile> loadedOpt = profileLoader.loadActiveProfile();
            if (loadedOpt.isEmpty() || !loadedOpt.get().config().isDirectLoginEnabled()) {
                return DirectGrantCheckResult.denied("DIRECT_MODE_DISABLED");
            }
            OneIdProfileConfig config = loadedOpt.get().config();

            OneIdBrowserGrant grant = browserGrantDao.find(browserGrantId);
            if (grant == null) {
                return DirectGrantCheckResult.denied("GRANT_NOT_FOUND");
            }
            if (grant.getGrantHandleSha256() != null
                    && denyLatch.isGrantHandleDenied(grant.getGrantHandleSha256())) {
                return DirectGrantCheckResult.denied("DENY_LATCH");
            }
            if (denyLatch.isSecurityNoDeniedForGeneration(grant.getSecurityNo(), grant.getAccountGeneration())) {
                return DirectGrantCheckResult.denied("ACCOUNT_DENY_LATCH");
            }

            Instant now = clock.instant();
            String failure = validateDirectGrantCore(config, grant, false, false, now);
            if (failure != null) {
                return DirectGrantCheckResult.denied(failure);
            }

            Instant cap = grant.getAbsoluteExpiresAt();
            if (grant.getBrokerExpiresAt() != null
                    && (cap == null || grant.getBrokerExpiresAt().isBefore(cap))) {
                cap = grant.getBrokerExpiresAt();
            }
            return DirectGrantCheckResult.allowed(cap);
        } catch (RuntimeException ex) {
            logger.warn("Fail-closed Direct ONE ID grant check by id error: {}", ex.getClass().getSimpleName());
            return DirectGrantCheckResult.denied("STORE_ERROR");
        }
    }

    /**
     * Returns the organisation selected on the grant this session would use for the gateway, so
     * that a reconnect can ask ONE ID for the same one and the user is not asked to choose again.
     *
     * <p>The grant is chosen as {@link #resolveGatewayGrant} chooses it (step-up first). Unlike
     * that method, this one does not require a live access token: the commonest reason to
     * reconnect is that the ten-minute token has run out. It is not a statement that the grant
     * can be used for anything. The answer is empty unless the gateway is on, the grant is
     * active, belongs to the signed-in user and, where organisations are authorised locally, its
     * organisation is still
     * an active authority for that user; a reconnect that named an organisation the user has
     * since lost would be refused on return, and would be refused again on every retry.</p>
     *
     * @param request HttpServletRequest current authenticated request
     * @return Optional&lt;String&gt; the organisation identifier as stored on the grant, or empty
     */
    @Transactional(readOnly = true)
    public Optional<String> findSessionGrantOrganisation(HttpServletRequest request) {
        if (request == null) {
            return Optional.empty();
        }
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("user") == null) {
            return Optional.empty();
        }
        Optional<OneIdProfileRuntimeLoader.LoadedProfile> loadedOpt = profileLoader.loadActiveProfile();
        // With the gateway off there is no gateway grant to reconnect, and a connect that named
        // an organisation would be held to a token that names it, which an identity-only token
        // need not do.
        if (loadedOpt.isEmpty() || !loadedOpt.get().config().isGatewayEnabled()) {
            return Optional.empty();
        }
        String stepUpHandle = nonBlankSessionString(session, OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE);
        String rawHandle = stepUpHandle != null
                ? stepUpHandle
                : nonBlankSessionString(session, SessionConstants.ONEID_PRIMARY_GRANT_HANDLE);
        if (rawHandle == null) {
            return Optional.empty();
        }
        Optional<OneIdBrowserGrant> grantOpt = browserGrantDao.findByGrantHandleSha256(
                OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(rawHandle)));
        if (grantOpt.isEmpty()) {
            return Optional.empty();
        }
        OneIdBrowserGrant grant = grantOpt.get();
        if (!PrimarySessionCompletionService.GRANT_STATUS_ACTIVE.equals(grant.getStatus())) {
            return Optional.empty();
        }
        Object sessionSecurity = session.getAttribute(SessionConstants.LOGGED_IN_SECURITY);
        if (!(sessionSecurity instanceof Security security)
                || security.getSecurityNo() == null
                || !Objects.equals(security.getSecurityNo(), grant.getSecurityNo())) {
            return Optional.empty();
        }
        String organisation = grant.getSelectedUaoUpi();
        if (organisation == null || organisation.isBlank()) {
            return Optional.empty();
        }
        if (loadedOpt.get().profile().getAuthorityMode() == OneIdAuthorityMode.LOCAL_AUTHORIZATION
                && uaoAuthorityDao != null) {
            if (!isLocalUaoActive(grant.getExpectedProviderNo(), organisation)) {
                return Optional.empty();
            }
        }
        return Optional.of(organisation);
    }

    private boolean isLocalUaoActive(String providerNo, String organisation) {
        if (uaoAuthorityDao == null || providerNo == null || organisation == null) {
            return false;
        }
        for (String form : OneIdUaoIdentifier.equivalentForms(organisation)) {
            if (uaoAuthorityDao
                    .findByProviderNoAndUaoUpi(providerNo, OneIdExactBytes.toUtf8Bytes(form))
                    .filter(OneIdUaoAuthority::isActive)
                    .isPresent()) {
                return true;
            }
        }
        return false;
    }

    private static String nonBlankSessionString(HttpSession session, String attributeName) {
        Object value = session.getAttribute(attributeName);
        return value instanceof String text && !text.isBlank() ? text : null;
    }

    private String validateDirectGrantCore(
            OneIdProfileConfig config,
            OneIdBrowserGrant grant,
            boolean isSelectFacility,
            boolean isHeartbeat,
            Instant now) {
        if (!OneIdDirectLoginService.FLOW_MODE_DIRECT.equals(grant.getFlowMode())) {
            return "NOT_DIRECT_FLOW";
        }
        String status = grant.getStatus();
        boolean statusOk = PrimarySessionCompletionService.GRANT_STATUS_ACTIVE.equals(status)
                || (PrimarySessionCompletionService.GRANT_STATUS_PENDING_FACILITY.equals(status)
                        && (isSelectFacility || isHeartbeat));
        if (!statusOk) {
            return "GRANT_STATUS_" + status;
        }
        if (grant.getProfileGeneration() != config.getProfileGeneration()) {
            return "PROFILE_GENERATION_MISMATCH";
        }
        if (grant.getModeGeneration() != config.getDirectModeGeneration()) {
            return "DIRECT_MODE_GENERATION_MISMATCH";
        }
        if (grant.getIdleExpiresAt() == null || !now.isBefore(grant.getIdleExpiresAt())) {
            return "IDLE_EXPIRED";
        }
        if (grant.getAbsoluteExpiresAt() == null || !now.isBefore(grant.getAbsoluteExpiresAt())) {
            return "ABSOLUTE_EXPIRED";
        }
        if (grant.getBrokerExpiresAt() != null && !now.isBefore(grant.getBrokerExpiresAt())) {
            return "BROKER_SESSION_EXPIRED";
        }
        return validateAccountAndPrivileges(config, grant, now);
    }

    private String validateAccountAndPrivileges(OneIdProfileConfig config, OneIdBrowserGrant grant, Instant now) {
        Optional<OneIdAccountLink> linkOpt = accountLinkDao.findByDeploymentAndSecurityNo(
                config.getDeploymentId(), grant.getSecurityNo());
        if (linkOpt.isEmpty() || linkOpt.get().getLinkGeneration() != grant.getLinkGeneration()) {
            return "LINK_GENERATION_MISMATCH";
        }
        long currentEpoch = securityEpochDao.findBySecurityNo(grant.getSecurityNo())
                .map(OneIdSecurityEpoch::getAccountGeneration)
                .orElse(0L);
        if (currentEpoch != grant.getAccountGeneration()) {
            return "ACCOUNT_GENERATION_MISMATCH";
        }
        Security security = grant.getSecurityNo() == null ? null : securityDao.find(grant.getSecurityNo().intValue());
        if (security == null || !Objects.equals(security.getProviderNo(), grant.getExpectedProviderNo())) {
            return "SECURITY_PROVIDER_MISMATCH";
        }
        if (NativeLocalAuthBridge.isAccountExpired(security, now)) {
            return "SECURITY_EXPIRED";
        }
        Provider provider = providerDao.getProvider(security.getProviderNo());
        if (provider == null || !"1".equals(provider.getStatus())) {
            return "PROVIDER_INACTIVE";
        }
        LoggedInInfo transientInfo = new LoggedInInfo();
        transientInfo.setLoggedInProvider(provider);
        transientInfo.setLoggedInSecurity(security);
        if (!securityInfoManager.hasPrivilegeReadOnly(transientInfo, OneIdPrivileges.USE, "r", null)) {
            return "MISSING_ONEID_USE_PRIVILEGE";
        }
        return null;
    }

    private EnforcementAction invalidateAndDecide(
            HttpServletRequest request,
            HttpServletResponse response,
            HttpSession session,
            boolean isHeartbeat,
            String reason) {
        logger.info("Invalidating Direct ONE ID primary session due to {}", reason);
        try {
            session.invalidate();
        } catch (IllegalStateException alreadyInvalidated) {
            // Already invalidated concurrently.
        }
        clearDeploymentOneIdCookies(request, response);
        return isHeartbeat ? EnforcementAction.HEARTBEAT_INVALIDATED : EnforcementAction.REJECT_UNAUTHENTICATED;
    }

    /**
     * Deletes deployment ONE ID cookies ({@code CARLOS_ONEID_ASSURANCE_*} at {@code <contextPath>}
     * and {@code CARLOS_ONEID_CORR_*} at {@code <contextPath>/oneId}) using their exact issued paths.
     *
     * @param request  HttpServletRequest current request
     * @param response HttpServletResponse current response
     */
    public static void clearDeploymentOneIdCookies(HttpServletRequest request, HttpServletResponse response) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null || cookies.length == 0) {
            return;
        }
        String ctx = request.getContextPath();
        String appPath = (ctx == null || ctx.isEmpty()) ? "/" : ctx;
        String oneIdPath = (ctx == null || ctx.isEmpty()) ? "/oneId" : ctx + "/oneId";
        for (Cookie c : cookies) {
            String name = c.getName();
            if (name == null) {
                continue;
            }
            if (OneIdAssuranceCookie.isAssuranceCookieName(name)) {
                OneIdAssuranceCookie.clearByName(response, appPath, name);
            } else if (OneIdCorrelationCookie.isCorrelationCookieName(name)) {
                OneIdCorrelationCookie.clearByName(response, oneIdPath, name);
            }
        }
    }

    private static boolean isStartupPending(HttpServletRequest request) {
        if (request == null || request.getServletContext() == null) {
            return false;
        }
        Object attr = request.getServletContext().getAttribute(
                io.github.carlos_emr.carlos.utility.ClinicalStartupCoordinator.ATTRIBUTE);
        return attr instanceof io.github.carlos_emr.carlos.utility.ClinicalStartupCoordinator coordinator
                && !coordinator.isReady();
    }

    private static boolean isGenuineUserActivity(HttpServletRequest request) {
        if ("true".equalsIgnoreCase(request.getParameter("autoRefresh"))) {
            return false;
        }
        return !LoginFilter.isExemptFromInactivityTimer(request, request.getRequestURI(), request.getContextPath());
    }

    private static String normalizePath(HttpServletRequest request) {
        String servletPath = request.getServletPath();
        String rel;
        if (servletPath != null && !servletPath.isEmpty()) {
            String pathInfo = request.getPathInfo();
            rel = pathInfo != null ? servletPath + pathInfo : servletPath;
        } else {
            String uri = request.getRequestURI();
            if (uri == null || uri.isEmpty()) {
                return "/";
            }
            String ctx = request.getContextPath();
            rel = (ctx != null && !ctx.isEmpty() && uri.startsWith(ctx)) ? uri.substring(ctx.length()) : uri;
        }
        rel = MATRIX_PARAM_PATTERN.matcher(rel).replaceAll("");
        if (rel.contains("..") || rel.contains("\\") || rel.contains("%") || rel.contains("//")) {
            return "";
        }
        return rel.toLowerCase(Locale.ROOT);
    }
}

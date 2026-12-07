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
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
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
 *   <li><strong>Fail-closed cross-node revocation</strong>: validates status, idle/absolute/broker
 *       expiry, profile/mode/account/link generations, active {@link Security} + {@link Provider},
 *       confirmed facility (except {@code /select_facility} during {@code PENDING_FACILITY}), and
 *       {@code _oneid.use r}.</li>
 *   <li><strong>Genuine-activity idle advancement only</strong>: advances {@code idle_expires_at}
 *       atomically and monotonically only when {@code status = 'ACTIVE'} and neither
 *       {@code autoRefresh=true} nor {@link LoginFilter#isExemptFromInactivityTimer(String, String)}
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

    /** Enforcement verdict for {@link io.github.carlos_emr.carlos.integration.oneid.filter.OneIdGrantEnforcementFilter}. */
    public enum EnforcementAction {
        /** Request may continue normally down the filter chain. */
        ALLOW,
        /** Direct ONE ID session was invalidated on {@code /status/SessionHeartbeat}; let action return {@code {"valid":false}}. */
        HEARTBEAT_INVALIDATED,
        /** Direct ONE ID session was invalidated; caller must reject via {@code UnauthenticatedRejectionResolver}. */
        REJECT_UNAUTHENTICATED
    }

    /** Result of validating an active browser grant for a ONE Access Gateway call. */
    public record VerifiedGatewayGrant(
            OneIdProfileConfig config,
            OneIdRegistrationProfile profile,
            OneIdBrowserGrant grant) {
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
     * Constructs the multi-node grant enforcement service with live UAO authority revalidation.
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
    }

    /**
     * Evaluates a Direct ONE ID primary session on every request. Runs strictly inside a short
     * transaction that completes <em>before</em> the filter calls {@code chain.doFilter} so no DB
     * transaction is ever held open across downstream Struts/servlet execution.
     *
     * @param request  HttpServletRequest incoming request
     * @param response HttpServletResponse current response
     * @return EnforcementAction allow, heartbeat-invalidated, or reject-unauthenticated
     */
    @Transactional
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

            // 2. Check CDS maintenance barrier BEFORE touching any oneid_* table!
            if (cdsMaintenanceService != null && cdsMaintenanceService.isClinicalAccessBlocked()) {
                return invalidateAndDecide(request, response, session, isHeartbeat, "CDS_MAINTENANCE_ACTIVE");
            }

            Optional<OneIdProfileRuntimeLoader.LoadedProfile> loadedOpt = profileLoader.loadActiveProfile();
            if (loadedOpt.isEmpty() || !loadedOpt.get().config().isDirectLoginEnabled()) {
                return invalidateAndDecide(request, response, session, isHeartbeat, "DIRECT_MODE_DISABLED");
            }
            OneIdProfileConfig config = loadedOpt.get().config();
            OneIdRegistrationProfile profile = loadedOpt.get().profile();

            Optional<OneIdBrowserGrant> grantOpt = browserGrantDao.findByGrantHandleSha256(handleSha);
            if (grantOpt.isEmpty()) {
                return invalidateAndDecide(request, response, session, isHeartbeat, "GRANT_NOT_FOUND");
            }
            OneIdBrowserGrant grant = grantOpt.get();
            if (denyLatch.isSecurityNoDeniedForGeneration(grant.getSecurityNo(), grant.getAccountGeneration())) {
                return invalidateAndDecide(request, response, session, isHeartbeat, "ACCOUNT_DENY_LATCH");
            }

            Instant now = clock.instant();
            String failure = validateDirectGrantCore(config, grant, isSelectFacility, isHeartbeat, now);
            if (failure != null) {
                return invalidateAndDecide(request, response, session, isHeartbeat, failure);
            }

            // Advance idle_expires_at atomically and monotonically ONLY while ACTIVE so concurrent
            // logout revocation can NEVER be overwritten and out-of-order requests never shorten idle.
            if (isGenuineUserActivity(request)
                    && PrimarySessionCompletionService.GRANT_STATUS_ACTIVE.equals(grant.getStatus())) {
                Instant nextIdle = now.plusSeconds(profile.getMaxIdleSeconds());
                Instant cap = grant.getAbsoluteExpiresAt();
                if (grant.getBrokerExpiresAt() != null && grant.getBrokerExpiresAt().isBefore(cap)) {
                    cap = grant.getBrokerExpiresAt();
                }
                Instant boundedIdle = nextIdle.isAfter(cap) ? cap : nextIdle;
                if (grant.getId() != null) {
                    int updated = browserGrantDao.advanceIdleExpiryIfActive(grant.getId(), boundedIdle, now);
                    if (updated > 0 && (grant.getIdleExpiresAt() == null || boundedIdle.isAfter(grant.getIdleExpiresAt()))) {
                        grant.setIdleExpiresAt(boundedIdle);
                        grant.setUpdatedAt(now);
                    }
                }
            }

            return EnforcementAction.ALLOW;
        } catch (RuntimeException ex) {
            logger.warn("Fail-closed Direct ONE ID grant enforcement error: {}", ex.getClass().getSimpleName());
            return invalidateAndDecide(request, response, session, isHeartbeat, "STORE_ERROR");
        }
    }

    /**
     * Verifies the current browser's ONE ID grant (Direct ONE ID OR dual-proof Step-Up) for a
     * ONE Access Provider Gateway call (§9.2).
     *
     * @param request HttpServletRequest current authenticated request
     * @return Optional&lt;VerifiedGatewayGrant&gt; live verified grant ready for outbound gateway execution
     */
    @Transactional(readOnly = true)
    public Optional<VerifiedGatewayGrant> verifyActiveGrantForGateway(HttpServletRequest request) {
        if (request == null) {
            return Optional.empty();
        }
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("user") == null) {
            return Optional.empty();
        }
        if (cdsMaintenanceService != null && cdsMaintenanceService.isClinicalAccessBlocked()) {
            return Optional.empty();
        }
        Optional<OneIdProfileRuntimeLoader.LoadedProfile> loadedOpt = profileLoader.loadActiveProfile();
        if (loadedOpt.isEmpty() || !loadedOpt.get().config().isGatewayEnabled()) {
            return Optional.empty();
        }
        OneIdProfileConfig config = loadedOpt.get().config();
        OneIdRegistrationProfile profile = loadedOpt.get().profile();
        String deploymentId = config.getDeploymentIdAsString();

        // Check Direct ONE ID primary grant first, then dual-proof Step-Up grant.
        Object directObj = session.getAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE);
        boolean isDirect = directObj instanceof String s && !s.isBlank();
        String rawHandle;
        if (isDirect) {
            rawHandle = (String) directObj;
        } else {
            Object stepUpObj = session.getAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE);
            if (!(stepUpObj instanceof String s) || s.isBlank()) {
                return Optional.empty();
            }
            rawHandle = s;
        }

        String handleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(rawHandle));
        if (denyLatch.isGrantHandleDenied(handleSha)) {
            return Optional.empty();
        }
        Optional<OneIdBrowserGrant> grantOpt = browserGrantDao.findByGrantHandleSha256(handleSha);
        if (grantOpt.isEmpty()) {
            return Optional.empty();
        }
        OneIdBrowserGrant grant = grantOpt.get();
        if (denyLatch.isSecurityNoDeniedForGeneration(grant.getSecurityNo(), grant.getAccountGeneration())) {
            return Optional.empty();
        }

        Instant now = clock.instant();
        if (!PrimarySessionCompletionService.GRANT_STATUS_ACTIVE.equals(grant.getStatus())) {
            return Optional.empty();
        }
        if (grant.getEncryptedAccessToken() == null || grant.getEncryptedAccessToken().isBlank()) {
            return Optional.empty();
        }
        if (grant.getGatewayGeneration() == null || grant.getGatewayGeneration() != config.getGatewayModeGeneration()) {
            return Optional.empty();
        }
        if (grant.getAccessTokenExpiresAt() == null || !now.isBefore(grant.getAccessTokenExpiresAt())) {
            return Optional.empty();
        }
        if (grant.getIdleExpiresAt() == null || !now.isBefore(grant.getIdleExpiresAt())) {
            return Optional.empty();
        }
        if (grant.getAbsoluteExpiresAt() == null || !now.isBefore(grant.getAbsoluteExpiresAt())) {
            return Optional.empty();
        }
        if (grant.getBrokerExpiresAt() != null && !now.isBefore(grant.getBrokerExpiresAt())) {
            return Optional.empty();
        }
        if (grant.getProfileGeneration() != config.getProfileGeneration()) {
            return Optional.empty();
        }

        if (isDirect) {
            if (!config.isDirectLoginEnabled()
                    || !OneIdDirectLoginService.FLOW_MODE_DIRECT.equals(grant.getFlowMode())
                    || grant.getModeGeneration() != config.getDirectModeGeneration()) {
                return Optional.empty();
            }
        } else {
            if (!config.isStepUpEnabled()
                    || !OneIdStepUpService.FLOW_MODE_STEP_UP.equals(grant.getFlowMode())
                    || grant.getModeGeneration() != config.getStepUpModeGeneration()) {
                return Optional.empty();
            }
            // Step-up sessions MUST present the matching ^CARLOS_ONEID_ASSURANCE_[0-9a-f]{16}$ cookie.
            if (OneIdCorrelationCookie.hasDuplicateSecurityCookies(request)) {
                return Optional.empty();
            }
            Optional<String> cookieVal = OneIdAssuranceCookie.extractSingleValidValue(request, deploymentId);
            if (cookieVal.isEmpty() || grant.getAssuranceCookieSha256() == null) {
                return Optional.empty();
            }
            String presentedSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(cookieVal.get()));
            if (!java.security.MessageDigest.isEqual(
                    OneIdExactBytes.toUtf8Bytes(presentedSha),
                    OneIdExactBytes.toUtf8Bytes(grant.getAssuranceCookieSha256()))) {
                return Optional.empty();
            }
        }

        // Verify live account link, epoch, Security, Provider, _oneid.use r, and live active UAO.
        if (validateAccountAndPrivileges(config, grant, now) != null) {
            return Optional.empty();
        }
        if (grant.getSelectedUaoUpi() == null || grant.getSelectedUaoUpi().isBlank()) {
            return Optional.empty();
        }
        if (profile.getAuthorityMode() == OneIdAuthorityMode.LOCAL_AUTHORIZATION && uaoAuthorityDao != null) {
            boolean uaoStillActive = uaoAuthorityDao
                    .findByProviderNoAndUaoUpi(
                            grant.getExpectedProviderNo(),
                            OneIdExactBytes.toUtf8Bytes(grant.getSelectedUaoUpi()))
                    .filter(OneIdUaoAuthority::isActive)
                    .isPresent();
            if (!uaoStillActive) {
                return Optional.empty();
            }
        }

        return Optional.of(new VerifiedGatewayGrant(config, profile, grant));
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

    private static boolean isGenuineUserActivity(HttpServletRequest request) {
        if ("true".equalsIgnoreCase(request.getParameter("autoRefresh"))) {
            return false;
        }
        return !LoginFilter.isExemptFromInactivityTimer(request.getRequestURI(), request.getContextPath());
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

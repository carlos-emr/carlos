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
package io.github.carlos_emr.carlos.integration.oneid.session;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.FacilityDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityEpochDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityEpoch;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.managers.UserSessionManager;
import io.github.carlos_emr.carlos.util.AlertTimer;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LoggedInUserFilter;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.webserv.oauth.OAuthAuthorizationSessionState;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.logging.log4j.Logger;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.function.BooleanSupplier;

/**
 * Guarded shared primary-session completion service invoked by both native password/MFA login
 * ({@code Login2Action}) and Direct ONE ID Login ({@code OneIdDirectLoginService}).
 *
 * <p>Eliminates pre-activation partial-session leaks through a strict three-stage contract:</p>
 * <ol>
 *   <li><strong>Pre-Load &amp; Facility Resolution Before Session Publication</strong>: loads
 *       {@link ProviderPreference}, CAISI properties, active {@link Provider}, landing target, and
 *       3-way facility assignment ({@code >1} pending, {@code 1} direct, {@code 0} first-active or
 *       explicit null guard) and commits the durable Direct ONE ID grant <em>before</em>
 *       rotating {@code HttpSession}, publishing {@code "user"}, or registering in
 *       {@link UserSessionManager}. The sign-in audits, native and ONE ID, are written only after
 *       registration and the revocation check.</li>
 *   <li><strong>Atomic Session Activation</strong>: rotates {@code HttpSession} while preserving
 *       only server-side OAuth 1 request-token authorization nonces, holds
 *       {@link SessionConstants#PENDING_PRIMARY_COMPLETION} across attribute population so any
 *       concurrent request check observes an incomplete session, publishes canonical attributes and
 *       {@link LoggedInInfo}, registers in {@link UserSessionManager}, and clears
 *       {@link SessionConstants#PENDING_PRIMARY_COMPLETION}.</li>
 *   <li><strong>Compensating Failure Cleanup vs. Post-Commit Delivery Reconciliation</strong>:
 *       pre-activation failures invalidate and unregister only the failed new session and trigger
 *       Direct ONE ID grant revocation / cleanup-queue transition; post-commit {@code sendRedirect}
 *       I/O failures preserve committed session and grant state for idempotent next-request
 *       reconciliation.</li>
 * </ol>
 *
 * @since 2026-12-05
 */
public class PrimarySessionCompletionService {

    /** Default authenticated session inactivity ceiling in seconds (matching Login2Action). */
    public static final int DEFAULT_MAX_INACTIVE_INTERVAL_SECONDS = 7200;

    /** Browser grant status while a Direct ONE ID user must pick a working facility. */
    public static final String GRANT_STATUS_PENDING_FACILITY = "PENDING_FACILITY";

    /** Browser grant status once primary session activation and facility binding are complete. */
    public static final String GRANT_STATUS_ACTIVE = "ACTIVE";

    /** Browser grant status when revoked on compensating failure cleanup or unauthorized facility selection. */
    public static final String GRANT_STATUS_REVOKED = "REVOKED";

    private static final Logger DEFAULT_LOGGER = MiscUtils.getLogger();

    private final ProviderManager providerManager;
    private final FacilityDao facilityDao;
    private final ProviderPreferenceDao providerPreferenceDao;
    private final ProviderDao providerDao;
    private final UserPropertyDAO userPropertyDao;
    private final UserSessionManager userSessionManager;
    private final OneIdBrowserGrantDao browserGrantDao;
    private final OneIdTokenCleanupQueueDao cleanupQueueDao;
    private final OneIdSecurityAuditService auditService;
    private final OneIdAccountLinkDao accountLinkDao;
    private final OneIdSecurityEpochDao securityEpochDao;
    private final Clock clock;

    /**
     * Constructs the service for native login paths without requiring ONE ID DAOs to be loaded.
     */
    public PrimarySessionCompletionService(
            ProviderManager providerManager,
            FacilityDao facilityDao,
            ProviderPreferenceDao providerPreferenceDao,
            ProviderDao providerDao,
            UserPropertyDAO userPropertyDao,
            UserSessionManager userSessionManager) {
        this(providerManager, facilityDao, providerPreferenceDao, providerDao, userPropertyDao,
                userSessionManager, null, null, null, null, null, Clock.systemUTC());
    }

    /**
     * Constructs the service with grant/cleanup/audit DAOs (legacy 10-arg constructor).
     */
    public PrimarySessionCompletionService(
            ProviderManager providerManager,
            FacilityDao facilityDao,
            ProviderPreferenceDao providerPreferenceDao,
            ProviderDao providerDao,
            UserPropertyDAO userPropertyDao,
            UserSessionManager userSessionManager,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao,
            OneIdSecurityAuditService auditService,
            Clock clock) {
        this(providerManager, facilityDao, providerPreferenceDao, providerDao, userPropertyDao,
                userSessionManager, browserGrantDao, cleanupQueueDao, auditService, null, null, clock);
    }

    /**
     * Constructs the full service wired with both native DAOs and ONE ID grant/link/epoch/audit DAOs
     * for Direct ONE ID primary sessions and {@code SelectFacility2Action} grant promotion.
     *
     * @param providerManager       ProviderManager active provider service
     * @param facilityDao           FacilityDao facility DAO
     * @param providerPreferenceDao ProviderPreferenceDao provider preference DAO
     * @param providerDao           ProviderDao provider/facility assignment DAO
     * @param userPropertyDao       UserPropertyDAO user property DAO
     * @param userSessionManager    UserSessionManager active session registry
     * @param browserGrantDao       OneIdBrowserGrantDao optional ONE ID browser grant DAO
     * @param cleanupQueueDao       OneIdTokenCleanupQueueDao optional ONE ID cleanup queue DAO
     * @param auditService          OneIdSecurityAuditService optional ONE ID audit service
     * @param accountLinkDao        OneIdAccountLinkDao optional ONE ID account link DAO for promotion revalidation
     * @param securityEpochDao      OneIdSecurityEpochDao optional ONE ID security epoch DAO for promotion revalidation
     * @param clock                 Clock injectable UTC clock
     */
    public PrimarySessionCompletionService(
            ProviderManager providerManager,
            FacilityDao facilityDao,
            ProviderPreferenceDao providerPreferenceDao,
            ProviderDao providerDao,
            UserPropertyDAO userPropertyDao,
            UserSessionManager userSessionManager,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao,
            OneIdSecurityAuditService auditService,
            OneIdAccountLinkDao accountLinkDao,
            OneIdSecurityEpochDao securityEpochDao,
            Clock clock) {
        this.providerManager = Objects.requireNonNull(providerManager, "providerManager");
        this.facilityDao = Objects.requireNonNull(facilityDao, "facilityDao");
        this.providerPreferenceDao = Objects.requireNonNull(providerPreferenceDao, "providerPreferenceDao");
        this.providerDao = Objects.requireNonNull(providerDao, "providerDao");
        this.userPropertyDao = Objects.requireNonNull(userPropertyDao, "userPropertyDao");
        this.userSessionManager = Objects.requireNonNull(userSessionManager, "userSessionManager");
        this.browserGrantDao = browserGrantDao;
        this.cleanupQueueDao = cleanupQueueDao;
        this.auditService = auditService;
        this.accountLinkDao = accountLinkDao;
        this.securityEpochDao = securityEpochDao;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /**
     * Executes guarded three-stage primary session completion.
     *
     * @param completionRequest PrimarySessionCompletionRequest validated completion inputs
     * @return PrimarySessionCompletionOutcome activated session, pending-facility state, or missing provider
     */
    public PrimarySessionCompletionOutcome completePrimarySession(PrimarySessionCompletionRequest completionRequest) {
        Objects.requireNonNull(completionRequest, "completionRequest");
        HttpServletRequest request = completionRequest.getRequest();
        Security security = completionRequest.getSecurity();
        String[] strAuth = completionRequest.getStrAuth();
        String remoteIp = completionRequest.getRemoteIp() != null ? completionRequest.getRemoteIp() : "";
        Logger log = completionRequest.getDiagnosticLogger() != null
                ? completionRequest.getDiagnosticLogger() : DEFAULT_LOGGER;

        String providerNo = trimOrEmpty(strAuth[0]);
        HttpSession preExistingSession = request.getSession(false);

        CommittedOneIdPrimaryGrant committedGrant = null;
        HttpSession newSession = null;
        boolean registeredInManager = false;
        boolean activationCommitted = false;

        try {
            // === Stage 1: Pre-Load & 3-Way Facility Resolution BEFORE touching HttpSession ===
            ProviderPreference providerPreference = providerPreferenceDao.find(providerNo);
            if (providerPreference == null) {
                providerPreference = new ProviderPreference();
            }

            boolean caisiEnabled = IsPropertiesOn.isCaisiEnable();
            String tklerProviderNo = null;
            String defaultPmm = null;
            if (caisiEnabled) {
                UserProperty prop = userPropertyDao.getProp(providerNo, UserProperty.PROVIDER_FOR_TICKLER_WARNING);
                tklerProviderNo = (prop == null) ? providerNo : prop.getValue();
                defaultPmm = providerPreference.getDefaultCaisiPmm();
            }

            String landingTarget = resolveLandingTarget(defaultPmm);

            Provider provider = providerManager.getProvider(providerNo);
            if (provider == null) {
                log.error("Authenticated login could not load provider record: providerNo={}, remote={}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                        LogSafe.sanitize(providerNo), LogSafe.sanitize(remoteIp));
                if (completionRequest.getNativeAuditRecorder() != null) {
                    completionRequest.getNativeAuditRecorder().accept("");
                }
                invalidateQuietly(preExistingSession);
                invokePreActivationFailureCallback(completionRequest, null, null);
                return PrimarySessionCompletionOutcome.missingProvider();
            }

            List<Integer> rawFacilityIds = providerDao.getFacilityIds(provider.getProviderNo());
            List<Integer> facilityIds = rawFacilityIds != null ? rawFacilityIds : Collections.emptyList();

            boolean pendingFacilitySelection = false;
            Facility resolvedFacility = null;
            Integer resolvedFacilityId = null;
            Integer deferredFallbackFacilityId = null;
            String auditFacilityData = "";

            if (facilityIds.size() > 1) {
                pendingFacilitySelection = true;
            } else if (facilityIds.size() == 1) {
                Integer fid = facilityIds.get(0);
                resolvedFacility = fid != null ? facilityDao.find(fid.intValue()) : null;
                resolvedFacilityId = fid;
                auditFacilityData = "facilityId=" + fid;
            } else {
                List<Facility> activeFacilities = facilityDao.findAll(true);
                if (activeFacilities != null && !activeFacilities.isEmpty()) {
                    Facility first = activeFacilities.get(0);
                    int firstId = first.getId();
                    // Defer mutating addProviderToFacility until after grant commit and session activation succeed.
                    deferredFallbackFacilityId = firstId;
                    Facility loaded = facilityDao.find(firstId);
                    resolvedFacility = loaded != null ? loaded : first;
                    resolvedFacilityId = firstId;
                    auditFacilityData = "facilityId=" + firstId;
                }
            }

            // Commit the durable Direct ONE ID grant BEFORE publishing session access. Its sign-in
            // audit waits for the revocation check below.
            if (completionRequest.getOneIdGrantCommitCallback() != null) {
                committedGrant = completionRequest.getOneIdGrantCommitCallback()
                        .commitGrant(pendingFacilitySelection, resolvedFacilityId);
                Objects.requireNonNull(committedGrant, "committedGrant");
            }

            // === Stage 2: Atomic Session Activation (guarded by PENDING_PRIMARY_COMPLETION) ===
            Map<String, String> oauthAuthorizationNonces =
                    OAuthAuthorizationSessionState.snapshotNonces(preExistingSession);
            invalidateQuietly(preExistingSession);

            newSession = request.getSession();
            // Hold PENDING_PRIMARY_COMPLETION across all attribute writes so any concurrent
            // filter inspection sees an incomplete session until activation commits.
            newSession.setAttribute(SessionConstants.PENDING_PRIMARY_COMPLETION, Boolean.TRUE);
            OAuthAuthorizationSessionState.restoreNonces(newSession, oauthAuthorizationNonces);
            newSession.setMaxInactiveInterval(DEFAULT_MAX_INACTIVE_INTERVAL_SECONDS);

            log.debug("Assigned new session for: {} : {} : {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(strAuth[0]), LogSafe.sanitize(strAuth[3]), LogSafe.sanitize(strAuth[4]));

            // Populate canonical CARLOS session attributes (never setting legacy ONE ID keys).
            newSession.setAttribute("user", providerNo); // nosemgrep: tainted-session-from-http-request -- authenticated provider number
            newSession.setAttribute("userfirstname", trimOrEmpty(strAuth[1])); // nosemgrep: tainted-session-from-http-request -- authenticated display name
            newSession.setAttribute("userlastname", trimOrEmpty(strAuth[2])); // nosemgrep: tainted-session-from-http-request -- authenticated display name
            newSession.setAttribute("userrole", trimOrEmpty(strAuth[4])); // nosemgrep: tainted-session-from-http-request -- authenticated role list
            newSession.setAttribute("oscar_context_path", ContainerRequestPath.contextPath(request)); // nosemgrep: tainted-session-from-http-request -- canonical container context path
            newSession.setAttribute("expired_days", trimOrEmpty(strAuth[5])); // nosemgrep: tainted-session-from-http-request -- password-expiry metadata

            if (completionRequest.isMobileOptimized()) {
                String submitType = completionRequest.getSubmitType();
                if (equalsAsciiFull(submitType)) {
                    newSession.setAttribute("fullSite", "true"); // nosemgrep: tainted-session-from-http-request -- constant session mode marker
                } else {
                    newSession.setAttribute("mobileOptimized", "true"); // nosemgrep: tainted-session-from-http-request -- constant session mode marker
                }
            }

            newSession.setAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE, providerPreference); // nosemgrep: tainted-session-from-http-request -- DAO-loaded preferences

            if (caisiEnabled) {
                newSession.setAttribute("tklerProviderNo", tklerProviderNo); // nosemgrep: tainted-session-from-http-request -- DAO-loaded tickler provider
                newSession.setAttribute("newticklerwarningwindow", providerPreference.getNewTicklerWarningWindow()); // nosemgrep: tainted-session-from-http-request -- DAO-loaded preference
                newSession.setAttribute("default_pmm", providerPreference.getDefaultCaisiPmm()); // nosemgrep: tainted-session-from-http-request -- DAO-loaded preference
                newSession.setAttribute("caisiBillingPreferenceNotDelete", // nosemgrep: tainted-session-from-http-request -- DAO-loaded preference
                        String.valueOf(providerPreference.getDefaultDoNotDeleteBilling()));

                if ("enabled".equals(providerPreference.getDefaultNewOscarCme())) {
                    List<String> sessionCaseMgmtUsers = updateCaseManagementUsersSnapshot(
                            newSession.getServletContext(), providerNo, log);
                    newSession.setAttribute("CaseMgmtUsers", sessionCaseMgmtUsers); // nosemgrep: tainted-session-from-http-request -- defensive copy of servlet-context provider list
                }
            }

            newSession.setAttribute("starthour", providerPreference.getStartHour().toString()); // nosemgrep: tainted-session-from-http-request -- schedule preference
            newSession.setAttribute("endhour", providerPreference.getEndHour().toString()); // nosemgrep: tainted-session-from-http-request -- schedule preference
            newSession.setAttribute("everymin", providerPreference.getEveryMin().toString()); // nosemgrep: tainted-session-from-http-request -- schedule preference
            newSession.setAttribute("groupno", providerPreference.getMyGroupNo()); // nosemgrep: tainted-session-from-http-request -- group preference

            newSession.setAttribute("provider", provider); // nosemgrep: tainted-session-from-http-request -- DAO-loaded provider entity
            newSession.setAttribute(SessionConstants.LOGGED_IN_PROVIDER, provider); // nosemgrep: tainted-session-from-http-request -- DAO-loaded provider entity
            newSession.setAttribute(SessionConstants.LOGGED_IN_SECURITY, security); // nosemgrep: tainted-session-from-http-request -- authenticated security entity

            if (pendingFacilitySelection) {
                newSession.setAttribute(SessionConstants.PENDING_FACILITY_SELECTION, Boolean.TRUE);
            } else {
                newSession.removeAttribute(SessionConstants.PENDING_FACILITY_SELECTION);
                if (resolvedFacility != null) {
                    newSession.setAttribute(SessionConstants.CURRENT_FACILITY, resolvedFacility); // nosemgrep: tainted-session-from-http-request -- authorized facility entity
                }
            }

            if (committedGrant != null) {
                newSession.setAttribute(
                        SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, committedGrant.grantHandle()); // nosemgrep: tainted-session-from-http-request -- server-minted opaque grant handle
            }

            LoggedInInfo loggedInInfo = LoggedInUserFilter.generateLoggedInInfoFromSession(request);
            LoggedInInfo.setLoggedInInfoIntoSession(newSession, loggedInInfo);

            if (security != null) {
                userSessionManager.registerUserSession(security.getSecurityNo(), newSession);
                registeredInManager = true;
            }

            // A revocation after registration expires this session through the registry; one that
            // landed between the credential check and registration is caught here, before the
            // sign-in is audited or a facility assigned (#6861). The cleanup below unregisters and
            // invalidates the new session.
            BooleanSupplier revokedSinceAuthentication = completionRequest.getRevokedSinceAuthentication();
            if (revokedSinceAuthentication != null && revokedSinceAuthentication.getAsBoolean()) {
                throw new RevokedDuringCompletion();
            }

            if (completionRequest.getNativeAuditRecorder() != null) {
                completionRequest.getNativeAuditRecorder().accept(auditFacilityData);
            }
            // Direct ONE ID's strict sign-in audit, written only now so that a sign-in unwound by
            // the revocation check above leaves no sign-in row. Should it fail, the cleanup below
            // still unwinds the grant and the session.
            if (committedGrant != null && completionRequest.getOneIdActivationAuditRecorder() != null) {
                completionRequest.getOneIdActivationAuditRecorder().run();
            }

            // Persist deferred fallback facility assignment only after grant commit, session setup,
            // registration, and the sign-in audits all succeeded so a failed login never mutates provider_facility.
            if (deferredFallbackFacilityId != null) {
                providerDao.addProviderToFacility(providerNo, deferredFallbackFacilityId.intValue());
            }

            // Publish completed session by clearing the incomplete-activation guard.
            newSession.removeAttribute(SessionConstants.PENDING_PRIMARY_COMPLETION);
            activationCommitted = true;

            // Post-login convenience work: must never fail an already-activated login.
            startBcAlertTimerIfConfigured(CarlosProperties.getInstance(), log);

            if (pendingFacilitySelection) {
                return PrimarySessionCompletionOutcome.pendingFacility(
                        newSession, provider, landingTarget, committedGrant);
            }
            return PrimarySessionCompletionOutcome.completed(
                    newSession, provider, resolvedFacility, resolvedFacilityId,
                    landingTarget, auditFacilityData, committedGrant);
        } catch (RuntimeException failure) {
            // === Stage 3: Compensating Failure Cleanup on Pre-Activation Errors ===
            if (!activationCommitted) {
                if (registeredInManager && security != null && newSession != null) {
                    try {
                        userSessionManager.unregisterUserSession(security.getSecurityNo(), newSession);
                    } catch (RuntimeException unregisterFailure) {
                        failure.addSuppressed(unregisterFailure);
                    }
                }
                if (newSession != null) {
                    invalidateQuietly(newSession);
                } else {
                    invalidateQuietly(preExistingSession);
                }
                invokePreActivationFailureCallback(completionRequest, committedGrant, failure);
            }
            if (failure instanceof RevokedDuringCompletion) {
                return PrimarySessionCompletionOutcome.revoked();
            }
            throw failure;
        }
    }

    /** Unwinds activation through the pre-activation cleanup when the sign-in was revoked. */
    private static final class RevokedDuringCompletion extends RuntimeException {
        private static final long serialVersionUID = 1L;

        RevokedDuringCompletion() {
            super("sign-in revoked during completion", null, false, false);
        }
    }

    /**
     * Delivers a post-commit redirect after durable grant and session activation have committed.
     *
     * <p>If {@link HttpServletResponse#sendRedirect(String)} throws {@link IOException} after
     * commit, the committed session and durable ONE ID grant remain intact so the browser's next
     * request reconciles idempotently without losing state.</p>
     *
     * @param response    HttpServletResponse servlet response
     * @param redirectUrl String validated same-origin application path
     * @param log         Logger diagnostic logger (nullable)
     * @throws IOException rethrown after logging when response delivery fails
     */
    // FindSecBugs UNVALIDATED_REDIRECT: caller supplies a same-origin internal application path.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a validated same-origin application path")
    public void deliverPostCommitRedirect(HttpServletResponse response, String redirectUrl, Logger log)
            throws IOException {
        if (redirectUrl == null
                || !redirectUrl.startsWith("/")
                || redirectUrl.startsWith("//")
                || redirectUrl.contains("://")
                || redirectUrl.indexOf('\r') >= 0
                || redirectUrl.indexOf('\n') >= 0) {
            throw new IllegalArgumentException("Post-commit redirect target must be a same-origin application path");
        }
        Logger effectiveLog = log != null ? log : DEFAULT_LOGGER;
        try {
            response.sendRedirect(redirectUrl); // nosemgrep: java.lang.security.audit.unvalidated-redirect.unvalidated-redirect -- validated same-origin application-relative path
        } catch (IOException ioFailure) {
            effectiveLog.warn("Post-commit redirect delivery failed; preserving committed session state for idempotent reconciliation");
            throw ioFailure;
        }
    }

    private static boolean equalsAsciiFull(String value) {
        if (value == null || value.length() != 4) {
            return false;
        }
        return (value.charAt(0) == 'f' || value.charAt(0) == 'F')
                && (value.charAt(1) == 'u' || value.charAt(1) == 'U')
                && (value.charAt(2) == 'l' || value.charAt(2) == 'L')
                && (value.charAt(3) == 'l' || value.charAt(3) == 'L');
    }

    /**
     * Promotes a Direct ONE ID primary browser grant from {@code PENDING_FACILITY} to
     * {@code ACTIVE} when the clinician submits a valid facility selection on
     * {@code POST /select_facility}, revalidating all expiry deadlines, active account link, and
     * account generation and executing an atomic conditional status transition.
     *
     * @param grantHandle String opaque handle from {@link SessionConstants#ONEID_PRIMARY_GRANT_HANDLE}
     * @param providerNo  String authenticated provider number
     * @param facilityId  int authorized selected facility id
     * @param remoteAddr  String remote IP address for audit hashing
     * @return boolean {@code true} when grant is valid and active (or idempotently already active);
     *         {@code false} when grant is missing, expired, unlinked, revoked, or mismatched
     */
    @Transactional
    public boolean promotePendingFacilityGrant(
            String grantHandle, String providerNo, int facilityId, String remoteAddr) {
        if (grantHandle == null || grantHandle.isBlank() || browserGrantDao == null) {
            return false;
        }
        String handleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(grantHandle));
        Optional<OneIdBrowserGrant> found = browserGrantDao.findByGrantHandleSha256(handleSha);
        if (found.isEmpty()) {
            return false;
        }
        OneIdBrowserGrant grant = found.get();
        if (!Objects.equals(providerNo, grant.getExpectedProviderNo())) {
            return false;
        }

        Instant now = clock.instant();
        // Enforce ALL grant deadlines before either idempotent ACTIVE return or PENDING_FACILITY promotion.
        if (isGrantExpired(grant, now)) {
            return false;
        }

        // Revalidate live account link and account_generation so emergency unlink or reassignment
        // between login and facility selection cannot be bypassed.
        if (!isAccountLinkAndEpochStillValid(grant, providerNo)) {
            return false;
        }

        String status = grant.getStatus();
        if (GRANT_STATUS_ACTIVE.equals(status)) {
            return true;
        }
        if (!GRANT_STATUS_PENDING_FACILITY.equals(status)) {
            return false;
        }

        int updated = browserGrantDao.promotePendingFacilityIfValid(grant.getId(), facilityId, now);
        if (updated == 0) {
            return false;
        }
        grant.setStatus(GRANT_STATUS_ACTIVE);
        grant.setUpdatedAt(now);
        if (auditService != null) {
            auditService.record(
                    OneIdExactBytes.fromUtf8Bytes(grant.getDeploymentId()),
                    "ONEID_FACILITY_SELECTED",
                    "SUCCESS",
                    null,
                    grant.getSecurityNo(),
                    grant.getSecurityNo(),
                    grant.getId(),
                    remoteAddr,
                    null,
                    "facilityId=" + facilityId);
        }
        return true;
    }

    /**
     * Atomically revokes a staged {@code PENDING_FACILITY} Direct ONE ID browser grant and
     * transitions any held upstream access token to {@code PENDING_REVOKE} when facility selection
     * fails authorization or integrity checks (never revoking an already-{@code ACTIVE} grant).
     *
     * @param grantHandle String opaque grant handle from session
     * @param reasonCode  String audit reason code
     * @param remoteAddr  String client IP address
     */
    @Transactional
    public void revokePendingFacilityGrantOnFailure(
            String grantHandle, String reasonCode, String remoteAddr) {
        if (grantHandle == null || grantHandle.isBlank() || browserGrantDao == null) {
            return;
        }
        String handleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(grantHandle));
        Optional<OneIdBrowserGrant> found = browserGrantDao.findByGrantHandleSha256(handleSha);
        if (found.isEmpty()) {
            return;
        }
        OneIdBrowserGrant grant = found.get();
        if (!GRANT_STATUS_PENDING_FACILITY.equals(grant.getStatus())) {
            return;
        }
        Instant now = clock.instant();
        int revoked = browserGrantDao.revokePendingFacilityGrant(grant.getId(), now);
        if (revoked == 0) {
            return;
        }
        grant.setStatus(GRANT_STATUS_REVOKED);
        grant.setEncryptedAccessToken(null);
        grant.setAccessTokenExpiresAt(null);
        grant.setUpdatedAt(now);
        if (cleanupQueueDao != null && grant.getId() != null) {
            cleanupQueueDao.transitionHeldToPendingByGrantId(grant.getId(), now);
        }
        if (auditService != null) {
            auditService.record(
                    OneIdExactBytes.fromUtf8Bytes(grant.getDeploymentId()),
                    "ONEID_FACILITY_SELECTION_REVOKED",
                    "DENIED",
                    reasonCode,
                    grant.getSecurityNo(),
                    grant.getSecurityNo(),
                    grant.getId(),
                    remoteAddr,
                    null,
                    "staged grant revoked during facility selection failure");
        }
    }

    private static boolean isGrantExpired(OneIdBrowserGrant grant, Instant now) {
        if (grant.getIdleExpiresAt() != null && !now.isBefore(grant.getIdleExpiresAt())) {
            return true;
        }
        if (grant.getAbsoluteExpiresAt() != null && !now.isBefore(grant.getAbsoluteExpiresAt())) {
            return true;
        }
        return grant.getBrokerExpiresAt() != null && !now.isBefore(grant.getBrokerExpiresAt());
    }

    private boolean isAccountLinkAndEpochStillValid(OneIdBrowserGrant grant, String providerNo) {
        if (accountLinkDao != null) {
            Optional<OneIdAccountLink> maybeLink = accountLinkDao.findByDeploymentAndSecurityNo(
                    grant.getDeploymentId(), grant.getSecurityNo());
            if (maybeLink.isEmpty()) {
                return false;
            }
            OneIdAccountLink link = maybeLink.get();
            if (link.getLinkGeneration() != grant.getLinkGeneration()
                    || !Objects.equals(providerNo, link.getExpectedProviderNo())) {
                return false;
            }
        }
        if (securityEpochDao != null) {
            Optional<OneIdSecurityEpoch> maybeEpoch = securityEpochDao.findBySecurityNo(grant.getSecurityNo());
            if (maybeEpoch.isEmpty()) {
                return false;
            }
            if (maybeEpoch.get().getAccountGeneration() != grant.getAccountGeneration()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Builds the canonical post-login provider schedule path for today's day view.
     *
     * @param request HttpServletRequest current servlet request
     * @return String context-relative schedule URL
     */
    public static String buildDefaultProviderSchedulePath(HttpServletRequest request) {
        GregorianCalendar now = new GregorianCalendar();
        String viewAll = "1";
        if (CarlosProperties.getInstance().getProperty("default_schedule_viewall", "").startsWith("false")) {
            viewAll = "0";
        }
        return ContainerRequestPath.localPath(request,
                "/provider/providercontrol?year=" + now.get(Calendar.YEAR)
                        + "&month=" + (now.get(Calendar.MONTH) + 1)
                        + "&day=" + now.get(Calendar.DAY_OF_MONTH)
                        + "&view=0&displaymode=day&dboperation=searchappointmentday&viewall=" + viewAll);
    }

    private static String resolveLandingTarget(String defaultPmm) {
        String where = "provider";
        if ("provider".equals(where) && defaultPmm != null && "enabled".equals(defaultPmm)) {
            where = "caisiPMM";
        }
        if ("provider".equals(where)
                && "true".equals(CarlosProperties.getInstance().getProperty("useProgramLocation", "false"))) {
            where = "programLocation";
        }
        return where;
    }

    private static List<String> updateCaseManagementUsersSnapshot(
            ServletContext servletContext, String providerNo, Logger log) {
        if (servletContext == null) {
            List<String> fallback = new ArrayList<>();
            fallback.add(providerNo);
            return fallback;
        }
        synchronized (servletContext) {
            List<String> contextCaseMgmtUsers = readCaseManagementUsers(servletContext, log);
            if (!contextCaseMgmtUsers.contains(providerNo)) {
                contextCaseMgmtUsers.add(providerNo);
            }
            List<String> contextSnapshot = new ArrayList<>(contextCaseMgmtUsers);
            servletContext.setAttribute("CaseMgmtUsers", contextSnapshot);
            return new ArrayList<>(contextSnapshot);
        }
    }

    private static List<String> readCaseManagementUsers(ServletContext servletContext, Logger log) {
        Object caseMgmtUsersAttr = servletContext.getAttribute("CaseMgmtUsers");
        List<String> caseMgmtUsers = new ArrayList<>();
        if (caseMgmtUsersAttr instanceof List<?>) {
            for (Object entry : (List<?>) caseMgmtUsersAttr) {
                if (entry instanceof String str) {
                    caseMgmtUsers.add(str);
                } else {
                    log.warn("Ignoring non-String CaseMgmtUsers entry during login session setup: type={}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                            entry == null ? "null" : LogSafe.sanitize(entry.getClass().getName()));
                }
            }
        } else if (caseMgmtUsersAttr != null) {
            log.warn("CaseMgmtUsers context attribute is not a List: type={}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(caseMgmtUsersAttr.getClass().getName()));
        }
        return caseMgmtUsers;
    }

    private static void startBcAlertTimerIfConfigured(Properties properties, Logger log) {
        if (!"BC".equals(properties.getProperty("billregion"))) {
            return;
        }
        String alertFreq = properties.getProperty("ALERT_POLL_FREQUENCY");
        if (alertFreq == null || alertFreq.trim().isEmpty()) {
            log.info("Skipping BC alert timer setup because ALERT_POLL_FREQUENCY is not configured");
            return;
        }
        String configuredAlerts = CarlosProperties.getInstance().getProperty("CDM_ALERTS");
        if (configuredAlerts == null || configuredAlerts.trim().isEmpty()) {
            log.warn("Skipping BC alert timer setup because CDM_ALERTS is not configured");
            return;
        }
        try {
            Long longFreq = Long.valueOf(alertFreq);
            AlertTimer.getInstance(configuredAlerts.split(","), longFreq.longValue());
        } catch (NumberFormatException e) {
            log.warn("Skipping BC alert timer setup because ALERT_POLL_FREQUENCY is invalid: value={}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(alertFreq), e);
        } catch (RuntimeException e) {
            log.warn("Skipping BC alert timer setup because AlertTimer startup failed", e);
        }
    }

    private static void invokePreActivationFailureCallback(
            PrimarySessionCompletionRequest request,
            CommittedOneIdPrimaryGrant committedGrant,
            RuntimeException originalFailure) {
        if (request.getOneIdPreActivationFailureCallback() == null) {
            return;
        }
        try {
            request.getOneIdPreActivationFailureCallback().accept(committedGrant);
        } catch (RuntimeException cleanupFailure) {
            if (originalFailure != null) {
                originalFailure.addSuppressed(cleanupFailure);
            } else {
                DEFAULT_LOGGER.warn("Pre-activation ONE ID failure cleanup encountered an error", cleanupFailure);
            }
        }
    }

    private static void invalidateQuietly(HttpSession session) {
        if (session == null) {
            return;
        }
        try {
            session.invalidate();
        } catch (IllegalStateException ignored) {
            // Session already invalidated.
        }
    }

    private static String trimOrEmpty(String value) {
        return value != null ? value.trim() : "";
    }
}

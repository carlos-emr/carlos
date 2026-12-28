/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.security;

import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceAccessTokenDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceRequestTokenDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.model.SecurityArchive;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.mobile.MobileAdministrationService;
import org.springframework.beans.factory.annotation.Autowired;
import io.github.carlos_emr.carlos.login.PendingMfaChallengeCache;
import io.github.carlos_emr.carlos.managers.UserSessionManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.webserv.SoapTokenService;
import io.github.carlos_emr.carlos.www.admin.SecurityEditVersion;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Coordinates immediate revocation of browser sessions, SOAP bearer tokens, OAuth 1.0a grants,
 * pending MFA challenges, and cached liveness entries whenever a login or provider undergoes a
 * security-relevant change.
 *
 * <p>Every credential or account lifecycle transition (password change, administrative login edit,
 * MFA reset, provider deactivation/reactivation, or login deletion) must invoke this service so
 * stale sessions and integration tokens cannot outlive the change.</p>
 *
 * @since 2026-12-06
 */
@Service
public class AccountAccessRevocationService {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String AUDIT_ACTION = "AccountAccess.revoke";
    private static final String INACTIVE_PROVIDER_STATUS = "0";

    /** Lifecycle reason recorded in the audit log for an access revocation event. */
    public enum Reason {
        PASSWORD_CHANGED,
        ADMIN_EDIT,
        MFA_RESET,
        PROVIDER_DEACTIVATED,
        PROVIDER_REACTIVATED,
        LOGIN_DELETED
    }

    /**
     * Counts of credentials and sessions terminated by a revocation call.
     *
     * @param sessions int number of HTTP sessions invalidated
     * @param soapTokens int number of SOAP bearer token records deleted
     * @param oauthTokens int number of OAuth access token records deleted
     */
    public record Revoked(int sessions, int soapTokens, int oauthTokens) {
    }

    private final UserSessionManager sessions;
    private final SoapTokenService soapTokens;
    private final ServiceAccessTokenDao accessTokens;
    private final ServiceRequestTokenDao requestTokens;
    private final SecurityDao securityDao;
    private final AccountLivenessResolver liveness;
    private final SecurityArchiveDao securityArchives;
    private final CasemgmtNoteLockDao noteLocks;

    private MobileAdministrationService mobile;
    private org.springframework.beans.factory.ObjectProvider<io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService> oneIdLifecycleProvider;

    // Preserve the published constructor for legacy callers. The Spring-managed
    // service always requires the mobile revocation participant, even when disabled.
    @Autowired
    void setMobileAdministration(MobileAdministrationService mobile) {
        this.mobile = Objects.requireNonNull(mobile);
    }

    @Autowired(required = false)
    void setOneIdLifecycle(
            org.springframework.beans.factory.ObjectProvider<io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService> provider) {
        this.oneIdLifecycleProvider = provider;
    }

    private io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService resolveOneIdLifecycleIfOntario() {
        if (oneIdLifecycleProvider == null
                || !new io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability().isOntarioBillingRegion()) {
            return null;
        }
        return oneIdLifecycleProvider.getIfAvailable();
    }

    private org.springframework.beans.factory.ObjectProvider<io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator> smartGrantRevocationProvider;

    @Autowired(required = false)
    void setSmartGrantRevocation(
            org.springframework.beans.factory.ObjectProvider<io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator> provider) {
        this.smartGrantRevocationProvider = provider;
    }

    private io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator resolveSmartRevocation() {
        if (smartGrantRevocationProvider == null) {
            return null;
        }
        return smartGrantRevocationProvider.getIfAvailable();
    }

    /** Monotonic revocation sequence counter used to fence in-flight logins against concurrent revocations. */
    private final AtomicLong revocationSequence = new AtomicLong(0L);
    private final ConcurrentHashMap<Integer, Long> loginRevocationEpoch = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> providerRevocationEpoch = new ConcurrentHashMap<>();

    /**
     * Constructs the revocation service with all required revocation collaborators.
     *
     * @param sessions UserSessionManager in-process browser session registry
     * @param soapTokens SoapTokenService SOAP token revocation service
     * @param accessTokens ServiceAccessTokenDao OAuth access token DAO
     * @param requestTokens ServiceRequestTokenDao OAuth request token DAO
     * @param securityDao SecurityDao login record DAO
     * @param liveness AccountLivenessResolver cached liveness resolver to evict
     * @param securityArchives SecurityArchiveDao credential history storage
     * @param noteLocks CasemgmtNoteLockDao ownership of in-progress clinical notes
     */
    @Autowired
    public AccountAccessRevocationService(UserSessionManager sessions,
                                          SoapTokenService soapTokens,
                                          ServiceAccessTokenDao accessTokens,
                                          ServiceRequestTokenDao requestTokens,
                                          SecurityDao securityDao,
                                          AccountLivenessResolver liveness,
                                          SecurityArchiveDao securityArchives,
                                          CasemgmtNoteLockDao noteLocks) {
        this.sessions = Objects.requireNonNull(sessions, "sessions must not be null");
        this.soapTokens = Objects.requireNonNull(soapTokens, "soapTokens must not be null");
        this.accessTokens = Objects.requireNonNull(accessTokens, "accessTokens must not be null");
        this.requestTokens = Objects.requireNonNull(requestTokens, "requestTokens must not be null");
        this.securityDao = Objects.requireNonNull(securityDao, "securityDao must not be null");
        this.liveness = Objects.requireNonNull(liveness, "liveness must not be null");
        this.securityArchives = Objects.requireNonNull(securityArchives, "securityArchives must not be null");
        this.noteLocks = Objects.requireNonNull(noteLocks, "noteLocks must not be null");
    }

    /**
     * Captures the current global revocation sequence before an authentication check begins so
     * {@link #wasRevokedSince(Integer, String, long)} can reject in-flight logins that raced with
     * a concurrent revocation.
     *
     * @return long monotonic sequence snapshot
     */
    public long currentRevocationEpoch() {
        return revocationSequence.get();
    }

    /**
     * Reports whether a revocation ran for {@code securityNo} or {@code providerNo} after
     * {@code authStartEpoch} was captured.
     *
     * @param securityNo Integer the login being authenticated
     * @param providerNo String the provider number being authenticated
     * @param authStartEpoch long snapshot captured via {@link #currentRevocationEpoch()}
     * @return boolean {@code true} if a concurrent revocation occurred after {@code authStartEpoch}
     */
    public boolean wasRevokedSince(Integer securityNo, String providerNo, long authStartEpoch) {
        if (securityNo != null) {
            Long loginEpoch = loginRevocationEpoch.get(securityNo);
            if (loginEpoch != null && loginEpoch > authStartEpoch) {
                return true;
            }
        }
        if (providerNo != null && !providerNo.isBlank()) {
            Long providerEpoch = providerRevocationEpoch.get(providerNo);
            if (providerEpoch != null && providerEpoch > authStartEpoch) {
                return true;
            }
        }
        return false;
    }

    /**
     * Evicts cached liveness answers directly (for example, when rebinding a login to a
     * destination provider that previously held a negative liveness entry).
     *
     * @param securityNo Integer optional login identifier to evict
     * @param providerNo String optional provider number to evict
     */
    public void evictLiveness(Integer securityNo, String providerNo) {
        liveness.evict(securityNo, providerNo);
    }

    /**
     * Revokes active sessions, pending MFA challenges, SOAP tokens, and OAuth grants for a single
     * login, evicts cached liveness entries in {@code finally}, and writes one synchronous audit row
     * (isolated from transaction rollback).
     *
     * @param actor LoggedInInfo the acting user, or {@code null} for unauthenticated forced reset
     * @param securityNo Integer the target {@code security_no}
     * @param providerNo String the target provider number (may be blank to skip OAuth revocation)
     * @param reason Reason lifecycle cause for revocation
     * @param keep HttpSession the caller's own current session to keep alive while the response
     *             renders, or {@code null} to invalidate every session
     * @return Revoked counts of invalidated sessions, deleted SOAP tokens, and deleted OAuth tokens
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Revoked revokeLogin(LoggedInInfo actor, Integer securityNo, String providerNo,
                               Reason reason, HttpSession keep) {
        return doRevokeLogin(actor, securityNo, providerNo, reason, keep);
    }

    private Revoked doRevokeLogin(LoggedInInfo actor, Integer securityNo, String providerNo,
                                  Reason reason, HttpSession keep) {
        Objects.requireNonNull(reason, "reason must not be null");
        markRevoked(securityNo, providerNo);
        if (securityNo != null) {
            PendingMfaChallengeCache.getInstance().evictBySecurityNo(securityNo);
            io.github.carlos_emr.carlos.login.LoginCredentialCache.getInstance().evictBySecurityNo(securityNo);
        }
        Revoked grants;
        int revokedSessions;
        try {
            // Delete persisted bearer/OAuth grants before irreversible HTTP session invalidation
            // so a DB failure cannot tear down sessions while leaving bearer tokens committed.
            grants = deleteLoginGrants(securityNo, providerNo);
            var oneId = resolveOneIdLifecycleIfOntario();
            if (oneId != null && securityNo != null
                    && (reason == Reason.PASSWORD_CHANGED || reason == Reason.MFA_RESET || reason == Reason.ADMIN_EDIT)) {
                oneId.onAccountGrantsRevoked(securityNo, reason.name(), actorSecurityNo(actor),
                        resolveAuditProviderNo(actor, providerNo), actorAddress(actor), keptOneIdGrant(reason, keep));
            }
            revokedSessions = securityNo != null ? sessions.invalidateUserSessions(securityNo, keep) : 0;
        } finally {
            liveness.evict(securityNo, providerNo);
        }

        auditLoginRevocation(actor, securityNo, providerNo, reason, revokedSessions, grants);
        return new Revoked(revokedSessions, grants.soapTokens(), grants.oauthTokens());
    }

    /** Saves a forced password reset, archives the replaced login row and removes its persisted grants atomically. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean resetPasswordAndRevoke(Integer securityNo, String version, String passwordHash) {
        if (securityNo == null || passwordHash == null) {
            return false;
        }
        Security stored = securityDao.findForUpdate(securityNo);
        if (stored == null) {
            return false;
        }
        // Copied before the reset changes the row, saved only once the reset is accepted: a stale
        // attempt replaces nothing and must not fill up the password history.
        SecurityArchive replaced = new SecurityArchive(stored);
        Security updated = securityDao.resetPasswordIfCurrent(securityNo, version, passwordHash);
        if (updated == null) {
            return false;
        }
        securityArchives.persist(replaced);
        revokeAfterCommit(null, updated.getId(), updated.getProviderNo(), updated.getProviderNo(),
                Reason.PASSWORD_CHANGED, null, null);
        return true;
    }

    /** Updates only the verified, signed-in login and removes its grants in the same transaction. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean updateOwnCredentials(LoggedInInfo actor, Security verified, String passwordHash,
                                        String pin, HttpServletRequest request) {
        Security signedIn = actor.getLoggedInSecurity();
        if ((pin != null && !PinCredentials.isHashed(pin)) || signedIn == null
                || !Objects.equals(signedIn.getId(), verified.getId())) {
            return false;
        }
        String expectedVersion = SecurityEditVersion.forPasswordReset(verified);
        String expectedPin = verified.getPin();
        Security current = securityDao.findForUpdate(verified.getId());
        if (current == null || !Objects.equals(actor.getLoggedInProviderNo(), current.getProviderNo())
                || !SecurityEditVersion.forPasswordReset(current).equals(expectedVersion)
                || !Objects.equals(current.getPin(), expectedPin)) {
            return false;
        }

        Date now = new Date();
        if (passwordHash != null) {
            securityArchives.archiveRecord(current);
            current.setPassword(passwordHash);
            current.setPasswordUpdateDate(now);
        }
        if (pin != null) {
            current.setPin(pin);
            current.setPinUpdateDate(now);
        }
        current.setLastUpdateDate(now);
        current.setLastUpdateUser(actor.getLoggedInProviderNo());
        revokeAfterCommit(actor, current.getId(), current.getProviderNo(), current.getProviderNo(),
                Reason.PASSWORD_CHANGED, request.getSession(false), request);
        return true;
    }

    /**
     * Clears a login's MFA secret and deletes its persisted grants in one transaction, then expires
     * its browser sessions and pending MFA challenges after that transaction commits.
     *
     * <p>Clearing the secret alone leaves the account live, so the reset is only safe when the
     * grants go with it: if a grant deletion fails, the whole transaction rolls back and the
     * previous MFA secret stays in place.</p>
     *
     * @param actor LoggedInInfo the administrator performing the reset
     * @param verified Security the login copy the administrator loaded
     * @param keep HttpSession the administrator's own session to keep, or {@code null} when the
     *             administrator reset their own MFA and every session must end
     * @return boolean {@code false} when the login disappeared or its credentials or MFA secret
     *         changed after {@code verified} was loaded; nothing is changed then
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean resetMfaAndRevoke(LoggedInInfo actor, Security verified, HttpSession keep) {
        Objects.requireNonNull(verified, "verified login must not be null");
        String expectedVersion = SecurityEditVersion.forPasswordReset(verified);
        String expectedSecret = verified.getMfaSecret();
        Security current = securityDao.findForUpdate(verified.getId());
        if (current == null || !SecurityEditVersion.forPasswordReset(current).equals(expectedVersion)
                || !Objects.equals(current.getMfaSecret(), expectedSecret)) {
            return false;
        }
        securityArchives.archiveRecord(current);
        securityDao.clearTotpStepForReset(current.getId());
        current.setMfaSecret(null);
        current.setLastUpdateUser(actor.getLoggedInProviderNo());
        current.setLastUpdateDate(new Date());
        LogAction.addLogSynchronous(actor, "SecurityManager.updateSecurityRecord", "id=" + current.getId());
        revokeAfterCommit(actor, current.getId(), current.getProviderNo(), current.getProviderNo(),
                Reason.MFA_RESET, keep, null);
        return true;
    }

    /**
     * Deletes a login row and its persisted grants in one transaction, then expires its browser
     * sessions and pending MFA challenges after that transaction commits.
     *
     * <p>OAuth access tokens belong to the provider number, and a provider with a second login
     * stays live through it. If the row were deleted first and grant cleanup then failed, a retry
     * would find no row and never reach the cleanup. Deleting both together keeps the row in place
     * for a retry when anything fails.</p>
     *
     * @param actor LoggedInInfo the administrator deleting the login
     * @param securityNo Integer the {@code security_no} to delete
     * @param keep HttpSession the administrator's own session to keep, or {@code null}
     * @return Security the deleted login (detached), or {@code null} when no such login exists
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Security deleteLoginAndRevoke(LoggedInInfo actor, Integer securityNo, HttpSession keep) {
        Security current = securityDao.findForUpdate(securityNo);
        if (current == null) {
            return null;
        }
        // Archive & sever ONE ID link BEFORE securityDao.remove so fk_oneid_account_link_security
        // ON DELETE CASCADE cannot erase oneid_account_link prior to history archival.
        var oneId = resolveOneIdLifecycleIfOntario();
        if (oneId != null) {
            oneId.onSecurityDeleted(current.getId(), actorSecurityNo(actor),
                    resolveAuditProviderNo(actor, current.getProviderNo()), actorAddress(actor));
        }
        securityDao.remove(current);
        revokeAfterCommit(actor, current.getId(), current.getProviderNo(), current.getProviderNo(),
                Reason.LOGIN_DELETED, keep, null);
        return current;
    }

    /** Deletes grants in the credential transaction and expires in-memory access after it commits. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void revokeAfterAdminEdit(LoggedInInfo actor, Integer securityNo, String oldProviderNo,
                                     String newProviderNo) {
        revokeAfterCommit(actor, securityNo, oldProviderNo, newProviderNo, Reason.ADMIN_EDIT, null, null);
    }

    private void revokeAfterCommit(LoggedInInfo actor, Integer securityNo, String oldProviderNo, String newProviderNo,
                                   Reason reason, HttpSession keep, HttpServletRequest request) {
        Revoked grants = deleteLoginGrants(securityNo, oldProviderNo);
        var oneId = resolveOneIdLifecycleIfOntario();
        if (oneId != null && securityNo != null && reason != Reason.LOGIN_DELETED) {
            String actorProviderNo = resolveAuditProviderNo(actor, oldProviderNo);
            if (reason == Reason.ADMIN_EDIT && !Objects.equals(oldProviderNo, newProviderNo)) {
                oneId.onSecurityUpdated(securityNo, oldProviderNo, newProviderNo, false,
                        actorSecurityNo(actor), actorProviderNo, actorAddress(actor));
            } else if (reason == Reason.MFA_RESET || reason == Reason.PASSWORD_CHANGED || reason == Reason.ADMIN_EDIT) {
                oneId.onAccountGrantsRevoked(securityNo, reason.name(), actorSecurityNo(actor),
                        actorProviderNo, actorAddress(actor), keptOneIdGrant(reason, keep));
            }
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    markRevoked(securityNo, oldProviderNo);
                    PendingMfaChallengeCache.getInstance().evictBySecurityNo(securityNo);
                    io.github.carlos_emr.carlos.login.LoginCredentialCache.getInstance().evictBySecurityNo(securityNo);
                    int revokedSessions = sessions.invalidateUserSessions(securityNo, keep);
                    // Only the signed-in user's own credential change rotates the kept session;
                    // an administrator's kept session belongs to another login and stays as it is.
                    if (keep != null && request != null) {
                        rotateSessionWithNoteLocks(request, keep);
                    }
                    var entry = new OscarLog();
                    entry.setProviderNo(resolveAuditProviderNo(actor, oldProviderNo));
                    entry.setAction(AUDIT_ACTION);
                    entry.setContent(reason.name());
                    entry.setContentId(loginRevocationDetail(securityNo, revokedSessions, grants));
                    LogAction.addLogSynchronousInNewTransaction(entry);
                } catch (RuntimeException failure) {
                    logger.error("Unable to expire in-memory access after a credential change", failure);
                } finally {
                    liveness.evict(securityNo, oldProviderNo);
                    if (!Objects.equals(oldProviderNo, newProviderNo)) {
                        liveness.evict(securityNo, newProviderNo);
                    }
                }
            }
        });
    }

    /**
     * The ONE ID grant that the session kept after the user's own change depends on, or {@code null}
     * when that session was opened with a password or the change was made by somebody else.
     */
    private static String keptOneIdGrant(Reason reason, HttpSession keep) {
        return reason == Reason.PASSWORD_CHANGED && keep != null
                && keep.getAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE) instanceof String handle
                && !handle.isBlank() ? handle : null;
    }

    private Revoked deleteLoginGrants(Integer securityNo, String providerNo) {
        if (mobile != null && securityNo != null) mobile.withdrawLogin(securityNo);
        var smart = resolveSmartRevocation();
        if (smart != null && securityNo != null) {
            smart.revokeBySecurityNo(securityNo, "ACCOUNT_LOGIN_REVOKED");
        }
        int revokedSoap = securityNo != null && securityNo > 0 ? soapTokens.revokeAllForAccountChange(securityNo) : 0;
        int revokedOAuth = 0;
        if (providerNo != null && !providerNo.isBlank()) {
            revokedOAuth = accessTokens.deleteByProviderNo(providerNo);
            requestTokens.deleteByProviderNo(providerNo);
        }
        return new Revoked(0, revokedSoap, revokedOAuth);
    }

    private static void auditLoginRevocation(LoggedInInfo actor, Integer securityNo, String providerNo,
                                             Reason reason, int revokedSessions, Revoked grants) {
        auditRevocationSafely(resolveAuditProviderNo(actor, providerNo), reason,
                loginRevocationDetail(securityNo, revokedSessions, grants));
    }

    private static String loginRevocationDetail(Integer securityNo, int revokedSessions, Revoked grants) {
        return "securityNo=" + securityNo
                + " sessions=" + revokedSessions
                + " soap=" + grants.soapTokens()
                + " oauth=" + grants.oauthTokens();
    }

    /**
     * Revokes every login row belonging to {@code providerNo}, deletes the provider's OAuth grants
     * once, evicts pending MFA challenges and liveness caches in {@code finally}, and writes one
     * synchronous audit row (isolated from transaction rollback).
     *
     * @param actor LoggedInInfo the acting administrator
     * @param providerNo String the target provider number
     * @param reason Reason lifecycle cause for revocation
     * @param keep HttpSession the caller's own current session to keep alive while rendering, or {@code null}
     * @return Revoked aggregate counts across all logins of the provider
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Revoked revokeProvider(LoggedInInfo actor, String providerNo, Reason reason, HttpSession keep) {
        return doRevokeProvider(actor, providerNo, reason, keep);
    }

    private Revoked doRevokeProvider(LoggedInInfo actor, String providerNo, Reason reason, HttpSession keep) {
        Objects.requireNonNull(reason, "reason must not be null");
        if (providerNo == null || providerNo.isBlank()) {
            return new Revoked(0, 0, 0);
        }
        markRevoked(null, providerNo);
        int totalSessions = 0;
        int totalSoap = 0;
        int revokedOAuth;
        List<Security> logins = null;
        try {
            if (mobile != null) mobile.withdrawProvider(providerNo);
            var smart = resolveSmartRevocation();
            if (smart != null) {
                smart.revokeByProviderNo(providerNo, reason.name());
            }
            var oneId = resolveOneIdLifecycleIfOntario();
            if (oneId != null && (reason == Reason.PROVIDER_DEACTIVATED || reason == Reason.PROVIDER_REACTIVATED)) {
                oneId.onProviderOrRoleChanged(
                        providerNo, resolveAuditProviderNo(actor, providerNo), actorAddress(actor));
            }
            logins = securityDao.findByProviderNo(providerNo);
            if (logins != null) {
                for (Security login : logins) {
                    if (login == null || login.getId() == null) {
                        continue;
                    }
                    Integer securityNo = login.getId();
                    markRevoked(securityNo, null);
                    PendingMfaChallengeCache.getInstance().evictBySecurityNo(securityNo);
                    if (securityNo > 0) {
                        totalSoap += soapTokens.revokeAllForAccountChange(securityNo);
                    }
                }
            }
            revokedOAuth = accessTokens.deleteByProviderNo(providerNo);
            requestTokens.deleteByProviderNo(providerNo);
            if (logins != null) {
                for (Security login : logins) {
                    if (login == null || login.getId() == null) {
                        continue;
                    }
                    totalSessions += sessions.invalidateUserSessions(login.getId(), keep);
                }
            }
        } finally {
            if (logins != null) {
                for (Security login : logins) {
                    if (login != null && login.getId() != null) {
                        liveness.evict(login.getId(), providerNo);
                    }
                }
            }
            liveness.evict(null, providerNo);
        }
        repeatInMemoryExpiryAfterCommit(providerNo, logins, reason, keep);

        String actorProviderNo = resolveAuditProviderNo(actor, providerNo);
        String detail = "providerNo=" + LogSafe.sanitize(providerNo)
                + " sessions=" + totalSessions
                + " soap=" + totalSoap
                + " oauth=" + revokedOAuth;
        auditRevocationSafely(actorProviderNo, reason, detail);
        return new Revoked(totalSessions, totalSoap, revokedOAuth);
    }

    /**
     * Repeats the in-memory part of a provider revocation once the status change has committed.
     *
     * <p>The grant and mobile withdrawals above stay in the caller's transaction so a failure
     * rolls the provider edit back with them. The in-memory steps cannot wait for that: they run
     * first, while other connections still read the provider as it was. Until the commit, another
     * request can cache that old answer for 30 seconds or finish a sign-in that began after the
     * epoch bump. Running the steps again after commit closes that window. A reactivation only
     * drops cached answers here: ending sessions again would sign out someone who has just signed
     * in.</p>
     */
    private void repeatInMemoryExpiryAfterCommit(String providerNo, List<Security> logins, Reason reason,
                                                 HttpSession keep) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        List<Integer> loginIds = logins == null ? List.of() : logins.stream()
                .filter(login -> login != null && login.getId() != null)
                .map(Security::getId)
                .toList();
        boolean expireAccess = reason != Reason.PROVIDER_REACTIVATED;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    if (expireAccess) {
                        markRevoked(null, providerNo);
                        for (Integer securityNo : loginIds) {
                            markRevoked(securityNo, null);
                            PendingMfaChallengeCache.getInstance().evictBySecurityNo(securityNo);
                            sessions.invalidateUserSessions(securityNo, keep);
                        }
                    }
                } catch (RuntimeException failure) {
                    logger.error("Unable to repeat in-memory access expiry after a provider status change", failure);
                } finally {
                    for (Integer securityNo : loginIds) {
                        liveness.evict(securityNo, providerNo);
                    }
                    liveness.evict(null, providerNo);
                }
            }
        });
    }

    /**
     * Handles provider status transitions: revokes all active access when transitioning to
     * inactive ({@code "0"}), and invalidates any stale sessions while evicting negative liveness
     * cache entries when transitioning back from inactive ({@code "0"}) to active.
     *
     * @param actor LoggedInInfo the acting administrator
     * @param providerNo String the provider number being edited
     * @param statusBefore String the status value before the edit
     * @param statusAfter String the status value after the edit
     * @param keep HttpSession the caller's own current session, or {@code null}
     * @return Revoked counts of terminated sessions and tokens, or zeros when status did not toggle
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Revoked revokeIfDeactivated(LoggedInInfo actor, String providerNo, String statusBefore,
                                       String statusAfter, HttpSession keep) {
        if (INACTIVE_PROVIDER_STATUS.equals(statusAfter) && !INACTIVE_PROVIDER_STATUS.equals(statusBefore)) {
            return doRevokeProvider(actor, providerNo, Reason.PROVIDER_DEACTIVATED, keep);
        }
        if (INACTIVE_PROVIDER_STATUS.equals(statusBefore) && !INACTIVE_PROVIDER_STATUS.equals(statusAfter)) {
            return doRevokeProvider(actor, providerNo, Reason.PROVIDER_REACTIVATED, keep);
        }
        return new Revoked(0, 0, 0);
    }

    /**
     * Ends every other session, SOAP token, and OAuth grant owned by the acting user after a
     * self-service password change, then rotates the current HTTP session identifier.
     *
     * @param actor LoggedInInfo the authenticated user whose password changed
     * @param request HttpServletRequest the current HTTP request carrying the session to keep and rotate
     * @return Revoked counts of terminated sibling sessions and tokens
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Revoked rotateAfterOwnPasswordChange(LoggedInInfo actor, HttpServletRequest request) {
        if (actor == null || actor.getLoggedInSecurity() == null) {
            return new Revoked(0, 0, 0);
        }
        Integer securityNo = actor.getLoggedInSecurity().getId();
        String providerNo = actor.getLoggedInProviderNo();
        if (providerNo == null || providerNo.isBlank()) {
            providerNo = actor.getLoggedInSecurity().getProviderNo();
        }
        return rotateAfterPasswordChange(actor, securityNo, providerNo, request);
    }

    /** Revokes the login that was written, which can differ from the actor's login. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Revoked rotateAfterOwnPasswordChange(LoggedInInfo actor, Security updated, HttpServletRequest request) {
        Objects.requireNonNull(updated, "updated login must not be null");
        return rotateAfterPasswordChange(actor, updated.getId(), updated.getProviderNo(), request);
    }

    private Revoked rotateAfterPasswordChange(LoggedInInfo actor, Integer securityNo, String providerNo,
                                              HttpServletRequest request) {
        boolean sameLogin = securityNo != null && actor != null && actor.getLoggedInSecurity() != null
                && securityNo.equals(actor.getLoggedInSecurity().getId());
        HttpSession keep = sameLogin && request != null ? request.getSession(false) : null;
        Revoked revoked = doRevokeLogin(actor, securityNo, providerNo, Reason.PASSWORD_CHANGED, keep);
        if (keep != null) {
            rotateSessionWithNoteLocks(request, keep);
        }
        return revoked;
    }

    /**
     * Rotates the kept session's identifier and hands its clinical note locks to the new one.
     *
     * <p>The rotation cannot be undone, so a failed lock transfer is remembered on the session and
     * retried by {@link NoteLockSessionHandoff#resumePending} before the chart declares a lock lost.</p>
     */
    private void rotateSessionWithNoteLocks(HttpServletRequest request, HttpSession session) {
        String oldSessionId = session.getId();
        request.changeSessionId();
        NoteLockSessionHandoff.transfer(noteLocks, session, oldSessionId);
    }

    private void markRevoked(Integer securityNo, String providerNo) {
        long epoch = revocationSequence.incrementAndGet();
        if (securityNo != null) {
            loginRevocationEpoch.put(securityNo, epoch);
        }
        if (providerNo != null && !providerNo.isBlank()) {
            providerRevocationEpoch.put(providerNo, epoch);
        }
    }

    private static void auditRevocationSafely(String actorProviderNo, Reason reason, String detail) {
        try {
            LogAction.addLogSynchronous(actorProviderNo, AUDIT_ACTION, reason.name(), detail, null);
        } catch (RuntimeException e) {
            // Never let an audit-table failure roll back committed SOAP/OAuth token deletions.
            logger.error("Audit log failed after account access revocation (reason={})", reason, e);
        }
    }

    private static Integer actorSecurityNo(LoggedInInfo actor) {
        return actor == null || actor.getLoggedInSecurity() == null ? null : actor.getLoggedInSecurity().getId();
    }

    private static String actorAddress(LoggedInInfo actor) {
        return actor == null ? null : actor.getIp();
    }

    private static String resolveAuditProviderNo(LoggedInInfo actor, String targetProviderNo) {
        if (actor != null && actor.getLoggedInProviderNo() != null && !actor.getLoggedInProviderNo().isBlank()) {
            return actor.getLoggedInProviderNo();
        }
        return targetProviderNo != null ? targetProviderNo : "";
    }
}

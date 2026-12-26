/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.service;

import java.util.Date;
import java.util.Objects;

import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.commn.dao.SecurityArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.www.admin.SecurityEditVersion;
import io.github.carlos_emr.carlos.www.admin.SecurityUpdatePasswordValidator;
import io.github.carlos_emr.carlos.www.admin.SecurityUpdatePinHandler;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saves the Security Records edit form (Administration, Search/Edit/Delete Security Records,
 * Update Record) onto one login, unless another save changed the login after the form was opened.
 *
 * <p>The form posts every control it shows, and the save used to live in a JSP scriptlet that
 * copied all of them onto the row. Administrator A, on a page opened before administrator B saved,
 * therefore put B's change back without a warning to either: a Force password reset, an expiry
 * flag or date, a lock flag or the MFA switch was silently undone (ledger finding 355). The form
 * now carries the version it was rendered from ({@link SecurityEditVersion}). This method locks
 * the row ({@link SecurityDao#findForUpdate}), compares, and writes in one transaction, so no other
 * save can land between the comparison and the write.</p>
 *
 * <p>Target scope and {@code Security.providerNo} immutability are enforced inside this service:
 * the acting administrator must be permitted to administer the stored login's owning provider,
 * and changing {@code Security.providerNo} is rejected unless the caller holds unrestricted full
 * {@code _admin w} (super-admin) authority.</p>
 *
 * @since 2026-11-13
 */
@Service
@Transactional
public class SecurityRecordUpdateService {

    /** What became of one submission. */
    public enum Outcome {
        /** The form was written to the login. */
        SAVED,
        /** No login has the posted {@code security_no}; nothing was written. */
        NOT_FOUND,
        /** The login already holds everything the stale form posts; nothing was written. */
        ALREADY_STORED,
        /** The form was rendered before another save changed the login; nothing was written. */
        STALE
    }

    /**
     * Result of one Security Records edit attempt.
     *
     * @param outcome Outcome whether the edit was saved, already stored, stale, or not found
     * @param revokesAccess boolean {@code true} only when {@code outcome == Outcome.SAVED} and the
     *                      edit changed credentials, identity binding, MFA, forced password reset,
     *                      or left the login expired
     * @param providerNoBefore String the login's {@code provider_no} prior to the edit (used to
     *                         revoke the previous provider's OAuth grants when re-pointed)
     */
    public record UpdateResult(Outcome outcome, boolean revokesAccess,
                               String providerNoBefore, String providerNoAfter) {
        public UpdateResult(Outcome outcome, boolean revokesAccess, String providerNoBefore) {
            this(outcome, revokesAccess, providerNoBefore, providerNoBefore);
        }
    }

    private final SecurityDao securityDao;
    private final SecurityArchiveDao securityArchiveDao;
    private final SecurityManager securityManager;
    private final UserAdminTargetValidator targetValidator;
    private final AccountAccessRevocationService revocations;

    /**
     * Creates the service without a revocation collaborator, for callers that only use
     * {@link #update}; {@link #updateAndRevoke} needs the five-argument constructor.
     *
     * @param securityDao     SecurityDao login record DAO
     * @param securityArchiveDao SecurityArchiveDao history of replaced login records
     * @param securityManager SecurityManager password encoding manager
     * @param targetValidator UserAdminTargetValidator target-scope and privilege-ceiling validator
     */
    public SecurityRecordUpdateService(SecurityDao securityDao,
                                       SecurityArchiveDao securityArchiveDao,
                                       SecurityManager securityManager,
                                       UserAdminTargetValidator targetValidator) {
        this(securityDao, securityArchiveDao, securityManager, targetValidator, null);
    }

    /**
     * Creates the service with Spring-injected collaborators.
     *
     * @param securityDao     SecurityDao login record DAO
     * @param securityArchiveDao SecurityArchiveDao history of replaced login records
     * @param securityManager SecurityManager password encoding manager
     * @param targetValidator UserAdminTargetValidator target-scope and privilege-ceiling validator
     * @param revocations     AccountAccessRevocationService revokes the login's access after a saved edit
     */
    @Autowired
    public SecurityRecordUpdateService(SecurityDao securityDao,
                                       SecurityArchiveDao securityArchiveDao,
                                       SecurityManager securityManager,
                                       UserAdminTargetValidator targetValidator,
                                       AccountAccessRevocationService revocations) {
        this.securityDao = securityDao;
        this.securityArchiveDao = securityArchiveDao;
        this.securityManager = securityManager;
        this.targetValidator = targetValidator;
        this.revocations = revocations;
    }

    /**
     * Writes the submitted form to the login under its row lock, enforcing target-provider scope
     * and {@code Security.providerNo} immutability for non-super-admins, or refuses a stale form.
     *
     * @param actor LoggedInInfo the authenticated acting administrator
     * @param edit  SecurityRecordUpdateCommand the validated submission
     * @return UpdateResult the outcome, whether active access must be revoked, and the provider
     *         numbers before and after the edit; only {@link Outcome#SAVED} wrote anything
     * @throws SecurityException     when the stored login or a requested {@code providerNo} change is outside scope
     * @throws NumberFormatException when a submitted lock flag is not a number (nothing is written)
     */
    public UpdateResult update(LoggedInInfo actor, SecurityRecordUpdateCommand edit) {
        return updateRecord(actor, edit);
    }

    /**
     * Saves the admin edit and, when it changed what the login may do, revokes the login's
     * persisted grants in the same transaction; its browser sessions end after commit.
     *
     * @param edit  SecurityRecordUpdateCommand the validated submission
     * @param actor LoggedInInfo the authenticated acting administrator
     * @return UpdateResult as for {@link #update}
     * @throws SecurityException when the stored login or a requested {@code providerNo} change is outside scope
     */
    public UpdateResult updateAndRevoke(SecurityRecordUpdateCommand edit, LoggedInInfo actor) {
        UpdateResult result = updateRecord(actor, edit);
        if (result.revokesAccess()) {
            revocations.revokeAfterAdminEdit(actor, edit.securityNo(), result.providerNoBefore(), result.providerNoAfter());
        }
        return result;
    }

    private UpdateResult updateRecord(LoggedInInfo actor, SecurityRecordUpdateCommand edit) {
        if (actor == null) throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        targetValidator.lockForStaffAdministration(actor);
        // Locked even without a version, so an unversioned save cannot land between another
        // request's comparison and its write.
        Security security = securityDao.findForUpdate(edit.securityNo());
        if (security == null) {
            return new UpdateResult(Outcome.NOT_FOUND, false, null);
        }
        String providerNoBefore = security.getProviderNo();
        if (!targetValidator.mayAdministerProvider(actor, providerNoBefore)) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
        boolean providerNoChanged = !Objects.equals(providerNoBefore, edit.providerNo());
        if (providerNoChanged && !targetValidator.isSuperAdmin(actor)) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
        if (SecurityEditVersion.isPresent(edit.renderedVersion())
                && !SecurityEditVersion.matches(edit.renderedVersion(), security)) {
            // Nothing has been changed on the managed row, so the transaction writes nothing.
            Outcome outcome = alreadyStored(security, edit) ? Outcome.ALREADY_STORED : Outcome.STALE;
            return new UpdateResult(outcome, false, providerNoBefore);
        }

        String loginNameBefore = security.getUserName();
        boolean usingMfaBefore = security.isUsingMfa();
        Boolean forceResetBefore = security.isForcePasswordReset();
        boolean expiredBefore = !io.github.carlos_emr.carlos.security.AccountLivenessResolver.isSecurityUnexpired(security);

        boolean secretRotated = !keepsStoredPassword(edit);
        if (secretRotated) {
            // Before anything is changed: the password-reuse rule reads replaced passwords from here,
            // under the provider they belonged to.
            securityArchiveDao.archiveRecord(security);
        }
        applyFormFields(security, edit, providerNoChanged);
        if (secretRotated) {
            security.setPassword(securityManager.encodePassword(edit.password()));
            security.setPasswordUpdateDate(new Date());
        }
        boolean pinRotated = !SecurityUpdatePinHandler.keepsStoredPin(edit.pin());
        SecurityUpdatePinHandler.apply(security, edit.pin(), securityManager);
        Date now = new Date();
        security.setLastUpdateDate(now);
        securityDao.saveEntity(security);

        boolean loginNameChanged = !Objects.equals(loginNameBefore, security.getUserName());
        boolean mfaChanged = usingMfaBefore != security.isUsingMfa();
        boolean forceResetChanged = Boolean.TRUE.equals(forceResetBefore)
                != Boolean.TRUE.equals(security.isForcePasswordReset());
        boolean expiredAfterSave = Integer.valueOf(1).equals(security.getBExpireset())
                && (security.getDateExpiredate() == null || security.getDateExpiredate().before(now));
        boolean expiryStateChanged = expiredAfterSave || expiredBefore;
        boolean revokesAccess = secretRotated || pinRotated || loginNameChanged || providerNoChanged
                || mfaChanged || forceResetChanged || expiryStateChanged;

        return new UpdateResult(Outcome.SAVED, revokesAccess, providerNoBefore, security.getProviderNo());
    }

    /** Copies the non-credential controls onto {@code security}; only updates {@code providerNo} when permitted. */
    private static void applyFormFields(Security security, SecurityRecordUpdateCommand edit, boolean updateProviderNo) {
        security.setUserName(edit.userName());
        if (updateProviderNo) {
            security.setProviderNo(edit.providerNo());
        }
        security.setBExpireset(edit.expireSet());
        security.setDateExpiredate(MyDateFormat.getSysDate(edit.expireDate()));
        SecurityUpdatePinHandler.applyLockFlags(security, edit.lockFlagsEditable(),
                edit.localLockSet(), edit.remoteLockSet());
        security.setForcePasswordReset(edit.forcePasswordReset());
        security.setUsingMfa(edit.usingMfa());
    }

    private static boolean keepsStoredPassword(SecurityRecordUpdateCommand edit) {
        return SecurityUpdatePasswordValidator.UNCHANGED_PASSWORD.equals(edit.password());
    }

    /**
     * Whether writing the form would change nothing on the stored login: it keeps both credentials
     * and every other control equals the stored value as {@link #applyFormFields} would write it.
     */
    private static boolean alreadyStored(Security stored, SecurityRecordUpdateCommand edit) {
        if (!keepsStoredPassword(edit) || !SecurityUpdatePinHandler.keepsStoredPin(edit.pin())) {
            return false;
        }
        Security probe = new Security();
        probe.setProviderNo(stored.getProviderNo());
        probe.setBLocallockset(stored.getBLocallockset());
        probe.setBRemotelockset(stored.getBRemotelockset());
        applyFormFields(probe, edit, true);
        return Objects.equals(probe.getUserName(), stored.getUserName())
                && Objects.equals(probe.getProviderNo(), stored.getProviderNo())
                && Objects.equals(probe.getBExpireset(), stored.getBExpireset())
                && Objects.equals(day(probe.getDateExpiredate()), day(stored.getDateExpiredate()))
                && Objects.equals(probe.getBLocallockset(), stored.getBLocallockset())
                && Objects.equals(probe.getBRemotelockset(), stored.getBRemotelockset())
                && Objects.equals(probe.isForcePasswordReset(), stored.isForcePasswordReset())
                && probe.isUsingMfa() == stored.isUsingMfa();
    }

    /** The calendar day of a {@code date_ExpireDate} value, which the column stores without a time. */
    private static String day(Date date) {
        return date == null ? null : new java.sql.Date(date.getTime()).toString();
    }
}

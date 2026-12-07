/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.service;

import java.util.Date;
import java.util.Objects;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.www.admin.SecurityEditVersion;
import io.github.carlos_emr.carlos.www.admin.SecurityUpdatePasswordValidator;
import io.github.carlos_emr.carlos.www.admin.SecurityUpdatePinHandler;

import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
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
 * <ul>
 *   <li>Current version: the form is written exactly as the scriptlet wrote it (the password is
 *       hashed only when it is not the unchanged marker, the PIN goes through
 *       {@link SecurityUpdatePinHandler}, {@code lastUpdateDate} is stamped). No archive row is
 *       written, as before.</li>
 *   <li>Stale version: nothing is written, the new password and PIN included. When the login
 *       already holds every value the form posts, and the form changes neither credential, there
 *       is nothing to undo or lose (most often the same administrator's second click after the
 *       first one saved), and the outcome is {@link Outcome#ALREADY_STORED}. Otherwise it is
 *       {@link Outcome#STALE}. A posted new password or PIN always makes a stale form
 *       {@code STALE}: deciding whether the stored hash already is that password would mean
 *       testing a candidate password against it, which this save must never offer.</li>
 *   <li>No version (an older page, a hand-built request): written as before, without the check.</li>
 * </ul>
 *
 * <p>Authorization, the POST check and the user name and password validation stay with
 * {@code SecurityUpdate2Action}, which also writes the audit row after a save.</p>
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
    private final SecurityManager securityManager;
    private final AccountAccessRevocationService revocations;

    public SecurityRecordUpdateService(SecurityDao securityDao, SecurityManager securityManager) {
        this(securityDao, securityManager, null);
    }

    @Autowired
    public SecurityRecordUpdateService(SecurityDao securityDao, SecurityManager securityManager,
                                       AccountAccessRevocationService revocations) {
        this.securityDao = securityDao;
        this.securityManager = securityManager;
        this.revocations = revocations;
    }

    /**
     * Writes the submitted form to the login under its row lock, or refuses a stale form.
     *
     * @param edit the validated submission
     * @return UpdateResult the outcome, whether active access must be revoked, and the prior provider number
     * @throws NumberFormatException when a submitted lock flag is not a number (nothing is written)
     */
    public UpdateResult update(SecurityRecordUpdateCommand edit) {
        return updateRecord(edit);
    }

    /** Saves the admin edit and revokes persisted grants in the same transaction. */
    public UpdateResult updateAndRevoke(SecurityRecordUpdateCommand edit, LoggedInInfo actor) {
        UpdateResult result = updateRecord(edit);
        if (result.revokesAccess()) {
            revocations.revokeAfterAdminEdit(actor, edit.securityNo(), result.providerNoBefore(), result.providerNoAfter());
        }
        return result;
    }

    private UpdateResult updateRecord(SecurityRecordUpdateCommand edit) {
        // Locked even without a version, so an unversioned save cannot land between another
        // request's comparison and its write.
        Security security = securityDao.findForUpdate(edit.securityNo());
        if (security == null) {
            return new UpdateResult(Outcome.NOT_FOUND, false, null);
        }
        String providerNoBefore = security.getProviderNo();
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

        applyFormFields(security, edit);
        boolean secretRotated = !keepsStoredPassword(edit);
        if (secretRotated) {
            security.setPassword(securityManager.encodePassword(edit.password()));
            security.setPasswordUpdateDate(new Date());
        }
        boolean pinRotated = !SecurityUpdatePinHandler.keepsStoredPin(edit.pin());
        SecurityUpdatePinHandler.apply(security, edit.pin(), CarlosProperties.getInstance().isPINEncripted());
        Date now = new Date();
        security.setLastUpdateDate(now);
        securityDao.saveEntity(security);

        boolean loginNameChanged = !Objects.equals(loginNameBefore, security.getUserName());
        boolean providerNoChanged = !Objects.equals(providerNoBefore, security.getProviderNo());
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

    /** Copies the non-credential controls onto {@code security}, as the save always has. */
    private static void applyFormFields(Security security, SecurityRecordUpdateCommand edit) {
        security.setUserName(edit.userName());
        security.setProviderNo(edit.providerNo());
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
        probe.setBLocallockset(stored.getBLocallockset());
        probe.setBRemotelockset(stored.getBRemotelockset());
        applyFormFields(probe, edit);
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

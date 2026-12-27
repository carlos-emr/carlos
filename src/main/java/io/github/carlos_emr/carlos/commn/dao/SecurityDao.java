/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.Security;

public interface SecurityDao extends AbstractDao<Security> {

    /** A consumed step, a retryable refusal, or an account requiring a new login. */
    enum MfaAttempt { ACCEPTED, INVALID, BLOCKED }

    /**
     * Consume the matched step or count an invalid submission (null step) for the
     * current credential version. The account row serializes concurrent challenges.
     * An accepted step stays consumed even if a later login operation fails.
     * @param expected credential state used for verification
     * @param matchedStep matched counter, or null for an invalid code
     * @return account-wide result committed before login can continue
     */
    MfaAttempt recordMfaAttempt(Security expected, Long matchedStep);

    /**
     * As {@link #recordMfaAttempt}, for a sign-in that saves a pending forced password reset in the
     * same step. A login with a pending reset is not live, so the ordinary method blocks its code;
     * here the pending reset alone does not. Only for a caller that has just checked the current
     * password and saves the new one after the code is accepted.
     * @param expected credential state used for verification
     * @param matchedStep matched counter, or null for an invalid code
     * @return account-wide result committed before the new password can be saved
     */
    MfaAttempt recordMfaAttemptBeforeForcedReset(Security expected, Long matchedStep);

    /** Clear the retired authenticator's step inside a locked administrative reset. */
    void clearTotpStepForReset(Integer securityNo);
    List<Security> findAllOrderBy(String columnName);

    List<Security> findByProviderNo(String providerNo);

    List<Security> findByLikeProviderNo(String providerNo);

    List<Security> findByUserName(String userName);

    List<Security> findByOneIdKey(String ssoKey);

    List<Security> findByLikeUserName(String userName);

    Security getByProviderNo(String providerNo);

    List<Object[]> findProviders();

    List<Security> findByProviderSite(String providerNo);

    /**
     * Locks the login row and returns it as currently committed, for a read-compare-write that
     * must not let another save slip in between (the Security Records edit). The row is read with
     * a locking read, so the returned state is not the transaction's earlier snapshot, and it
     * cannot change again before the transaction ends. Must be called inside a transaction, before
     * the transaction modifies the row: an instance the persistence context already holds is read
     * again and loses unsaved changes.
     *
     * @param securityNo Integer the {@code security_no} of the login
     * @return Security the locked row, or {@code null} when there is no such login (or the
     *         identifier is {@code null})
     * @since 2026-11-13
     */
    Security findForUpdate(Integer securityNo);

    /**
     * Atomically updates only {@code password}, {@code passwordUpdateDate} and
     * {@code lastUpdateDate} for the given security row when its stored password still equals
     * {@code expectedCurrentPassword}.
     *
     * <p>Used during transparent password-hash migration so a slow BCrypt hash cannot overwrite
     * concurrent administrative changes (MFA, forced reset, expiry, or password rotation) via a
     * full-entity {@code merge()}.</p>
     *
     * <p>{@code lastUpdateDate} is written explicitly rather than left to the column's
     * {@code ON UPDATE CURRENT_TIMESTAMP}, so the caller can mirror the update on its copy with
     * {@link Security#recordPasswordHashUpgrade} and still compute the row's credential version.</p>
     *
     * @param securityNo Integer the {@code security_no} primary key
     * @param expectedCurrentPassword String the password hash/value matched before the upgrade
     * @param newPasswordHash String the newly encoded BCrypt password hash
     * @param updatedAt Date timestamp recorded in {@code passwordUpdateDate} and
     *        {@code lastUpdateDate}; pass a whole-second time, which is what the columns store
     * @return int number of updated rows (1 if applied, 0 if missing or concurrently changed)
     * @since 2026-12-06
     */
    int upgradePasswordHashIfUnchanged(Integer securityNo, String expectedCurrentPassword,
            String newPasswordHash, Date updatedAt);

    /** Clears a forced reset only when the locked login still matches the verified credential version. */
    Security resetPasswordIfCurrent(Integer securityNo, String expectedVersion, String newPasswordHash);
}

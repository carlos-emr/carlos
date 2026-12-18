/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.Date;
import java.util.List;
import java.util.Objects;

import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.Security;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class SecurityDaoImpl extends AbstractDaoImpl<Security> implements SecurityDao {

    public SecurityDaoImpl() {
        super(Security.class);
    }



    @Override
    public List<Security> findAllOrderBy(String propertyName) {
        String hql;
        if ("userName".equals(propertyName)) {
            hql = "SELECT s FROM Security s ORDER BY s.userName";
        } else if ("providerNo".equals(propertyName)) {
            hql = "SELECT s FROM Security s ORDER BY s.providerNo";
        } else {
            throw new IllegalArgumentException("Unsupported order property: " + propertyName);
        }
        Query query = entityManager.createQuery(hql);
        @SuppressWarnings("unchecked")
        List<Security> secList = query.getResultList();
        return secList;
    }

    @Override
    public List<Security> findByProviderNo(String providerNo) {
        Query query = entityManager.createQuery("select x from Security x where x.providerNo=?1");
        query.setParameter(1, providerNo);
        @SuppressWarnings("unchecked")
        List<Security> secList = query.getResultList();
        return secList;
    }

    @Override
    public List<Security> findByLikeProviderNo(String providerNo) {
        Query query = entityManager.createQuery("select x from Security x where x.providerNo like ?1");
        query.setParameter(1, providerNo);
        @SuppressWarnings("unchecked")
        List<Security> secList = query.getResultList();
        return secList;
    }

    @Override
    public List<Security> findByUserName(String userName) {
        Query query = entityManager.createQuery("select x from Security x where x.userName=?1");
        query.setParameter(1, userName);
        @SuppressWarnings("unchecked")
        List<Security> secList = query.getResultList();
        return secList;
    }

    @Override
    public List<Security> findByOneIdKey(String ssoKey) {
        Query query = entityManager.createQuery("SELECT x FROM Security x WHERE x.oneIdKey = ?1");
        query.setParameter(1, ssoKey);
        @SuppressWarnings("unchecked")
        List<Security> securityList = query.getResultList();
        return securityList;
    }

    @Override
    public void updateOneIdKey(Security securityRecord) {
        merge(securityRecord);
    }

    @Override
    public int updatePinHashIfUnchanged(Integer securityNo, String expectedPin, String newPinHash, Date pinUpdateDate) {
        Query query = entityManager.createQuery(
                "update Security x set x.pin = ?1, x.pinUpdateDate = ?2 where x.id = ?3 and x.pin = ?4");
        query.setParameter(1, newPinHash);
        query.setParameter(2, pinUpdateDate);
        query.setParameter(3, securityNo);
        query.setParameter(4, expectedPin);
        return query.executeUpdate();
    }

    @Override
    public List<Security> findByLikeUserName(String userName) {
        Query query = entityManager.createQuery("select x from Security x where x.userName like ?1");
        query.setParameter(1, userName);
        @SuppressWarnings("unchecked")
        List<Security> secList = query.getResultList();
        return secList;
    }

    @Override
    public Security getByProviderNo(String providerNo) {
        List<Security> secList = this.findByProviderNo(providerNo);
        if (secList.isEmpty())
            return null;
        return secList.get(0);
    }

    @Override
    public List<Object[]> findProviders() {
        // Provider is annotation-mapped with JavaBean property names; HQL uses providerNo and lastName.
        String sql = "SELECT s, p FROM Security s, Provider p WHERE p.providerNo = s.providerNo ORDER BY p.lastName";
        Query query = entityManager.createQuery(sql);
        return query.getResultList();
    }

    @Override
    public List<Security> findByProviderSite(String providerNo) {
        // Select only security columns and return each account once, even across shared sites.
        String queryStr = "select s.* from security s where s.provider_no in " +
                "(select p.provider_no from providersite p where p.site_id in " +
                "(select site_id from providersite where provider_no=?1))";
        Query query = entityManager.createNativeQuery(queryStr, modelClass);
        query.setParameter(1, providerNo);
        @SuppressWarnings("unchecked")
        List<Security> secList = query.getResultList();
        return secList;
    }

    // MANDATORY: a lock taken in a transaction of its own would be released before the caller's
    // comparison and write, which is the window this method exists to close.
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Security findForUpdate(Integer securityNo) {
        return lockSecurity(securityNo);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public MfaAttempt recordMfaAttempt(Security expected, Long matchedStep) {
        String password = expected.getPassword();
        String secret = expected.getMfaSecret();
        String provider = expected.getProviderNo();
        Security current = lockSecurity(expected.getId());
        if (!AccountLivenessResolver.isSecurityLive(current) || !current.isUsingMfa()
                || !Objects.equals(password, current.getPassword())
                || !Objects.equals(secret, current.getMfaSecret())
                || !Objects.equals(provider, current.getProviderNo())) {
            return MfaAttempt.BLOCKED;
        }
        long now = System.currentTimeMillis();
        int failures = current.recentMfaFailures(now);
        if (failures >= Security.MFA_ATTEMPT_LIMIT) {
            return MfaAttempt.BLOCKED;
        }
        if (current.canUseTotpStep(matchedStep)) {
            // MariaDB automatically advances lastUpdateDate on row updates. Preserve the
            // credential version because recording an attempt does not change a credential.
            entityManager.createNativeQuery("UPDATE security SET lastUpdateDate = lastUpdateDate, last_used_totp_step = ?1, "
                            + "mfa_failure_count = 0, mfa_last_failure_ms = NULL WHERE security_no = ?2")
                    .setParameter(1, matchedStep).setParameter(2, current.getId()).executeUpdate();
            return MfaAttempt.ACCEPTED;
        }
        entityManager.createNativeQuery("UPDATE security SET lastUpdateDate = lastUpdateDate, mfa_failure_count = ?1, "
                        + "mfa_last_failure_ms = ?2 WHERE security_no = ?3")
                .setParameter(1, failures + 1).setParameter(2, now).setParameter(3, current.getId()).executeUpdate();
        return failures + 1 >= Security.MFA_ATTEMPT_LIMIT ? MfaAttempt.BLOCKED : MfaAttempt.INVALID;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void clearTotpStepForReset(Integer securityNo) {
        // Do not clear the failure budget. First enrolment records its own step
        // before persisting the secret, so only a reset may clear this marker.
        entityManager.createNativeQuery("UPDATE security SET lastUpdateDate = lastUpdateDate, "
                        + "last_used_totp_step = NULL WHERE security_no = ?1")
                .setParameter(1, securityNo).executeUpdate();
    }

    private Security lockSecurity(Integer securityNo) {
        if (securityNo == null) {
            return null;
        }
        Security security = entityManager.find(Security.class, securityNo, LockModeType.PESSIMISTIC_WRITE);
        if (security == null) {
            return null;
        }
        // find() only locks an instance this persistence context had already loaded. Read the row
        // again under the lock so MariaDB REPEATABLE READ also returns the committed state.
        entityManager.refresh(security, LockModeType.PESSIMISTIC_WRITE);
        return security;
    }

    @Override
    @Transactional
    public Security resetPasswordIfCurrent(Integer securityNo, String expectedVersion, String newPasswordHash) {
        Security security = lockSecurity(securityNo);
        if (security == null || newPasswordHash == null || !Boolean.TRUE.equals(security.isForcePasswordReset())
                || !io.github.carlos_emr.carlos.www.admin.SecurityEditVersion.forPasswordReset(security).equals(expectedVersion)) {
            return null;
        }
        security.setPassword(newPasswordHash);
        security.setForcePasswordReset(Boolean.FALSE);
        security.setPasswordUpdateDate(new Date());
        return security;
    }

    /**
     * Runs in an isolated {@link Propagation#REQUIRES_NEW} transaction so the JPQL bulk update
     * neither flushes unrelated dirty managed entities in a caller's persistence context nor
     * leaves a stale managed {@link Security} snapshot behind.
     *
     * <p>Note: MariaDB's {@code utf8mb4_general_ci} collation on {@code security.password} is
     * case-insensitive; legacy plaintext values differing only in letter case match identically,
     * whereas BCrypt and SHA-1 digests differ in structure/digits.</p>
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int upgradePasswordHashIfUnchanged(Integer securityNo, String expectedCurrentPassword,
            String newPasswordHash, Date updatedAt) {
        if (securityNo == null || expectedCurrentPassword == null || newPasswordHash == null) {
            return 0;
        }
        Query query = entityManager.createQuery(
                // lastUpdateDate is set explicitly: left out, MariaDB's ON UPDATE CURRENT_TIMESTAMP
                // would stamp a time the caller's copy cannot know, and the first MFA enrolment,
                // which compares that copy's credential version with the row, would always fail.
                "UPDATE Security s SET s.password = :newHash, s.passwordUpdateDate = :now, "
                        + "s.lastUpdateDate = :now "
                        + "WHERE s.id = :id AND s.password = :oldHash");
        query.setParameter("newHash", newPasswordHash);
        query.setParameter("now", updatedAt != null ? updatedAt : new Date());
        query.setParameter("id", securityNo);
        query.setParameter("oldHash", expectedCurrentPassword);
        return query.executeUpdate();
    }
}

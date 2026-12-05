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
package io.github.carlos_emr.carlos.integration.oneid.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import jakarta.persistence.TypedQuery;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * JPA implementation of {@link OneIdBrowserGrantDao}.
 *
 * @since 2026-12-05
 */
@Repository
@Lazy
public class OneIdBrowserGrantDaoImpl extends AbstractDaoImpl<OneIdBrowserGrant>
        implements OneIdBrowserGrantDao {

    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String STATUS_REVOKED = "REVOKED";

    public OneIdBrowserGrantDaoImpl() {
        super(OneIdBrowserGrant.class);
    }

    @Override
    public Optional<OneIdBrowserGrant> findByGrantHandleSha256(String grantHandleSha256) {
        if (grantHandleSha256 == null || grantHandleSha256.isBlank()) {
            return Optional.empty();
        }
        TypedQuery<OneIdBrowserGrant> query = entityManager.createQuery(
                "SELECT g FROM OneIdBrowserGrant g WHERE g.grantHandleSha256 = :hash",
                OneIdBrowserGrant.class);
        query.setParameter("hash", grantHandleSha256);
        List<OneIdBrowserGrant> rows = query.getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    @Override
    public List<OneIdBrowserGrant> findActiveBySecurityNo(Integer securityNo) {
        if (securityNo == null) {
            return List.of();
        }
        TypedQuery<OneIdBrowserGrant> query = entityManager.createQuery(
                "SELECT g FROM OneIdBrowserGrant g "
                        + "WHERE g.securityNo = :securityNo AND g.status = :status ORDER BY g.id ASC",
                OneIdBrowserGrant.class);
        query.setParameter("securityNo", securityNo);
        query.setParameter("status", STATUS_ACTIVE);
        return query.getResultList();
    }

    @Override
    public List<OneIdBrowserGrant> findActiveByBrokerSid(byte[] deploymentId, byte[] brokerSidExact) {
        if (deploymentId == null || brokerSidExact == null) {
            return List.of();
        }
        TypedQuery<OneIdBrowserGrant> query = entityManager.createQuery(
                "SELECT g FROM OneIdBrowserGrant g "
                        + "WHERE g.deploymentId = :deploymentId "
                        + "AND g.brokerSidExact = :sid "
                        + "AND g.status = :status",
                OneIdBrowserGrant.class);
        query.setParameter("deploymentId", OneIdExactBytes.copy(deploymentId));
        query.setParameter("sid", OneIdExactBytes.copy(brokerSidExact));
        query.setParameter("status", STATUS_ACTIVE);
        List<OneIdBrowserGrant> verified = new ArrayList<>();
        for (OneIdBrowserGrant candidate : query.getResultList()) {
            if (OneIdExactBytes.constantTimeEquals(candidate.getDeploymentId(), deploymentId)
                    && OneIdExactBytes.constantTimeEquals(candidate.getBrokerSidExact(), brokerSidExact)) {
                verified.add(candidate);
            }
        }
        return verified;
    }

    @Override
    public List<OneIdBrowserGrant> findActiveByIdentity(
            byte[] deploymentId, byte[] issuerExact, byte[] subjectExact) {
        if (deploymentId == null || issuerExact == null || subjectExact == null) {
            return List.of();
        }
        TypedQuery<OneIdBrowserGrant> query = entityManager.createQuery(
                "SELECT g FROM OneIdBrowserGrant g "
                        + "WHERE g.deploymentId = :deploymentId "
                        + "AND g.issuerExact = :issuer "
                        + "AND g.subjectExact = :subject "
                        + "AND g.status = :status",
                OneIdBrowserGrant.class);
        query.setParameter("deploymentId", OneIdExactBytes.copy(deploymentId));
        query.setParameter("issuer", OneIdExactBytes.copy(issuerExact));
        query.setParameter("subject", OneIdExactBytes.copy(subjectExact));
        query.setParameter("status", STATUS_ACTIVE);
        List<OneIdBrowserGrant> verified = new ArrayList<>();
        for (OneIdBrowserGrant candidate : query.getResultList()) {
            if (OneIdExactBytes.constantTimeEquals(candidate.getDeploymentId(), deploymentId)
                    && OneIdExactBytes.constantTimeEquals(candidate.getIssuerExact(), issuerExact)
                    && OneIdExactBytes.constantTimeEquals(candidate.getSubjectExact(), subjectExact)) {
                verified.add(candidate);
            }
        }
        return verified;
    }

    @Override
    public int revokeActiveBySecurityNo(Integer securityNo, Instant now) {
        if (securityNo == null || now == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE OneIdBrowserGrant g "
                                + "SET g.status = :revoked, g.encryptedAccessToken = NULL, "
                                + "g.accessTokenExpiresAt = NULL, g.updatedAt = :now "
                                + "WHERE g.securityNo = :securityNo AND g.status = :active")
                .setParameter("revoked", STATUS_REVOKED)
                .setParameter("now", now)
                .setParameter("securityNo", securityNo)
                .setParameter("active", STATUS_ACTIVE)
                .executeUpdate();
    }

    @Override
    public int clearAccessTokensByDeployment(byte[] deploymentId, Instant now) {
        if (deploymentId == null || now == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE OneIdBrowserGrant g "
                                + "SET g.encryptedAccessToken = NULL, g.accessTokenExpiresAt = NULL, "
                                + "g.updatedAt = :now "
                                + "WHERE g.deploymentId = :deploymentId AND g.encryptedAccessToken IS NOT NULL")
                .setParameter("now", now)
                .setParameter("deploymentId", OneIdExactBytes.copy(deploymentId))
                .executeUpdate();
    }

    @Override
    public int deleteExpiredBefore(Instant cutoff) {
        if (cutoff == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "DELETE FROM OneIdBrowserGrant g WHERE g.absoluteExpiresAt < :cutoff")
                .setParameter("cutoff", cutoff)
                .executeUpdate();
    }
}

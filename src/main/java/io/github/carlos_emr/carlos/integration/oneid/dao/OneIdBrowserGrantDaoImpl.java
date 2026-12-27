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
    /** The states in which a grant has ended. In every other state it is, or can still become, a session. */
    private static final List<String> ENDED_STATUSES = List.of(STATUS_REVOKED, "DISCONNECTED");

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
                        + "AND g.status NOT IN :ended",
                OneIdBrowserGrant.class);
        query.setParameter("deploymentId", OneIdExactBytes.copy(deploymentId));
        query.setParameter("sid", OneIdExactBytes.copy(brokerSidExact));
        query.setParameter("ended", ENDED_STATUSES);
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
                        + "AND g.status NOT IN :ended",
                OneIdBrowserGrant.class);
        query.setParameter("deploymentId", OneIdExactBytes.copy(deploymentId));
        query.setParameter("issuer", OneIdExactBytes.copy(issuerExact));
        query.setParameter("subject", OneIdExactBytes.copy(subjectExact));
        query.setParameter("ended", ENDED_STATUSES);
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
                                + "g.encryptedLaunchContext = NULL, "
                                + "g.accessTokenExpiresAt = NULL, g.updatedAt = :now "
                                + "WHERE g.securityNo = :securityNo AND g.status <> :revoked")
                .setParameter("revoked", STATUS_REVOKED)
                .setParameter("now", now)
                .setParameter("securityNo", securityNo)
                .executeUpdate();
    }

    @Override
    public int revokeByDeploymentAndSecurityNo(byte[] deploymentId, Integer securityNo, Instant now) {
        if (deploymentId == null || securityNo == null || now == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE OneIdBrowserGrant g "
                                + "SET g.status = :revoked, g.encryptedAccessToken = NULL, "
                                + "g.encryptedLaunchContext = NULL, "
                                + "g.accessTokenExpiresAt = NULL, g.updatedAt = :now "
                                + "WHERE g.deploymentId = :deploymentId "
                                + "AND g.securityNo = :securityNo AND g.status <> :revoked")
                .setParameter("revoked", STATUS_REVOKED)
                .setParameter("now", now)
                .setParameter("deploymentId", OneIdExactBytes.copy(deploymentId))
                .setParameter("securityNo", securityNo)
                .executeUpdate();
    }

    @Override
    public int revokeOthersByDeploymentAndSecurityNo(
            byte[] deploymentId, Integer securityNo, String keptGrantHandleSha256, Instant now) {
        if (deploymentId == null || securityNo == null || keptGrantHandleSha256 == null || now == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE OneIdBrowserGrant g "
                                + "SET g.status = :revoked, g.encryptedAccessToken = NULL, "
                                + "g.encryptedLaunchContext = NULL, "
                                + "g.accessTokenExpiresAt = NULL, g.updatedAt = :now "
                                + "WHERE g.deploymentId = :deploymentId "
                                + "AND g.securityNo = :securityNo AND g.status <> :revoked "
                                + "AND g.grantHandleSha256 <> :kept")
                .setParameter("revoked", STATUS_REVOKED)
                .setParameter("now", now)
                .setParameter("deploymentId", OneIdExactBytes.copy(deploymentId))
                .setParameter("securityNo", securityNo)
                .setParameter("kept", keptGrantHandleSha256)
                .executeUpdate();
    }

    @Override
    public int moveActiveGrantToAccountGeneration(byte[] deploymentId, Integer securityNo, String grantHandleSha256,
            long fromGeneration, long toGeneration, Instant now) {
        if (deploymentId == null || securityNo == null || grantHandleSha256 == null || now == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE OneIdBrowserGrant g "
                                + "SET g.accountGeneration = :toGeneration, g.updatedAt = :now "
                                + "WHERE g.grantHandleSha256 = :handle AND g.deploymentId = :deploymentId "
                                + "AND g.securityNo = :securityNo AND g.status = :active "
                                + "AND g.accountGeneration = :fromGeneration")
                .setParameter("toGeneration", toGeneration)
                .setParameter("now", now)
                .setParameter("handle", grantHandleSha256)
                .setParameter("deploymentId", OneIdExactBytes.copy(deploymentId))
                .setParameter("securityNo", securityNo)
                .setParameter("active", STATUS_ACTIVE)
                .setParameter("fromGeneration", fromGeneration)
                .executeUpdate();
    }

    @Override
    public int revokeAllNonRevokedByDeployment(byte[] deploymentId, Instant now) {
        if (deploymentId == null || now == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE OneIdBrowserGrant g "
                                + "SET g.status = :revoked, g.encryptedAccessToken = NULL, "
                                + "g.encryptedLaunchContext = NULL, "
                                + "g.accessTokenExpiresAt = NULL, g.updatedAt = :now "
                                + "WHERE g.deploymentId = :deploymentId AND g.status <> :revoked")
                .setParameter("revoked", STATUS_REVOKED)
                .setParameter("now", now)
                .setParameter("deploymentId", OneIdExactBytes.copy(deploymentId))
                .executeUpdate();
    }

    @Override
    public int revokeAllNonRevokedByDeploymentAndFlowMode(byte[] deploymentId, String flowMode, Instant now) {
        if (deploymentId == null || flowMode == null || flowMode.isBlank() || now == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE OneIdBrowserGrant g "
                                + "SET g.status = :revoked, g.encryptedAccessToken = NULL, "
                                + "g.encryptedLaunchContext = NULL, "
                                + "g.accessTokenExpiresAt = NULL, g.updatedAt = :now "
                                + "WHERE g.deploymentId = :deploymentId "
                                + "AND g.flowMode = :flowMode AND g.status <> :revoked")
                .setParameter("revoked", STATUS_REVOKED)
                .setParameter("now", now)
                .setParameter("deploymentId", OneIdExactBytes.copy(deploymentId))
                .setParameter("flowMode", flowMode)
                .executeUpdate();
    }

    @Override
    public int revokeByDeploymentProviderAndUao(
            byte[] deploymentId, String providerNo, String uaoUpi, Instant now) {
        if (deploymentId == null || providerNo == null || providerNo.isBlank()
                || uaoUpi == null || uaoUpi.isBlank() || now == null) {
            return 0;
        }
        java.util.List<String> uaoForms =
                io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdUaoIdentifier.equivalentForms(uaoUpi);
        if (uaoForms.isEmpty()) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE OneIdBrowserGrant g "
                                + "SET g.status = :revoked, g.encryptedAccessToken = NULL, "
                                + "g.encryptedLaunchContext = NULL, "
                                + "g.accessTokenExpiresAt = NULL, g.updatedAt = :now "
                                + "WHERE g.deploymentId = :deploymentId "
                                + "AND g.expectedProviderNo = :providerNo "
                                + "AND g.selectedUaoUpi IN :uaoForms AND g.status <> :revoked")
                .setParameter("revoked", STATUS_REVOKED)
                .setParameter("now", now)
                .setParameter("deploymentId", OneIdExactBytes.copy(deploymentId))
                .setParameter("providerNo", providerNo.trim())
                .setParameter("uaoForms", uaoForms)
                .executeUpdate();
    }

    @Override
    public int advanceIdleExpiryIfActive(Long grantId, Instant newIdleExpiresAt, Instant now) {
        if (grantId == null || newIdleExpiresAt == null || now == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE OneIdBrowserGrant g "
                                + "SET g.idleExpiresAt = :newIdle, g.updatedAt = :now "
                                + "WHERE g.id = :id AND g.status = :active "
                                + "AND (g.idleExpiresAt IS NULL OR g.idleExpiresAt < :newIdle)")
                .setParameter("newIdle", newIdleExpiresAt)
                .setParameter("now", now)
                .setParameter("id", grantId)
                .setParameter("active", STATUS_ACTIVE)
                .executeUpdate();
    }

    @Override
    public int promotePendingFacilityIfValid(Long grantId, int facilityId, Instant now) {
        if (grantId == null || now == null) {
            return 0;
        }
        // The grant has no facility column: the chosen facility lives in the HTTP session and
        // in the caller's audit row. Naming an unmapped attribute here made Hibernate reject the
        // statement, so no grant waiting for a facility could ever become active.
        return entityManager.createQuery(
                        "UPDATE OneIdBrowserGrant g "
                                + "SET g.status = :active, g.updatedAt = :now "
                                + "WHERE g.id = :id AND g.status = :pending "
                                + "AND g.idleExpiresAt > :now AND g.absoluteExpiresAt > :now "
                                + "AND (g.brokerExpiresAt IS NULL OR g.brokerExpiresAt > :now)")
                .setParameter("active", STATUS_ACTIVE)
                .setParameter("now", now)
                .setParameter("id", grantId)
                .setParameter("pending", "PENDING_FACILITY")
                .executeUpdate();
    }

    @Override
    public int revokePendingFacilityGrant(Long grantId, Instant now) {
        if (grantId == null || now == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE OneIdBrowserGrant g "
                                + "SET g.status = :revoked, g.encryptedAccessToken = NULL, "
                                + "g.encryptedLaunchContext = NULL, "
                                + "g.accessTokenExpiresAt = NULL, g.updatedAt = :now "
                                + "WHERE g.id = :id AND g.status = :pending")
                .setParameter("revoked", STATUS_REVOKED)
                .setParameter("now", now)
                .setParameter("id", grantId)
                .setParameter("pending", "PENDING_FACILITY")
                .executeUpdate();
    }

    @Override
    public int transitionStatusConditionally(Long grantId, String expectedStatus, String newStatus, Instant now) {
        if (grantId == null || expectedStatus == null || newStatus == null || now == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE OneIdBrowserGrant g "
                                + "SET g.status = :newStatus, g.updatedAt = :now "
                                + "WHERE g.id = :id AND g.status = :expectedStatus")
                .setParameter("newStatus", newStatus)
                .setParameter("now", now)
                .setParameter("id", grantId)
                .setParameter("expectedStatus", expectedStatus)
                .executeUpdate();
    }

    @Override
    public int clearGatewayAccessTokenOn401(Long grantId, Instant now) {
        if (grantId == null || now == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE OneIdBrowserGrant g "
                                + "SET g.encryptedAccessToken = NULL, g.encryptedLaunchContext = NULL, "
                                + "g.accessTokenExpiresAt = NULL, g.updatedAt = :now "
                                + "WHERE g.id = :id")
                .setParameter("now", now)
                .setParameter("id", grantId)
                .executeUpdate();
    }

    @Override
    public int clearAccessTokensByDeployment(byte[] deploymentId, Instant now) {
        if (deploymentId == null || now == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE OneIdBrowserGrant g "
                                + "SET g.encryptedAccessToken = NULL, g.encryptedLaunchContext = NULL, "
                                + "g.accessTokenExpiresAt = NULL, g.updatedAt = :now "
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

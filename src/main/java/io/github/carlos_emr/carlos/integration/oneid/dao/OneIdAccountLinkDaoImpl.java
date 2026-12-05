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
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import jakarta.persistence.TypedQuery;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * JPA implementation of {@link OneIdAccountLinkDao}.
 *
 * @since 2026-12-05
 */
@Repository
@Lazy
public class OneIdAccountLinkDaoImpl extends AbstractDaoImpl<OneIdAccountLink>
        implements OneIdAccountLinkDao {

    public OneIdAccountLinkDaoImpl() {
        super(OneIdAccountLink.class);
    }

    @Override
    public Optional<OneIdAccountLink> findByDeploymentAndIdentity(
            byte[] deploymentId, byte[] issuerExact, byte[] subjectExact) {
        if (deploymentId == null || issuerExact == null || subjectExact == null) {
            return Optional.empty();
        }
        TypedQuery<OneIdAccountLink> query = entityManager.createQuery(
                "SELECT l FROM OneIdAccountLink l "
                        + "WHERE l.deploymentId = :deploymentId "
                        + "AND l.issuerExact = :issuerExact "
                        + "AND l.subjectExact = :subjectExact",
                OneIdAccountLink.class);
        query.setParameter("deploymentId", OneIdExactBytes.copy(deploymentId));
        query.setParameter("issuerExact", OneIdExactBytes.copy(issuerExact));
        query.setParameter("subjectExact", OneIdExactBytes.copy(subjectExact));
        for (OneIdAccountLink candidate : query.getResultList()) {
            if (OneIdExactBytes.constantTimeEquals(candidate.getDeploymentId(), deploymentId)
                    && OneIdExactBytes.constantTimeEquals(candidate.getIssuerExact(), issuerExact)
                    && OneIdExactBytes.constantTimeEquals(candidate.getSubjectExact(), subjectExact)) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    @Override
    public Optional<OneIdAccountLink> findByDeploymentAndSecurityNo(byte[] deploymentId, Integer securityNo) {
        if (deploymentId == null || securityNo == null) {
            return Optional.empty();
        }
        TypedQuery<OneIdAccountLink> query = entityManager.createQuery(
                "SELECT l FROM OneIdAccountLink l "
                        + "WHERE l.deploymentId = :deploymentId AND l.securityNo = :securityNo",
                OneIdAccountLink.class);
        query.setParameter("deploymentId", OneIdExactBytes.copy(deploymentId));
        query.setParameter("securityNo", securityNo);
        for (OneIdAccountLink candidate : query.getResultList()) {
            if (OneIdExactBytes.constantTimeEquals(candidate.getDeploymentId(), deploymentId)) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    @Override
    public List<OneIdAccountLink> findByExpectedProviderNo(String providerNo) {
        if (providerNo == null || providerNo.isBlank()) {
            return List.of();
        }
        TypedQuery<OneIdAccountLink> query = entityManager.createQuery(
                "SELECT l FROM OneIdAccountLink l WHERE l.expectedProviderNo = :providerNo ORDER BY l.id ASC",
                OneIdAccountLink.class);
        query.setParameter("providerNo", providerNo);
        return query.getResultList();
    }

    @Override
    public List<OneIdAccountLink> findAllByDeploymentId(byte[] deploymentId) {
        if (deploymentId == null || deploymentId.length == 0) {
            return List.of();
        }
        TypedQuery<OneIdAccountLink> query = entityManager.createQuery(
                "SELECT l FROM OneIdAccountLink l WHERE l.deploymentId = :deploymentId ORDER BY l.id ASC",
                OneIdAccountLink.class);
        query.setParameter("deploymentId", OneIdExactBytes.copy(deploymentId));
        return query.getResultList();
    }

    @Override
    public int deleteBySecurityNo(Integer securityNo) {
        if (securityNo == null) {
            return 0;
        }
        return entityManager.createQuery("DELETE FROM OneIdAccountLink l WHERE l.securityNo = :securityNo")
                .setParameter("securityNo", securityNo)
                .executeUpdate();
    }

    @Override
    public int deleteByDeploymentAndSecurityNo(byte[] deploymentId, Integer securityNo) {
        if (deploymentId == null || deploymentId.length == 0 || securityNo == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "DELETE FROM OneIdAccountLink l "
                                + "WHERE l.deploymentId = :deploymentId AND l.securityNo = :securityNo")
                .setParameter("deploymentId", OneIdExactBytes.copy(deploymentId))
                .setParameter("securityNo", securityNo)
                .executeUpdate();
    }
}

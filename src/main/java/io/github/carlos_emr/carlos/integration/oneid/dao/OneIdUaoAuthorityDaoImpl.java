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
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdUaoAuthority;
import jakarta.persistence.TypedQuery;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * JPA implementation of {@link OneIdUaoAuthorityDao}.
 *
 * @since 2026-12-05
 */
@Repository
@Lazy
public class OneIdUaoAuthorityDaoImpl extends AbstractDaoImpl<OneIdUaoAuthority>
        implements OneIdUaoAuthorityDao {

    public OneIdUaoAuthorityDaoImpl() {
        super(OneIdUaoAuthority.class);
    }

    @Override
    public List<OneIdUaoAuthority> findActiveByProviderNo(String providerNo) {
        if (providerNo == null || providerNo.isBlank()) {
            return List.of();
        }
        TypedQuery<OneIdUaoAuthority> query = entityManager.createQuery(
                "SELECT u FROM OneIdUaoAuthority u "
                        + "WHERE u.providerNo = :providerNo AND u.active = true "
                        + "ORDER BY u.defaultAuthority DESC, u.friendlyName ASC, u.id ASC",
                OneIdUaoAuthority.class);
        query.setParameter("providerNo", providerNo);
        return query.getResultList();
    }

    @Override
    public Optional<OneIdUaoAuthority> findByProviderNoAndUaoUpi(String providerNo, byte[] uaoUpiExact) {
        if (providerNo == null || providerNo.isBlank() || uaoUpiExact == null) {
            return Optional.empty();
        }
        TypedQuery<OneIdUaoAuthority> query = entityManager.createQuery(
                "SELECT u FROM OneIdUaoAuthority u "
                        + "WHERE u.providerNo = :providerNo AND u.uaoUpiExact = :upi",
                OneIdUaoAuthority.class);
        query.setParameter("providerNo", providerNo);
        query.setParameter("upi", OneIdExactBytes.copy(uaoUpiExact));
        for (OneIdUaoAuthority row : query.getResultList()) {
            if (OneIdExactBytes.constantTimeEquals(row.getUaoUpiExact(), uaoUpiExact)) {
                return Optional.of(row);
            }
        }
        return Optional.empty();
    }

    @Override
    public List<OneIdUaoAuthority> findAllOrdered() {
        return entityManager.createQuery(
                        "SELECT u FROM OneIdUaoAuthority u ORDER BY u.providerNo ASC, u.friendlyName ASC, u.id ASC",
                        OneIdUaoAuthority.class)
                .getResultList();
    }
}

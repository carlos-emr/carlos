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
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdUaoAuthority;
import jakarta.persistence.LockModeType;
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
        return find(providerNo, uaoUpiExact, LockModeType.NONE);
    }

    @Override
    public Optional<OneIdUaoAuthority> findForUpdate(String providerNo, byte[] uaoUpiExact) {
        return find(providerNo, uaoUpiExact, LockModeType.PESSIMISTIC_WRITE);
    }

    private Optional<OneIdUaoAuthority> find(String providerNo, byte[] uaoUpiExact, LockModeType lock) {
        if (providerNo == null || providerNo.isBlank() || uaoUpiExact == null) {
            return Optional.empty();
        }
        TypedQuery<OneIdUaoAuthority> query = entityManager.createQuery(
                "SELECT u FROM OneIdUaoAuthority u "
                        + "WHERE u.providerNo = :providerNo AND u.uaoUpiExact = :upi",
                OneIdUaoAuthority.class);
        query.setParameter("providerNo", providerNo);
        query.setParameter("upi", OneIdExactBytes.copy(uaoUpiExact));
        query.setLockMode(lock);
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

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
package io.github.carlos_emr.carlos.integration.dhdr.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrViewletAttempt;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * JPA implementation of {@link DhdrViewletAttemptDao}.
 *
 * @since 2026-12-08
 */
@Repository
@Lazy
public class DhdrViewletAttemptDaoImpl extends AbstractDaoImpl<DhdrViewletAttempt>
        implements DhdrViewletAttemptDao {

    public DhdrViewletAttemptDaoImpl() {
        super(DhdrViewletAttempt.class);
    }

    @Override
    public List<DhdrViewletAttempt> findByOverrideId(Long overrideId) {
        if (overrideId == null) {
            return List.of();
        }
        TypedQuery<DhdrViewletAttempt> query = entityManager.createQuery(
                "SELECT a FROM DhdrViewletAttempt a WHERE a.overrideId = :overrideId"
                        + " ORDER BY a.attemptNo ASC, a.id ASC",
                DhdrViewletAttempt.class);
        query.setParameter("overrideId", overrideId);
        return query.getResultList();
    }

    @Override
    public List<DhdrViewletAttempt> findByOverrideIdForUpdate(Long overrideId) {
        if (overrideId == null) {
            return List.of();
        }
        TypedQuery<DhdrViewletAttempt> query = entityManager.createQuery(
                "SELECT a FROM DhdrViewletAttempt a WHERE a.overrideId = :overrideId"
                        + " ORDER BY a.attemptNo ASC, a.id ASC",
                DhdrViewletAttempt.class);
        query.setParameter("overrideId", overrideId);
        query.setLockMode(LockModeType.PESSIMISTIC_WRITE);
        return query.getResultList();
    }

    @Override
    public int findMaxAttemptNo(Long overrideId) {
        if (overrideId == null) {
            return 0;
        }
        TypedQuery<Integer> query = entityManager.createQuery(
                "SELECT MAX(a.attemptNo) FROM DhdrViewletAttempt a WHERE a.overrideId = :overrideId",
                Integer.class);
        query.setParameter("overrideId", overrideId);
        Integer max = query.getSingleResult();
        return max != null ? max : 0;
    }
}

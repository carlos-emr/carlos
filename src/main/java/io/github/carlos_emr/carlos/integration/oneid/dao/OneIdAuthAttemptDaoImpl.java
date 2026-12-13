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
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAuthAttempt;
import jakarta.persistence.TypedQuery;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * JPA implementation of {@link OneIdAuthAttemptDao}.
 *
 * @since 2026-12-05
 */
@Repository
@Lazy
public class OneIdAuthAttemptDaoImpl extends AbstractDaoImpl<OneIdAuthAttempt>
        implements OneIdAuthAttemptDao {

    public OneIdAuthAttemptDaoImpl() {
        super(OneIdAuthAttempt.class);
    }

    @Override
    public Optional<OneIdAuthAttempt> findByStateSha256(String stateSha256) {
        if (stateSha256 == null || stateSha256.isBlank()) {
            return Optional.empty();
        }
        TypedQuery<OneIdAuthAttempt> query = entityManager.createQuery(
                "SELECT a FROM OneIdAuthAttempt a WHERE a.stateSha256 = :hash",
                OneIdAuthAttempt.class);
        query.setParameter("hash", stateSha256);
        List<OneIdAuthAttempt> rows = query.getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    @Override
    public Optional<OneIdAuthAttempt> findByContinuationTokenSha256(String continuationTokenSha256) {
        if (continuationTokenSha256 == null || continuationTokenSha256.isBlank()) {
            return Optional.empty();
        }
        TypedQuery<OneIdAuthAttempt> query = entityManager.createQuery(
                "SELECT a FROM OneIdAuthAttempt a WHERE a.continuationTokenSha256 = :hash",
                OneIdAuthAttempt.class);
        query.setParameter("hash", continuationTokenSha256);
        List<OneIdAuthAttempt> rows = query.getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    @Override
    public int claimAtomically(Long id, String expectedStatus, String nextStatus, Instant now) {
        if (id == null || expectedStatus == null || nextStatus == null || now == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE OneIdAuthAttempt a SET a.status = :nextStatus, a.claimedAt = :now "
                                + "WHERE a.id = :id AND a.status = :expectedStatus AND a.expiresAt > :now")
                .setParameter("nextStatus", nextStatus)
                .setParameter("now", now)
                .setParameter("id", id)
                .setParameter("expectedStatus", expectedStatus)
                .executeUpdate();
    }

    @Override
    public int deleteExpiredBefore(Instant cutoff) {
        if (cutoff == null) {
            return 0;
        }
        return entityManager.createQuery("DELETE FROM OneIdAuthAttempt a WHERE a.expiresAt < :cutoff")
                .setParameter("cutoff", cutoff)
                .executeUpdate();
    }
}

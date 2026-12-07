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
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdConsumedTokenJti;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * JPA implementation of {@link OneIdConsumedTokenJtiDao}.
 *
 * <p>{@link #tryRecordConsumed} executes in {@link Propagation#REQUIRES_NEW} so unique-key
 * replay collisions cleanly return {@code false} without marking a caller's enclosing transaction
 * rollback-only.</p>
 *
 * @since 2026-12-05
 */
@Repository
@Lazy
public class OneIdConsumedTokenJtiDaoImpl extends AbstractDaoImpl<OneIdConsumedTokenJti>
        implements OneIdConsumedTokenJtiDao {

    public OneIdConsumedTokenJtiDaoImpl() {
        super(OneIdConsumedTokenJti.class);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean tryRecordConsumed(
            byte[] issuerExact, String tokenUse, byte[] jtiExact, Instant consumedAt, Instant expiresAt) {
        if (issuerExact == null || tokenUse == null || jtiExact == null
                || consumedAt == null || expiresAt == null) {
            throw new IllegalArgumentException("Consumed JTI fields must not be null");
        }
        int inserted = entityManager.createNativeQuery(
                        "INSERT IGNORE INTO oneid_consumed_token_jti "
                                + "(issuer_exact, token_use, jti_exact, consumed_at, expires_at) "
                                + "VALUES (:issuer, :tokenUse, :jti, :consumedAt, :expiresAt)")
                .setParameter("issuer", OneIdExactBytes.copy(issuerExact))
                .setParameter("tokenUse", tokenUse)
                .setParameter("jti", OneIdExactBytes.copy(jtiExact))
                .setParameter("consumedAt", java.sql.Timestamp.from(consumedAt))
                .setParameter("expiresAt", java.sql.Timestamp.from(expiresAt))
                .executeUpdate();
        return inserted == 1;
    }

    @Override
    public int deleteExpiredBefore(Instant cutoff) {
        if (cutoff == null) {
            return 0;
        }
        return entityManager.createQuery("DELETE FROM OneIdConsumedTokenJti j WHERE j.expiresAt < :cutoff")
                .setParameter("cutoff", cutoff)
                .executeUpdate();
    }
}

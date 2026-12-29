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
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdConsumedTokenJti;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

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
        return insertReceipt(issuerExact, tokenUse, jtiExact, consumedAt, expiresAt);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean tryRecordLogoutInTransaction(
            byte[] issuerExact, byte[] jtiExact, Instant consumedAt, Instant expiresAt) {
        return insertReceipt(issuerExact, "LOGOUT", jtiExact, consumedAt, expiresAt);
    }

    private boolean insertReceipt(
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
                .setParameter("consumedAt", LocalDateTime.ofInstant(consumedAt, ZoneOffset.UTC))
                .setParameter("expiresAt", LocalDateTime.ofInstant(expiresAt, ZoneOffset.UTC))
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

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

import io.github.carlos_emr.carlos.commn.dao.AbstractDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdConsumedTokenJti;

import java.time.Instant;

/**
 * Single-entity DAO for {@link OneIdConsumedTokenJti} ({@code oneid_consumed_token_jti}).
 *
 * @since 2026-12-05
 */
public interface OneIdConsumedTokenJtiDao extends AbstractDao<OneIdConsumedTokenJti> {

    /**
     * Atomically records a consumed {@code (issuerExact, tokenUse, jtiExact)} tuple.
     *
     * @param issuerExact byte[] byte-exact issuer URI
     * @param tokenUse    String token category ({@code "ACCESS"} or {@code "LOGOUT"})
     * @param jtiExact    byte[] byte-exact JWT {@code jti}
     * @param consumedAt  Instant consumption timestamp
     * @param expiresAt   Instant expiration timestamp for cleanup
     * @return boolean {@code true} if newly inserted, {@code false} if already consumed (replay)
     */
    boolean tryRecordConsumed(
            byte[] issuerExact, String tokenUse, byte[] jtiExact, Instant consumedAt, Instant expiresAt);

    /**
     * Purges expired JTI replay entries whose {@code expires_at} is earlier than {@code cutoff}.
     *
     * @param cutoff Instant expiration cutoff
     * @return int number of deleted rows
     */
    int deleteExpiredBefore(Instant cutoff);
}

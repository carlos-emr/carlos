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

import io.github.carlos_emr.carlos.commn.dao.AbstractDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdNotificationOutbox;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Single-entity DAO for {@link OneIdNotificationOutbox} ({@code oneid_notification_outbox}).
 *
 * @since 2026-12-05
 */
public interface OneIdNotificationOutboxDao extends AbstractDao<OneIdNotificationOutbox> {

    /**
     * Looks up an outbox record by its unique idempotency key.
     *
     * @param idempotencyKey String unique event idempotency key
     * @return Optional&lt;OneIdNotificationOutbox&gt; matching row if present
     */
    Optional<OneIdNotificationOutbox> findByIdempotencyKey(String idempotencyKey);

    /**
     * Finds pending outbox notifications ready for delivery or retry.
     *
     * @param now   Instant current UTC timestamp
     * @param limit int maximum rows to return
     * @return List&lt;OneIdNotificationOutbox&gt; due notification rows
     */
    List<OneIdNotificationOutbox> findDueForDelivery(Instant now, int limit);

    /**
     * Lists outbox notifications by delivery status (e.g., {@code EXHAUSTED} for recovery retry).
     *
     * @param deploymentId byte[] UTF-8 deployment id
     * @param status       String status value
     * @param limit        int maximum rows to return
     * @return List&lt;OneIdNotificationOutbox&gt; matching rows
     */
    List<OneIdNotificationOutbox> findByDeploymentAndStatus(byte[] deploymentId, String status, int limit);

    /**
     * Atomically claims a due outbox row for delivery with a bounded lease so overlapping workers
     * cannot dispatch duplicate notices.
     *
     * @param id             Long outbox row primary key
     * @param now            Instant current UTC timestamp
     * @param leaseExpiresAt Instant delivery lease expiration timestamp
     * @return int {@code 1} if this worker acquired the delivery claim, {@code 0} otherwise
     */
    int claimForDelivery(Long id, Instant now, Instant leaseExpiresAt);

    /**
     * Counts outbox notifications in a given status for admin health telemetry.
     *
     * @param deploymentId byte[] UTF-8 deployment id
     * @param status       String status value
     * @return long matching count
     */
    long countByDeploymentAndStatus(byte[] deploymentId, String status);
}

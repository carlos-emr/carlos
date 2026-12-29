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
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdGatewayTransactionLog;

import java.time.Instant;
import java.util.List;

/**
 * Single-entity DAO for {@link OneIdGatewayTransactionLog} ({@code oneid_gateway_transaction_log}).
 *
 * @since 2026-12-05
 */
public interface OneIdGatewayTransactionLogDao extends AbstractDao<OneIdGatewayTransactionLog> {

    /**
     * Queries paginated PHI-free gateway transaction log rows filtered by optional parameters, newest first.
     *
     * @param deploymentId         byte[] UTF-8 deployment id
     * @param initiatingProviderNo String optional provider number filter
     * @param demographicNo        Integer optional numeric demographic number filter
     * @param serviceCode          String optional service code filter ({@code DHIR}/{@code DHDR}/{@code CMS})
     * @param outcomeCategory      String optional outcome category filter
     * @param requestOrSupportRef  String optional exact match against {@code x_request_id} or {@code support_ref}
     * @param fromInstant          Instant optional inclusive start timestamp
     * @param toInstant            Instant optional inclusive end timestamp
     * @param offset               int pagination offset (&gt;= 0)
     * @param limit                int page size (&gt; 0)
     * @return List&lt;OneIdGatewayTransactionLog&gt; matching gateway audit rows
     */
    List<OneIdGatewayTransactionLog> findFiltered(
            byte[] deploymentId,
            String initiatingProviderNo,
            Integer demographicNo,
            String serviceCode,
            String outcomeCategory,
            String requestOrSupportRef,
            Instant fromInstant,
            Instant toInstant,
            int offset,
            int limit);

    /**
     * Counts gateway transaction rows matching the supplied filters.
     *
     * @param deploymentId         byte[] UTF-8 deployment id
     * @param initiatingProviderNo String optional provider number filter
     * @param demographicNo        Integer optional numeric demographic number filter
     * @param serviceCode          String optional service code filter
     * @param outcomeCategory      String optional outcome category filter
     * @param requestOrSupportRef  String optional exact match against {@code x_request_id} or {@code support_ref}
     * @param fromInstant          Instant optional inclusive start timestamp
     * @param toInstant            Instant optional inclusive end timestamp
     * @return long matching row count
     */
    long countFiltered(
            byte[] deploymentId,
            String initiatingProviderNo,
            Integer demographicNo,
            String serviceCode,
            String outcomeCategory,
            String requestOrSupportRef,
            Instant fromInstant,
            Instant toInstant);
}

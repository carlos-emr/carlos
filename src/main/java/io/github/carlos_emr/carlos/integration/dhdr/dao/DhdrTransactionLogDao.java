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

import io.github.carlos_emr.carlos.commn.dao.AbstractDao;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrTransactionLog;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

/**
 * DAO for {@link DhdrTransactionLog} ({@code dhdr_transaction_log}).
 *
 * @since 2026-12-08
 */
public interface DhdrTransactionLogDao extends AbstractDao<DhdrTransactionLog> {

    /**
     * Reads one page of the log, newest first. Every filter is optional; a null or blank filter
     * is not applied.
     *
     * @param providerNo    String the user who started the interaction
     * @param demographicNo Integer the patient
     * @param outcome       String the recorded outcome
     * @param reference     String exact match against the identifier CARLOS sent, the identifier
     *                      the gateway returned, or the support reference
     * @param from          Instant inclusive lower bound of the start time
     * @param to            Instant exclusive upper bound of the start time
     * @param offset        int rows to skip (negative is treated as 0)
     * @param limit         int page size; a value below 1 returns an empty list
     * @return List&lt;DhdrTransactionLog&gt; ordered by start time and then identifier, both descending
     */
    List<DhdrTransactionLog> findFiltered(
            String providerNo,
            Integer demographicNo,
            String outcome,
            String reference,
            Instant from,
            Instant to,
            int offset,
            int limit);

    /**
     * Counts the rows {@link #findFiltered} would page through for the same filters.
     *
     * @param providerNo    String the user who started the interaction
     * @param demographicNo Integer the patient
     * @param outcome       String the recorded outcome
     * @param reference     String exact match against a transaction identifier or the support reference
     * @param from          Instant inclusive lower bound of the start time
     * @param to            Instant exclusive upper bound of the start time
     * @return long the number of matching rows
     */
    long countFiltered(
            String providerNo,
            Integer demographicNo,
            String outcome,
            String reference,
            Instant from,
            Instant to);

    /**
     * Reads the rows with the given identifiers in one query. The consent report uses it to read
     * the blocked searches of one page of decisions together, instead of one query for each.
     *
     * @param ids Collection&lt;Long&gt; the identifiers; null or empty returns an empty list
     * @return List&lt;DhdrTransactionLog&gt; the rows that exist, ordered by identifier
     */
    List<DhdrTransactionLog> findByIds(Collection<Long> ids);
}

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
package io.github.carlos_emr.carlos.integration.cms.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDao;
import io.github.carlos_emr.carlos.integration.cms.model.CmsContextLog;

import java.time.Instant;
import java.util.List;

/**
 * DAO for {@link CmsContextLog} ({@code cms_context_log}).
 *
 * @since 2026-12-08
 */
public interface CmsContextLogDao extends AbstractDao<CmsContextLog> {

    /**
     * Reads one page of the log, newest first. Every filter is optional; a null or blank filter
     * is not applied.
     *
     * @param providerNo    String the user who started the interaction
     * @param demographicNo Integer the patient
     * @param reference     String exact match against the request identifier CARLOS sent or the
     *                      support reference
     * @param from          Instant inclusive lower bound of the time of the attempt
     * @param to            Instant exclusive upper bound of the time of the attempt
     * @param offset        int rows to skip (negative is treated as 0)
     * @param limit         int page size; a value below 1 returns an empty list
     * @return List&lt;CmsContextLog&gt; ordered by time and then identifier, both descending
     */
    List<CmsContextLog> findFiltered(
            String providerNo,
            Integer demographicNo,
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
     * @param reference     String exact match against the request identifier or the support reference
     * @param from          Instant inclusive lower bound of the time of the attempt
     * @param to            Instant exclusive upper bound of the time of the attempt
     * @return long the number of matching rows
     */
    long countFiltered(String providerNo, Integer demographicNo, String reference, Instant from, Instant to);
}

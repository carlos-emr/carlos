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
package io.github.carlos_emr.carlos.integration.hrm.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollItem;
import jakarta.persistence.TypedQuery;
import java.util.Collections;
import java.util.List;

/**
 * Persistence DAO for {@link HrmPollItem} per-file audit rows ({@code hrm_poll_item}).
 *
 * @since 2026-12-20
 */
public class HrmPollItemDao extends AbstractDaoImpl<HrmPollItem> {

    /**
     * Constructs the DAO bound to {@link HrmPollItem}.
     */
    public HrmPollItemDao() {
        super(HrmPollItem.class);
    }

    /**
     * Lists all per-file audit items for the specified poll run, ordered deterministically by {@code id ASC}.
     *
     * @param pollRunId Long parent poll run ID
     * @return List of {@link HrmPollItem} rows
     */
    public List<HrmPollItem> findByPollRunId(Long pollRunId) {
        if (pollRunId == null) {
            return Collections.emptyList();
        }
        TypedQuery<HrmPollItem> query = entityManager.createQuery(
                "SELECT i FROM HrmPollItem i WHERE i.pollRunId = :pollRunId ORDER BY i.id ASC",
                HrmPollItem.class);
        query.setParameter("pollRunId", pollRunId);
        return query.getResultList();
    }
}
